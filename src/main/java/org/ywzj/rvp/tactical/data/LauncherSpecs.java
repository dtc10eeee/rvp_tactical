package org.ywzj.rvp.tactical.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 发射器配置的静态索引：服务端随目录发布更新，客户端随 S2C 目录摘要更新；道具物品据此判断是否走发射器入口。 */
public final class LauncherSpecs {

    private static volatile Map<ResourceLocation, LauncherSpec> specs = Map.of();

    private LauncherSpecs() {}

    public static void publish(Map<ResourceLocation, LauncherSpec> next) {
        specs = Collections.unmodifiableMap(new LinkedHashMap<>(next));
    }

    public static Map<ResourceLocation, LauncherSpec> all() {
        return specs;
    }

    public static Optional<LauncherSpec> get(ResourceLocation definitionId) {
        return definitionId == null ? Optional.empty() : Optional.ofNullable(specs.get(definitionId));
    }

    public static boolean isLauncher(ResourceLocation definitionId) {
        return definitionId != null && specs.containsKey(definitionId);
    }
}
