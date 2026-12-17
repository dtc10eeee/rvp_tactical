package org.ywzj.rvp.tactical.server;

import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;

@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentServerEvents {

    private static final Logger LOGGER = LogManager.getLogger("rvp_tactical");

    private EquipmentServerEvents() {}

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(EquipmentReloadListener.INSTANCE);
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
                LOGGER.warn("[rvp_tactical] 原生道具 {} 引用的 RVP 武器不可用: {}",
                        definition.id(), definition.rvpWeapon());
            } else {
                LOGGER.info("[rvp_tactical] 原生道具 {} 已解析 RVP 武器: {}",
                        definition.id(), definition.rvpWeapon());
            }
            if (definition.structureModel() != null) {
                boolean present = org.ywzj.vehicle.custom.CommonAssetsManager.structureModelManager()
                        .getStructureModel(definition.structureModel()).isPresent();
                if (present) {
                    LOGGER.info("[rvp_tactical] 道具 {} 结构模型已加载: {}",
                            definition.id(), definition.structureModel());
                } else {
                    LOGGER.warn("[rvp_tactical] 道具 {} 结构模型缺失: {}",
                            definition.id(), definition.structureModel());
                }
            }
        }
    }
}
