package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

/** 客户端当前一代道具显示定义、已烘焙 Bedrock 模型与动画（按定义 ID 索引），供物品与实体渲染读取。 */
public final class EquipmentClientDisplays {

    /** 一份显示定义、烘焙后的 3D 模型与动画表；模型烘焙失败或缺失时为 null（回退 2D 图标）。 */
    public record ClientEntry(EquipmentDisplay display, @Nullable VehicleBedrockModel model,
                              Map<String, BedrockAnimation> animations) {
        public ClientEntry {
            animations = animations == null ? Map.of() : Collections.unmodifiableMap(animations);
        }
    }

    private static volatile Map<ResourceLocation, ClientEntry> entries = Map.of();
    /** 实体/静态挂点渲染每帧复用同一显示模型实例，重载时整体清空。 */
    private static final Map<ResourceLocation, BakedModelInstance> bakedInstances = new ConcurrentHashMap<>();

    private EquipmentClientDisplays() {}

    public static void publish(Map<ResourceLocation, EquipmentDisplay> displays,
                               Map<ResourceLocation, VehicleBedrockModel> models) {
        publish(displays, models, Map.of());
    }

    public static void publish(Map<ResourceLocation, EquipmentDisplay> displays,
                               Map<ResourceLocation, VehicleBedrockModel> models,
                               Map<ResourceLocation, Map<String, BedrockAnimation>> animations) {
        Map<ResourceLocation, ClientEntry> next = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, EquipmentDisplay> entry : displays.entrySet()) {
            ResourceLocation id = entry.getKey();
            next.put(id, new ClientEntry(entry.getValue(), models.get(entry.getValue().model()),
                    animations.getOrDefault(id, Map.of())));
        }
        entries = Collections.unmodifiableMap(next);
        bakedInstances.clear();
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

    /** 按定义 ID 取可复用的烘焙模型实例；模型缺失时返回 null。 */
    @Nullable
    public static BakedModelInstance bakedInstance(ResourceLocation definitionId) {
        ClientEntry entry = entries.get(definitionId);
        if (entry == null || entry.model() == null) {
            return null;
        }
        return bakedInstances.computeIfAbsent(definitionId, ignored -> entry.model().createBakedInstance());
    }

    /** 新建独立烘焙实例（动画姿态会改写实例，不能与静态渲染共用）。 */
    @Nullable
    public static BakedModelInstance newBakedInstance(ResourceLocation definitionId) {
        ClientEntry entry = entries.get(definitionId);
        if (entry == null || entry.model() == null) {
            return null;
        }
        return entry.model().createBakedInstance();
    }
}
