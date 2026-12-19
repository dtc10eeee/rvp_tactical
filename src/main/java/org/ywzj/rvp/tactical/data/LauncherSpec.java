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
        HipFire hipFire,
        Vec3 muzzleOffset,
        Backblast backblast,
        AnimationSpec animations,
        UiSpec ui,
        boolean requireScope,
        double moveSpeedFactor) {

    /** 标枪：MCHR javelin.png 窗口裁片居中放大 + javelin2.png 状态小图标。 */
    public static final String LAYOUT_CLU = "clu";
    /** 毒刺：MCHR stinger.png 圆形镜片居中放大 + RVP 红外缩圈锁定。 */
    public static final String LAYOUT_SEEKER = "seeker";

    /** 2048×512 横幅，正中 512×512 是独立的圆形瞄具。 */
    public static final String LAYOUT_OPTIC = "optic";

    /** 使用模型标尺的机瞄，不加载镜片。 */
    public static final String LAYOUT_IRON = "iron";

    public boolean ironSight() {
        return ui != null && LAYOUT_IRON.equals(ui.scope().layout());
    }

    public LauncherSpec {
        fireModes = fireModes == null ? List.of() : List.copyOf(fireModes);
        zoomLevels = zoomLevels == null ? List.of(1.0D) : List.copyOf(zoomLevels);
        lockTargets = lockTargets == null ? List.of() : List.copyOf(lockTargets);
    }

    /** laserDesignator 只为此模式发布玩家瞄准信号，是否需要锁定由 lock.required 决定。 */
    public record FireMode(String id, String nameKey, ResourceLocation weapon, double minRange,
                           boolean laserDesignator, boolean commandGuidance) {
        /** 兼容原有数据包与外部调用者。指令制导单独记录，不对外发布激光点。 */
        public FireMode(String id, String nameKey, ResourceLocation weapon, double minRange, boolean laserDesignator) {
            this(id, nameKey, weapon, minRange, laserDesignator, false);
        }

        public FireMode(String id, String nameKey, ResourceLocation weapon, double minRange) {
            this(id, nameKey, weapon, minRange, false);
        }

        public FireMode(String id, String nameKey, ResourceLocation weapon) {
            this(id, nameKey, weapon, 0.0D);
        }
    }

    /** 腰射角度（度）。静止基础值与水平移动、腾空两项额外惩罚独立叠加。 */
    public record HipFire(double base, double movement, double airborne) {
        /** 默认散布，服务端与 HUD 共用配置。 */
        public static final HipFire DEFAULT = new HipFire(3.2, 3.6, 5.5);
        /** 水平速度按格/刻计算，普通步行已接近最大移动惩罚。 */
        public double spread(double speed, boolean grounded) {
            return base + movement * Math.min(1, Math.max(0, speed / 0.22)) + (grounded ? 0 : airborne);
        }
        /** 投影到当前竖直视角，十字的内沿代表散布外缘。 */
        public double radius(double degrees, double fov, double height) {
            return height * 0.5 * Math.tan(Math.toRadians(degrees)) / Math.tan(Math.toRadians(fov * 0.5));
        }
    }

    public record Vec3(double x, double y, double z) {}

    public record Backblast(boolean enabled, double length, double damage, int particleCount) {}

    public record AnimationSpec(Map<String, String> clips, Map<String, Double> events) {
    }

    public record UiSpec(ScopeUi scope, @Nullable LockUi lock, Contacts contacts) {}

    public record ScopeUi(String layout, @Nullable ResourceLocation dayTexture, @Nullable ResourceLocation overlayTexture) {}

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

    /** 服务端按开镜就绪事件换算的最低瞄准刻数；未配置事件时回退准备刻数。 */
    public int scopeReadyTicks() {
        double seconds = eventTime("scope_ready", prepareTicks / 20.0D);
        int ticks = (int) Math.ceil(seconds * 20.0D - 1.0E-6D);
        return Math.max(1, Math.max(prepareTicks, ticks));
    }

    /** 水平距离是否满足当前射击模式的最小射程（0 表示无限制）；MCHR FGM-148 平射模式 40 格规则。 */
    public static boolean meetsMinRange(@Nullable FireMode mode, double horizontalDistance) {
        return mode == null || mode.minRange() <= 0.0D || horizontalDistance >= mode.minRange();
    }
}
