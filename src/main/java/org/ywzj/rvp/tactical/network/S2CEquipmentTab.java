package org.ywzj.rvp.tactical.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientCreativeTabRefresh;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentClientCatalog;
import org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.server.ServerWeaponTraits;

/** 服务端同步创造栏可见的道具定义 ID 与非发射器道具的武器元数据，供联机客户端构建创造栏与物品提示。 */
public record S2CEquipmentTab(List<ResourceLocation> definitionIds,
                              Map<ResourceLocation, EquipmentClientCatalog.Meta> tooltips) {

    public S2CEquipmentTab {
        definitionIds = List.copyOf(definitionIds);
        tooltips = Map.copyOf(tooltips);
    }

    /** 兼容旧调用与测试：仅同步定义 ID。 */
    public S2CEquipmentTab(List<ResourceLocation> definitionIds) {
        this(definitionIds, Map.of());
    }

    public static S2CEquipmentTab fromCatalog(EquipmentCatalog catalog) {
        Map<ResourceLocation, EquipmentClientCatalog.Meta> tooltips = new LinkedHashMap<>();
        for (EquipmentDefinition definition : catalog.definitions().values()) {
            if (definition.launcher() == null && definition.rvpWeapon() != null) {
                tooltips.put(definition.id(), new EquipmentClientCatalog.Meta(definition.rvpWeapon(),
                        ServerWeaponTraits.of(definition.rvpWeapon()).remoteDetonatable()));
            }
        }
        return new S2CEquipmentTab(EquipmentCreativeCatalog.visibleIds(catalog), tooltips);
    }

    public static void encode(S2CEquipmentTab message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.definitionIds().size());
        for (ResourceLocation id : message.definitionIds()) {
            buf.writeResourceLocation(id);
        }
        buf.writeVarInt(message.tooltips().size());
        for (Map.Entry<ResourceLocation, EquipmentClientCatalog.Meta> entry : message.tooltips().entrySet()) {
            buf.writeResourceLocation(entry.getKey());
            buf.writeResourceLocation(entry.getValue().weaponId());
            buf.writeBoolean(entry.getValue().remoteDetonatable());
        }
    }

    public static S2CEquipmentTab decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<ResourceLocation> ids = new ArrayList<>(Math.min(Math.max(size, 0), 256));
        for (int i = 0; i < size; i++) {
            ids.add(buf.readResourceLocation());
        }
        int tooltipSize = buf.readVarInt();
        Map<ResourceLocation, EquipmentClientCatalog.Meta> tooltips = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(Math.max(tooltipSize, 0), 256); i++) {
            ResourceLocation definitionId = buf.readResourceLocation();
            ResourceLocation weaponId = buf.readResourceLocation();
            boolean remote = buf.readBoolean();
            tooltips.put(definitionId, new EquipmentClientCatalog.Meta(weaponId, remote));
        }
        return new S2CEquipmentTab(ids, tooltips);
    }

    public static void handle(S2CEquipmentTab message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            EquipmentCreativeCatalog.publish(message.definitionIds());
            EquipmentClientCatalog.publish(message.tooltips());
            ClientCreativeTabRefresh.request();
        }));
        context.get().setPacketHandled(true);
    }
}
