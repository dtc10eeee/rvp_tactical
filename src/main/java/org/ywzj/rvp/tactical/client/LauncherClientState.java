package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.maydaymemory.mae.basic.Pose;
import com.maydaymemory.mae.control.runner.AnimationContext;
import com.maydaymemory.mae.control.runner.AnimationRunner;
import com.maydaymemory.mae.control.runner.LoopingState;
import com.maydaymemory.mae.control.runner.PauseState;
import com.maydaymemory.mae.control.runner.PlayingState;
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
        IDLE, EQUIP, AIM_IN, AIM_OUT, FIRE, RELOAD, HOLSTER
    }

    private static ResourceLocation currentDefId;
    private static LauncherSpec currentSpec;
    private static String mode = "";
    private static boolean loaded = true;
    private static boolean reloading;
    private static long reloadStartNanos;
    private static int reloadTotalTicks;
    private static AnimState state = AnimState.IDLE;
    private static long stateStartNanos;
    private static ResourceLocation holsterDefId;
    private static LauncherSpec holsterSpec;
    private static int zoomIndex;
    private static boolean thermalOn;
    private static boolean scopeActive;

    private static ResourceLocation animDefId;
    private static BakedModelInstance animInstance;
    private static AnimationRunner animRunner;
    private static String animClipKey = "";
    private static boolean wasAttackDown;
    private static long lastFireRequestNanos;

    private static LauncherSeeker.LockState lockState;
    private static LauncherSeeker.Result lockResult = LauncherSeeker.Result.NONE;
    private static boolean lockedSoundPlayed;
    private static long nextSearchSoundNanos;

    private static double lockScreenX = -1.0D;
    private static double lockScreenY = -1.0D;
    private static double lockBoxX = -1.0D;
    private static double lockBoxY = -1.0D;
    private static boolean lockScreenValid;
    private static boolean lockBoxValid;
    private static boolean thermalOwned;
    private static float irBracketScale = 1.1F;
    private static List<ContactMarker> contacts = List.of();

    /** 开镜视场内敌我目标屏幕坐标（友军/敌军），由渲染事件每帧投影写入。 */
    public record ContactMarker(double x, double y, boolean friendly) {}

    private LauncherClientState() {}

    public static void onCatalogUpdated() {
    }

    public static void reset() {
        releaseThermal();
        currentDefId = null;
        currentSpec = null;
        mode = "";
        loaded = true;
        reloading = false;
        state = AnimState.IDLE;
        holsterDefId = null;
        holsterSpec = null;
        zoomIndex = 0;
        thermalOn = false;
        scopeActive = false;
        animDefId = null;
        animInstance = null;
        animRunner = null;
        animClipKey = "";
        lockState = null;
        lockResult = LauncherSeeker.Result.NONE;
        lockScreenValid = false;
        lockBoxValid = false;
        irBracketScale = 1.1F;
        contacts = List.of();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        long now = System.nanoTime();
        ItemStack mainStack = player.getMainHandItem();
        ResourceLocation heldDef = mainStack.getItem() instanceof EquipmentItem
                ? EquipmentStackData.readDefinitionId(mainStack).orElse(null) : null;
        LauncherSpec heldSpec = heldDef == null ? null : LauncherSpecs.get(heldDef).orElse(null);
        if (heldSpec == null) {
            heldDef = null;
        }

        if (!Objects.equals(heldDef, currentDefId)) {
            if (currentDefId != null && currentSpec != null && heldDef == null) {
                holsterDefId = currentDefId;
                holsterSpec = currentSpec;
                state = AnimState.HOLSTER;
                stateStartNanos = now;
            }
            currentDefId = heldDef;
            currentSpec = heldSpec;
            lockState = null;
            lockResult = LauncherSeeker.Result.NONE;
            lockedSoundPlayed = false;
            scopeActive = false;
            thermalOn = false;
            reloading = false;
            if (heldSpec != null && mainStack.getItem() instanceof EquipmentItem) {
                mode = LauncherStackData.getMode(mainStack, heldSpec);
                loaded = LauncherStackData.isLoaded(mainStack);
                zoomIndex = Math.max(0, Math.min(heldSpec.defaultZoomIndex(), heldSpec.zoomLevels().size() - 1));
                state = AnimState.EQUIP;
                stateStartNanos = now;
                resetAnimator(heldDef);
            } else {
                mode = "";
                loaded = true;
                resetAnimator(null);
            }
        }

        boolean using = player.isUsingItem() && player.getUseItem() == mainStack && currentSpec != null;
        if (currentSpec != null) {
            mode = mode == null || currentSpec.mode(mode) == null ? LauncherStackData.getMode(mainStack, currentSpec) : mode;
            if (state == AnimState.HOLSTER) {
                if (elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "holster", 0.35D)) {
                    state = AnimState.IDLE;
                }
                scopeActive = false;
            } else if (reloading) {
                state = AnimState.RELOAD;
                scopeActive = false;
            } else if (using) {
                if (state == AnimState.IDLE || state == AnimState.EQUIP || state == AnimState.AIM_OUT) {
                    startState(AnimState.AIM_IN, now);
                }
                if (state == AnimState.AIM_IN) {
                    boolean wasActive = scopeActive;
                    scopeActive = elapsedSeconds(stateStartNanos, now) >= scopeReadySeconds();
                    if (scopeActive && !wasActive && currentSpec.thermalAvailable() && currentSpec.thermalDefaultOn()) {
                        thermalOn = true;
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
                } else if (state == AnimState.EQUIP
                        && elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "equip", 0.4D)) {
                    state = AnimState.IDLE;
                } else if (state == AnimState.AIM_OUT
                        && elapsedSeconds(stateStartNanos, now) >= clipDuration(currentDefId, "aim_out", 0.35D)) {
                    state = AnimState.IDLE;
                }
            }
        } else if (state == AnimState.HOLSTER && holsterDefId != null) {
            if (elapsedSeconds(stateStartNanos, now) >= clipDuration(holsterDefId, "holster", 0.35D)) {
                holsterDefId = null;
                holsterSpec = null;
                state = AnimState.IDLE;
            }
        }

        updateAnimator(mc, now, mainStack, player);
        handleInput(mc, player, using, now);
        updateLock(mc, player, using);
        syncThermal();
    }

    private static void startState(AnimState next, long now) {
        state = next;
        stateStartNanos = now;
    }

    private static void resetAnimator(@Nullable ResourceLocation defId) {
        animDefId = defId;
        animClipKey = "";
        animRunner = null;
        animInstance = defId == null ? null : EquipmentClientDisplays.newBakedInstance(defId);
    }

    private static void updateAnimator(Minecraft mc, long now, ItemStack mainStack, LocalPlayer player) {
        ResourceLocation defId = state == AnimState.HOLSTER ? holsterDefId : currentDefId;
        LauncherSpec spec = state == AnimState.HOLSTER ? holsterSpec : currentSpec;
        if (defId == null || spec == null) {
            return;
        }
        if (!Objects.equals(animDefId, defId) || animInstance == null) {
            resetAnimator(defId);
        }
        EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(defId).orElse(null);
        if (entry == null || animInstance == null) {
            return;
        }
        String clipKey = clipKeyFor(state);
        String clipName = clipNameFor(spec, entry, clipKey);
        if (!Objects.equals(animClipKey, clipKey) || animRunner == null) {
            animClipKey = clipKey;
            BedrockAnimation animation = entry.animations().get(clipName);
            if (animation != null) {
                animRunner = new AnimationRunner(animation, new AnimationContext(animation.getSpecifiedEndTimeS()));
                animRunner.setState("idle".equals(clipKey)
                        ? new LoopingState(System::nanoTime)
                        : new PlayingState(System::nanoTime, PauseState::new));
            } else {
                animRunner = null;
            }
        }
        if (animRunner != null) {
            animRunner.tick();
            try {
                Pose pose = PoseBlenders.BLENDER.blend(animInstance.getBindPose(), animRunner.evaluate());
                animInstance.applyPose(pose);
            } catch (RuntimeException ignored) {
            }
        } else {
            animInstance.applyPose(animInstance.getBindPose());
        }
        updateMissileVisibility(spec, now);
    }

    private static void updateMissileVisibility(LauncherSpec spec, long now) {
        if (animInstance == null) {
            return;
        }
        int index = animInstance.getIndex("missile");
        if (index < 0) {
            return;
        }
        BoneState bone = animInstance.getBone(index);
        if (bone == null) {
            return;
        }
        boolean show;
        if (reloading) {
            double elapsed = (now - reloadStartNanos) / 1.0E9D;
            show = elapsed >= spec.eventTime("reload_insert", 1.5D);
        } else if (state == AnimState.FIRE) {
            show = elapsedSeconds(stateStartNanos, now) < spec.eventTime("launch", 0.05D);
        } else {
            show = loaded;
        }
        bone.visible = show;
    }

    private static String clipKeyFor(AnimState animState) {
        return switch (animState) {
            case IDLE -> "idle";
            case EQUIP -> "equip";
            case AIM_IN -> "aim_in";
            case AIM_OUT -> "aim_out";
            case FIRE -> "fire";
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

    private static void handleInput(Minecraft mc, LocalPlayer player, boolean using, long now) {
        boolean holdingLauncher = currentSpec != null;
        if (!holdingLauncher && state != AnimState.HOLSTER) {
            wasAttackDown = mc.options.keyAttack.isDown();
            return;
        }
        boolean attackDown = mc.options.keyAttack.isDown() && mc.screen == null;
        boolean attackPressed = attackDown && !wasAttackDown;
        wasAttackDown = attackDown;
        if (state == AnimState.HOLSTER || currentSpec == null) {
            return;
        }
        if (scopeActive) {
            while (LauncherKeyMappings.ZOOM.consumeClick()) {
                zoomIndex = (zoomIndex + 1) % currentSpec.zoomLevels().size();
            }
            while (LauncherKeyMappings.THERMAL.consumeClick()) {
                if (currentSpec.thermalAvailable()) {
                    thermalOn = !thermalOn;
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
        if (fireMode == null) {
            return;
        }
        RVPEquipmentAdapter.ResolvedWeapon weapon = RVPEquipmentAdapter.resolveWeapon(fireMode.weapon()).orElse(null);
        if (weapon == null) {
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
        long now = System.nanoTime();
        String kind = soundKind(currentDefId);
        if (result.state() != null && !result.locked() && now >= nextSearchSoundNanos) {
            nextSearchSoundNanos = now + 500_000_000L;
            playUiSound(player, kind, "locking", 0.35F, 1.0F + result.progress() * 0.5F);
        }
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
        if (player == null || msg.holderEntityId() != player.getId()) {
            return;
        }
        if (currentDefId == null || !Objects.equals(currentDefId, msg.definitionId())) {
            return;
        }
        long now = System.nanoTime();
        loaded = msg.loaded();
        if (msg.mode() != null && !msg.mode().isBlank() && currentSpec != null && currentSpec.mode(msg.mode()) != null) {
            mode = msg.mode();
        }
        switch (msg.kind()) {
            case RELOAD_START -> {
                reloading = true;
                reloadStartNanos = now;
                reloadTotalTicks = Math.max(1, msg.reloadTicks());
                state = AnimState.RELOAD;
                stateStartNanos = now;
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
                loaded = true;
                if (state == AnimState.RELOAD) {
                    state = AnimState.IDLE;
                }
            }
            case FIRE -> {
                loaded = false;
                reloading = false;
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                lockedSoundPlayed = false;
                if (state != AnimState.RELOAD) {
                    state = AnimState.FIRE;
                    stateStartNanos = now;
                }
            }
            case MODE_CHANGED -> {
                lockState = null;
                lockResult = LauncherSeeker.Result.NONE;
                lockedSoundPlayed = false;
            }
            case SYNC -> {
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
        String path = defId == null ? "" : defId.getPath();
        return path.contains("javelin") ? "javelin" : "fim92";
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
        return scopeActive && currentSpec != null;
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
        double elapsed = (System.nanoTime() - reloadStartNanos) / 1.0E9D;
        double total = Math.max(0.05D, reloadTotalTicks / 20.0D);
        return Math.max(0.0D, Math.min(1.0D, elapsed / total));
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

    public static float irBracketScale() {
        return irBracketScale;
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
        if (currentSpec == null) {
            releaseThermal();
            return;
        }
        if (RVP_ClientHitlState.isActive()) {
            return;
        }
        LocalVehiclePlayer lvp = LocalVehiclePlayer.instance;
        if (lvp != null && lvp.onVehicle() && lvp.viewType == LocalVehiclePlayer.ViewType.SCOPE) {
            thermalOwned = false;
            return;
        }
        boolean want = scopeActive && thermalOn() && currentSpec.thermalAvailable();
        if (want) {
            if (!ThermalHandler.isActive()) {
                ThermalHandler.setActive(true);
            }
            thermalOwned = true;
        } else {
            releaseThermal();
        }
    }

    public static void releaseThermal() {
        if (thermalOwned) {
            thermalOwned = false;
            if (ThermalHandler.isActive()) {
                ThermalHandler.setActive(false);
            }
        }
    }

    @Nullable
    public static BakedModelInstance animInstance(@Nullable ResourceLocation defId) {
        return Objects.equals(animDefId, defId) ? animInstance : null;
    }

    public static String animClipKey() {
        return animClipKey;
    }

    public static double elapsedStateSeconds() {
        return elapsedSeconds(stateStartNanos, System.nanoTime());
    }

    public static String formatDistance(double distance) {
        return String.format(Locale.ROOT, "%.1f", distance);
    }
}
