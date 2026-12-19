package org.ywzj.rvp.tactical.network;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.client.ClientLauncherCatalog;
import org.ywzj.rvp.tactical.data.EquipmentCodec;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.data.LauncherSpecs;

/** 服务端向客户端同步发射器配置（严格 JSON 编解码复用数据层校验）。 */
public final class S2CLauncherCatalog {

    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    private final Map<ResourceLocation, String> launcherJsonById;

    public S2CLauncherCatalog(Map<ResourceLocation, String> launcherJsonById) {
        this.launcherJsonById = launcherJsonById;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(launcherJsonById.size());
        for (Map.Entry<ResourceLocation, String> entry : launcherJsonById.entrySet()) {
            buf.writeResourceLocation(entry.getKey());
            buf.writeUtf(entry.getValue());
        }
    }

    public static S2CLauncherCatalog decode(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<ResourceLocation, String> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            map.put(buf.readResourceLocation(), buf.readUtf());
        }
        return new S2CLauncherCatalog(map);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Map<ResourceLocation, LauncherSpec> decoded = new LinkedHashMap<>();
            for (Map.Entry<ResourceLocation, String> entry : launcherJsonById.entrySet()) {
                try {
                    decoded.put(entry.getKey(), EquipmentCodec.decodeLauncher(entry.getKey().toString(), entry.getValue()));
                } catch (RuntimeException failure) {
                    // 客户端旧版解析器遇到新增字段会拒绝整份配置，记录后跳过而不是静默丢失。
                    LOGGER.warn("[rvp_gadget] 发射器配置同步解析失败 {}（请确认双端模组版本一致）: {}",
                            entry.getKey(), failure.getMessage());
                }
            }
            LauncherSpecs.publish(decoded);
            ClientLauncherCatalog.onCatalogUpdated();
        }));
        context.setPacketHandled(true);
    }

    public static S2CLauncherCatalog fromSpecs(Map<ResourceLocation, LauncherSpec> specs) {
        Map<ResourceLocation, String> map = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, LauncherSpec> entry : specs.entrySet()) {
            map.put(entry.getKey(), EquipmentCodec.encodeLauncher(entry.getValue()));
        }
        return new S2CLauncherCatalog(map);
    }
}
