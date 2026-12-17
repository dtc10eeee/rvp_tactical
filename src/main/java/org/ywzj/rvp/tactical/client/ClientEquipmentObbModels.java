package org.ywzj.rvp.tactical.client;

import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 客户端持有的 RVP 武器 ID → 道具结构模型 ID 映射（随数据包同步），仅用于 F3+B 调试线框。 */
public final class ClientEquipmentObbModels {

    private static volatile Map<ResourceLocation, ResourceLocation> structureModelsByWeapon = Map.of();

    private ClientEquipmentObbModels() {}

    public static void publish(Map<ResourceLocation, ResourceLocation> mapping) {
        structureModelsByWeapon = Map.copyOf(mapping);
    }

    public static Optional<ResourceLocation> structureModelFor(ResourceLocation weaponId) {
        return Optional.ofNullable(structureModelsByWeapon.get(weaponId));
    }
}
