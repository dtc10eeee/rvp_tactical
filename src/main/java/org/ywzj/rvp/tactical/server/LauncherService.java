package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.data.EquipmentKind;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.data.LauncherSpecs;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.tactical.item.LauncherStackData;
import org.ywzj.rvp.tactical.network.C2SLauncherAction;
import org.ywzj.rvp.tactical.network.S2CLauncherState;
import org.ywzj.rvp.tactical.network.TacticalNetwork;

/** 单兵发射器服务端逻辑：瞄准/装填/发射/即时模式切换/锁定追踪，导弹实体交回 RVP 运行时。 */
public final class LauncherService {

    public static final LauncherService INSTANCE = new LauncherService();
    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    /** 手持发射器步行减速修饰符固定 UUID，切换物品或武器时原地更新/移除，不叠加。 */
    private static final UUID MOVE_SPEED_MODIFIER_ID = UUID.fromString("8f5b1a92-6c2e-4c5e-bdf1-2a92f1c7d3a4");
    private static final String MOVE_SPEED_MODIFIER_NAME = "rvp_gadget.launcher_weight";

    /** 装填按“玩家 + 物品槽位”隔离，槽位里记录开填时的武器实例 UUID，防止切到同型发射器后错填到另一把。 */
    private record ReloadKey(UUID player, int slot) {}

    private record ReloadState(int slot, @Nullable UUID stackId, ResourceLocation definitionId,
                               long completeTick, int totalTicks) {}

    /** 装填目标校验：同一槽位且武器实例一致（预览栈首次使用时已分配实例 UUID）。 */
    private static boolean sameReloadStack(ReloadState reload, HeldLauncher held) {
        return reload.slot() == held.slot() && Objects.equals(reload.stackId(), held.stackId());
    }

    private record HeldLauncher(InteractionHand hand, int slot, ItemStack stack, @Nullable UUID stackId,
                                EquipmentDefinition definition, LauncherSpec spec) {}

    private record CooldownKey(UUID player, UUID weaponId) {}

    private final Map<ReloadKey, ReloadState> reloads = new HashMap<>();
    private final Map<UUID, LauncherSeeker.LockState> lockStates = new HashMap<>();
    /** 发射冷却按武器实例 UUID 记录，同一定义的多把发射器互不共享射速冷却。 */
    private final Map<CooldownKey, Long> fireCooldowns = new HashMap<>();
    /** 服务端自增刻时钟：装填与射速冷却统一使用，不受玩家所在维度或世界时间影响。 */
    private long clock;

    /** 只跟踪手持免锁定发射器的玩家。服务端玩家水平速度不可靠，使用相邻游戏刻的真实坐标。 */
    private record Motion(Vec3 position, double speed) {}
    /** 玩家离线、换物品或停服后丢弃，不接受客户端自报速度。 */
    private final Map<UUID, Motion> motions = new HashMap<>();

    private LauncherService() {}

    public void handleAction(ServerPlayer player, C2SLauncherAction.Action action) {
        if (player == null || player.isPassenger() || action == null || !(player.level() instanceof ServerLevel)) {
            return;
        }
        switch (action) {
            case FIRE -> handleFire(player, false);
            case HIP_FIRE -> handleFire(player, true);
            case RELOAD -> handleReload(player);
            case SWITCH_MODE -> handleSwitchMode(player);
        }
    }

    @Nullable
    public LauncherSeeker.LockState lockState(UUID playerId) {
        return lockStates.get(playerId);
    }

    private void handleFire(ServerPlayer player, boolean hip) {
        if (!player.isAlive() || player.isSpectator()) return;
        // 独立校验动作，不能用腰射包绕开举镜准备或锁定条件。
        if (hip && player.isUsingItem()) return;
        if (!hip && !player.isUsingItem()) return;
        InteractionHand hand = hip ? InteractionHand.MAIN_HAND : player.getUsedItemHand();
        ItemStack stack = player.getItemInHand(hand);
        HeldLauncher held = resolveHeld(player, hand, stack);
        if (held == null) {
            return;
        }
        LauncherSpec spec = held.spec();
        long gameTime = clock;
        ReloadState activeReload = activeReload(player.getUUID(), held);
        if (activeReload != null) {
            // 客户端可能丢失或提前结束了装填显示；按真实剩余进度重发开始包后再拒绝发射。
            syncReload(player, held, activeReload, gameTime);
            message(player, "message.rvp_gadget.launcher_reloading");
            return;
        }
        if (!LauncherStackData.isLoaded(stack)) {
            syncState(player, held, false, spec);
            message(player, "message.rvp_gadget.launcher_not_loaded");
            return;
        }
        if (hip) {
            if (spec.lockRequired() || spec.requireScope()) return;
        } else if (player.getTicksUsingItem() < (spec.requireScope() ? spec.scopeReadyTicks() : spec.prepareTicks())) {
            return;
        }
        CooldownKey cooldownKey = new CooldownKey(player.getUUID(), held.stackId());
        long readyAt = fireCooldowns.getOrDefault(cooldownKey, Long.MIN_VALUE);
        if (gameTime < readyAt) {
            return;
        }
        LauncherSpec.FireMode mode = spec.mode(LauncherStackData.getMode(stack, spec));
        if (mode == null) {
            mode = spec.defaultFireMode();
        }
        if (mode == null) {
            return;
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon = RVPEquipmentAdapter.resolveWeapon(mode.weapon()).orElse(null);
        if (weapon == null) {
            message(player, "message.rvp_gadget.unsupported_weapon");
            return;
        }
        Entity lockTarget = null;
        if (spec.lockRequired()) {
            LauncherSeeker.LockState lock = lockStates.get(player.getUUID());
            if (lock == null || !lock.locked()) {
                message(player, "message.rvp_gadget.launcher_no_lock");
                return;
            }
            Entity candidate = player.serverLevel().getEntity(lock.targetId());
            if (candidate == null || !candidate.isAlive() || !LauncherSeeker.isValidCategory(spec, candidate)) {
                message(player, "message.rvp_gadget.launcher_no_lock");
                return;
            }
            lockTarget = candidate;
        }
        if (lockTarget != null) {
            double dx = lockTarget.getX() - player.getX();
            double dz = lockTarget.getZ() - player.getZ();
            if (!LauncherSpec.meetsMinRange(mode, Math.sqrt(dx * dx + dz * dz))) {
                message(player, "message.rvp_gadget.launcher_too_close");
                return;
            }
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawnPos = eye.add(localOffset(player, look, spec.muzzleOffset()));
        float pitch = player.getXRot(), yaw = player.getYRot();
        if (hip) {
            // 服务端在准星圆盘内独立采样，方向和 RVP 初始姿态必须取同一份结果。
            var motion = motions.get(player.getUUID());
            double speed = motion == null ? player.getDeltaMovement().horizontalDistance()
                    : Math.max(motion.speed(), player.position().subtract(motion.position()).horizontalDistance());
            double spread = spec.hipFire().spread(speed, player.onGround());
            var random = player.getRandom();
            double radius = Math.tan(Math.toRadians(spread)) * Math.sqrt(random.nextDouble());
            double angle = random.nextDouble() * Math.PI * 2;
            var offset = new LauncherSpec.Vec3(radius * Math.cos(angle), radius * Math.sin(angle), 0);
            look = look.add(localOffset(player, look, offset)).normalize();
            pitch = (float) Math.toDegrees(Math.atan2(-look.y, look.horizontalDistance()));
            yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        }
        RVPEquipmentAdapter.SpawnOutcome outcome = RVPEquipmentAdapter.spawnMissile(
                player.serverLevel(), player, weapon, spawnPos, look, pitch, yaw, lockTarget);
        if (!outcome.spawned()) {
            LOGGER.warn("[rvp_gadget] 发射器投放失败：玩家={} 定义={} 状态={}",
                    player.getUUID(), held.definition().id(), outcome.status());
            message(player, "message.rvp_gadget.spawn_failed");
            return;
        }
        // 只标记本模组生成、启用照射的弹体，不改变载具或其他扩展的同型弹药。
        if (mode.laserDesignator() || mode.commandGuidance()) {
            LauncherDesignation.mark(player.serverLevel().getEntity(outcome.entityId()));
        }
        LauncherStackData.setLoaded(stack, false);
        int cooldown = Math.max(1, spec.fireIntervalTicks());
        fireCooldowns.put(cooldownKey, gameTime + cooldown);
        lockStates.remove(player.getUUID());
        broadcastState(player, new S2CLauncherState(hip ? S2CLauncherState.Kind.HIP_FIRE : S2CLauncherState.Kind.FIRE,
                player.getId(), held.slot(), held.definition().id(), false, mode.id(), 0));
        String kind = soundKind(held.definition().id());
        ServerLevel level = player.serverLevel();
        playSound(player, kind, "fire_1p", 1.0F, 1.0F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                soundEvent(kind, "fire_far"), SoundSource.PLAYERS, 1.0F, 1.0F);
        spawnBackblast(level, player, eye, look, spec.backblast());
    }

    private void handleReload(ServerPlayer player) {
        HeldLauncher held = findHeldLauncher(player);
        if (held == null) {
            return;
        }
        long now = clock;
        ReloadState activeReload = activeReload(player.getUUID(), held);
        if (activeReload != null) {
            // 切走再切回或在装填中重复按 R：重发带已进行刻数的开始包，客户端恢复动画与进度。
            syncReload(player, held, activeReload, now);
            message(player, "message.rvp_gadget.launcher_reloading");
            return;
        }
        LauncherSpec spec = held.spec();
        if (LauncherStackData.isLoaded(held.stack())) {
            syncState(player, held, true, spec);
            return;
        }
        Item ammo = ForgeRegistries.ITEMS.getValue(spec.ammoItem());
        if (ammo == null || !consumeAmmo(player, ammo)) {
            message(player, "message.rvp_gadget.no_ammo");
            return;
        }
        int ticks = Math.max(1, spec.reloadTicks());
        reloads.put(new ReloadKey(player.getUUID(), held.slot()),
                new ReloadState(held.slot(), held.stackId(), held.definition().id(), now + ticks, ticks));
        lockStates.remove(player.getUUID());
        if (player.isUsingItem() && player.getUsedItemHand() == held.hand()) {
            player.stopUsingItem();
        }
        String mode = LauncherStackData.getMode(held.stack(), spec);
        broadcastState(player, new S2CLauncherState(S2CLauncherState.Kind.RELOAD_START, player.getId(),
                held.slot(), held.definition().id(), false, mode, ticks, 0));
        // 有延迟音效的动画由持有人在指定帧播放。其余维持原有的即时通知。
        if (spec.eventTime("reload_sound", 0.0) <= 0.0) {
            playSound(player, soundKind(held.definition().id()), "reload", 1.0F, 1.0F);
        }
    }

    private void handleSwitchMode(ServerPlayer player) {
        HeldLauncher held = findHeldLauncher(player);
        if (held == null || held.spec().fireModes().size() <= 1) {
            return;
        }
        LauncherSpec spec = held.spec();
        String current = LauncherStackData.getMode(held.stack(), spec);
        LauncherSpec.FireMode next = spec.nextFireMode(current);
        if (next == null) {
            return;
        }
        LauncherStackData.setMode(held.stack(), next.id());
        lockStates.remove(player.getUUID());
        broadcastState(player, new S2CLauncherState(S2CLauncherState.Kind.MODE_CHANGED, player.getId(),
                held.slot(), held.definition().id(), LauncherStackData.isLoaded(held.stack()), next.id(), 0, 0));
        player.displayClientMessage(Component.translatable("message.rvp_gadget.launcher_mode_switched",
                Component.translatable(next.nameKey()).withStyle(ChatFormatting.GREEN)), true);
    }

    /** 服务器每刻：完成装填、更新服务端锁定状态。 */
    public void tick(MinecraftServer server) {
        tickReloads(server, ++clock);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            applyHeldMoveSpeed(player);
            if (player.isPassenger()) {
                // 只中止战术道具的使用，保留载具自身的按键与其它物品状态。
                if (player.getUseItem().getItem() instanceof EquipmentItem) player.stopUsingItem();
                var id = player.getUUID();
                lockStates.remove(id);
                motions.remove(id);
                LauncherDesignation.clear(id);
                continue;
            }
            trackMotion(player);
            updateDesignation(player);
            tickLock(player);
        }
        if (!lockStates.isEmpty()) {
            lockStates.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        }
    }

    /** 主手持有发射器时按配置的 move_speed_factor 施加步行减速；未持有/系数 1 时移除。 */
    private static void applyHeldMoveSpeed(ServerPlayer player) {
        double factor = 1.0D;
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof EquipmentItem) {
            LauncherSpec spec = EquipmentStackData.readDefinitionId(main).flatMap(LauncherSpecs::get).orElse(null);
            if (spec != null) {
                factor = spec.moveSpeedFactor();
            }
        }
        AttributeInstance attribute = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(MOVE_SPEED_MODIFIER_ID);
        if (factor >= 0.9999D) {
            if (existing != null) {
                attribute.removeModifier(MOVE_SPEED_MODIFIER_ID);
            }
            return;
        }
        double amount = factor - 1.0D;
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-6D) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(MOVE_SPEED_MODIFIER_ID);
        }
        attribute.addTransientModifier(new AttributeModifier(MOVE_SPEED_MODIFIER_ID, MOVE_SPEED_MODIFIER_NAME,
                amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private void trackMotion(ServerPlayer player) {
        var stack = player.getMainHandItem();
        var id = player.getUUID();
        if (stack.getItem() instanceof EquipmentItem
                && EquipmentStackData.readDefinitionId(stack).flatMap(LauncherSpecs::get)
                        .filter(spec -> !spec.lockRequired()).isPresent()) {
            Motion previous = motions.get(id);
            double speed = previous == null ? player.getDeltaMovement().horizontalDistance()
                    : player.position().subtract(previous.position()).horizontalDistance();
            motions.put(id, new Motion(player.position(), speed));
        } else {
            motions.remove(id);
        }
    }

    void clearMotions() {
        motions.clear();
    }

    /** 停服/退图时清空全部发射器服务端运行态（含装填、锁定、测速与射击冷却缓存）。 */
    void clearAll() {
        reloads.clear();
        lockStates.clear();
        motions.clear();
        fireCooldowns.clear();
    }

    void clearMotion(UUID id) {
        lockStates.remove(id);
        motions.remove(id);
        fireCooldowns.keySet().removeIf(key -> key.player().equals(id));
    }

    /** 玩家离线时结束其全部装填并退还预扣弹药，避免离线期间静默消耗弹药。 */
    void clearPlayer(ServerPlayer player) {
        UUID id = player.getUUID();
        Iterator<Map.Entry<ReloadKey, ReloadState>> iterator = reloads.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ReloadKey, ReloadState> entry = iterator.next();
            if (!entry.getKey().player().equals(id)) continue;
            iterator.remove();
            refundAmmo(player, LauncherSpecs.get(entry.getValue().definitionId()).orElse(null));
        }
        clearMotion(id);
    }

    @Nullable
    private ReloadState activeReload(UUID playerId, HeldLauncher held) {
        ReloadState reload = reloads.get(new ReloadKey(playerId, held.slot()));
        return reload != null && sameReloadStack(reload, held) ? reload : null;
    }

    private boolean isReloadingStack(UUID playerId, HeldLauncher held) {
        return activeReload(playerId, held) != null;
    }

    /** 装填已进行刻数；now 与 completeTick 必须使用同一服务端刻时钟。 */
    static int reloadElapsedTicks(long now, long completeTick, int totalTicks) {
        int total = Math.max(1, totalTicks);
        long remaining = Math.max(0L, completeTick - now);
        return (int) Math.max(0L, Math.min(total, (long) total - remaining));
    }

    /** 重发装填开始状态并带上服务端已进行刻数，让客户端按剩余时间继续播放换弹动画。 */
    private void syncReload(ServerPlayer player, HeldLauncher held, ReloadState reload, long now) {
        int elapsed = reloadElapsedTicks(now, reload.completeTick(), reload.totalTicks());
        String mode = LauncherStackData.getMode(held.stack(), held.spec());
        broadcastState(player, new S2CLauncherState(S2CLauncherState.Kind.RELOAD_START, player.getId(),
                held.slot(), held.definition().id(), false, mode, reload.totalTicks(), elapsed));
    }

    /** 补发装填态，修复客户端界面与服务端物品栈不同步。 */
    private void syncState(ServerPlayer player, HeldLauncher held, boolean loaded, LauncherSpec spec) {
        broadcastState(player, new S2CLauncherState(S2CLauncherState.Kind.SYNC, player.getId(), held.slot(),
                held.definition().id(), loaded, LauncherStackData.getMode(held.stack(), spec), 0, 0));
    }

    private void tickReloads(MinecraftServer server, long now) {
        Iterator<Map.Entry<ReloadKey, ReloadState>> iterator = reloads.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ReloadKey, ReloadState> entry = iterator.next();
            ReloadKey key = entry.getKey();
            ReloadState reload = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(key.player());
            // 装填开始时已扣弹。上车当刻终止，先移除记录，防止重复退款或下车后自动完成。
            if (player != null && player.isPassenger()) {
                iterator.remove();
                refundAmmo(player, LauncherSpecs.get(reload.definitionId()).orElse(null));
                continue;
            }
            if (now < reload.completeTick()) continue;
            iterator.remove();
            if (player == null) {
                continue;
            }
            ItemStack stack = player.getInventory().getItem(reload.slot());
            EquipmentStackData data = EquipmentStackData.read(stack).orElse(null);
            LauncherSpec spec = LauncherSpecs.get(reload.definitionId()).orElse(null);
            boolean sameStack = data != null && reload.definitionId().equals(data.definition())
                    && Objects.equals(reload.stackId(), data.instance())
                    && stack.getItem() instanceof EquipmentItem;
            if (spec == null || !sameStack) {
                refundAmmo(player, spec);
                continue;
            }
            LauncherStackData.setLoaded(stack, true);
            broadcastState(player, new S2CLauncherState(S2CLauncherState.Kind.RELOAD_DONE, player.getId(),
                    reload.slot(), reload.definitionId(), true, LauncherStackData.getMode(stack, spec), 0, 0));
            message(player, "message.rvp_gadget.launcher_reloaded");
        }
        if (!fireCooldowns.isEmpty()) {
            fireCooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        }
    }

    /** 保持右键使用即发布信号，发射后空筒也继续更新，换物品、换模式或装填即停止。 */
    private void updateDesignation(ServerPlayer player) {
        if (player.isAlive() && !player.isPassenger() && !player.isSpectator() && player.isUsingItem()) {
            InteractionHand hand = player.getUsedItemHand();
            HeldLauncher held = resolveHeld(player, hand, player.getItemInHand(hand));
            if (held != null && !isReloadingStack(player.getUUID(), held)
                    && player.getTicksUsingItem() >= held.spec().prepareTicks()) {
                var spec = held.spec();
                var mode = spec.mode(LauncherStackData.getMode(held.stack(), spec));
                if (mode != null && (mode.laserDesignator() || mode.commandGuidance())) {
                    LauncherDesignation.publish(player, mode.commandGuidance());
                    return;
                }
            }
        }
        LauncherDesignation.clear(player.getUUID());
    }

    private void tickLock(ServerPlayer player) {
        if (!player.isUsingItem()) {
            lockStates.remove(player.getUUID());
            return;
        }
        ItemStack stack = player.getItemInHand(player.getUsedItemHand());
        HeldLauncher held = resolveHeld(player, player.getUsedItemHand(), stack);
        if (held == null || isReloadingStack(player.getUUID(), held) || !held.spec().lockRequired()
                || !LauncherStackData.isLoaded(stack)) {
            lockStates.remove(player.getUUID());
            return;
        }
        LauncherSpec.FireMode mode = held.spec().mode(LauncherStackData.getMode(stack, held.spec()));
        if (mode == null) {
            mode = held.spec().defaultFireMode();
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon = mode == null ? null
                : RVPEquipmentAdapter.resolveWeapon(mode.weapon()).orElse(null);
        if (weapon == null) {
            lockStates.remove(player.getUUID());
            return;
        }
        LauncherSeeker.Result result = LauncherSeeker.update(player.level(), player, held.spec(),
                weapon.data(), lockStates.get(player.getUUID()));
        if (result.state() != null) {
            lockStates.put(player.getUUID(), result.state());
        } else {
            lockStates.remove(player.getUUID());
        }
    }

    @Nullable
    private static HeldLauncher resolveHeld(ServerPlayer player, InteractionHand hand, ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof EquipmentItem)) {
            return null;
        }
        EquipmentStackData data = EquipmentStackData.read(stack).orElse(null);
        if (data == null) {
            return null;
        }
        LauncherSpec spec = LauncherSpecs.get(data.definition()).orElse(null);
        if (spec == null) {
            return null;
        }
        EquipmentDefinition definition = ServerEquipmentCatalog.current().definition(data.definition()).orElse(null);
        if (definition == null || definition.kind() != EquipmentKind.LAUNCHER) {
            return null;
        }
        UUID stackId = ensureWeaponInstance(stack, data);
        int slot = hand == InteractionHand.OFF_HAND ? 40 : player.getInventory().selected;
        return new HeldLauncher(hand, slot, stack, stackId, definition, spec);
    }

    /** 发射器首次使用时把陈列预览栈转为带实例 UUID 的实物栈，让同一定义的多把武器拥有独立身份。 */
    @Nullable
    private static UUID ensureWeaponInstance(ItemStack stack, EquipmentStackData data) {
        if (data.instance() != null) {
            return data.instance();
        }
        EquipmentStackData real = new EquipmentStackData(data.definition(), UUID.randomUUID(), 1);
        EquipmentStackData.write(stack, real);
        return real.instance();
    }

    @Nullable
    private static HeldLauncher findHeldLauncher(ServerPlayer player) {
        if (player.isUsingItem()) {
            InteractionHand used = player.getUsedItemHand();
            HeldLauncher active = resolveHeld(player, used, player.getItemInHand(used));
            if (active != null) {
                return active;
            }
        }
        HeldLauncher main = resolveHeld(player, InteractionHand.MAIN_HAND, player.getMainHandItem());
        if (main != null) {
            return main;
        }
        return resolveHeld(player, InteractionHand.OFF_HAND, player.getOffhandItem());
    }

    private static Vec3 localOffset(ServerPlayer player, Vec3 look, LauncherSpec.Vec3 offset) {
        Vec3 right = new Vec3(-look.z, 0.0D, look.x);
        if (right.lengthSqr() < 1.0E-6D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            right = right.normalize();
        }
        Vec3 up = right.cross(look);
        if (up.lengthSqr() < 1.0E-6D) {
            up = new Vec3(0.0D, 1.0D, 0.0D);
        } else {
            up = up.normalize();
        }
        return right.scale(offset.x()).add(up.scale(offset.y())).add(look.scale(offset.z()));
    }

    private static boolean consumeAmmo(ServerPlayer player, Item ammo) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(ammo)) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    private static void refundAmmo(ServerPlayer player, @Nullable LauncherSpec spec) {
        if (spec == null) {
            return;
        }
        Item ammo = ForgeRegistries.ITEMS.getValue(spec.ammoItem());
        if (ammo != null) {
            ItemStack refund = new ItemStack(ammo);
            if (!player.getInventory().add(refund)) {
                player.drop(refund, false);
            }
        }
    }

    private static void spawnBackblast(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look,
                                       LauncherSpec.Backblast backblast) {
        if (!backblast.enabled()) {
            return;
        }
        Vec3 back = eye.add(look.scale(-Math.max(0.4D, backblast.length() * 0.5D)));
        if (backblast.particleCount() > 0) {
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, back.x, back.y, back.z,
                    backblast.particleCount(), 0.35D, 0.35D, 0.35D, 0.06D);
        }
        if (backblast.damage() > 0.0D) {
            double radius = Math.max(0.5D, backblast.length() * 0.5D);
            AABB area = new AABB(back, back).inflate(radius);
            for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area)) {
                if (living == player || !living.isAlive()) {
                    continue;
                }
                living.hurt(player.damageSources().generic(), (float) backblast.damage());
            }
        }
    }

    private static String soundKind(ResourceLocation definitionId) {
        // 音效沿用 launcher_<定义路径>_<事件> 约定，资源包可单独替换。
        return definitionId.getPath();
    }

    private static SoundEvent soundEvent(String kind, String suffix) {
        return SoundEvent.createVariableRangeEvent(
                new ResourceLocation("rvp_gadget", "launcher_" + kind + "_" + suffix));
    }

    private static void playSound(ServerPlayer player, String kind, String suffix, float volume, float pitch) {
        player.playNotifySound(soundEvent(kind, suffix), SoundSource.PLAYERS, volume, pitch);
    }

    private static void broadcastState(ServerPlayer player, S2CLauncherState state) {
        TacticalNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), state);
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key), true);
    }
}
