package org.ywzj.rvp.tactical.client;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

/** 客户端当前一代道具显示定义与已烘焙 Bedrock 模型（按定义 ID 索引），供物品渲染读取。 */
public final class EquipmentClientDisplays {

    /** 一份显示定义及其烘焙后的 3D 模型；模型烘焙失败或缺失时为 null（回退 2D 图标）。 */
    public record ClientEntry(EquipmentDisplay display, @Nullable VehicleBedrockModel model) {
    }

    private static volatile Map<ResourceLocation, ClientEntry> entries = Map.of();

    private EquipmentClientDisplays() {}

    public static void publish(Map<ResourceLocation, EquipmentDisplay> displays,
                               Map<ResourceLocation, VehicleBedrockModel> models) {
        Map<ResourceLocation, ClientEntry> next = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, EquipmentDisplay> entry : displays.entrySet()) {
            next.put(entry.getKey(), new ClientEntry(entry.getValue(), models.get(entry.getValue().model())));
        }
        entries = Collections.unmodifiableMap(next);
    }

    public static Map<ResourceLocation, ClientEntry> all() {
        return entries;
    }

    public static Optional<ClientEntry> entry(ResourceLocation definitionId) {
        return Optional.ofNullable(entries.get(definitionId));
    }

    public static Optional<ClientEntry> entry(ItemStack stack) {
        return EquipmentStackData.readDefinitionId(stack).flatMap(EquipmentClientDisplays::entry);
    }
}
