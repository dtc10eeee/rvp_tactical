package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.item.EquipmentStackData;

/** 免锁定发射器的空心十字。按实际世界视角投影，独立于 GUI 倍率。 */
final class HipFireReticle {
    /** 准星绘制层。 */
    static final IGuiOverlay INSTANCE = (gui, g, partial, w, h) -> {
        if (visible()) draw(g, partial, w, h);
    };
    /** 相邻两刻的散布角，渲染帧间插值。 */
    private static double previous, current;
    /** 世界镜头竖直视角，排除第一人称手部单独使用的视角。 */
    private static double worldFov = 70;

    private HipFireReticle() {}

    static void reset() {
        current = previous = 0;
        worldFov = 70;
    }

    static void fov(double value) {
        if (value > 0 && value < 180) worldFov = value;
    }

    static boolean available(LocalPlayer p) {
        var spec = LauncherClientState.currentSpec();
        var state = LauncherClientState.state();
        return p != null && !p.isSpectator() && !LauncherClientState.mounted(p) && p.isAlive() && spec != null
                && !spec.lockRequired() && !spec.requireScope()
                && state != LauncherClientState.AnimState.EQUIP && state != LauncherClientState.AnimState.HOLSTER
                && EquipmentStackData.readDefinitionId(p.getMainHandItem())
                        .filter(LauncherClientState.currentDefId()::equals).isPresent();
    }

    static boolean visible() {
        var mc = Minecraft.getInstance();
        return !mc.options.hideGui && mc.screen == null && mc.options.getCameraType().isFirstPerson()
                && !LauncherClientState.isScopeActive() && available(mc.player);
    }

    static void tick(LocalPlayer p, LauncherSpec spec) {
        if (spec == null || spec.lockRequired() || spec.requireScope()) {
            previous = current = 0;
            return;
        }
        double speed = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
        double next = spec.hipFire().spread(speed, p.onGround());
        previous = current > 0 ? current : next;
        current = next;
    }

    private static void draw(GuiGraphics g, float partial, int w, int h) {
        var hip = LauncherClientState.currentSpec().hipFire();
        float unit = Math.min(w, h) / 1080F;
        double radius = hip.radius(Mth.lerp(partial, previous, current), worldFov, h);
        int gap = Mth.clamp((int) Math.round(radius / unit), 8, 470);
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(w * 0.5F, h * 0.5F, 0);
            pose.scale(unit, unit, 1);
            int color = LauncherClientState.loaded() ? 0xF7FFFFFF : 0xC8C7CAC9;
            for (int i = 0; i < 4; i++) {
                g.fill(-2, gap - 1, 2, gap + 17, 0xA0091117);
                g.fill(-1, gap, 1, gap + 16, color);
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(90));
            }
        } finally {
            pose.popPose();
        }
    }
}
