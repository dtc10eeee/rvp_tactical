package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;

/**
 * 发射器开镜 HUD：全屏 2D 镜片贴图（MCHR 风格：按屏幕高度等比居中、两侧 #04070a 填充）、
 * 热成像镜片（仅开镜可用，切贴图+暖色场景滤镜）、锁定框（收缩/闪烁/过半十字线与可选帧序列）、
 * 锁定进度条、目标距离、模式/倍率/弹药/按键提示。
 */
public final class LauncherScopeOverlay implements IGuiOverlay {

    public static final LauncherScopeOverlay INSTANCE = new LauncherScopeOverlay();
    private static final int BACKDROP = 0xFF04070A;

    private LauncherScopeOverlay() {}

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        LauncherSpec spec = LauncherClientState.currentSpec();
        if (spec == null || !LauncherClientState.isScopeActive()) {
            return;
        }
        LauncherSpec.UiSpec ui = spec.ui();
        if (ui == null) {
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        boolean thermal = LauncherClientState.thermalOn() && spec.thermalAvailable();
        if (thermal) {
            // 场景热成像滤镜：在镜片开窗透明区域上叠一层暖色（镜片贴图本身的透明开窗会保留场景）
            graphics.fill(0, 0, width, height, 0x33FF9A4A);
        }
        // 镜片按屏幕高度等比绘制，水平居中，两侧填充深色
        int size = height;
        int left = (width - size) / 2;
        int top = 0;
        graphics.fill(0, 0, left, height, BACKDROP);
        graphics.fill(left + size, 0, width, height, BACKDROP);
        ResourceLocation scopeTexture = thermal && ui.scope().thermalTexture() != null
                ? ui.scope().thermalTexture() : ui.scope().dayTexture();
        RenderSystem.enableBlend();
        graphics.blit(scopeTexture, left, top, size, size, 0.0F, 0.0F, 1024, 1024, 1024, 1024);
        RenderSystem.disableBlend();

        drawLockUi(graphics, player, spec, ui, width, height, thermal);
        drawStatusText(graphics, mc.font, player, spec, width, height, thermal);
    }

    private void drawLockUi(GuiGraphics graphics, LocalPlayer player, LauncherSpec spec,
                           LauncherSpec.UiSpec ui, int width, int height, boolean thermal) {
        LauncherSpec.LockUi lockUi = ui.lock();
        if (lockUi == null || LauncherClientState.reloading()) {
            return;
        }
        LauncherSeeker.Result result = LauncherClientState.lockResult();
        float progress = Mth.clamp(result.progress(), 0.0F, 1.0F);
        boolean locked = result.locked();
        boolean hasTarget = result.target() != null;
        float scale = height / 480.0F;
        int centerX = width / 2;
        int centerY = height / 2;

        // 帧序列锁定动画（MCHR Lock.txt 风格：按锁定进度切图）
        if (hasTarget && !lockUi.frames().isEmpty()) {
            LauncherSpec.Frame chosen = lockUi.frames().get(lockUi.frames().size() - 1);
            for (LauncherSpec.Frame frame : lockUi.frames()) {
                if (progress <= frame.until()) {
                    chosen = frame;
                    break;
                }
            }
            int frameSize = Math.max(8, (int) Math.round(chosen.size() * scale));
            double cx = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenX() : centerX;
            double cy = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenY() : centerY;
            graphics.blit(chosen.texture(), (int) (cx - frameSize / 2.0D), (int) (cy - frameSize / 2.0D),
                    frameSize, frameSize, 0.0F, 0.0F, 1024, 1024, 1024, 1024);
        }

        // 参数式锁定框（MCHR 标枪硬编码风格：随进度收缩 + 闪烁 + 过半十字延长线）
        LauncherSpec.Brackets brackets = lockUi.brackets();
        if (brackets != null && hasTarget) {
            double cx = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenX() : centerX;
            double cy = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenY() : centerY;
            double halfW = Mth.lerp(progress, brackets.maxHalfWidth(), brackets.minHalfWidth()) * scale;
            double halfH = Mth.lerp(progress, brackets.maxHalfHeight(), brackets.minHalfHeight()) * scale;
            int cornerW = Math.max(2, (int) Math.round(brackets.cornerWidth() * scale));
            int cornerH = Math.max(2, (int) Math.round(brackets.cornerHeight() * scale));
            int thickness = Math.max(1, (int) Math.round(brackets.lineWidth() * scale));
            int color = locked ? brackets.lockedColor() : brackets.color();
            boolean blinkOn = brackets.blinkTicks() <= 0 || locked
                    || (player.tickCount % (brackets.blinkTicks() * 2)) >= brackets.blinkTicks();
            if (progress >= brackets.showFrom() && blinkOn) {
                drawCorner(graphics, (int) (cx - halfW), (int) (cy - halfH), 1, 1, cornerW, cornerH, thickness, color);
                drawCorner(graphics, (int) (cx + halfW), (int) (cy - halfH), -1, 1, cornerW, cornerH, thickness, color);
                drawCorner(graphics, (int) (cx - halfW), (int) (cy + halfH), 1, -1, cornerW, cornerH, thickness, color);
                drawCorner(graphics, (int) (cx + halfW), (int) (cy + halfH), -1, -1, cornerW, cornerH, thickness, color);
            }
            if (progress >= brackets.crosshairFrom()) {
                int crossColor = color & 0x80FFFFFF;
                int ix = (int) Math.round(cx);
                int iy = (int) Math.round(cy);
                graphics.hLine(0, width - 1, iy, crossColor);
                graphics.vLine(ix, 0, height - 1, crossColor);
            }
        }

        // 进度条
        LauncherSpec.Bar bar = lockUi.bar();
        if (bar != null && (hasTarget || progress > 0.0F)) {
            int barWidth = Math.max(2, (int) Math.round(bar.width() * scale));
            int barHeight = Math.max(2, (int) Math.round(bar.height() * scale));
            int barX = centerX + (int) Math.round(bar.offsetX() * scale) - barWidth / 2;
            int barY = centerY + (int) Math.round(bar.offsetY() * scale);
            graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, bar.backgroundColor());
            int fill = (int) Math.round(barWidth * progress);
            if (fill > 0) {
                graphics.fill(barX, barY, barX + fill, barY + barHeight, bar.fillColor());
            }
        }

        // 距离文本
        LauncherSpec.DistanceText distance = lockUi.distance();
        if (distance != null && hasTarget) {
            int color = distance.color() & 0xFFFFFF;
            String text = String.format(java.util.Locale.ROOT, distance.format(), result.distance());
            int x = centerX + (int) Math.round(distance.offsetX() * scale);
            int y = centerY + (int) Math.round(distance.offsetY() * scale);
            graphics.drawCenteredString(Minecraft.getInstance().font, text, x, y, color);
        }
    }

    private static void drawCorner(GuiGraphics graphics, int x, int y, int dx, int dy,
                                   int cornerW, int cornerH, int thickness, int color) {
        // 横向短线
        int hx1 = x;
        int hx2 = x + dx * cornerW;
        graphics.fill(Math.min(hx1, hx2), y - (dy > 0 ? thickness : 0),
                Math.max(hx1, hx2), y + (dy > 0 ? 0 : thickness), color);
        // 纵向短线
        int vy1 = y;
        int vy2 = y + dy * cornerH;
        graphics.fill(x - (dx > 0 ? thickness : 0), Math.min(vy1, vy2),
                x + (dx > 0 ? 0 : thickness), Math.max(vy1, vy2), color);
    }

    private void drawStatusText(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                int width, int height, boolean thermal) {
        int accent = 0x3CFF8C;
        int dim = 0xA0B4A8;
        int centerX = width / 2;
        int line = 0;
        int topY = 12;
        String zoom = String.format(java.util.Locale.ROOT, "x%.1f",
                spec.zoomLevels().get(LauncherClientState.zoomIndex()));
        LauncherSpec.FireMode mode = spec.mode(LauncherClientState.mode());
        Component modeName = mode == null ? Component.empty() : Component.translatable(mode.nameKey());
        String modeLine = Component.translatable("hud.rvp_gadget.mode").getString() + ": " + modeName.getString()
                + "   " + Component.translatable("hud.rvp_gadget.zoom").getString() + ": " + zoom;
        if (spec.thermalAvailable()) {
            modeLine += "   " + Component.translatable(thermal ? "hud.rvp_gadget.thermal_on"
                    : "hud.rvp_gadget.thermal_off").getString();
        }
        graphics.drawCenteredString(font, modeLine, centerX, topY + line++ * 10, accent & 0xFFFFFF);

        String status;
        int statusColor = dim;
        if (LauncherClientState.reloading()) {
            int pct = (int) Math.round(LauncherClientState.reloadProgress() * 100.0D);
            status = Component.translatable("hud.rvp_gadget.reloading").getString() + " " + pct + "%";
        } else if (!LauncherClientState.loaded()) {
            status = Component.translatable("hud.rvp_gadget.empty").getString();
        } else {
            LauncherSeeker.Result result = LauncherClientState.lockResult();
            if (spec.lockRequired() && result.locked()) {
                status = Component.translatable("hud.rvp_gadget.locked").getString();
                statusColor = accent;
            } else if (spec.lockRequired() && result.target() != null) {
                status = Component.translatable("hud.rvp_gadget.searching").getString();
                statusColor = accent;
            } else {
                status = Component.translatable("hud.rvp_gadget.ready").getString();
            }
        }
        graphics.drawCenteredString(font, status, centerX, topY + 12, statusColor);
        String keys = Component.translatable("hud.rvp_gadget.keys").getString();
        graphics.drawCenteredString(font, keys, centerX, height - 16, dim);
    }
}
