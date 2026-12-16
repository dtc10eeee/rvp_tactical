package org.ywzj.rvp.tactical.server;

import java.util.UUID;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.data.EquipmentKind;
import org.ywzj.rvp.tactical.item.EquipmentStackData;

/**
 * 道具服务端使用入口：校验物品实例与定义、按入口构造投掷/放置意图、冷却与去重，
 * 成功后只交接一次给 RVP，并记录关联；不复制任何原生弹体逻辑。
 */
public final class EquipmentService {

    public static final EquipmentService INSTANCE = new EquipmentService();
    private static final Logger LOGGER = LogManager.getLogger("rvp_tactical");
    /** 投掷起点从眼部沿视线前移的距离，单位格。 */
    private static final double THROW_ORIGIN_OFFSET = 0.4D;
    /** 放置选取方块面的服务端最大距离，单位格。 */
    private static final double PLACE_REACH = 6.0D;

    public enum Failure {
        NOT_READY,
        INVALID_STACK,
        UNKNOWN_DEFINITION,
        COOLDOWN,
        UNSUPPORTED_WEAPON,
        NO_BLOCK_TARGET,
        SPAWN_FAILED,
        NOT_SUPPORTED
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

    private final DeliveryLedger ledger = new DeliveryLedger();
    private final UseCooldown cooldown = new UseCooldown();

    private EquipmentService() {}

    public DeliveryLedger deliveryLedger() {
        return ledger;
    }

    public UseCooldown cooldowns() {
        return cooldown;
    }

    /** 服务端右键使用入口（投掷式与放置式共用；放置式由服务端自行射线选取方块面）。 */
    public UseResult useItem(ServerPlayer player, ItemStack stack) {
        EquipmentStackData stackData = EquipmentStackData.read(stack).orElse(null);
        if (stackData == null) {
            return fail(player, Failure.INVALID_STACK, "message.rvp_tactical.invalid_stack");
        }
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        if (catalog.generation() <= 0) {
            return fail(player, Failure.NOT_READY, "message.rvp_tactical.not_ready");
        }
        EquipmentDefinition definition = catalog.definition(stackData.definition()).orElse(null);
        if (definition == null) {
            return fail(player, Failure.UNKNOWN_DEFINITION, "message.rvp_tactical.unknown_definition");
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return UseResult.failed(Failure.NOT_READY);
        }
        long gameTime = level.getGameTime();
        if (!cooldown.ready(player.getUUID(), definition.id(), gameTime)) {
            long remaining = cooldown.remaining(player.getUUID(), definition.id(), gameTime);
            player.displayClientMessage(Component.translatable("message.rvp_tactical.cooldown",
                    (remaining + 19L) / 20L), true);
            return new UseResult(false, null, Failure.COOLDOWN, (int) remaining);
        }
        if (!definition.isNative()) {
            return fail(player, Failure.NOT_SUPPORTED, "message.rvp_tactical.not_supported");
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon =
                RVPEquipmentAdapter.resolveWeapon(definition.rvpWeapon()).orElse(null);
        if (weapon == null) {
            return fail(player, Failure.UNSUPPORTED_WEAPON, "message.rvp_tactical.unsupported_weapon");
        }
        if (stackData.isPreview()) {
            // 创造栏预览栈首次合法使用时由服务端分配实例 UUID 转为实物。
            stackData = new EquipmentStackData(stackData.definition(), UUID.randomUUID(), 1);
            EquipmentStackData.write(stack, stackData);
        }

        RVPEquipmentAdapter.SpawnOutcome outcome;
        if (definition.kind() == EquipmentKind.THROWABLE) {
            Vec3 look = player.getViewVector(1.0F).normalize();
            Vec3 origin = player.getEyePosition().add(look.scale(THROW_ORIGIN_OFFSET));
            Vec3 motion = look.scale(definition.throwSpec().speedBlocksPerTick());
            if (definition.throwSpec().inheritMotion()) {
                motion = motion.add(player.getDeltaMovement());
            }
            outcome = RVPEquipmentAdapter.spawnThrow(level, player, weapon, origin, motion,
                    player.getXRot(), player.getYRot());
        } else {
            HitResult hit = player.pick(PLACE_REACH, 1.0F, false);
            if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                return fail(player, Failure.NO_BLOCK_TARGET, "message.rvp_tactical.no_block_target");
            }
            Vec3i normal = blockHit.getDirection().getNormal();
            Vec3 position = blockHit.getLocation()
                    .add(normal.getX() * 0.05D, normal.getY() * 0.05D, normal.getZ() * 0.05D);
            float yRot = blockHit.getDirection().getAxis().isHorizontal()
                    ? blockHit.getDirection().toYRot()
                    : player.getYRot();
            outcome = RVPEquipmentAdapter.spawnPlaced(level, player, weapon, position, yRot);
        }

        if (!outcome.spawned()) {
            LOGGER.warn("[rvp_tactical] 投放失败：玩家={} 定义={} 状态={}",
                    player.getUUID(), definition.id(), outcome.status());
            return fail(player, Failure.SPAWN_FAILED, "message.rvp_tactical.spawn_failed");
        }

        UUID entityId = outcome.entityId();
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        cooldown.mark(player.getUUID(), definition.id(), gameTime, definition.cooldownTicks());
        cooldown.prune(gameTime);
        ledger.link(new DeliveryLedger.DeliveryLink(ledger.nextOperationId(), player.getUUID(), definition.id(),
                stackData.instance(), entityId, level.dimension().location(), gameTime));
        player.displayClientMessage(Component.translatable("message.rvp_tactical.deployed"), true);
        return UseResult.ok(entityId);
    }

    /**
     * 遥控起爆：按投放先后引爆自己在本维度最早的一枚有效 C4（旧版 FMUR 语义，一次一台）。
     * 关联指向的实体已消失时先清掉失效项再尝试下一枚；没有可引爆目标时提示并返回 false。
     */
    public boolean triggerRemote(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        ResourceLocation dimension = level.dimension().location();
        for (DeliveryLedger.DeliveryLink link : ledger.linksOf(player.getUUID(), dimension)) {
            if (level.getEntity(link.entityId()) == null) {
                ledger.unlink(player.getUUID(), link.entityId());
                continue;
            }
            boolean detonated = RVPEquipmentAdapter.detonate(level, link.entityId());
            ledger.unlink(player.getUUID(), link.entityId());
            if (detonated) {
                player.displayClientMessage(Component.translatable("message.rvp_tactical.remote_detonated"), true);
                return true;
            }
        }
        player.displayClientMessage(Component.translatable("message.rvp_tactical.no_remote_target"), true);
        return false;
    }

    private static UseResult fail(ServerPlayer player, Failure failure, String messageKey) {
        player.displayClientMessage(Component.translatable(messageKey), true);
        return UseResult.failed(failure);
    }
}
