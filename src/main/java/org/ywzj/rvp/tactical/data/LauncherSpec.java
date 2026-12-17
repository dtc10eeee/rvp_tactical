package org.ywzj.rvp.tactical.data;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** 发射器（LAUNCHER 入口）玩法与表现配置；所有数值来自内容包 JSON，代码只按字段驱动。 */
public record LauncherSpec(
        List<FireMode> fireModes,
        String defaultMode,
        int magazineSize,
        int reloadTicks,
        int fireIntervalTicks,
        int prepareTicks,
        ResourceLocation ammoItem,
        List<Double> zoomLevels,
        int defaultZoomIndex,
        boolean thermalAvailable,
        boolean thermalDefaultOn,
        boolean lockRequired,
        List<String> lockTargets,
        Vec3 muzzleOffset,
        Backblast backblast,
        AnimationSpec animations,
        UiSpec ui) {

    /** 标枪：MCHR javelin.png 窗口裁片居中放大 + javelin2.png 状态小图标。 */
    public static final String LAYOUT_CLU = "clu";
    /** 毒刺：MCHR stinger.png 圆形镜片居中放大 + RVP 红外缩圈锁定。 */
    public static final String LAYOUT_SEEKER = "seeker";

    public LauncherSpec {
        fireModes = fireModes == null ? List.of() : List.copyOf(fireModes);
        zoomLevels = zoomLevels == null ? List.of(1.0D) : List.copyOf(zoomLevels);
        lockTargets = lockTargets == null ? List.of() : List.copyOf(lockTargets);
    }

    public record FireMode(String id, String nameKey, ResourceLocation weapon, double minRange) {
        public FireMode(String id, String nameKey, ResourceLocation weapon) {
            this(id, nameKey, weapon, 0.0D);
        }
    }

    public record Vec3(double x, double y, double z) {}

    public record Backblast(boolean enabled, double length, double damage, int particleCount) {}

    public record AnimationSpec(Map<String, String> clips, Map<String, Double> events) {
    }

    public record UiSpec(ScopeUi scope, @Nullable LockUi lock, Contacts contacts) {}

    public record ScopeUi(String layout, ResourceLocation dayTexture, @Nullable ResourceLocation overlayTexture) {}

    /** 开镜视场内的敌我目标标记（EODAS 风格）：友军空心圆、敌军菱形；range=0 关闭。 */
    public record Contacts(double range) {}

    public record LockUi(@Nullable Brackets brackets, @Nullable SeekerCircle seeker) {}

    /** 标枪四角锁定框：目标屏幕偏移夹在 [min,max]，随锁定进度从 max 收紧到目标屏幕包围盒。 */
    public record Brackets(double minHalfWidth, double minHalfHeight, double maxHalfWidth, double maxHalfHeight,
                           double cornerWidth, double cornerHeight, int lineWidth,
                           int color, int lockedColor, int blinkTicks, double crosshairFrom) {}

    /** 毒刺：RVP 红外弹导引头小圈，锁定进度中半径从 maxRadius 收缩到 progressRadius，锁定后显示 lockedRadius 红圈。 */
    public record SeekerCircle(double maxRadius, double progressRadius, double lockedRadius,
                               double thickness, int color, int lockedColor, int pulsePeriodTicks) {}

    public FireMode mode(String id) {
        for (FireMode mode : fireModes) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return null;
    }

    public FireMode defaultFireMode() {
        FireMode mode = mode(defaultMode);
        return mode != null ? mode : (fireModes.isEmpty() ? null : fireModes.get(0));
    }

    public FireMode nextFireMode(String currentId) {
        if (fireModes.isEmpty()) {
            return null;
        }
        for (int i = 0; i < fireModes.size(); i++) {
            if (fireModes.get(i).id().equals(currentId)) {
                return fireModes.get((i + 1) % fireModes.size());
            }
        }
        return defaultFireMode();
    }

    public String clip(String key, String fallback) {
        String value = animations == null ? null : animations.clips().get(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    public double eventTime(String key, double fallback) {
        Double value = animations == null ? null : animations.events().get(key);
        return value == null ? fallback : value;
    }

    /** 水平距离是否满足当前射击模式的最小射程（0 表示无限制）；MCHR FGM-148 平射模式 40 格规则。 */
    public static boolean meetsMinRange(@Nullable FireMode mode, double horizontalDistance) {
        return mode == null || mode.minRange() <= 0.0D || horizontalDistance >= mode.minRange();
    }
}
