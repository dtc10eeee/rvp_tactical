package org.ywzj.rvp.tactical.data;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** 创造栏可见道具定义 ID：服务端目录发布时更新，并通过网络包同步给联机客户端。 */
public final class EquipmentCreativeCatalog {

    private static volatile List<ResourceLocation> entries = List.of();

    private EquipmentCreativeCatalog() {}

    public static void publish(Collection<ResourceLocation> ids) {
        entries = ids == null ? List.of() : ids.stream()
                .distinct()
                .sorted(Comparator.comparing(ResourceLocation::toString))
                .toList();
    }

    public static List<ResourceLocation> entries() {
        return entries;
    }

    public static void clear() {
        entries = List.of();
    }

    public static List<ResourceLocation> visibleIds(EquipmentCatalog catalog) {
        return catalog.definitions().values().stream()
                .filter(definition -> !definition.hidden())
                .map(EquipmentDefinition::id)
                .sorted(Comparator.comparing(ResourceLocation::toString))
                .toList();
    }
}
