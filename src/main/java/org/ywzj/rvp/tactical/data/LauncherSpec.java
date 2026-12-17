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

    public LauncherSpec {
        fireModes = fireModes == null ? List.of() : List.copyOf(fireModes);
        zoomLevels = zoomLevels == null ? List.of(1.0D) : List.copyOf(zoomLevels);
        lockTargets = lockTargets == null ? List.of() : List.copyOf(lockTargets);
    }

    public record FireMode(String id, String nameKey, ResourceLocation weapon) {}

    public record Vec3(double x, double y, double z) {}

    public record Backblast(boolean enabled, double length, double damage, int particleCount) {}

    public record AnimationSpec(Map<String, String> clips, Map<String, Double> events) {
    }

    public record UiSpec(ScopeUi scope, LockUi lock) {}

    public record ScopeUi(ResourceLocation dayTexture, @Nullable ResourceLocation thermalTexture) {}

    public record LockUi(@Nullable Brackets brackets, @Nullable Bar bar, @Nullable DistanceText distance,
                         List<Frame> frames) {
        public LockUi {
            frames = frames == null ? List.of() : List.copyOf(frames);
        }
    }

    public record Brackets(double minHalfWidth, double minHalfHeight, double maxHalfWidth, double maxHalfHeight,
                           double cornerWidth, double cornerHeight, int lineWidth,
                           int color, int lockedColor, int blinkTicks,
                           double crosshairFrom, double showFrom) {}

    public record Bar(int width, int height, int offsetX, int offsetY, int backgroundColor, int fillColor) {}

    public record DistanceText(String format, int offsetX, int offsetY, int color) {}

    public record Frame(double until, ResourceLocation texture, double size) {}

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
}
