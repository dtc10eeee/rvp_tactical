package org.ywzj.rvp.tactical.data;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** 联机客户端可用的非发射器道具元数据：随创造栏目录同步，用于物品提示读取 RVP 武器文件。 */
public final class EquipmentClientCatalog {

    public record Meta(ResourceLocation weaponId, boolean remoteDetonatable) {
    }

    private static volatile Map<ResourceLocation, Meta> metas = Map.of();

    private EquipmentClientCatalog() {}

    public static void publish(Map<ResourceLocation, Meta> next) {
        metas = next == null ? Map.of() : Map.copyOf(next);
    }

    @Nullable
    public static Meta meta(@Nullable ResourceLocation definitionId) {
        return definitionId == null ? null : metas.get(definitionId);
    }

    public static Map<ResourceLocation, Meta> all() {
        return metas;
    }

    public static void clear() {
        metas = Map.of();
    }
}
