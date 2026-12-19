package org.ywzj.rvp.tactical.entity;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.entity.projectile.RVP_BaseBullet;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.EquipmentComponent;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.server.CounterBatteryRadarService;
import org.ywzj.rvp.tactical.server.DeviceFactions;
import org.ywzj.rvp.tactical.server.ServerEquipmentCatalog;
import org.ywzj.rvp.vehicle.RVP_ApsRuntimeManager;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 自管放置设备实体：
 * 哨戒机枪、运动传感器、放置型 APS、放置型医疗包与反炮兵雷达站。
 * 定义来自内容包 equipment JSON 的 components，行为参数全部数据驱动；实体不依赖 RVP 武器索引，也不作为 RVP 弹药存在。
 * 客户端由 {@code PlacedDeviceRenderer} 按显示定义绘制（模型未到位时使用占位模型），缺失渲染器会导致实体渲染崩溃。
 */
public class PlacedDeviceEntity extends Entity {

    private static final EntityDataAccessor<String> DATA_DEFINITION =
            SynchedEntityData.defineId(PlacedDeviceEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(PlacedDeviceEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> DATA_HAS_MEDICAL =
            SynchedEntityData.defineId(PlacedDeviceEntity.class, EntityDataSerializers.BOOLEAN);
    private static final double APS_ORIGIN_HEIGHT = 0.4D;
    private static final int RADAR_REGISTER_INTERVAL = 20;

    private String ownerTag;
    private boolean stateInitialized;
    private int medicalUsesRemaining;
    private long medicalNextUseTick;
    private int apsAmmo;
    private int apsReloadProgress;
    private int apsCooldownTicks;
    private long motionNextAlertTime;
    private long despawnTime;
    @Nullable
    private Entity sentryTarget;

    public PlacedDeviceEntity(EntityType<?> type, Level level) {
        super(type, level);
        setNoGravity(true);
        refreshDimensions();
    }

    public static PlacedDeviceEntity create(ServerLevel level, ResourceLocation definitionId, ServerPlayer owner,
                                            Vec3 position, float yRot) {
        PlacedDeviceEntity device = new PlacedDeviceEntity(
                org.ywzj.rvp.tactical.registry.EquipmentRegistries.PLACED_DEVICE.get(), level);
        device.setPos(position.x, position.y, position.z);
        device.setYRot(yRot);
        device.yRotO = yRot;
        device.setDefinitionId(definitionId);
        device.setOwnerUuid(owner.getUUID());
        device.setOwnerTag(DeviceFactions.resolveOwnerTag(owner));
        EquipmentDefinition definition = ServerEquipmentCatalog.current().definition(definitionId).orElse(null);
        device.setHasMedical(definition != null
                && definition.components().stream().anyMatch(c -> c instanceof EquipmentComponent.Medical));
        device.refreshDimensions();
        return device;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_DEFINITION, "");
        entityData.define(DATA_OWNER, Optional.empty());
        entityData.define(DATA_HAS_MEDICAL, false);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(0.8F, 0.8F);
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    public ResourceLocation getDefinitionId() {
        ResourceLocation id = ResourceLocation.tryParse(entityData.get(DATA_DEFINITION));
        return id == null ? new ResourceLocation("minecraft", "air") : id;
    }

    private void setDefinitionId(ResourceLocation id) {
        entityData.set(DATA_DEFINITION, id.toString());
    }

    @Nullable
    public UUID getOwnerUuid() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    private void setOwnerUuid(UUID owner) {
        entityData.set(DATA_OWNER, Optional.of(owner));
    }

    public boolean hasMedical() {
        return entityData.get(DATA_HAS_MEDICAL);
    }

    private void setHasMedical(boolean value) {
        entityData.set(DATA_HAS_MEDICAL, value);
    }

    public String getOwnerTag() {
        return ownerTag;
    }

    private void setOwnerTag(@Nullable String tag) {
        this.ownerTag = tag;
    }

    @Nullable
    private EquipmentDefinition definition() {
        if (level().isClientSide()) {
            return null;
        }
        return ServerEquipmentCatalog.current().definition(getDefinitionId()).orElse(null);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        EquipmentDefinition definition = definition();
        if (definition == null) {
            discard();
            return;
        }
        if (definition.lifetimeTicks() != null) {
            long now = level().getGameTime();
            // 用世界刻记录到期时刻，避免区块卸载重载后实体 tickCount 归零导致寿命重置。
            if (despawnTime <= 0L) {
                despawnTime = now + Math.max(0, definition.lifetimeTicks());
            } else if (now >= despawnTime) {
                discard();
                return;
            }
        }
        ensureState(definition);
        for (EquipmentComponent component : definition.components()) {
            if (component instanceof EquipmentComponent.SentryGun sentry) {
                tickSentry(sentry);
            } else if (component instanceof EquipmentComponent.MotionSensor motion) {
                tickMotionSensor(motion);
            } else if (component instanceof EquipmentComponent.PlacedAps aps) {
                tickAps(aps);
            } else if (component instanceof EquipmentComponent.CounterBatteryRadar) {
                if (tickCount % RADAR_REGISTER_INTERVAL == 0) {
                    CounterBatteryRadarService.register(this);
                }
            }
        }
    }

    private void ensureState(EquipmentDefinition definition) {
        if (stateInitialized) {
            return;
        }
        stateInitialized = true;
        for (EquipmentComponent component : definition.components()) {
            if (component instanceof EquipmentComponent.Medical medical) {
                medicalUsesRemaining = Math.max(0, medical.uses());
            } else if (component instanceof EquipmentComponent.PlacedAps aps) {
                apsAmmo = Math.max(0, aps.ammoMax());
            }
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!hasMedical()) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            useMedical(serverPlayer);
        }
        return InteractionResult.CONSUME;
    }

    private void useMedical(ServerPlayer player) {
        EquipmentDefinition definition = definition();
        EquipmentComponent.Medical medical = null;
        if (definition != null) {
            for (EquipmentComponent component : definition.components()) {
                if (component instanceof EquipmentComponent.Medical m) {
                    medical = m;
                    break;
                }
            }
        }
        if (medical == null) {
            return;
        }
        long now = level().getGameTime();
        if (medicalUsesRemaining <= 0) {
            player.displayClientMessage(Component.translatable("message.rvp_gadget.medkit_used_up"), true);
            discard();
            return;
        }
        if (now < medicalNextUseTick) {
            player.displayClientMessage(Component.translatable("message.rvp_gadget.cooldown",
                    (medicalNextUseTick - now + 19L) / 20L), true);
            return;
        }
        if (player.getHealth() >= player.getMaxHealth()) {
            player.displayClientMessage(Component.translatable("message.rvp_gadget.health_full"), true);
            return;
        }
        float before = player.getHealth();
        player.heal((float) medical.healAmount());
        float healed = player.getHealth() - before;
        medicalUsesRemaining--;
        medicalNextUseTick = now + Math.max(0, medical.reuseCooldownTicks());
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.HEART, getX(), getY() + 0.6D, getZ(),
                    6, 0.25D, 0.25D, 0.25D, 0.02D);
        }
        player.displayClientMessage(Component.translatable("message.rvp_gadget.medkit_used",
                Math.round(healed)), true);
        playDeviceSound(player, "entity.experience_orb.pickup", SoundSource.PLAYERS, 0.7F, 1.3F);
        if (medicalUsesRemaining <= 0) {
            discard();
        }
    }

    /* ==================== 哨戒机枪 ==================== */

    private void tickSentry(EquipmentComponent.SentryGun sentry) {
        boolean scanTick = tickCount % 4 == 0;
        boolean fireTick = tickCount % Math.max(1, sentry.fireIntervalTicks()) == 0;
        // 无目标时也必须按 4 刻节流，避免空置哨戒机枪每刻扫描范围内全部实体。
        if (scanTick || (fireTick && sentryTarget != null)) {
            if (sentryTarget == null || !isSentryTargetValid(sentryTarget, sentry)) {
                sentryTarget = findSentryTarget(sentry);
            }
        }
        if (sentryTarget == null) {
            return;
        }
        Vec3 eye = position().add(0.0D, 0.6D, 0.0D);
        Vec3 targetPos = sentryTarget.getBoundingBox().getCenter();
        Vec3 dir = targetPos.subtract(eye);
        setYRot((float) (Mth.atan2(dir.z, dir.x) * 180.0D / Math.PI) - 90.0F);
        setXRot(Mth.clamp((float) (-Math.toDegrees(Mth.atan2(dir.y, dir.horizontalDistance()))), -90.0F, 90.0F));
        if (!fireTick) {
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ServerPlayer owner = DeviceFactions.ownerPlayer(this);
        DamageSource source = owner != null
                ? serverLevel.damageSources().mobAttack(owner)
                : serverLevel.damageSources().generic();
        sentryTarget.hurt(source, (float) sentry.damage());
        serverLevel.sendParticles(ParticleTypes.CRIT, targetPos.x, targetPos.y, targetPos.z,
                4, 0.05D, 0.05D, 0.05D, 0.02D);
        serverLevel.playSound(null, getX(), getY(), getZ(),
                sound("entity.arrow.shoot"), SoundSource.PLAYERS, 0.8F, 1.4F);
    }

    @Nullable
    private Entity findSentryTarget(EquipmentComponent.SentryGun sentry) {
        AABB box = getBoundingBox().inflate(sentry.range());
        List<Entity> candidates = level().getEntities(this, box, e -> isSentryCandidate(e, sentry));
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        Vec3 eye = position().add(0.0D, 0.6D, 0.0D);
        for (Entity candidate : candidates) {
            double distance = candidate.distanceToSqr(this);
            if (distance >= bestDistance) {
                continue;
            }
            if (sentry.requireLineOfSight() && !hasLineOfSight(eye, candidate.getBoundingBox().getCenter())) {
                continue;
            }
            best = candidate;
            bestDistance = distance;
        }
        return best;
    }

    private boolean isSentryCandidate(Entity entity, EquipmentComponent.SentryGun sentry) {
        if (!(entity instanceof LivingEntity) && !(entity instanceof AbstractVehicle)) {
            return false;
        }
        Entity root = LauncherSeeker.root(entity);
        if (root == this || root instanceof Player owner && owner == DeviceFactions.ownerPlayer(this)) {
            return false;
        }
        if (!isSentryTargetValid(root, sentry)) {
            return false;
        }
        double distance = Math.sqrt(root.distanceToSqr(this));
        return distance >= sentry.minRange() && distance <= sentry.range();
    }

    private boolean isSentryTargetValid(Entity entity, EquipmentComponent.SentryGun sentry) {
        Entity root = LauncherSeeker.root(entity);
        if (root == this || !root.isAlive() || root == DeviceFactions.ownerPlayer(this)) {
            return false;
        }
        boolean typeOk = (root instanceof LivingEntity && sentry.targetLiving())
                || (root instanceof AbstractVehicle && sentry.targetVehicles());
        if (!typeOk) {
            return false;
        }
        if (!DeviceFactions.isHostile(this, root)) {
            return false;
        }
        double distance = Math.sqrt(root.distanceToSqr(this));
        return distance >= sentry.minRange() && distance <= sentry.range();
    }

    private boolean hasLineOfSight(Vec3 eye, Vec3 target) {
        HitResult hit = level().clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult) {
            double dist = eye.distanceTo(target);
            return hit.getLocation().distanceToSqr(eye) >= (dist - 0.3D) * (dist - 0.3D);
        }
        return true;
    }

    /* ==================== 运动传感器 ==================== */

    private void tickMotionSensor(EquipmentComponent.MotionSensor motion) {
        if (tickCount % Math.max(1, motion.scanIntervalTicks()) != 0) {
            return;
        }
        AABB box = getBoundingBox().inflate(motion.range());
        List<Entity> entities = level().getEntities(this, box, e -> isMotionCandidate(e, motion));
        if (entities.isEmpty()) {
            return;
        }
        long now = level().getGameTime();
        if (now < motionNextAlertTime) {
            return;
        }
        motionNextAlertTime = now + Math.max(0, motion.alertCooldownTicks());
        Entity nearest = null;
        int count = 0;
        double nearestDistance = Double.MAX_VALUE;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Entity entity : entities) {
            Entity root = LauncherSeeker.root(entity);
            if (!seen.add(root.getId())) {
                continue;
            }
            double speed = new Vec3(root.getX() - root.xo, root.getY() - root.yo, root.getZ() - root.zo).length();
            if (speed < motion.minSpeed() || root.distanceToSqr(this) > motion.range() * motion.range()) {
                continue;
            }
            count++;
            double dist = root.distanceToSqr(this);
            if (dist < nearestDistance) {
                nearestDistance = dist;
                nearest = root;
            }
        }
        if (count == 0 || !(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        int distance = Mth.clamp((int) Math.round(Math.sqrt(nearestDistance)), 0, Integer.MAX_VALUE);
        String direction = nearest == null ? "" : horizontalDirection(nearest);
        Component message = Component.translatable("message.rvp_gadget.motion_detected", count, distance, direction);
        for (ServerPlayer player : serverLevel.players()) {
            if (DeviceFactions.isMarkerVisibleTo(player, getOwnerUuid(), ownerTag)) {
                player.displayClientMessage(message, true);
                playDeviceSound(player, "block.note_block.pling", SoundSource.BLOCKS, 0.7F, 1.4F);
            }
        }
    }

    private boolean isMotionCandidate(Entity entity, EquipmentComponent.MotionSensor motion) {
        if (!(entity instanceof LivingEntity) && !(entity instanceof AbstractVehicle)) {
            return false;
        }
        Entity root = LauncherSeeker.root(entity);
        if (root == this || root == DeviceFactions.ownerPlayer(this) || !root.isAlive()) {
            return false;
        }
        boolean typeOk = (root instanceof LivingEntity && motion.detectLiving())
                || (root instanceof AbstractVehicle && motion.detectVehicles());
        if (!typeOk) {
            return false;
        }
        return !motion.hostileOnly() || !DeviceFactions.isSameFaction(this, root);
    }

    private String horizontalDirection(Entity target) {
        Vec3 delta = target.position().subtract(position());
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * 180.0D / Math.PI) - 90.0F;
        float relative = Mth.wrapDegrees(yaw - Mth.wrapDegrees(getYRot()));
        int sector = Math.floorMod(Math.round(relative / 90.0F), 4);
        return Component.translatable(switch (sector) {
            case 0 -> "hud.rvp_gadget.dir.front";
            case 1 -> "hud.rvp_gadget.dir.right";
            case 2 -> "hud.rvp_gadget.dir.back";
            default -> "hud.rvp_gadget.dir.left";
        }).getString();
    }

    /* ==================== 放置型 APS ==================== */

    private void tickAps(EquipmentComponent.PlacedAps aps) {
        if (apsCooldownTicks > 0) {
            apsCooldownTicks--;
        }
        if (apsAmmo < aps.ammoMax()) {
            apsReloadProgress++;
            if (apsReloadProgress >= Math.max(1, aps.reloadTicks())) {
                apsAmmo++;
                apsReloadProgress = 0;
            }
        }
        if (apsAmmo <= 0 || apsCooldownTicks > 0 || tickCount % 2 != 0) {
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        AABB box = getBoundingBox().inflate(aps.detectRadius());
        List<Projectile> candidates = serverLevel.getEntitiesOfClass(Projectile.class, box,
                projectile -> isValidApsProjectile(projectile));
        candidates.sort(Comparator.comparingDouble((Projectile p) -> -p.getDeltaMovement().lengthSqr()));
        Vec3 origin = position().add(0.0D, APS_ORIGIN_HEIGHT, 0.0D);
        for (Projectile projectile : candidates) {
            if (projectile.position().distanceToSqr(origin) > aps.detectRadius() * aps.detectRadius()) {
                continue;
            }
            if (!isIncomingProjectile(projectile, origin, aps.approachAngleDeg())) {
                continue;
            }
            interceptProjectiles(serverLevel, projectile, aps, origin);
            apsAmmo--;
            apsCooldownTicks = Math.max(0, aps.cooldownTicks());
            apsReloadProgress = 0;
            return;
        }
    }

    private boolean isValidApsProjectile(Projectile projectile) {
        if (!projectile.isAlive() || projectile.getDeltaMovement().lengthSqr() < 0.0025D) {
            return false;
        }
        if (projectile instanceof RVP_BombEntity bomb && bomb.rvp$isDeployed()) {
            return false;
        }
        if (!RVP_ApsRuntimeManager.isSupportedProjectileCaliber(projectile)) {
            return false;
        }
        return !DeviceFactions.isFriendlyProjectileOwner(this, projectile.getOwner());
    }

    /** 与 RVP_ApsRuntimeManager 同款来袭判定：弹体飞行方向与「弹体→设备」连线夹角不超过阈值。 */
    private static boolean isIncomingProjectile(Projectile projectile, Vec3 detectorOrigin, double maxApproachAngleDeg) {
        Vec3 flightDir = projectile.getDeltaMovement();
        Vec3 toDetector = detectorOrigin.subtract(projectile.position());
        if (flightDir.lengthSqr() <= 1.0E-8D || toDetector.lengthSqr() <= 1.0E-8D) {
            return false;
        }
        double dot = flightDir.normalize().dot(toDetector.normalize());
        double approachAngle = Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, dot))));
        return approachAngle <= maxApproachAngleDeg;
    }

    private void interceptProjectiles(ServerLevel serverLevel, Projectile primary, EquipmentComponent.PlacedAps aps,
                                      Vec3 origin) {
        Vec3 center = primary.position();
        double radius = aps.interceptRadius();
        AABB box = new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<Projectile> targets = serverLevel.getEntitiesOfClass(Projectile.class, box,
                projectile -> isValidApsProjectile(projectile)
                        && projectile.position().distanceToSqr(center) <= radius * radius);
        if (targets.isEmpty()) {
            targets = List.of(primary);
        }
        for (Projectile projectile : targets) {
            if (projectile instanceof RVP_BaseBullet bullet) {
                // 复用 RVP APS 的弹药中和入口（制导失效/直接销毁）。
                bullet.rvp$detonateByAps();
            } else {
                projectile.discard();
            }
        }
        // 与 RVP APS 相同的拦截火焰连线表现。
        Vec3 dir = center.subtract(origin);
        double len = dir.length();
        if (len > 1.0E-4D) {
            Vec3 unit = dir.scale(1.0D / len);
            int points = Math.max(4, Math.min(24, (int) Math.ceil(len)));
            for (int i = 0; i <= points; i++) {
                Vec3 p = origin.add(unit.scale(len * i / points));
                serverLevel.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        serverLevel.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 6, 0.2D, 0.2D, 0.2D, 0.02D);
        serverLevel.playSound(null, center.x, center.y, center.z,
                sound("item.trident.throw"), SoundSource.PLAYERS, 0.9F, 1.6F);
        ServerPlayer owner = DeviceFactions.ownerPlayer(this);
        if (owner != null) {
            owner.displayClientMessage(Component.translatable("message.rvp_gadget.aps_intercept"), true);
        }
    }

    /* ==================== 通用 ==================== */

    private void playDeviceSound(ServerPlayer player, String soundId, SoundSource source, float volume, float pitch) {
        player.playNotifySound(sound(soundId), source, volume, pitch);
    }

    private static SoundEvent sound(String id) {
        return SoundEvent.createVariableRangeEvent(new ResourceLocation("minecraft", id));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // 代码基底阶段设备暂不可破坏（后续接入结构/生命值配置）。
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) {
            CounterBatteryRadarService.unregister(this);
        }
        super.remove(reason);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Definition")) {
            entityData.set(DATA_DEFINITION, tag.getString("Definition"));
        }
        if (tag.hasUUID("Owner")) {
            entityData.set(DATA_OWNER, Optional.of(tag.getUUID("Owner")));
        }
        entityData.set(DATA_HAS_MEDICAL, tag.getBoolean("HasMedical"));
        ownerTag = tag.contains("OwnerTag") ? tag.getString("OwnerTag") : null;
        stateInitialized = tag.getBoolean("StateInitialized");
        medicalUsesRemaining = tag.getInt("MedicalUses");
        medicalNextUseTick = tag.getLong("MedicalNextUseTick");
        apsAmmo = tag.getInt("ApsAmmo");
        apsReloadProgress = tag.getInt("ApsReloadProgress");
        apsCooldownTicks = tag.getInt("ApsCooldown");
        motionNextAlertTime = tag.getLong("MotionNextAlertTime");
        despawnTime = tag.getLong("DespawnTime");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("Definition", entityData.get(DATA_DEFINITION));
        UUID owner = getOwnerUuid();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putBoolean("HasMedical", hasMedical());
        if (ownerTag != null) {
            tag.putString("OwnerTag", ownerTag);
        }
        tag.putBoolean("StateInitialized", stateInitialized);
        tag.putInt("MedicalUses", medicalUsesRemaining);
        tag.putLong("MedicalNextUseTick", medicalNextUseTick);
        tag.putInt("ApsAmmo", apsAmmo);
        tag.putInt("ApsReloadProgress", apsReloadProgress);
        tag.putInt("ApsCooldown", apsCooldownTicks);
        tag.putLong("MotionNextAlertTime", motionNextAlertTime);
        tag.putLong("DespawnTime", despawnTime);
    }
}
