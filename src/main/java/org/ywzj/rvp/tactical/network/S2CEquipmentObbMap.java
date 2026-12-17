package org.ywzj.rvp.tactical.network;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientEquipmentObbModels;

/** 服务端向客户端同步“RVP 武器 ID → 道具结构模型 ID”，供 F3+B 调试线框按实体武器查 OBB。 */
public final class S2CEquipmentObbMap {

    private final Map<ResourceLocation, ResourceLocation> structureModelsByWeapon;

    public S2CEquipmentObbMap(Map<ResourceLocation, ResourceLocation> structureModelsByWeapon) {
        this.structureModelsByWeapon = structureModelsByWeapon;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(structureModelsByWeapon.size());
        for (Map.Entry<ResourceLocation, ResourceLocation> entry : structureModelsByWeapon.entrySet()) {
            buf.writeResourceLocation(entry.getKey());
            buf.writeResourceLocation(entry.getValue());
        }
    }

    public static S2CEquipmentObbMap decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<ResourceLocation, ResourceLocation> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            map.put(buf.readResourceLocation(), buf.readResourceLocation());
        }
        return new S2CEquipmentObbMap(map);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientEquipmentObbModels.publish(structureModelsByWeapon)));
        context.setPacketHandled(true);
    }
}
