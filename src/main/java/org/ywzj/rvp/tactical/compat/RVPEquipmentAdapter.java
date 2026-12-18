package org.ywzj.rvp.tactical.compat;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.entity.projectile.RVP_BaseBullet;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.weapon.core.RVP_ProjectileChunkLoadingPolicy;
import org.ywzj.rvp.weapon.core.RVP_ProjectileEntityFactory;
import org.ywzj.rvp.weapon.core.RVP_ProjectileSpawnContext;
import org.ywzj.rvp.weapon.core.RVP_ProjectileSpawnResult;
import org.ywzj.rvp.weapon.core.RVP_ProjectileSpawner;
import org.ywzj.rvp.weapon.data.RVP_EnumWeaponKind;
import org.ywzj.rvp.weapon.data.RVP_WeaponData;
import org.ywzj.vehicle.api.YwzjVehicleAPI;
import org.ywzj.vehicle.custom.weapon.VehicleWeaponIndex;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 服务端 RVP 弹体交接适配层：只做“解析上游武器引用 + 提交一次生成意图”，
 * 不复制任何弹体运动、爆炸或生命周期逻辑，全部交回 RVP。
 */
public final class RVPEquipmentAdapter {

    /** 已从 RVP 权威武器索引解析并确认可由无载体入口生成的武器。 */
    public record ResolvedWeapon(RVP_WeaponData data, RVP_EnumWeaponKind kind) {
    }

    /** 一次生成的结果；只有 {@code spawned()} 为真才代表实体已加入世界。 */
    public record SpawnOutcome(RVP_ProjectileSpawnResult.Status status, @Nullable UUID entityId) {
        public boolean spawned() {
            return status == RVP_ProjectileSpawnResult.Status.SPAWNED && entityId != null;
        }
    }

    private RVPEquipmentAdapter() {}

    /**
     * 按完整武器资源 ID 在当前 RVP 武器索引中解析；只接受真实 {@link RVP_WeaponData} 且类型可实体化的条目。
     * 索引未就绪、ID 缺失、类型不符或为激光/观瞄吊舱时返回空。
     */
    public static Optional<ResolvedWeapon> resolveWeapon(@Nullable ResourceLocation weaponId) {
        if (weaponId == null) {
            return Optional.empty();
        }
        Optional<VehicleWeaponIndex<?, ?>> index = YwzjVehicleAPI.getVehicleWeaponManager().getIndex(weaponId);
        if (index.isEmpty()) {
            return Optional.empty();
        }
        if (!(index.get().data() instanceof RVP_WeaponData data)) {
            return Optional.empty();
        }
        RVP_EnumWeaponKind kind = data.getWeaponKind();
        if (kind == null || !RVP_ProjectileEntityFactory.supports(kind)) {
            return Optional.empty();
        }
        return Optional.of(new ResolvedWeapon(data, kind));
    }

    /** 投掷入口：按给定起点、姿态与初速提交一次 RVP 原生弹体。 */
    public static SpawnOutcome spawnThrow(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                          Vec3 spawnPosition, Vec3 initialMotion, float xRot, float yRot) {
        return spawn(level, owner, weapon, spawnPosition, initialMotion, xRot, yRot);
    }

    /** 放置入口：按服务端选定落位与朝贴附面压入的初始运动提交一次 RVP 原生弹体（首刻触发贴附/吸附）。 */
    public static SpawnOutcome spawnPlaced(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                           Vec3 spawnPosition, Vec3 intoSurfaceMotion, float yRot) {
        return spawn(level, owner, weapon, spawnPosition, intoSurfaceMotion, 0.0F, yRot);
    }

    /** 失去方块支撑时在当前位置重新投放一枚普通弹体，交回 RVP 重力与落地贴面流程。 */
    public static SpawnOutcome spawnFalling(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                            Vec3 spawnPosition, float xRot, float yRot) {
        return spawn(level, owner, weapon, spawnPosition, new Vec3(0.0D, -0.02D, 0.0D), xRot, yRot);
    }

    /**
     * 载具贴附入口：在给定表面点（客户端网格命中点或 OBB 命中点）生成弹体，并立即调用 RVP 公开的
     * {@code rvp$deployOnVehicle} 进入已部署待发态，停靠点原样生效而不经 OBB 裁剪；若部署入口意外失败，
     * 保留朝表面压入的初始运动，由 RVP 首刻 tickHit 贴附兜底。
     */
    public static SpawnOutcome spawnDeployedOnVehicle(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                                      AbstractVehicle host, Vec3 surfacePoint, Vec3 outwardNormal) {
        Vec3 fallbackMotion = outwardNormal.scale(-0.8D);
        SpawnOutcome outcome = spawn(level, owner, weapon, surfacePoint, fallbackMotion, 0.0F, owner.getYRot());
        if (!outcome.spawned() || outcome.entityId() == null) {
            return outcome;
        }
        Entity entity = level.getEntity(outcome.entityId());
        if (entity instanceof RVP_BombEntity bomb) {
            bomb.rvp$deployOnVehicle(host, surfacePoint, outwardNormal);
        }
        return outcome;
    }

    /** 单兵发射器入口：按玩家视线与初始动量生成 RVP 原生导弹，并带上锁定目标（可为空）。 */
    public static SpawnOutcome spawnMissile(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                            Vec3 spawnPosition, Vec3 look, float xRot, float yRot,
                                            @Nullable Entity lockTarget) {
        float speed = Math.max(0.05F, weapon.data().getProjectileVelocity());
        RVP_ProjectileSpawnContext context = new RVP_ProjectileSpawnContext(
                level, weapon.data(), weapon.kind(),
                null, null, null, null,
                owner, spawnPosition,
                new RVP_BaseBullet.AimRot(xRot, yRot),
                // 母包在实体初始化时会再次缩放高速火箭，传入其公开换算后的生成速度。
                org.ywzj.rvp.weapon.physics.RVP_UnguidedBallisticMath.resolveSpawnContextMotion(
                        weapon.data(), weapon.kind(), look.scale(speed)),
                lockTarget, null, false, false, null,
                RVP_ProjectileChunkLoadingPolicy.DEFAULT);
        RVP_ProjectileSpawnResult result = RVP_ProjectileSpawner.spawn(context);
        UUID entityId = result.spawned() && result.projectile() != null ? result.projectile().getUUID() : null;
        if (entityId != null && weapon.data().hasHumanInTheLoop()
                && result.projectile() instanceof org.ywzj.rvp.entity.projectile.RVP_MissileEntity missile
                && missile.rvp$isHandheldView() && missile.getOwner() == owner && !owner.isPassenger()) {
            // 与母包发射流程同序，先通知入镜。客户端会拒绝早于入镜包的远程区块窗口。
            org.ywzj.rvp.server.hitl.RVP_HitlRemoteViewService.selectView(owner, entityId);
            owner.stopUsingItem();
            org.ywzj.rvp.network.RVP_Network.CHANNEL.send(
                    net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> owner),
                    org.ywzj.rvp.network.S2CEnterHitlView.of(missile.getId(), missile.rvp$getHitlControlMode(), true));
        }
        return new SpawnOutcome(result.status(), entityId);
    }

    /**
     * 外部遥控起爆当前世界中指定 UUID 的 RVP 炸弹（飞行态与已部署态均可）；
     * 委托 RVP 的公开入口，实体不存在、类型不符或已死亡返回 false。
     */
    public static boolean detonate(ServerLevel level, UUID entityId) {
        return RVP_ProjectileSpawner.detonate(level, entityId);
    }

    private static SpawnOutcome spawn(ServerLevel level, ServerPlayer owner, ResolvedWeapon weapon,
                                      Vec3 spawnPosition, Vec3 initialMotion, float xRot, float yRot) {
        RVP_ProjectileSpawnContext context = new RVP_ProjectileSpawnContext(
                level, weapon.data(), weapon.kind(),
                null, null, null, null,
                owner, spawnPosition,
                new RVP_BaseBullet.AimRot(xRot, yRot), initialMotion,
                null, null, false, false, null,
                RVP_ProjectileChunkLoadingPolicy.DEFAULT);
        RVP_ProjectileSpawnResult result = RVP_ProjectileSpawner.spawn(context);
        UUID entityId = result.spawned() && result.projectile() != null ? result.projectile().getUUID() : null;
        return new SpawnOutcome(result.status(), entityId);
    }
}
