package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;

/** 发射器客户端杂项事件：tick 驱动状态机、开镜 FOV 缩放、锁定目标屏幕投影、登出清理。 */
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

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (!LauncherClientState.isScopeActive()) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, false);
            return;
        }
        LauncherSeeker.Result result = LauncherClientState.lockResult();
        if (result.target() == null) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, false);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        Vec3 center = LauncherSeeker.aimPoint(result.target());
        Vec3 cameraPos = event.getCamera().getPosition();
        Matrix4f viewProjection = new Matrix4f(event.getProjectionMatrix())
                .mul(event.getPoseStack().last().pose());
        Vector4f clip = viewProjection.transform(new Vector4f(
                (float) (center.x - cameraPos.x),
                (float) (center.y - cameraPos.y),
                (float) (center.z - cameraPos.z), 1.0F));
        if (Math.abs(clip.w) < 1.0E-4F) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, false);
            return;
        }
        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;
        if (clip.w <= 0.0F || ndcX < -1.02F || ndcX > 1.02F || ndcY < -1.02F || ndcY > 1.02F) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, false);
            return;
        }
        double guiWidth = mc.getWindow().getGuiScaledWidth();
        double guiHeight = mc.getWindow().getGuiScaledHeight();
        double screenX = (ndcX * 0.5D + 0.5D) * guiWidth;
        double screenY = (0.5D - ndcY * 0.5D) * guiHeight;
        LauncherClientState.setLockScreen(screenX, screenY, true);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LauncherClientState.reset();
    }
}
