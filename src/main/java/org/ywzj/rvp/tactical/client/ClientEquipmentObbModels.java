package org.ywzj.rvp.tactical.client;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端持有的道具目录摘要（随数据包同步）：RVP 武器 ID → 结构模型 ID（F3+B 线框用），
 * 以及放置式定义 ID 集合（右键载具时判断是否发送 mesh 射线命中包用）。
 */
public final class ClientEquipmentObbModels {

    private static volatile Map<ResourceLocation, ResourceLocation> structureModelsByWeapon = Map.of();
    private static volatile Set<ResourceLocation> placeableDefinitions = Set.of();

    private ClientEquipmentObbModels() {}

    public static void publish(Map<ResourceLocation, ResourceLocation> mapping,
                               Set<ResourceLocation> placeables) {
        structureModelsByWeapon = Map.copyOf(mapping);
        placeableDefinitions = Set.copyOf(placeables);
    }

    public static Optional<ResourceLocation> structureModelFor(ResourceLocation weaponId) {
        return Optional.ofNullable(structureModelsByWeapon.get(weaponId));
    }

    public static boolean isPlaceable(ResourceLocation definitionId) {
        return placeableDefinitions.contains(definitionId);
    }
}
