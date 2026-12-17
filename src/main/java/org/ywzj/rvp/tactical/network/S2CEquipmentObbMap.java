package org.ywzj.rvp.tactical.network;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientEquipmentObbModels;

/**
 * 服务端向客户端同步道具目录摘要：
 * 1. RVP 武器 ID → 结构模型 ID（F3+B 调试线框）；
 * 2. 放置式（PLACEABLE）定义 ID 集合（右键载具时据此决定是否发 mesh 射线命中包）；
 * 3. RVP 武器 ID → 道具定义 ID（客户端实体渲染器按武器查道具模型）。
 */
public final class S2CEquipmentObbMap {

    private final Map<ResourceLocation, ResourceLocation> structureModelsByWeapon;
    private final Set<ResourceLocation> placeableDefinitions;
    private final Map<ResourceLocation, ResourceLocation> definitionsByWeapon;

    public S2CEquipmentObbMap(Map<ResourceLocation, ResourceLocation> structureModelsByWeapon,
                              Set<ResourceLocation> placeableDefinitions,
                              Map<ResourceLocation, ResourceLocation> definitionsByWeapon) {
        this.structureModelsByWeapon = structureModelsByWeapon;
        this.placeableDefinitions = placeableDefinitions;
        this.definitionsByWeapon = definitionsByWeapon;
    }

    public void encode(FriendlyByteBuf buf) {
        writeMap(buf, structureModelsByWeapon);
        buf.writeVarInt(placeableDefinitions.size());
        for (ResourceLocation definitionId : placeableDefinitions) {
            buf.writeResourceLocation(definitionId);
        }
        writeMap(buf, definitionsByWeapon);
    }

    public static S2CEquipmentObbMap decode(FriendlyByteBuf buf) {
        Map<ResourceLocation, ResourceLocation> structureModelsByWeapon = readMap(buf);
        int placeableSize = buf.readVarInt();
        Set<ResourceLocation> placeables = new LinkedHashSet<>();
        for (int i = 0; i < placeableSize; i++) {
            placeables.add(buf.readResourceLocation());
        }
        Map<ResourceLocation, ResourceLocation> definitionsByWeapon = readMap(buf);
        return new S2CEquipmentObbMap(structureModelsByWeapon, placeables, definitionsByWeapon);
    }

    private static void writeMap(FriendlyByteBuf buf, Map<ResourceLocation, ResourceLocation> map) {
        buf.writeVarInt(map.size());
        for (Map.Entry<ResourceLocation, ResourceLocation> entry : map.entrySet()) {
            buf.writeResourceLocation(entry.getKey());
            buf.writeResourceLocation(entry.getValue());
        }
    }

    private static Map<ResourceLocation, ResourceLocation> readMap(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<ResourceLocation, ResourceLocation> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            map.put(buf.readResourceLocation(), buf.readResourceLocation());
        }
        return map;
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientEquipmentObbModels.publish(
                        structureModelsByWeapon, placeableDefinitions, definitionsByWeapon)));
        context.setPacketHandled(true);
    }
}
