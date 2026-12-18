package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.ywzj.rvp.guidance.RVP_EnumGuidanceType;
import org.ywzj.rvp.guidance.RVP_GuidanceIntent;
import org.ywzj.rvp.guidance.RVP_GuidanceRuntimeContext;
import org.ywzj.rvp.guidance.RVP_RuntimeGuidanceSource;
import org.ywzj.rvp.guidance.RVP_RuntimeGuidanceSourceRegistry;
import org.ywzj.rvp.guidance.saclos.RVP_SaclosOperatorSession;

/** 单兵瞄准共享 RVP 操作手会话，所有世界坐标均从服务端玩家状态读取。 */
final class LauncherDesignation {
    /** 仅用于区分战术道具产生的照射弹和普通载具弹。 */
    private static final String HANDHELD = "rvp_gadget:designated";
    /** 本模组最后一次提交的点，只有服务端线程访问。 */
    private static final Map<UUID, Vec3> published = new HashMap<>();
    /** 单兵指令瞄准点独立保存在本服，避免被激光制导弹读取。 */
    private static final Map<UUID, Vec3> commands = new HashMap<>();
    /** 无遮挡时的游戏瞄准距离上限，单位为方块。 */
    private static final int RANGE = 512;

    private LauncherDesignation() {}

    static void mark(Entity entity) {
        if (entity != null) entity.getPersistentData().putBoolean(HANDHELD, true);
    }

    static void publish(ServerPlayer player, boolean command) {
        Vec3 point = pick(player);
        UUID id = player.getUUID();
        if (command) {
            if (published.containsKey(id)) clear(id);
            commands.put(id, point);
            return;
        }
        commands.remove(id);
        // 复用母包的公开会话入口，让其它读取该玩家信号的 RVP 弹体也能得到照射点。
        RVP_SaclosOperatorSession.setDesignation(player.getUUID(), true, point);
        published.put(player.getUUID(), point);
    }

    static void clear(UUID owner) {
        commands.remove(owner);
        Vec3 last = published.remove(owner);
        // 载具可能已接管会话。原包保存传入的 Vec3 引用，只能清理我们写入的那一次。
        if (last != null && RVP_SaclosOperatorSession.getDesignationPoint(owner) == last) {
            RVP_SaclosOperatorSession.clear(owner);
        }
    }

    static void clearAll() {
        commands.clear();
        for (UUID id : java.util.List.copyOf(published.keySet())) clear(id);
    }

    private static Vec3 pick(ServerPlayer player) {
        var level = player.serverLevel();
        Vec3 origin = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 from = origin;
        // 分段拾取限制候选实体数量，同时避免为了远处瞄准主动加载新区块。
        for (int distance = 16; distance <= RANGE; distance += 16) {
            Vec3 end = origin.add(look.scale(distance));
            AABB segment = new AABB(from, end);
            if (!level.hasChunksAt(BlockPos.containing(segment.minX, segment.minY, segment.minZ),
                    BlockPos.containing(segment.maxX, segment.maxY, segment.maxZ))) break;
            var block = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            var hit = ProjectileUtil.getEntityHitResult(player, from, block.getLocation(), segment.inflate(1),
                    e -> !e.isSpectator() && e.isPickable() && !e.getPersistentData().getBoolean(HANDHELD),
                    from.distanceToSqr(block.getLocation()));
            if (hit != null) return hit.getLocation();
            if (block.getType() != HitResult.Type.MISS) return block.getLocation();
            from = end;
        }
        return origin.add(look.scale(RANGE));
    }

    static void install() {
        for (var type : new RVP_EnumGuidanceType[]{RVP_EnumGuidanceType.LBR,
                RVP_EnumGuidanceType.SACLOS, RVP_EnumGuidanceType.LH, RVP_EnumGuidanceType.SALH}) {
            var previous = RVP_RuntimeGuidanceSourceRegistry.get(type);
            if (previous != null && !(previous instanceof Source)) {
                // 仅适配没有载具武器站的发射器，原包已有的制导源继续处理其它弹体。
                RVP_RuntimeGuidanceSourceRegistry.register(new Source(previous));
            }
        }
    }

    /** 保存原包处理器，用于普通载具弹，以及照射期间的原生激光点制导。 */
    private record Source(RVP_RuntimeGuidanceSource original) implements RVP_RuntimeGuidanceSource {
        @Override public RVP_EnumGuidanceType type() { return original.type(); }

        @Override
        public RVP_GuidanceIntent evaluate(RVP_GuidanceRuntimeContext context) {
            var projectile = context.projectile();
            if (projectile.getShooterVehicle() != null || !projectile.getPersistentData().getBoolean(HANDHELD)) {
                return original.evaluate(context);
            }
            if (!(projectile.getOwner() instanceof ServerPlayer player) || player.level() != projectile.level()
                    || !player.isAlive() || !player.isUsingItem() || player.isPassenger()) {
                return RVP_GuidanceIntent.failed(type());
            }
            // 没有载具武器站的指令弹只读本人的手持瞄准点。飞行解算仍由 RVP 负责。
            if (type() == RVP_EnumGuidanceType.SACLOS) {
                Vec3 target = commands.get(player.getUUID());
                if (target == null) return RVP_GuidanceIntent.failed(type());
                projectile.setTargetPos(target);
                return RVP_GuidanceIntent.point(target, true, 1.0, type());
            }
            Vec3 point = published.get(player.getUUID());
            if (point == null || RVP_SaclosOperatorSession.getDesignationPoint(player.getUUID()) != point) {
                return RVP_GuidanceIntent.failed(type());
            }
            if (type() != RVP_EnumGuidanceType.LBR) return original.evaluate(context);
            // 母包的 LBR 在无武器站时使用世界原点。这里以玩家视点替代，仍由 RVP 处理飞行和转向。
            Vec3 eye = player.getEyePosition();
            Vec3 ray = point.subtract(eye).normalize();
            if (ray.lengthSqr() < 1.0E-6) return RVP_GuidanceIntent.failed(type());
            double along = Math.max(0, projectile.position().subtract(eye).dot(ray));
            Vec3 aim = eye.add(ray.scale(along + 16));
            projectile.setTargetPos(aim);
            return RVP_GuidanceIntent.point(aim, true, 1.0, type());
        }
    }
}
