package org.ywzj.rvp.tactical.server;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.network.S2CEquipmentObbMap;
import org.ywzj.rvp.tactical.network.TacticalNetwork;

@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentServerEvents {

    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");

    private EquipmentServerEvents() {}

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(EquipmentReloadListener.INSTANCE);
    }

    /** 数据包同步时把“武器 ID → 结构模型 ID”与放置式定义集合发给客户端（F3+B 线框与右键载具 mesh 取点用）。 */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        Map<ResourceLocation, ResourceLocation> mapping = new LinkedHashMap<>();
        Set<ResourceLocation> placeables = new LinkedHashSet<>();
        for (EquipmentDefinition definition : ServerEquipmentCatalog.current().definitions().values()) {
            if (definition.isNative()) {
                if (definition.structureModel() != null) {
                    mapping.put(definition.rvpWeapon(), definition.structureModel());
                }
                if (definition.kind() == org.ywzj.rvp.tactical.data.EquipmentKind.PLACEABLE) {
                    placeables.add(definition.id());
                }
            }
        }
        if (mapping.isEmpty() && placeables.isEmpty()) {
            return;
        }
        S2CEquipmentObbMap message = new S2CEquipmentObbMap(mapping, placeables);
        if (event.getPlayer() != null) {
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), message);
        } else {
            TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), message);
        }
    }

    /** 服务端启动完成后（上游武器索引已应用）核对原生道具的 RVP 武器外键并输出诊断。 */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        for (EquipmentDefinition definition : catalog.definitions().values()) {
            if (!definition.isNative()) {
                continue;
            }
            if (RVPEquipmentAdapter.resolveWeapon(definition.rvpWeapon()).isEmpty()) {
                LOGGER.warn("[rvp_gadget] 原生道具 {} 引用的 RVP 武器不可用: {}",
                        definition.id(), definition.rvpWeapon());
            } else {
                LOGGER.info("[rvp_gadget] 原生道具 {} 已解析 RVP 武器: {}",
                        definition.id(), definition.rvpWeapon());
            }
            if (definition.structureModel() != null) {
                boolean present = org.ywzj.vehicle.custom.CommonAssetsManager.structureModelManager()
                        .getStructureModel(definition.structureModel()).isPresent();
                if (present) {
                    LOGGER.info("[rvp_gadget] 道具 {} 结构模型已加载: {}",
                            definition.id(), definition.structureModel());
                } else {
                    LOGGER.warn("[rvp_gadget] 道具 {} 结构模型缺失: {}",
                            definition.id(), definition.structureModel());
                }
            }
        }
    }
}
