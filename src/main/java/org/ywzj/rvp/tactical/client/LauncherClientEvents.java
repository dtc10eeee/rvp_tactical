package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;

/** 发射器客户端杂项事件：tick 驱动状态机、开镜 FOV 缩放、锁定目标与包围盒屏幕投影、热成像同步、登出清理。 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LauncherClientEvents {

    private LauncherClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            LauncherClientState.tick();
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!LauncherClientState.isScopeActive()) {
            return;
        }
        LauncherSpec spec = LauncherClientState.currentSpec();
        if (spec == null) {
            return;
        }
        double zoom = spec.zoomLevels().get(LauncherClientState.zoomIndex());
        if (zoom > 1.001D) {
            event.setFOV(event.getFOV() / zoom);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        // LV 每刻都会在非载具炮镜时关闭热成像，渲染前再断言一次，确保发射器热成像整帧生效。
        LauncherClientState.syncThermal();
        if (!LauncherClientState.isScopeActive()) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
            return;
        }
        LauncherSeeker.Result result = LauncherClientState.lockResult();
        if (result.target() == null) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        Entity target = result.target();
        Vec3 cameraPos = event.getCamera().getPosition();
        Matrix4f viewProjection = new Matrix4f(event.getProjectionMatrix())
                .mul(event.getPoseStack().last().pose());
        double guiWidth = mc.getWindow().getGuiScaledWidth();
        double guiHeight = mc.getWindow().getGuiScaledHeight();
        Vec3 center = LauncherSeeker.aimPoint(target);
        double[] centerScreen = project(viewProjection, cameraPos, center, guiWidth, guiHeight, 1.02F);
        if (centerScreen == null) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
            return;
        }
        // MCHR 用目标实体位置与 (x+w, y+h, z+w) 两个投影点求屏幕半宽/半高，锁定框据此收紧。
        double w = Math.max(target.getBbWidth(), target.getBbHeight());
        double h = target.getBbHeight();
        Vec3 boxPoint = center.add(w, h, w);
        double[] boxScreen = project(viewProjection, cameraPos, boxPoint, guiWidth, guiHeight, 4.0F);
        if (boxScreen != null) {
            LauncherClientState.setLockScreen(centerScreen[0], centerScreen[1], boxScreen[0], boxScreen[1], true, true);
        } else {
            LauncherClientState.setLockScreen(centerScreen[0], centerScreen[1], 0.0D, 0.0D, true, false);
        }
    }

    private static double[] project(Matrix4f viewProjection, Vec3 cameraPos, Vec3 world,
                                    double guiWidth, double guiHeight, float maxNdc) {
        Vector4f clip = viewProjection.transform(new Vector4f(
                (float) (world.x - cameraPos.x),
                (float) (world.y - cameraPos.y),
                (float) (world.z - cameraPos.z), 1.0F));
        if (clip.w <= 1.0E-4F || Math.abs(clip.w) < 1.0E-4F) {
            return null;
        }
        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;
        if (ndcX < -maxNdc || ndcX > maxNdc || ndcY < -maxNdc || ndcY > maxNdc) {
            return null;
        }
        return new double[]{(ndcX * 0.5D + 0.5D) * guiWidth, (0.5D - ndcY * 0.5D) * guiHeight};
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LauncherClientState.reset();
    }
}
