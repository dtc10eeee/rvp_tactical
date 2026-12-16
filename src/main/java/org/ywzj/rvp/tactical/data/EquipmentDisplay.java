package org.ywzj.rvp.tactical.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 同 ID 的客户端显示定义（手持、物品栏、掉落物与后续自管部署实体共用）。
 *
 * @param model         相对 Bedrock 根目录、不含 {@code .json} 的模型 ID
 * @param texture       贴图 ID，保留 {@code textures/} 与 {@code .png}
 * @param icon          可选物品栏图标贴图 ID（2D 图标，保留 {@code textures/} 与 {@code .png}）
 * @param animations    可选动画 ID，不含 {@code .json}
 * @param transforms    展示上下文 → 局部变换，缺省为每个上下文单位变换
 * @param deploySound   可选部署提示音事件 ID
 * @param recoverSound  可选回收提示音事件 ID
 */
public record EquipmentDisplay(
        ResourceLocation model,
        ResourceLocation texture,
        @Nullable ResourceLocation icon,
        @Nullable ResourceLocation animations,
        Map<String, Transform> transforms,
        @Nullable ResourceLocation deploySound,
        @Nullable ResourceLocation recoverSound) {

    public static final int SCHEMA_VERSION = 1;
    public static final String TYPE = "rvp_tactical:equipment";
    public static final String BEDROCK_BACKEND = "rvp";

    public EquipmentDisplay {
        transforms = transforms == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(transforms));
    }

    /** 一个展示上下文的局部变换：平移（方块）、旋转（XYZ 度）、缩放（三轴正数），均可省略。 */
    public record Transform(
            @Nullable Vector3 translation,
            @Nullable Vector3 rotation,
            @Nullable Vector3 scale) {
    }

    public record Vector3(double x, double y, double z) {
    }
}
