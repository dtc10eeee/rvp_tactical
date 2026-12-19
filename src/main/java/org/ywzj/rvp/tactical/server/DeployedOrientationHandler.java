package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.weapon.util.RVP_ObbHitUtil;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.vehicle.structure.OBB;

/**
 * 待发 C4/地雷的贴面姿态维护（附属侧，不改 RVP）：RVP 弹体飞行时俯仰随速度，落地后实体朝向仍保持
 * 落地瞬间的俯冲角；贴在载具上时 RVP 的 {@code tickHostFollow} 只跟随位置不改朝向，模型会保持世界朝向
 * （看起来像有双稳）。这里在服务端每刻跟踪账本中自己的弹体：
 * <ul>
 *   <li>贴方块：待发首刻按放置面法线/上一刻飞行方向反推表面法线，把模型底面转正贴面；</li>
 *   <li>贴载具：记录相对宿主载具的局部表面法线与偏航差，每刻用宿主当前 {@code rotYXZ()} 还原世界法线
 *       并更新实体偏航/俯仰，使模型随宿主转向、俯仰一起转动。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeployedOrientationHandler {

    /** 贴载具后判定弹体确实位于宿主 OBB 表面的最大距离，单位格。 */
    private static final double HOST_BIND_DISTANCE = 0.25D;
    private static final double HOST_BIND_DISTANCE_SQ = HOST_BIND_DISTANCE * HOST_BIND_DISTANCE;
    /** 待发弹实际停靠点与放置期望点的最大偏差（格²）；精确贴附为 0，兜底压入最多偏移 0.8 格。 */
    private static final double HOST_STOP_TOLERANCE_SQ = 1.0D;
    /** 姿态变化小于该值时不重复写实体朝向，避免无意义的同步包。 */
    private static final float ROTATION_EPSILON = 1.0E-3F;
    /** 方块支撑检测间隔（刻）；只需在支撑被破坏后的数刻内触发下落。 */
    private static final int SUPPORT_CHECK_INTERVAL = 4;
    /** 待发弹贴面外移约 0.05 格，碰撞箱外扩后检测是否仍与方块碰撞体积接触。 */
    private static final double SUPPORT_CHECK_INFLATE = 0.07D;

    private static final Map<UUID, Vec3> lastFlyingPos = new HashMap<>();
    /** 主动放置到方块面时已知的朝外法线，待发首刻按它定姿态。 */
    private static final Map<UUID, Vec3> expectedSurfaceNormals = new HashMap<>();
    /** 通过右键载具放置时登记的宿主、放置面世界法线与期望停靠点，待发首刻校验后转为相对宿主的绑定。 */
    private static final Map<UUID, PendingHost> pendingHosts = new HashMap<>();
    /** 已确认贴在载具上的道具：宿主 UUID、相对宿主坐标系的局部法线与偏航差。 */
    private static final Map<UUID, HostBinding> hostBindings = new HashMap<>();
    /** 已完成一次性静态姿态计算的弹体。 */
    private static final Set<UUID> handled = new HashSet<>();

    private record PendingHost(UUID hostUuid, Vec3 worldNormal, Vec3 surfacePoint) {}

    private record HostBinding(UUID hostUuid, Vec3 localNormal, float localYawOffset) {}

    private record HostHit(AbstractVehicle vehicle, Vec3 worldNormal) {}

    /** 最近一次见到弹体所在的方块坐标：区块未加载时据此保留关联，区块已加载仍消失则清理账本。 */
    private static final Map<UUID, BlockPos> lastPositions = new HashMap<>();

    private DeployedOrientationHandler() {}

    /** 停服/退图时清空全部静态运行态（含旧世界实体 UUID 与位置缓存）。 */
    public static void clearRuntimeState() {
        lastFlyingPos.clear();
        handled.clear();
        expectedSurfaceNormals.clear();
        pendingHosts.clear();
        hostBindings.clear();
        lastPositions.clear();
    }

    private static void clearLinkTracking(UUID id) {
        lastFlyingPos.remove(id);
        handled.remove(id);
        expectedSurfaceNormals.remove(id);
        pendingHosts.remove(id);
        hostBindings.remove(id);
        lastPositions.remove(id);
    }

    /** 放置到方块面时登记表面朝外法线。 */
    public static void expectSurfaceNormal(UUID entityId, Vec3 outwardNormal) {
        expectedSurfaceNormals.put(entityId, outwardNormal.normalize());
    }

    /** 右键载具放置时登记宿主、放置面世界法线与期望停靠点；待发态确认落在停靠点后转成随宿主旋转的绑定。 */
    public static void expectHostSurface(UUID entityId, UUID hostUuid, Vec3 worldNormal, Vec3 surfacePoint) {
        pendingHosts.put(entityId, new PendingHost(hostUuid, worldNormal.normalize(), surfacePoint));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        DeliveryLedger ledger = EquipmentService.INSTANCE.deliveryLedger();
        if (ledger.isEmpty()) {
            clearRuntimeState();
            EquipmentAttachments.retain(Set.of());
            return;
        }
        List<DeliveryLedger.DeliveryLink> links = ledger.allLinks();
        if (links.isEmpty()) {
            clearRuntimeState();
            EquipmentAttachments.retain(Set.of());
            return;
        }
        MinecraftServer server = event.getServer();
        Set<UUID> aliveLinks = new HashSet<>();
        Set<UUID> aliveBombs = new HashSet<>();
        for (DeliveryLedger.DeliveryLink link : links) {
            ServerLevel level = levelOf(server, link);
            if (level == null) {
                ledger.unlink(link.owner(), link.entityId());
                clearLinkTracking(link.entityId());
                continue;
            }
            Entity entity = level.getEntity(link.entityId());
            if (!(entity instanceof RVP_BombEntity bomb) || !bomb.isAlive()) {
                UUID staleId = link.entityId();
                BlockPos lastPos = lastPositions.get(staleId);
                // 区块未加载时实体查询为空属于正常卸载，保留关联；区块已加载仍消失说明已引爆/移除，回收账本。
                if (entity != null || lastPos == null || level.hasChunkAt(lastPos)) {
                    ledger.unlink(link.owner(), staleId);
                    clearLinkTracking(staleId);
                }
                continue;
            }
            UUID id = link.entityId();
            lastPositions.put(id, bomb.blockPosition());
            aliveLinks.add(id);
            aliveBombs.add(id);
            if (!bomb.rvp$isDeployed()) {
                handled.remove(id);
                lastFlyingPos.put(id, bomb.position());
                continue;
            }
            if (updateHostBound(level, id, bomb)) {
                continue;
            }
            // 贴方块待发弹失去全部方块碰撞支撑（支撑方块被打掉）：原位重生为普通下落弹，落地后由 RVP 重新贴面。
            if (!hostBindings.containsKey(id) && !pendingHosts.containsKey(id)
                    && level.getGameTime() % SUPPORT_CHECK_INTERVAL == 0 && !hasBlockSupport(level, bomb)) {
                if (dropUnsupportedBomb(level, ledger, link, bomb)) {
                    aliveLinks.remove(id);
                    aliveBombs.remove(id);
                    clearLinkTracking(id);
                    continue;
                }
            }
            if (!handled.add(id)) {
                continue;
            }
            Vec3 previous = lastFlyingPos.remove(id);
            Vec3 expected = expectedSurfaceNormals.remove(id);
            PendingHost pending = pendingHosts.remove(id);
            if (pending != null) {
                Entity hostEntity = level.getEntity(pending.hostUuid());
                if (hostEntity instanceof AbstractVehicle host && host.isAlive() && !host.isDestroyed()
                        && bomb.position().distanceToSqr(pending.surfacePoint()) <= HOST_STOP_TOLERANCE_SQ) {
                    HostBinding binding = createBinding(host, pending.worldNormal(), bomb.getYRot());
                    hostBindings.put(id, binding);
                    applyHostOrientation(bomb, host, binding);
                    continue;
                }
            }
            if (previous != null) {
                Vec3 incoming = bomb.position().subtract(previous);
                HostHit hostHit = findHostHit(level, bomb.position(), incoming);
                if (hostHit != null) {
                    bindThrownHost(id, bomb, link.definitionId(), hostHit, incoming);
                    continue;
                }
            } else if (expected == null && pending == null) {
                // 贴脸投掷可能首刻即 OBB 命中部署，没有上一刻位置：按当前瞄准朝向推来向再尝试绑定。
                Vec3 aim = Vec3.directionFromRotation(bomb.getXRot(), bomb.getYRot());
                HostHit hostHit = findHostHit(level, bomb.position(), aim);
                if (hostHit != null) {
                    bindThrownHost(id, bomb, link.definitionId(), hostHit, aim);
                    continue;
                }
            }
            Vec3 normal = expected != null
                    ? expected
                    : previous != null ? previous.subtract(bomb.position()) : new Vec3(0.0D, 1.0D, 0.0D);
            if (normal.lengthSqr() < 1.0E-8D) {
                normal = new Vec3(0.0D, 1.0D, 0.0D);
            }
            applyWorldNormal(bomb, normal, bomb.getYRot());
        }
        if (lastFlyingPos.size() > aliveLinks.size()) {
            lastFlyingPos.keySet().retainAll(aliveLinks);
        }
        if (handled.size() > aliveLinks.size()) {
            handled.retainAll(aliveLinks);
        }
        if (expectedSurfaceNormals.size() > aliveLinks.size()) {
            expectedSurfaceNormals.keySet().retainAll(aliveLinks);
        }
        if (pendingHosts.size() > aliveLinks.size()) {
            pendingHosts.keySet().retainAll(aliveLinks);
        }
        if (hostBindings.size() > aliveLinks.size()) {
            hostBindings.keySet().retainAll(aliveLinks);
        }
        EquipmentAttachments.retain(aliveBombs);
    }

    /** 飞行弹体经 OBB 命中贴到宿主：建立随宿主旋转的姿态绑定，并广播表面吸附提示给客户端做渲染侧吸附。 */
    private static void bindThrownHost(UUID id, RVP_BombEntity bomb, ResourceLocation definitionId,
                                       HostHit hostHit, Vec3 incoming) {
        HostBinding binding = createBinding(hostHit.vehicle(), hostHit.worldNormal(), bomb.getYRot());
        hostBindings.put(id, binding);
        applyHostOrientation(bomb, hostHit.vehicle(), binding);
        Vec3 approach = incoming.lengthSqr() > 1.0E-12D
                ? incoming.normalize()
                : hostHit.worldNormal().scale(-1.0D);
        EquipmentAttachments.attachPendingSnap(bomb, hostHit.vehicle(), definitionId,
                bomb.position(), hostHit.worldNormal(), approach);
    }

    /** 已绑定宿主的弹体每刻按宿主当前旋转更新朝向；宿主暂时未加载时保持原姿态。 */
    private static boolean updateHostBound(ServerLevel level, UUID id, RVP_BombEntity bomb) {        HostBinding binding = hostBindings.get(id);
        if (binding == null) {
            return false;
        }
        Entity hostEntity = level.getEntity(binding.hostUuid());
        if (hostEntity == null) {
            return true;
        }
        if (hostEntity instanceof AbstractVehicle host && host.isAlive() && !host.isDestroyed()) {
            applyHostOrientation(bomb, host, binding);
            handled.add(id);
            lastFlyingPos.remove(id);
            expectedSurfaceNormals.remove(id);
            pendingHosts.remove(id);
            return true;
        }
        hostBindings.remove(id);
        return false;
    }

    /** 待发弹周围是否仍与任意方块碰撞体积接触（贴面偏移 0.05 格，需要略扩包围盒）。 */
    private static boolean hasBlockSupport(ServerLevel level, RVP_BombEntity bomb) {
        return level.getBlockCollisions(bomb, bomb.getBoundingBox().inflate(SUPPORT_CHECK_INFLATE))
                .iterator().hasNext();
    }

    /** 支撑方块消失：在原位重生一枚普通 RVP 弹体交回重力/落地流程，并把账本关联迁移到新实体。 */
    private static boolean dropUnsupportedBomb(ServerLevel level, DeliveryLedger ledger,
                                               DeliveryLedger.DeliveryLink link, RVP_BombEntity bomb) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(link.owner());
        if (owner == null || owner.level() != level) {
            return false;
        }
        EquipmentDefinition definition = ServerEquipmentCatalog.current()
                .definition(link.definitionId()).orElse(null);
        if (definition == null || !definition.isNative() || definition.rvpWeapon() == null) {
            return false;
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon =
                RVPEquipmentAdapter.resolveWeapon(definition.rvpWeapon()).orElse(null);
        if (weapon == null) {
            return false;
        }
        UUID oldId = bomb.getUUID();
        RVPEquipmentAdapter.SpawnOutcome outcome = RVPEquipmentAdapter.spawnFalling(
                level, owner, weapon, bomb.position(), bomb.getXRot(), bomb.getYRot());
        if (!outcome.spawned() || outcome.entityId() == null) {
            return false;
        }
        BlockPos oldPosition = bomb.blockPosition();
        bomb.discard();
        ledger.unlink(link.owner(), oldId);
        ledger.link(new DeliveryLedger.DeliveryLink(ledger.nextOperationId(), link.owner(), link.definitionId(),
                link.instanceId(), outcome.entityId(), link.dimension(), level.getGameTime(), oldPosition));
        return true;
    }

    private static HostBinding createBinding(AbstractVehicle host, Vec3 worldNormal, float bombYaw) {
        Vector3f local = worldNormal.toVector3f();
        new Quaternionf(host.rotYXZ()).invert().transform(local);
        if (local.lengthSquared() > 1.0E-9F) {
            local.normalize();
        } else {
            local.set(0.0F, 1.0F, 0.0F);
        }
        float yawOffset = Mth.wrapDegrees(bombYaw - host.getYRot());
        return new HostBinding(host.getUUID(), new Vec3(local.x, local.y, local.z), yawOffset);
    }

    private static void applyHostOrientation(RVP_BombEntity bomb, AbstractVehicle host, HostBinding binding) {
        Vector3f worldNormal = binding.localNormal().toVector3f();
        host.rotYXZ().transform(worldNormal);
        float horizontalSq = worldNormal.x * worldNormal.x + worldNormal.z * worldNormal.z;
        if (horizontalSq > 1.0E-8F) {
            applyWorldNormal(bomb, new Vec3(worldNormal.x, worldNormal.y, worldNormal.z), bomb.getYRot());
        } else {
            // 顶/底面法线竖直时偏航由法线无法确定，改为跟随宿主偏航保持挂载时的相对偏航。
            float pitch = worldNormal.y >= 0.0F ? 0.0F : 180.0F;
            float yaw = host.getYRot() + binding.localYawOffset();
            applyPose(bomb, pitch, yaw);
        }
    }

    private static void applyWorldNormal(RVP_BombEntity bomb, Vec3 normal, float fallbackYaw) {
        DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(
                normal.x, normal.y, normal.z, fallbackYaw);
        applyPose(bomb, pose.pitch(), pose.yaw());
    }

    private static void applyPose(RVP_BombEntity bomb, float pitch, float yaw) {
        boolean yawChanged = Math.abs(Mth.wrapDegrees(yaw - bomb.getYRot())) > ROTATION_EPSILON;
        boolean pitchChanged = Math.abs(pitch - bomb.getXRot()) > ROTATION_EPSILON;
        if (yawChanged) {
            bomb.setYRot(yaw);
        }
        if (pitchChanged) {
            bomb.setXRot(pitch);
        }
    }

    /** 在弹体附近找弹体正好贴在表面上的载具，并用最近 OBB 面的外法线作为表面法线。 */
    @Nullable
    private static HostHit findHostHit(ServerLevel level, Vec3 pos, Vec3 incomingVelocity) {
        AABB search = new AABB(pos, pos).inflate(1.0D);
        AbstractVehicle bestVehicle = null;
        OBB bestObb = null;
        double bestDistanceSq = HOST_BIND_DISTANCE_SQ;
        for (AbstractVehicle vehicle : level.getEntitiesOfClass(AbstractVehicle.class, search)) {
            if (!vehicle.isAlive() || vehicle.isDestroyed()) {
                continue;
            }
            for (OBB obb : vehicle.getOBBs()) {
                if (obb == null) {
                    continue;
                }
                double distanceSq = distanceSqToObb(obb, pos);
                if (distanceSq < bestDistanceSq) {
                    bestDistanceSq = distanceSq;
                    bestObb = obb;
                    bestVehicle = vehicle;
                }
            }
        }
        if (bestVehicle == null || bestObb == null) {
            return null;
        }
        Vec3 incoming = incomingVelocity.lengthSqr() > 1.0E-12D ? incomingVelocity : new Vec3(0.0D, -1.0D, 0.0D);
        return new HostHit(bestVehicle, RVP_ObbHitUtil.faceNormalAtHit(bestObb, pos, incoming));
    }

    private static double distanceSqToObb(OBB obb, Vec3 pos) {
        Vector3f local = obb.worldToLocal(pos.toVector3f(), obb.getAxes());
        Vector3f extents = obb.extents();
        float dx = Math.max(0.0F, Math.abs(local.x) - extents.x);
        float dy = Math.max(0.0F, Math.abs(local.y) - extents.y);
        float dz = Math.max(0.0F, Math.abs(local.z) - extents.z);
        return dx * dx + dy * dy + dz * dz;
    }

    private static ServerLevel levelOf(MinecraftServer server, DeliveryLedger.DeliveryLink link) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(link.dimension())) {
                return level;
            }
        }
        return null;
    }
}
