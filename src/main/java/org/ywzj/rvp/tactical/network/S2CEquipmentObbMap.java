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
 * 服务端向客户端同步：RVP 武器 ID → 道具结构模型 ID（供 F3+B 调试线框），
 * 以及当前目录中的放置式（PLACEABLE）定义 ID 集合（客户端右键载具时据此决定是否走 mesh 射线取点流程）。
 */
public final class S2CEquipmentObbMap {

    private final Map<ResourceLocation, ResourceLocation> structureModelsByWeapon;
    private final Set<ResourceLocation> placeableDefinitions;

    public S2CEquipmentObbMap(Map<ResourceLocation, ResourceLocation> structureModelsByWeapon,
                              Set<ResourceLocation> placeableDefinitions) {
        this.structureModelsByWeapon = structureModelsByWeapon;
        this.placeableDefinitions = placeableDefinitions;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(structureModelsByWeapon.size());
        for (Map.Entry<ResourceLocation, ResourceLocation> entry : structureModelsByWeapon.entrySet()) {
            buf.writeResourceLocation(entry.getKey());
            buf.writeResourceLocation(entry.getValue());
        }
        buf.writeVarInt(placeableDefinitions.size());
        for (ResourceLocation definitionId : placeableDefinitions) {
            buf.writeResourceLocation(definitionId);
        }
    }

    public static S2CEquipmentObbMap decode(FriendlyByteBuf buf) {
        int weaponMapSize = buf.readVarInt();
        Map<ResourceLocation, ResourceLocation> map = new LinkedHashMap<>();
        for (int i = 0; i < weaponMapSize; i++) {
            map.put(buf.readResourceLocation(), buf.readResourceLocation());
        }
        int placeableSize = buf.readVarInt();
        Set<ResourceLocation> placeables = new LinkedHashSet<>();
        for (int i = 0; i < placeableSize; i++) {
            placeables.add(buf.readResourceLocation());
        }
        return new S2CEquipmentObbMap(map, placeables);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientEquipmentObbModels.publish(structureModelsByWeapon, placeableDefinitions)));
        context.setPacketHandled(true);
    }
}
