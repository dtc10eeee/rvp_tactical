package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.event.RegisterV2BedrockResourcesEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.client.render.PlacedDeviceRenderer;
import org.ywzj.rvp.tactical.item.BfmcArmorSet;
import org.ywzj.rvp.tactical.registry.EquipmentRegistries;

@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EquipmentClientEvents {

    private EquipmentClientEvents() {}

    @SubscribeEvent
    public static void onModels(net.minecraftforge.client.event.ModelEvent.ModifyBakingResult event) {
        PassengerItemModel.register(event);
    }

    @SubscribeEvent
    public static void onRegisterV2BedrockResources(RegisterV2BedrockResourcesEvent event) {
        java.util.Set<net.minecraft.resources.ResourceLocation> registered = new java.util.HashSet<>();
        for (BfmcArmorSet set : BfmcArmorSet.values()) {
            if (registered.add(set.modelId())) {
                event.treeModel(set.modelId()).register();
            }
        }
        org.apache.logging.log4j.LogManager.getLogger("rvp_gadget").info(
                "[rvp_gadget] 已注册 BFMC 护甲 SBM V2 模型 {} 个", registered.size());
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(EquipmentDisplayReloadListener.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EquipmentRegistries.PLACED_DEVICE.get(), PlacedDeviceRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        LauncherKeyMappings.register(event);
    }

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        // 母包命中展板位于 CHAT_PANEL 前，镜片必须在它及其文字、玻璃背景之前一次画完。
        event.registerBelow(VanillaGuiOverlay.HOTBAR.id(), "rvp_gadget_launcher_scope", LauncherScopeOverlay.INSTANCE);
        event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "hip_fire", HipFireReticle.INSTANCE);
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "equipment_status", EquipmentStatusOverlay.INSTANCE);
    }
}
