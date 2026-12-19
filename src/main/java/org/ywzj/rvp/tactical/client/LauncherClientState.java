package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.maydaymemory.mae.basic.Pose;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.data.LauncherSpecs;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.tactical.item.LauncherStackData;
import org.ywzj.rvp.tactical.network.C2SLauncherAction;
import org.ywzj.rvp.tactical.network.S2CLauncherState;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.rvp.weapon.data.RVP_WeaponData;
import org.ywzj.rvp.client.state.RVP_ClientHitlState;
import org.ywzj.vehicle.client.render.animation.util.PoseBlenders;
import org.ywzj.vehicle.client.shader.ThermalHandler;
import org.ywzj.vehicle.vehicle.LocalVehiclePlayer;

/**
 * 客户端发射器状态机：持有/切枪（equip/holster）、右键瞄准（aim_in/aim_out + scope_ready 切镜片）、
 * 左键发射（fire）、R 装填（reload）、Z 倍率、X 切模式、N 热成像（仅开镜可用，直接启用 LV/RVP 热成像后处理）、
 * 锁定追踪与 HUD 数据。
 */
public final class LauncherClientState {

    public enum AnimState {
        IDLE, EQUIP, AIM_IN, AIM_OUT, FIRE, HIP_FIRE, RELOAD, HOLSTER
    }

    private static ResourceLocation currentDefId;
    private static LauncherSpec currentSpec;
    /** 当前客户端状态所属的格位与武器实例 UUID；同定义的不同发射器不能共用状态。 */
    private static int currentSlot = -1;
    private static UUID currentInstance;
    private static String mode = "";
    private static boolean loaded = true;
    private static boolean reloading;
    private static long reloadStartNanos;
    private static int reloadTotalTicks;
    private static boolean reloadSoundPending;
    private static AnimState state = AnimState.IDLE;
    private static long stateStartNanos;
    private static ResourceLocation holsterDefId;
    private static LauncherSpec holsterSpec;
    private static int zoomIndex;
    private static boolean thermalOn;
    /** 各发射器记住的玩家热成像开关偏好：退镜/收枪只关闭当前后处理，再次开镜时恢复。 */
    private static final Map<ResourceLocation, Boolean> thermalPreferences = new HashMap<>();
    private static boolean scopeActive;

    private static ResourceLocation animDefId;
    private static BakedModelInstance animInstance;
    /** 资源重载后必须重取骨树与动画。 */
    private static EquipmentClientDisplays.ClientEntry animatedEntry;
    /** 当前片段，状态切换时更新一次。 */
    private static BedrockAnimation activeAnimation;
    /** 本次绘制所采的原片相位，供手臂与镜片构图共用。 */
    private static float framePhase;
    /** 单机暂停开始时间及累计暂停时间，单位纳秒。 */
    private static long pausedAt;
    private static long pausedDuration;
    private static String animClipKey = "";
    private static boolean wasAttackDown;
    private static long lastFireRequestNanos;

    private static LauncherSeeker.LockState lockState;
    private static LauncherSeeker.Result lockResult = LauncherSeeker.Result.NONE;
    private static boolean lockedSoundPlayed;

    private static double lockScreenX = -1.0D;
    private static double lockScreenY = -1.0D;
    private static double lockBoxX = -1.0D;
    private static double lockBoxY = -1.0D;
    private static boolean lockScreenValid;
    private static boolean lockBoxValid;
    private static boolean thermalOwned;
    private static float irBracketScale = 1.1F;
    /** 相邻逻辑刻的显示进度，仅用于帧间插值。 */
    private static float previousIrScale = 1.1F;
    private static float previousLockProgress;
    private static List<ContactMarker> contacts = List.of();

    /** 开镜视场内敌我目标屏幕坐标（友军/敌军），由渲染事件每帧投影写入。 */
    public record ContactMarker(double x, double y, boolean friendly) {}

    private static final LauncherSprintMotion sprint = new LauncherSprintMotion();

    static LauncherSprintMotion.Offset sprintOffset(EquipmentDisplay display, float partialTick) {
        return sprint.sample(display, partialTick);
    }

    private LauncherClientState() {}

    public static void onCatalogUpdated() {
    }

    public static void reset() {
        releaseThermal();
        JavelinLockSound.stop();
        pausedAt = pausedDuration = 0L;
        lastFireRequestNanos = 0;
        wasAttackDown = false;
        HipFireReticle.reset();
        sprint.reset();
        currentDefId = null;
        currentSpec = null;
        currentSlot = -1;
        currentInstance = null;
        mode = "";
        loaded = true;
        reloading = false;
        reloadTotalTicks = 0;
        reloadSoundPending = false;
        state = AnimState.IDLE;
        holsterDefId = null;
        holsterSpec = null;
        zoomIndex = 0;
        thermalOn = false;
        thermalPreferences.clear();
        scopeActive = false;
        animDefId = null;
        animInstance = null;
        animatedEntry = null;
        activeAnimation = null;
        animClipKey = "";
        framePhase = 0;
        lockState = null;
        lockResult = LauncherSeeker.Result.NONE;
        lockScreenValid = false;
        lockBoxValid = false;
        lockedSoundPlayed = false;
        irBracketScale = 1.1F;
        previousIrScale = 1.1F;
        previousLockProgress = 0.0F;
        contacts = List.of();
    }

    private static long animationNow() {
        long now = System.nanoTime();
        if (Minecraft.getInstance().isPaused()) {
            if (pausedAt == 0L) pausedAt = now;
            return pausedAt - pausedDuration;
        }
        if (pausedAt != 0L) {
            pausedDuration += now - pausedAt;
            pausedAt = 0L;
        }
        return now - pausedDuration;
    }

    /** 乘员同步与本体镜头切换可能相差一帧，两者都退出后才重新拿起道具。 */
    static boolean mounted(LocalPlayer player) {
        var vehicle = LocalVehiclePlayer.instance;
        return player.isPassenger() || RVP_ClientHitlState.isActive() || (vehicle != null && vehicle.onVehicle());
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            sprint.reset();
            JavelinLockSound.stop();
            return;
        }
        if (mounted(player)) {
            if (player.getUseItem().getItem() instanceof EquipmentItem) player.stopUsingItem();
            if (currentSpec != null || holsterSpec != null || thermalOwned) reset();
            // 清掉战术按键队列，避免下车后补发装填、模式或热像指令。
            LauncherKeyMappings.discardClicks();
            wasAttackDown = mc.options.keyAttack.isDown();
            return;
        }
        long now = animationNow();
        if (mc.isPaused()) return;
        ItemStack mainStack = player.getMainHandItem();
        ResourceLocation heldDef = mainStack.getItem() instanceof EquipmentItem
                ? EquipmentStackData.readDefinitionId(mainStack).orElse(null) : null;
        LauncherSpec heldSpec = heldDef == null ? null : LauncherSpecs.get(heldDef).orElse(null);
        if (heldSpec == null) {
            heldDef = null;
        }
        int heldSlot = heldSpec == null ? -1 : player.getInventory().selected;
        UUID heldInstance = heldSpec == null ? null
                : EquipmentStackData.read(mainStack).map(EquipmentStackData::instance).orElse(null);

        boolean holstering = state == AnimState.HOLSTER && holsterDefId != null;
        if (holstering) {
            if (elapsedSeconds(stateStartNanos, now) >= clipDuration(holsterDefId, "holster", 0.35D)) {
                holsterDefId = null;
                holsterSpec = null;
                state = AnimState.IDLE;
                adoptHeld(mainStack, heldDef, heldSpec, heldSlot, heldInstance, now);
            }
        } else {
            boolean defChanged = !Objects.equals(heldDef, currentDefId) || !Objects.equals(heldSpec, currentSpec);
            boolean stackChanged = !defChanged && heldSpec != null
                    && (heldSlot != currentSlot
                    || (heldInstance != null && currentInstance != null && !heldInstance.equals(currentInstance)));
            if (defChanged) {
                if (currentDefId != null && currentSpec != null) {
                    beginHolster(currentDefId, currentSpec, now);
                } else {
                    adoptHeld(mainStack, heldDef, heldSpec, heldSlot, heldInstance, now);
                }
            } else if (stackChanged && currentDefId != null && currentSpec != null) {
                // 同型两把发射器之间切换同样走完整的收枪 → 掏枪衔接。
                beginHolster(currentDefId, currentSpec, now);
            } else {
                currentInstance = heldInstance;
            }
        }

        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        if (!firstPerson && currentSpec != null && player.isUsingItem()
                && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            // 第三人称不允许开镜：退出瞄准并通知服务端松开使用键。
            if (mc.gameMode != null) {
                mc.gameMode.releaseUsingItem(player);
            }
        }
        // 服务端同步物品栈 NBT 会替换主手 ItemStack 对象，不能用引用相等判断使用手别。
        boolean using = firstPerson && player.isUsingItem()
                && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && currentSpec != null;
        if (!firstPerson) {
            scopeActive = false;
        }
        if (currentSpec != null) {
            mode = mode == null || currentSpec.mode(mode) == null ? LauncherStackData.getMode(mainStack, currentSpec) : mode;
            if (reloading) {
                state = AnimState.RELOAD;
                scopeActive = false;
                if (reloadSoundPending) {
                    double duration = clipDuration(currentDefId, "reload", reloadTotalTicks / 20.0);
                    double position = LauncherAnimationTime.sample(elapsedSeconds(reloadStartNanos, now),
                            duration, false, reloadTotalTicks);
                    if (position >= currentSpec.eventTime("reload_sound", 0.0)) {
                        reloadSoundPending = false;
                        playUiSound(player, soundKind(currentDefId), "reload", 1.0F, 1.0F);
                    }
                }
            } else if (using) {
                if (state == AnimState.EQUIP) {
                    // 掏枪动画播完再进入举镜，避免切枪瞬间跳过 equip。
                    if (elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "equip", 0.4D)) {
                        startState(AnimState.AIM_IN, now);
                    }
                } else if (state == AnimState.IDLE || state == AnimState.HIP_FIRE || state == AnimState.AIM_OUT) {
                    startState(AnimState.AIM_IN, now);
                }
                if (state == AnimState.AIM_IN) {
                    boolean wasActive = scopeActive;
                    scopeActive = elapsedSeconds(stateStartNanos, now) >= scopeReadySeconds();
                    if (scopeActive && !wasActive) {
                        // 恢复该发射器上次的热成像偏好；无记录时沿用配置默认值。
                        thermalOn = currentSpec.thermalAvailable()
                                && thermalPreferences.getOrDefault(currentDefId, currentSpec.thermalDefaultOn());
                    }
                } else if (state == AnimState.FIRE) {
                    scopeActive = true;
                    if (elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "fire", 0.8D)) {
                        // 回到瞄准保持姿势（末帧已对准）
                        state = AnimState.AIM_IN;
                        stateStartNanos = now - (long) (scopeReadySeconds() * 1.0E9D);
                        scopeActive = true;
                    }
                } else {
                    scopeActive = false;
                }
            } else {
                scopeActive = false;
                thermalOn = false;
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                lockedSoundPlayed = false;
                if (state == AnimState.AIM_IN || state == AnimState.FIRE) {
                    startState(AnimState.AIM_OUT, now);
                } else if (state == AnimState.HIP_FIRE && elapsedSeconds(stateStartNanos, now)
                        >= clipDuration(currentDefId, "fire", 0.8D)) {
                    startState(AnimState.IDLE, now);
                } else if (state == AnimState.EQUIP
                        && elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "equip", 0.4D)) {
                    startState(AnimState.IDLE, now);
                } else if (state == AnimState.AIM_OUT
                        && elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "aim_out", 0.35D)) {
                    startState(AnimState.IDLE, now);
                }
            }
        }

        if (!firstPerson || (currentSpec == null && holsterSpec == null)) {
            sprint.reset();
        } else {
            boolean running = player.isSprinting() && player.onGround() && !player.isInWater()
                    && !player.isFallFlying() && !player.getAbilities().flying && !player.isCrouching();
            sprint.tick(running, state == AnimState.IDLE && !using && !reloading,
                    Math.hypot(player.getX() - player.xo, player.getZ() - player.zo));
        }
        HipFireReticle.tick(player, currentSpec);
        handleInput(mc, player, using, now);
        LauncherSeeker.Result previous = lockResult;
        previousIrScale = irBracketScale;
        updateLock(mc, player, using);
        String lockSoundKind = soundKind(currentDefId);
        boolean seekerLockTone = "javelin".equals(lockSoundKind) || "fim92".equals(lockSoundKind);
        JavelinLockSound.tick(loaded && seekerLockTone ? lockState : null);
        boolean continuous = previous.target() != null && previous.target() == lockResult.target()
                && lockResult.progress() >= previous.progress();
        previousLockProgress = continuous ? previous.progress() : 0.0F;
        if (!continuous) previousIrScale = irBracketScale;
        syncThermal();
    }

    /** 切枪第一阶段：播放旧发射器的 holster，期间忽略主手新物品，结束后再 adoptHeld 播 equip。 */
    private static void beginHolster(ResourceLocation fromDef, LauncherSpec fromSpec, long now) {
        holsterDefId = fromDef;
        holsterSpec = fromSpec;
        state = AnimState.HOLSTER;
        stateStartNanos = now;
        currentDefId = null;
        currentSpec = null;
        currentSlot = -1;
        currentInstance = null;
        mode = "";
        loaded = true;
        lockState = null;
        lockResult = LauncherSeeker.Result.NONE;
        lockedSoundPlayed = false;
        scopeActive = false;
        thermalOn = false;
        reloading = false;
        resetAnimator(null);
    }

    /** 收枪结束或直接拿起发射器：按主手当前物品初始化状态；若是发射器从 equip 动画开始。 */
    private static void adoptHeld(ItemStack mainStack, @Nullable ResourceLocation heldDef,
                                  @Nullable LauncherSpec heldSpec, int heldSlot, @Nullable UUID heldInstance,
                                  long now) {
        sprint.reset();
        currentDefId = heldDef;
        currentSpec = heldSpec;
        currentSlot = heldSlot;
        currentInstance = heldInstance;
        lockState = null;
        lockResult = LauncherSeeker.Result.NONE;
        lockedSoundPlayed = false;
        scopeActive = false;
        thermalOn = false;
        reloading = false;
        resetAnimator(null);
        if (heldSpec != null && mainStack.getItem() instanceof EquipmentItem) {
            mode = LauncherStackData.getMode(mainStack, heldSpec);
            loaded = LauncherStackData.isLoaded(mainStack);
            zoomIndex = Math.max(0, Math.min(heldSpec.defaultZoomIndex(), heldSpec.zoomLevels().size() - 1));
            state = AnimState.EQUIP;
            stateStartNanos = now;
        } else {
            mode = "";
            loaded = true;
            state = AnimState.IDLE;
            stateStartNanos = now;
        }
    }

    private static void startState(AnimState next, long now) {
        double offset = 0.0;
        if ((state == AnimState.AIM_IN && next == AnimState.AIM_OUT)
                || (state == AnimState.AIM_OUT && next == AnimState.AIM_IN)) {
            offset = LauncherAnimationTime.reverse(elapsedSeconds(stateStartNanos, now),
                    clipDuration(currentDefId, clipKeyFor(state), 0.35),
                    clipDuration(currentDefId, clipKeyFor(next), 0.35));
        }
        state = next;
        stateStartNanos = now - (long) (offset * 1.0E9);
    }

    private static void resetAnimator(@Nullable ResourceLocation defId) {
        animDefId = defId;
        animClipKey = "";
        animatedEntry = null;
        activeAnimation = null;
        animInstance = defId == null ? null : EquipmentClientDisplays.newBakedInstance(defId);
    }

    /** 每个渲染帧按绝对时间采样一次，手臂与本体读取同一份姿态。 */
    @Nullable
    static BakedModelInstance sampleFrame(ResourceLocation defId, LauncherSpec spec,
                                          EquipmentClientDisplays.ClientEntry entry) {
        if (!Objects.equals(animDefId, defId) || animatedEntry != entry || animInstance == null) {
            resetAnimator(defId);
            animatedEntry = entry;
        }
        if (animInstance == null) return null;
        String clipKey = clipKeyFor(state);
        if (!clipKey.equals(animClipKey)) {
            animClipKey = clipKey;
            activeAnimation = entry.animations().get(clipNameFor(spec, entry, clipKey));
        }
        long now = animationNow();
        double elapsed = elapsedSeconds(reloading ? reloadStartNanos : stateStartNanos, now);
        double clipTime = elapsed;
        framePhase = 0;
        Pose bind = animInstance.getBindPose();
        if (activeAnimation == null) {
            animInstance.applyPose(bind);
        } else {
            double length = activeAnimation.getSpecifiedEndTimeS();
            if (length <= 0) length = activeAnimation.getEndTimeS();
            clipTime = LauncherAnimationTime.sample(elapsed, length, state == AnimState.IDLE,
                    reloading ? reloadTotalTicks : 0);
            try {
                // 使用本体的加法混合器叠加绑定姿态，避免每刻重复启动播放器。
                animInstance.applyPose(PoseBlenders.BLENDER.blend(bind, activeAnimation.evaluate((float) clipTime)));
                if (length > 0) framePhase = (float) (clipTime / length);
            } catch (RuntimeException failure) {
                org.apache.logging.log4j.LogManager.getLogger("rvp_gadget")
                        .warn("发射器动画采样失败，当前片段回退绑定姿态 {} / {}", defId, clipKey, failure);
                activeAnimation = null;
                animInstance.applyPose(bind);
            }
        }
        int index = animInstance.getIndex("missile");
        BoneState bone = index < 0 ? null : animInstance.getBone(index);
        if (bone != null) {
            // reload_insert 是原片上的秒数，与缩放后的模型采样共用一个时间轴。
            bone.visible = reloading ? clipTime >= spec.eventTime("reload_insert", 1.5D)
                    : (state == AnimState.FIRE || state == AnimState.HIP_FIRE) ? clipTime < spec.eventTime("launch", 0.05D) : loaded;
        }
        return animInstance;
    }

    private static String clipKeyFor(AnimState animState) {
        return switch (animState) {
            case IDLE -> "idle";
            case EQUIP -> "equip";
            case AIM_IN -> "aim_in";
            case AIM_OUT -> "aim_out";
            case FIRE, HIP_FIRE -> "fire";
            case RELOAD -> "reload";
            case HOLSTER -> "holster";
        };
    }

    private static String clipNameFor(LauncherSpec spec, EquipmentClientDisplays.ClientEntry entry, String clipKey) {
        String mapped = spec.clip(clipKey, clipKey);
        if (entry.animations().containsKey(mapped)) {
            return mapped;
        }
        // 数据未显式映射时按 animation.<id>.<clip> 兜底
        for (String name : entry.animations().keySet()) {
            if (name.endsWith("." + clipKey)) {
                return name;
            }
        }
        return mapped;
    }

    /** 原版攻击事件在未使用物品时触发，取消挖掘与挥手后只发送一次主手腰射请求。 */
    static boolean onHipAttack(LocalPlayer player) {
        if (!HipFireReticle.available(player) || player.isUsingItem()) return false;
        long now = animationNow();
        if (!reloading && loaded && !wasAttackDown && now - lastFireRequestNanos > 150_000_000L) {
            lastFireRequestNanos = now;
            wasAttackDown = true;
            TacticalNetwork.CHANNEL.sendToServer(new C2SLauncherAction(C2SLauncherAction.Action.HIP_FIRE));
        }
        return true;
    }

    private static void handleInput(Minecraft mc, LocalPlayer player, boolean using, long now) {
        if (currentSpec == null) {
            // 未持有发射器（含收枪动画期间）清空 Z/X/N/R 点击队列，避免切回后补发上一次按键。
            LauncherKeyMappings.discardClicks();
            wasAttackDown = mc.options.keyAttack.isDown();
            return;
        }
        boolean attackDown = mc.options.keyAttack.isDown() && mc.screen == null;
        boolean attackPressed = attackDown && !wasAttackDown;
        wasAttackDown = attackDown;
        if (scopeActive) {
            while (LauncherKeyMappings.ZOOM.consumeClick()) {
                zoomIndex = (zoomIndex + 1) % currentSpec.zoomLevels().size();
            }
            while (LauncherKeyMappings.THERMAL.consumeClick()) {
                if (currentSpec.thermalAvailable()) {
                    thermalOn = !thermalOn;
                    if (currentDefId != null) {
                        thermalPreferences.put(currentDefId, thermalOn);
                    }
                }
            }
        }
        while (LauncherKeyMappings.MODE.consumeClick()) {
            if (currentSpec.fireModes().size() > 1) {
                TacticalNetwork.CHANNEL.sendToServer(new C2SLauncherAction(C2SLauncherAction.Action.SWITCH_MODE));
            }
        }
        while (LauncherKeyMappings.RELOAD.consumeClick()) {
            if (!loaded && !reloading) {
                TacticalNetwork.CHANNEL.sendToServer(new C2SLauncherAction(C2SLauncherAction.Action.RELOAD));
            } else if (reloading && reloadProgress() >= 1.0D) {
                // 超过预计完成时间仍停在换弹：请求服务端补发状态或重新装填，避免卡在 100%。
                TacticalNetwork.CHANNEL.sendToServer(new C2SLauncherAction(C2SLauncherAction.Action.RELOAD));
            }
        }
        if (attackPressed && using && scopeActive && !reloading && loaded
                && now - lastFireRequestNanos > 150_000_000L) {
            lastFireRequestNanos = now;
            TacticalNetwork.CHANNEL.sendToServer(new C2SLauncherAction(C2SLauncherAction.Action.FIRE));
        }
    }

    private static void updateLock(Minecraft mc, LocalPlayer player, boolean using) {
        if (currentSpec == null || !using || !scopeActive || reloading || !currentSpec.lockRequired()) {
            lockState = null;
            lockResult = LauncherSeeker.Result.NONE;
            lockScreenValid = false;
            lockedSoundPlayed = false;
            irBracketScale = 1.1F;
            return;
        }
        LauncherSpec.FireMode fireMode = currentSpec.mode(mode);
        if (fireMode == null) {
            fireMode = currentSpec.defaultFireMode();
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon = fireMode == null ? null
                : RVPEquipmentAdapter.resolveWeapon(fireMode.weapon()).orElse(null);
        if (weapon == null) {
            lockState = null;
            lockResult = LauncherSeeker.Result.NONE;
            lockScreenValid = false;
            irBracketScale = 1.1F;
            return;
        }
        LauncherSeeker.Result result = LauncherSeeker.update(mc.level, player, currentSpec,
                weapon.data(), lockState);
        lockResult = result;
        lockState = result.state();
        updateIrBracketScale(result);
        if (!result.locked()) {
            lockedSoundPlayed = false;
        }
        String kind = soundKind(currentDefId);
        if ("javelin".equals(kind) || "fim92".equals(kind)) return;
        if (result.locked() && !lockedSoundPlayed) {
            lockedSoundPlayed = true;
            playUiSound(player, kind, "locked", 0.8F, 1.0F);
        }
    }

    private static void playUiSound(LocalPlayer player, String kind, String suffix, float volume, float pitch) {
        SoundEvent event = SoundEvent.createVariableRangeEvent(
                new ResourceLocation("rvp_gadget", "launcher_" + kind + "_" + suffix));
        player.playSound(event, volume, pitch);
    }

    /** RVP_ClientHmdState 同款红外缩圈平滑：进度前段加速（eased = 1-(1-p)^2），缩放 1.1 → 0.5 每刻插值 0.45。 */
    private static void updateIrBracketScale(LauncherSeeker.Result result) {
        float progress = result.state() == null ? 0.0F : Mth.clamp(result.progress(), 0.0F, 1.0F);
        float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
        float target = 1.1F - (1.1F - 0.5F) * eased;
        irBracketScale += (target - irBracketScale) * 0.45F;
    }

    public static void onServerState(S2CLauncherState msg) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mounted(player) || msg.holderEntityId() != player.getId()) {
            return;
        }
        if (currentDefId == null || !Objects.equals(currentDefId, msg.definitionId())) {
            return;
        }
        // 状态包只作用于当前追踪的那一把发射器（槽位与实例一致）；不额外要求当刻选中槽相同。
        if (msg.slot() >= 0 && msg.slot() != currentSlot) {
            return;
        }
        long now = animationNow();
        loaded = msg.loaded();
        if (!loaded || msg.kind() == S2CLauncherState.Kind.MODE_CHANGED) JavelinLockSound.stop();
        if (msg.mode() != null && !msg.mode().isBlank() && currentSpec != null && currentSpec.mode(msg.mode()) != null) {
            mode = msg.mode();
        }
        switch (msg.kind()) {
            case RELOAD_START -> {
                int total = Math.max(1, msg.reloadTicks());
                int elapsed = Math.max(0, Math.min(total, msg.reloadElapsedTicks()));
                reloading = true;
                // 按服务端已进行刻数回拨起点，中途重连状态时动画与进度条从正确相位继续。
                reloadStartNanos = now - elapsed * 50_000_000L;
                reloadSoundPending = elapsed == 0 && currentSpec != null
                        && currentSpec.eventTime("reload_sound", 0.0) > 0.0;
                reloadTotalTicks = total;
                state = AnimState.RELOAD;
                stateStartNanos = reloadStartNanos;
                scopeActive = false;
                thermalOn = false;
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                if (player.isUsingItem()) {
                    player.stopUsingItem();
                }
            }
            case RELOAD_DONE -> {
                reloading = false;
                reloadSoundPending = false;
                loaded = true;
                if (state == AnimState.RELOAD) {
                    startState(AnimState.IDLE, now);
                }
            }
            case FIRE, HIP_FIRE -> {
                loaded = false;
                reloading = false;
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                lockedSoundPlayed = false;
                if (state != AnimState.RELOAD) {
                    // 腰射发射后保持肩下视角，右键可直接抬镜接续照射。
                    state = msg.kind() == S2CLauncherState.Kind.HIP_FIRE ? AnimState.HIP_FIRE : AnimState.FIRE;
                    stateStartNanos = now;
                }
            }
            case MODE_CHANGED -> {
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                lockedSoundPlayed = false;
            }
            case SYNC -> {
                // SYNC 表示服务端当前不在装填：清掉客户端可能残留的换弹状态，再按提示的装填态显示。
                reloading = false;
                reloadSoundPending = false;
                if (state == AnimState.RELOAD) {
                    startState(AnimState.IDLE, now);
                }
            }
        }
    }

    private static double elapsedSeconds(long startNanos, long now) {
        return (now - startNanos) / 1.0E9D;
    }

    private static double scopeReadySeconds() {
        return currentSpec == null ? 0.35D : currentSpec.eventTime("scope_ready", 0.35D);
    }

    private static double clipDuration(@Nullable ResourceLocation defId, String clipKey, double fallback) {
        if (defId == null) {
            return fallback;
        }
        LauncherSpec spec = LauncherSpecs.get(defId).orElse(null);
        EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(defId).orElse(null);
        if (spec == null || entry == null) {
            return fallback;
        }
        String name = clipNameFor(spec, entry, clipKey);
        BedrockAnimation animation = entry.animations().get(name);
        if (animation != null && animation.getSpecifiedEndTimeS() > 0.0F) {
            return animation.getSpecifiedEndTimeS();
        }
        return fallback;
    }

    private static String soundKind(@Nullable ResourceLocation defId) {
        return defId == null ? "" : defId.getPath();
    }

    // ---- accessors for renderer / overlay ----

    @Nullable
    public static ResourceLocation currentDefId() {
        return currentDefId;
    }

    @Nullable
    public static LauncherSpec currentSpec() {
        return currentSpec;
    }

    @Nullable
    public static ResourceLocation holsterDefId() {
        return holsterDefId;
    }

    @Nullable
    public static LauncherSpec holsterSpec() {
        return holsterSpec;
    }

    public static AnimState state() {
        return state;
    }

    public static boolean isAiming() {
        return currentSpec != null && (state == AnimState.AIM_IN || state == AnimState.FIRE);
    }

    public static boolean isScopeActive() {
        var player = Minecraft.getInstance().player;
        return scopeActive && currentSpec != null && player != null && !mounted(player)
                && Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    public static boolean thermalOn() {
        return thermalOn && currentSpec != null && currentSpec.thermalAvailable();
    }

    public static int zoomIndex() {
        return currentSpec == null ? 0 : Math.max(0, Math.min(zoomIndex, currentSpec.zoomLevels().size() - 1));
    }

    public static String mode() {
        return mode;
    }

    public static boolean loaded() {
        return loaded;
    }

    public static boolean reloading() {
        return reloading;
    }

    public static double reloadProgress() {
        if (!reloading || currentSpec == null) {
            return 0.0D;
        }
        return LauncherAnimationTime.reloadFraction(elapsedSeconds(reloadStartNanos, animationNow()), reloadTotalTicks);
    }

    public static LauncherSeeker.Result lockResult() {
        return lockResult;
    }

    public static double lockScreenX() {
        return lockScreenX;
    }

    public static double lockScreenY() {
        return lockScreenY;
    }

    public static boolean lockScreenValid() {
        return lockScreenValid;
    }

    public static double lockBoxX() {
        return lockBoxX;
    }

    public static double lockBoxY() {
        return lockBoxY;
    }

    public static boolean lockBoxValid() {
        return lockBoxValid;
    }

    static float lockProgress(float partialTick) {
        return lockResult.locked() ? 1.0F : Mth.lerp(partialTick, previousLockProgress, lockResult.progress());
    }

    static float irBracketScale(float partialTick) {
        return Mth.lerp(partialTick, previousIrScale, irBracketScale);
    }

    public static List<ContactMarker> contacts() {
        return contacts;
    }

    public static void setContacts(List<ContactMarker> markers) {
        contacts = markers == null || markers.isEmpty() ? List.of() : List.copyOf(markers);
    }

    public static void setLockScreen(double x, double y, double boxX, double boxY,
                                     boolean valid, boolean boxValid) {
        lockScreenX = x;
        lockScreenY = y;
        lockBoxX = boxX;
        lockBoxY = boxY;
        lockScreenValid = valid;
        lockBoxValid = boxValid && valid;
    }

    /**
     * 发射器热成像直接复用 LV 的热成像后处理管线（含 RVP 调色阶段）：
     * 开镜并开启热成像时激活 ThermalHandler，载具炮镜自身的热成像交给 LV 控制，两者互不抢占。
     * LV 的 LocalVehiclePlayer 每刻都会在非载具炮镜时关闭热成像，所以需在 tick 末尾与渲染前重复断言。
     */
    public static void syncThermal() {
        boolean want = isScopeActive() && thermalOn() && !RVP_ClientHitlState.isActive();
        if (want) {
            if (!ThermalHandler.isActive()) {
                ThermalHandler.setActive(true);
                thermalOwned = true;
            }
        } else {
            releaseThermal();
        }
    }

    public static void releaseThermal() {
        if (thermalOwned) {
            thermalOwned = false;
            // 载具炮镜或弹上视角已接管后，不能关闭其热成像。
            var lvp = LocalVehiclePlayer.instance;
            if (RVP_ClientHitlState.isActive() || (lvp != null && lvp.onVehicle()
                    && lvp.viewType == LocalVehiclePlayer.ViewType.SCOPE)) return;
            if (ThermalHandler.isActive()) {
                ThermalHandler.setActive(false);
            }
        }
    }

    /** 当前热成像是否由发射器开镜持有（用于绕开 LV 每刻关闭热成像导致的处理链重建）。 */
    static boolean ownsThermal() {
        return thermalOwned;
    }

    @Nullable
    public static BakedModelInstance animInstance(@Nullable ResourceLocation defId) {
        return Objects.equals(animDefId, defId) ? animInstance : null;
    }

    static float framePhase() {
        return framePhase;
    }

    public static String animClipKey() {
        return animClipKey;
    }

    public static double elapsedStateSeconds() {
        return elapsedSeconds(stateStartNanos, animationNow());
    }

    public static String formatDistance(double distance) {
        return String.format(Locale.ROOT, "%.1f", distance);
    }
}
