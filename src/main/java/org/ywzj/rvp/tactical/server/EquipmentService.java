package org.ywzj.rvp.tactical.server;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.physics.RVP_PhysicsOnlyCollisionHelper;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.data.EquipmentKind;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.weapon.util.RVP_ObbHitUtil;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 道具服务端使用入口：校验物品实例与定义、按入口构造投掷/放置/贴载具意图、冷却与去重，
 * 成功后只交接一次给 RVP，并记录关联；不复制任何原生弹体逻辑。
 */
public final class EquipmentService {

    public static final EquipmentService INSTANCE = new EquipmentService();
    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    /** 投掷起点从眼部沿视线前移的距离，单位格。 */
    private static final double THROW_ORIGIN_OFFSET = 0.4D;
    /** 放置选取方块面的服务端最大距离，单位格。 */
    private static final double PLACE_REACH = 6.0D;
    /** 贴载具时从玩家眼部沿视线求载具表面命中点的最大距离，单位格。 */
    private static final double VEHICLE_PLACE_REACH = 6.0D;
    /** 放置/贴载具时弹体压向目标表面的初始速度，单位格/Tick；只用于首刻触发 RVP 吸附/贴附。 */
    private static final double PLACE_PRESS_SPEED = 0.2D;

    public enum Failure {
        NOT_READY,
        INVALID_STACK,
        UNKNOWN_DEFINITION,
        COOLDOWN,
        UNSUPPORTED_WEAPON,
        NO_BLOCK_TARGET,
        SPAWN_FAILED,
        NOT_SUPPORTED,
        VEHICLE_PLACE_UNSUPPORTED,
        FULL_HEALTH
    }

    public record UseResult(boolean consumed, @Nullable UUID entityId, @Nullable Failure failure,
                            int cooldownTicksRemaining) {
        public boolean succeeded() {
            return failure == null;
        }

        static UseResult ok(UUID entityId) {
            return new UseResult(true, entityId, null, 0);
        }

        static UseResult failed(Failure failure) {
            return new UseResult(false, null, failure, 0);
        }
    }

    private record Ready(ServerLevel level, long gameTime, EquipmentDefinition definition,
                         @Nullable RVPEquipmentAdapter.ResolvedWeapon weapon, EquipmentStackData stackData) {}

    /** 载具表面命中点与朝外法线（由载具真实 OBB 射线裁剪得到）。 */
    private record SurfaceHit(Vec3 position, Vec3 outwardNormal) {}

    /** 客户端饰品射线 HitBone 挂点信息（骨名/骨局部偏移/局部欧拉/缩放），原样同步给客户端做骨架跟随渲染。 */
    public record SurfaceAttachment(String baseBoneName, Vec3 offsetFromBone,
                                    float selfXRot, float selfYRot, float selfZRot, float scale) {}

    private record Preparation(@Nullable Ready ready, @Nullable UseResult failure) {
        static Preparation ok(Ready ready) {
            return new Preparation(ready, null);
        }

        static Preparation fail(UseResult failure) {
            return new Preparation(null, failure);
        }
    }

    private final DeliveryLedger ledger = new DeliveryLedger();
    private final UseCooldown cooldown = new UseCooldown();

    private EquipmentService() {}

    /** 玩家登出时清除其使用冷却条目。 */
    public void clearPlayer(UUID player) {
        cooldown.removePlayer(player);
    }

    /** 停服/退图时清空冷却与投放关联账本，避免整合服跨世界残留。 */
    public void clearRuntimeState() {
        cooldown.clear();
        ledger.clear();
    }

    public DeliveryLedger deliveryLedger() {
        return ledger;
    }

    public UseCooldown cooldowns() {
        return cooldown;
    }

    /** 服务端右键使用入口（投掷式与放置式共用；放置式由服务端自行射线选取方块面）。 */
    public UseResult useItem(ServerPlayer player, ItemStack stack) {
        Preparation preparation = prepare(player, stack);
        if (preparation.failure() != null) {
            return preparation.failure();
        }
        Ready ready = preparation.ready();
        EquipmentDefinition definition = ready.definition();
        if (definition.kind() == EquipmentKind.CONSUMABLE) {
            return useConsumable(player, stack, ready);
        }
        if (definition.kind() == EquipmentKind.DEVICE) {
            return useDevice(player, stack, ready);
        }
        RVPEquipmentAdapter.SpawnOutcome outcome;
        if (definition.kind() == EquipmentKind.THROWABLE) {
            Vec3 look = player.getViewVector(1.0F).normalize();
            Vec3 origin = player.getEyePosition().add(look.scale(THROW_ORIGIN_OFFSET));
            Vec3 motion = look.scale(definition.throwSpec().speedBlocksPerTick());
            if (definition.throwSpec().inheritMotion()) {
                motion = motion.add(player.getDeltaMovement());
            }
            outcome = RVPEquipmentAdapter.spawnThrow(ready.level(), player, ready.weapon(), origin, motion,
                    player.getXRot(), player.getYRot());
        } else {
            HitResult hit = player.pick(PLACE_REACH, 1.0F, false);
            if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                return fail(player, Failure.NO_BLOCK_TARGET, "message.rvp_gadget.no_block_target");
            }
            Vec3i normal = blockHit.getDirection().getNormal();
            Vec3 position = blockHit.getLocation()
                    .add(normal.getX() * 0.05D, normal.getY() * 0.05D, normal.getZ() * 0.05D);
            Vec3 intoSurface = new Vec3(normal.getX(), normal.getY(), normal.getZ())
                    .scale(-PLACE_PRESS_SPEED);
            float yRot = blockHit.getDirection().getAxis().isHorizontal()
                    ? blockHit.getDirection().toYRot()
                    : player.getYRot();
            outcome = RVPEquipmentAdapter.spawnPlaced(ready.level(), player, ready.weapon(), position, intoSurface, yRot);
            if (outcome.spawned() && outcome.entityId() != null) {
                DeployedOrientationHandler.expectSurfaceNormal(outcome.entityId(), intoSurface.scale(-1.0D));
            }
        }
        return complete(player, stack, ready, outcome);
    }

    /** 物品栈对应当前目录中的放置式（PLACEABLE）定义时返回 true；用于决定右键载具走客户端 mesh 取点流程。 */
    public boolean isPlaceableStack(ItemStack stack) {
        EquipmentStackData stackData = EquipmentStackData.read(stack).orElse(null);
        if (stackData == null) {
            return false;
        }
        return ServerEquipmentCatalog.current().definition(stackData.definition())
                .map(definition -> definition.kind() == EquipmentKind.PLACEABLE)
                .orElse(false);
    }

    /**
     * 手持战术道具右键载具（已由交互事件拦截上车）：投掷式按普通投掷使用；
     * 放置式若武器支持贴附载具（deployment_data.stick_to_vehicle=true），按服务端 OBB 采样在载具表面生成，
     * 压向载具使 RVP 首刻将其附着到宿主载具并跟随移动（客户端 mesh 命中包缺失时的兜底）。
     */
    public UseResult useOnVehicle(ServerPlayer player, ItemStack stack, AbstractVehicle vehicle) {
        Preparation preparation = prepare(player, stack);
        if (preparation.failure() != null) {
            return preparation.failure();
        }
        Ready ready = preparation.ready();
        EquipmentDefinition definition = ready.definition();
        if (definition.kind() == EquipmentKind.THROWABLE || definition.kind() == EquipmentKind.CONSUMABLE) {
            // C4 等投掷式：对着载具右键就是扔出去；直接使用型按自身使用
            return useItem(player, stack);
        }
        if (definition.kind() == EquipmentKind.DEVICE) {
            return fail(player, Failure.VEHICLE_PLACE_UNSUPPORTED, "message.rvp_gadget.vehicle_place_unsupported");
        }
        UseResult unsupported = checkVehicleStickable(player, ready);
        if (unsupported != null) {
            return unsupported;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).normalize();
        return spawnOnVehicleSurface(player, stack, ready, vehicle, findVehicleSurface(vehicle, eye, look), null);
    }

    /**
     * 客户端饰品同款 mesh 射线命中点入口：在客户端渲染网格命中点直接生成弹体并调用 RVP 的
     * {@code rvp$deployOnVehicle} 原地贴附到宿主，停靠点不再经 OBB 裁剪；命中点明显超出载具包围盒时
     * 退回服务端 OBB 视线采样。命中包携带的 HitBone 挂点同步给客户端做零延迟骨骼跟随渲染。
     */
    public UseResult useOnVehicleAt(ServerPlayer player, ItemStack stack, AbstractVehicle vehicle,
                                    Vec3 hitPos, Vec3 normal, @Nullable SurfaceAttachment attachment) {
        Preparation preparation = prepare(player, stack);
        if (preparation.failure() != null) {
            return preparation.failure();
        }
        Ready ready = preparation.ready();
        if (ready.definition().kind() != EquipmentKind.PLACEABLE) {
            return UseResult.failed(Failure.NOT_SUPPORTED);
        }
        UseResult unsupported = checkVehicleStickable(player, ready);
        if (unsupported != null) {
            return unsupported;
        }
        Vec3 outward = normal.lengthSqr() > 1.0E-8D ? normal.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
        if (!vehicle.getBoundingBox().inflate(3.0D).contains(hitPos)) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getViewVector(1.0F).normalize();
            return spawnOnVehicleSurface(player, stack, ready, vehicle, findVehicleSurface(vehicle, eye, look), null);
        }
        return spawnOnVehicleSurface(player, stack, ready, vehicle, new SurfaceHit(hitPos, outward), attachment);
    }

    private UseResult checkVehicleStickable(ServerPlayer player, Ready ready) {
        var deployment = ready.weapon().data().getDeploymentData();
        if (deployment == null || !deployment.isEnabled() || !deployment.isStickToVehicle()) {
            return fail(player, Failure.VEHICLE_PLACE_UNSUPPORTED, "message.rvp_gadget.vehicle_place_unsupported");
        }
        return null;
    }

    private UseResult spawnOnVehicleSurface(ServerPlayer player, ItemStack stack, Ready ready,
                                            AbstractVehicle vehicle, SurfaceHit surface,
                                            @Nullable SurfaceAttachment attachment) {
        RVPEquipmentAdapter.SpawnOutcome outcome = RVPEquipmentAdapter.spawnDeployedOnVehicle(
                ready.level(), player, ready.weapon(), vehicle, surface.position(), surface.outwardNormal());
        if (outcome.spawned() && outcome.entityId() != null) {
            DeployedOrientationHandler.expectHostSurface(outcome.entityId(), vehicle.getUUID(),
                    surface.outwardNormal(), surface.position());
            if (ready.level().getEntity(outcome.entityId()) instanceof RVP_BombEntity bomb) {
                if (attachment != null) {
                    EquipmentAttachments.attach(bomb, vehicle, ready.definition().id(),
                            attachment.baseBoneName(), attachment.offsetFromBone(),
                            attachment.selfXRot(), attachment.selfYRot(), attachment.selfZRot(), attachment.scale());
                } else {
                    Vec3 approach = surface.position().subtract(player.getEyePosition());
                    approach = approach.lengthSqr() > 1.0E-8D
                            ? approach.normalize()
                            : surface.outwardNormal().scale(-1.0D);
                    EquipmentAttachments.attachPendingSnap(bomb, vehicle, ready.definition().id(),
                            surface.position(), surface.outwardNormal(), approach);
                }
            }
        }
        return complete(player, stack, ready, outcome);
    }

    /**
     * 求玩家视线与载具真实 OBB 的最近命中点及朝外法线；RVP 贴附判定（findStickVehicleOnSegment）
     * 用的也是载具 OBB，所以必须按 OBB 而不是 AABB 采样，否则从 AABB 外侧 0.05 格压入 0.2 格
     * 可能根本够不到模型表面。视线未穿过任何 OBB 时，改从 AABB 命中点朝载具中心补一次 OBB 射线。
     */
    private static SurfaceHit findVehicleSurface(AbstractVehicle vehicle, Vec3 eye, Vec3 look) {
        Vec3 rayEnd = eye.add(look.scale(VEHICLE_PLACE_REACH));
        RVP_PhysicsOnlyCollisionHelper.ObbHit hit =
                RVP_PhysicsOnlyCollisionHelper.closestNonPhysicsOnlyHit(vehicle, eye, rayEnd);
        if (hit != null) {
            return new SurfaceHit(hit.position(), RVP_ObbHitUtil.faceNormalAtHit(hit.obb(), hit.position(), look));
        }
        Vec3 aabbHit = vehicle.getBoundingBox().inflate(0.1D).clip(eye, rayEnd)
                .orElseGet(() -> vehicle.getBoundingBox().getCenter());
        Vec3 center = vehicle.getBoundingBox().getCenter();
        Vec3 inward = center.subtract(aabbHit);
        if (inward.lengthSqr() < 1.0E-6D) {
            inward = look;
        } else {
            inward = inward.normalize();
        }
        RVP_PhysicsOnlyCollisionHelper.ObbHit centerHit =
                RVP_PhysicsOnlyCollisionHelper.closestNonPhysicsOnlyHit(vehicle, aabbHit, center);
        if (centerHit != null) {
            return new SurfaceHit(centerHit.position(),
                    RVP_ObbHitUtil.faceNormalAtHit(centerHit.obb(), centerHit.position(), inward));
        }
        return new SurfaceHit(aabbHit, inward.scale(-1.0D));
    }

    /** 公共前置校验：物品实例、目录与定义、冷却、原生引用与 RVP 武器解析。失败时已给玩家提示。 */
    private Preparation prepare(ServerPlayer player, ItemStack stack) {
        if (player.isPassenger()) return Preparation.fail(UseResult.failed(Failure.NOT_SUPPORTED));
        EquipmentStackData stackData = EquipmentStackData.read(stack).orElse(null);
        if (stackData == null) {
            return Preparation.fail(fail(player, Failure.INVALID_STACK, "message.rvp_gadget.invalid_stack"));
        }
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        if (catalog.generation() <= 0) {
            return Preparation.fail(fail(player, Failure.NOT_READY, "message.rvp_gadget.not_ready"));
        }
        EquipmentDefinition definition = catalog.definition(stackData.definition()).orElse(null);
        if (definition == null) {
            return Preparation.fail(fail(player, Failure.UNKNOWN_DEFINITION, "message.rvp_gadget.unknown_definition"));
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return Preparation.fail(UseResult.failed(Failure.NOT_READY));
        }
        long gameTime = ServerClock.now(level);
        if (!cooldown.ready(player.getUUID(), definition.id(), gameTime)) {
            long remaining = cooldown.remaining(player.getUUID(), definition.id(), gameTime);
            player.displayClientMessage(Component.translatable("message.rvp_gadget.cooldown",
                    (remaining + 19L) / 20L), true);
            return Preparation.fail(new UseResult(false, null, Failure.COOLDOWN, (int) remaining));
        }
        if (!definition.isNative()) {
            if (definition.kind() == EquipmentKind.DEVICE || definition.kind() == EquipmentKind.CONSUMABLE) {
                return Preparation.ok(new Ready(level, gameTime, definition, null, stackData));
            }
            return Preparation.fail(fail(player, Failure.NOT_SUPPORTED, "message.rvp_gadget.not_supported"));
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon =
                RVPEquipmentAdapter.resolveWeapon(definition.rvpWeapon()).orElse(null);
        if (weapon == null) {
            return Preparation.fail(fail(player, Failure.UNSUPPORTED_WEAPON, "message.rvp_gadget.unsupported_weapon"));
        }
        return Preparation.ok(new Ready(level, gameTime, definition, weapon, stackData));
    }

    /** 自管放置设备：服务端射线选取方块面，生成 PlacedDeviceEntity（不产生 RVP 弹药实体，不能放载具上）。 */
    private UseResult useDevice(ServerPlayer player, ItemStack stack, Ready ready) {
        HitResult hit = player.pick(PLACE_REACH, 1.0F, false);
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            return fail(player, Failure.NO_BLOCK_TARGET, "message.rvp_gadget.no_block_target");
        }
        Vec3i normal = blockHit.getDirection().getNormal();
        Vec3 position = blockHit.getLocation().add(normal.getX() * 0.12D, normal.getY() * 0.12D, normal.getZ() * 0.12D);
        float yRot = blockHit.getDirection().getAxis().isHorizontal()
                ? blockHit.getDirection().toYRot() : player.getYRot();
        org.ywzj.rvp.tactical.entity.PlacedDeviceEntity device =
                org.ywzj.rvp.tactical.entity.PlacedDeviceEntity.create(
                        ready.level(), ready.definition().id(), player, position, yRot);
        if (!ready.level().addFreshEntity(device)) {
            return fail(player, Failure.SPAWN_FAILED, "message.rvp_gadget.spawn_failed");
        }
        return completeSimple(player, stack, ready, device.getUUID());
    }

    /** 直接使用型消耗品（如直接使用型医疗包）：立即治疗自身并消耗物品。 */
    private UseResult useConsumable(ServerPlayer player, ItemStack stack, Ready ready) {
        var medical = findMedical(ready.definition());
        if (medical == null) {
            return fail(player, Failure.NOT_SUPPORTED, "message.rvp_gadget.not_supported");
        }
        if (player.getHealth() >= player.getMaxHealth()) {
            return fail(player, Failure.FULL_HEALTH, "message.rvp_gadget.health_full");
        }
        float before = player.getHealth();
        player.heal((float) medical.healAmount());
        float healed = player.getHealth() - before;
        ready.level().sendParticles(net.minecraft.core.particles.ParticleTypes.HEART,
                player.getX(), player.getY() + 1.0D, player.getZ(), 6, 0.25D, 0.35D, 0.25D, 0.02D);
        player.playNotifySound(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                new ResourceLocation("minecraft", "entity.experience_orb.pickup")),
                net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.3F);
        player.displayClientMessage(Component.translatable("message.rvp_gadget.medkit_used", Math.round(healed)), true);
        return completeSimple(player, stack, ready, null);
    }

    @Nullable
    private static org.ywzj.rvp.tactical.data.EquipmentComponent.Medical findMedical(EquipmentDefinition definition) {
        for (var component : definition.components()) {
            if (component instanceof org.ywzj.rvp.tactical.data.EquipmentComponent.Medical medical) {
                return medical;
            }
        }
        return null;
    }

    /** 自管设备/消耗品收尾：扣物（创造不扣）、记冷却、写关联并提示。 */
    private UseResult completeSimple(ServerPlayer player, ItemStack stack, Ready ready,
                                     @Nullable UUID entityId) {
        EquipmentStackData stackData = ready.stackData();
        if (stackData.isPreview()) {
            stackData = new EquipmentStackData(stackData.definition(), UUID.randomUUID(), 1);
            EquipmentStackData.write(stack, stackData);
        }
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        cooldown.mark(player.getUUID(), ready.definition().id(), ready.gameTime(), ready.definition().cooldownTicks());
        cooldown.prune(ready.gameTime());
        if (entityId != null) {
            Entity spawned = ready.level().getEntity(entityId);
            BlockPos position = spawned != null ? spawned.blockPosition() : player.blockPosition();
            ledger.link(new DeliveryLedger.DeliveryLink(ledger.nextOperationId(), player.getUUID(),
                    ready.definition().id(), stackData.instance(), entityId,
                    ready.level().dimension().location(), ready.gameTime(), position));
        }
        player.displayClientMessage(Component.translatable(
                ready.definition().kind() == EquipmentKind.CONSUMABLE
                        ? "message.rvp_gadget.used" : "message.rvp_gadget.deployed"), true);
        return new UseResult(true, entityId, null, 0);
    }

    /** 公共收尾：只在 SPAWNED 时扣物（创造不扣）、记冷却、写关联并提示。 */
    private UseResult complete(ServerPlayer player, ItemStack stack, Ready ready,
                               RVPEquipmentAdapter.SpawnOutcome outcome) {
        if (!outcome.spawned()) {
            LOGGER.warn("[rvp_gadget] 投放失败：玩家={} 定义={} 状态={}",
                    player.getUUID(), ready.definition().id(), outcome.status());
            return fail(player, Failure.SPAWN_FAILED, "message.rvp_gadget.spawn_failed");
        }
        EquipmentStackData stackData = ready.stackData();
        if (stackData.isPreview()) {
            // 创造栏预览栈首次合法使用时由服务端分配实例 UUID 转为实物。
            stackData = new EquipmentStackData(stackData.definition(), UUID.randomUUID(), 1);
            EquipmentStackData.write(stack, stackData);
        }
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        cooldown.mark(player.getUUID(), ready.definition().id(), ready.gameTime(), ready.definition().cooldownTicks());
        cooldown.prune(ready.gameTime());
        Entity spawned = ready.level().getEntity(outcome.entityId());
        BlockPos position = spawned != null ? spawned.blockPosition() : player.blockPosition();
        ledger.link(new DeliveryLedger.DeliveryLink(ledger.nextOperationId(), player.getUUID(), ready.definition().id(),
                stackData.instance(), outcome.entityId(), ready.level().dimension().location(), ready.gameTime(),
                position));
        enforcePlacementLimit(player, ready.definition());
        player.displayClientMessage(Component.translatable("message.rvp_gadget.deployed"), true);
        return UseResult.ok(outcome.entityId());
    }

    /** 同一玩家同类别（C4=THROWABLE，地雷=PLACEABLE）超出上限时，移除最早放置的一枚。 */
    private void enforcePlacementLimit(ServerPlayer player, EquipmentDefinition definition) {
        int limit = placementLimit(definition);
        MinecraftServer server = player.getServer();
        if (limit <= 0 || server == null) {
            return;
        }
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        List<DeliveryLedger.DeliveryLink> sameKind = new ArrayList<>();
        for (DeliveryLedger.DeliveryLink link : ledger.linksOf(player.getUUID())) {
            EquipmentDefinition linkDefinition = catalog.definition(link.definitionId()).orElse(null);
            if (linkDefinition != null && linkDefinition.isNative() && linkDefinition.kind() == definition.kind()) {
                sameKind.add(link);
            }
        }
        while (sameKind.size() > limit) {
            removeDeployedBomb(server, sameKind.remove(0), false);
        }
    }

    /** 仅原生 C4/地雷参与放置数量限制；0 表示不限制。 */
    static int placementLimit(EquipmentDefinition definition) {
        if (definition == null || !definition.isNative()) {
            return 0;
        }
        if (definition.kind() == EquipmentKind.THROWABLE) {
            return TacticalConfig.maxC4PerPlayer();
        }
        if (definition.kind() == EquipmentKind.PLACEABLE) {
            return TacticalConfig.maxMinesPerPlayer();
        }
        return 0;
    }

    /** 释放者死亡：按服务端配置引爆或移除其名下全部已投放的 C4/地雷。 */
    public void onOwnerDeath(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        boolean c4Explode = TacticalConfig.c4ExplodeOnOwnerDeath();
        boolean mineExplode = TacticalConfig.mineExplodeOnOwnerDeath();
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        for (DeliveryLedger.DeliveryLink link : ledger.linksOf(player.getUUID())) {
            EquipmentDefinition definition = catalog.definition(link.definitionId()).orElse(null);
            if (definition == null || !definition.isNative()) {
                continue;
            }
            if (definition.kind() == EquipmentKind.THROWABLE) {
                removeDeployedBomb(server, link, c4Explode);
            } else if (definition.kind() == EquipmentKind.PLACEABLE) {
                removeDeployedBomb(server, link, mineExplode);
            }
        }
    }

    /**
     * 移除一枚已投放弹药并撤销账本关联；区块未加载时按记录位置补加载再移除，
     * 确保客户端同步收到实体销毁/爆炸包。explode=true 时委托 RVP 原生起爆链。
     */
    private boolean removeDeployedBomb(MinecraftServer server, DeliveryLedger.DeliveryLink link, boolean explode) {
        ledger.unlink(link.owner(), link.entityId());
        ServerLevel level = findLevel(server, link.dimension());
        if (level == null) {
            return false;
        }
        Entity entity = level.getEntity(link.entityId());
        if (entity == null && !BlockPos.ZERO.equals(link.position()) && !level.hasChunkAt(link.position())) {
            level.getChunkAt(link.position());
            entity = level.getEntity(link.entityId());
        }
        if (entity == null) {
            return false;
        }
        if (explode) {
            if (!RVPEquipmentAdapter.detonate(level, link.entityId())) {
                entity.discard();
            }
        } else {
            entity.discard();
        }
        return true;
    }

    @Nullable
    private static ServerLevel findLevel(MinecraftServer server, ResourceLocation dimension) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(dimension)) {
                return level;
            }
        }
        return null;
    }

    /**
     * 遥控起爆：按投放先后引爆自己在本维度最早的一枚有效遥控炸弹（武器层 {@code tactical_data.remote_detonatable=true}，
     * 旧版 FMUR 语义，一次一台）。未开启该武器属性的道具（如压炸地雷）不受遥控器控制，对应关联保持原样。
     * 关联指向的实体已消失时先清掉失效项再尝试下一枚；没有可引爆目标时提示并返回 false。
     */
    public boolean triggerRemote(ServerPlayer player) {
        if (player.isPassenger()) return false;
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        ResourceLocation dimension = level.dimension().location();
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        for (DeliveryLedger.DeliveryLink link : ledger.linksOf(player.getUUID(), dimension)) {
            EquipmentDefinition definition = catalog.definition(link.definitionId()).orElse(null);
            if (definition == null || !definition.isNative()) {
                continue;
            }
            if (!ServerWeaponTraits.of(definition.rvpWeapon()).remoteDetonatable()) {
                continue;
            }
            if (level.getEntity(link.entityId()) == null) {
                // 区块未加载时实体查询为空属于正常卸载，保留关联；真正移除的关联由部署维护器回收。
                continue;
            }
            boolean detonated = RVPEquipmentAdapter.detonate(level, link.entityId());
            ledger.unlink(player.getUUID(), link.entityId());
            if (detonated) {
                player.displayClientMessage(Component.translatable("message.rvp_gadget.remote_detonated"), true);
                return true;
            }
        }
        player.displayClientMessage(Component.translatable("message.rvp_gadget.no_remote_target"), true);
        return false;
    }

    private static UseResult fail(ServerPlayer player, Failure failure, String messageKey) {
        player.displayClientMessage(Component.translatable(messageKey), true);
        return UseResult.failed(failure);
    }
}
