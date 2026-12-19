package org.ywzj.rvp.tactical.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientCreativeTabRefresh;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog;

/** 服务端同步创造栏可见的道具定义 ID，联机客户端据此在创造栏生成发射器与设备预览栈。 */
public record S2CEquipmentTab(List<ResourceLocation> definitionIds) {

    public S2CEquipmentTab {
        definitionIds = List.copyOf(definitionIds);
    }

    public static S2CEquipmentTab fromCatalog(EquipmentCatalog catalog) {
        return new S2CEquipmentTab(EquipmentCreativeCatalog.visibleIds(catalog));
    }

    public static void encode(S2CEquipmentTab message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.definitionIds().size());
        for (ResourceLocation id : message.definitionIds()) {
            buf.writeResourceLocation(id);
        }
    }

    public static S2CEquipmentTab decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<ResourceLocation> ids = new ArrayList<>(Math.min(Math.max(size, 0), 256));
        for (int i = 0; i < size; i++) {
            ids.add(buf.readResourceLocation());
        }
        return new S2CEquipmentTab(ids);
    }

    public static void handle(S2CEquipmentTab message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            EquipmentCreativeCatalog.publish(message.definitionIds());
            ClientCreativeTabRefresh.request();
        }));
        context.get().setPacketHandled(true);
    }
}
