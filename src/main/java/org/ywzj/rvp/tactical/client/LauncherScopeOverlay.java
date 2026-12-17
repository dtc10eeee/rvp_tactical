package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;

/**
 * 发射器开镜 HUD，按 MCHR 手持轻武器界面移植并改用 MC 的 GUI 缩放坐标系（随窗口分辨率与 GUI 缩放自动适配）：
 * 标枪为 1024 画布 + javelin2 状态图标叠加片，毒刺为 2 的幂整屏镜片；
 * 锁定框（随锁定进度从 70 收紧到目标屏幕尺寸、每 3 刻闪烁、过半显示全屏跟踪十字线）、锁定进度条、距离文本与按键提示。
 * 热成像直接启用 LV/RVP 的热成像后处理，本界面只绘制镜片与分划。
 */
public final class LauncherScopeOverlay implements IGuiOverlay {

    public static final LauncherScopeOverlay INSTANCE = new LauncherScopeOverlay();
    private static final int KEY_HINT_COLOR = 0xCFFFFFFF;
    private static final int CANVAS_BACKDROP = 0xFF000000;

    private LauncherScopeOverlay() {}

    private record LockView(LauncherSpec.FireMode mode, boolean tracking, boolean locked, float progress,
                            double horizontalDistance, boolean canFire, boolean loaded) {}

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
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            if (LauncherSpec.LAYOUT_MCHR_CLU.equals(ui.scope().layout())) {
                drawCluScope(graphics, mc.font, player, spec, ui, width, height, thermal);
            } else {
                drawSeekerScope(graphics, mc.font, player, spec, ui, width, height);
            }
        } finally {
            RenderSystem.disableBlend();
        }
    }

    /** MCHR FGM-148 CLU：1024 画布按 min(w/800,h/700) 缩放并对齐 64 像素，画布外补黑边。 */
    private static void drawCluScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                     LauncherSpec.UiSpec ui, int width, int height, boolean thermal) {
        LockView view = lockView(player, spec);
        LauncherSpec.LockUi lockUi = ui.lock();
        double fac = Math.min(width / 800.0D, height / 700.0D);
        int size = (int) (1024.0D * fac) / 64 * 64;
        if (size < 64) {
            size = 64;
        }
        fac = size / 1024.0D;
        double left = -(size - width) / 2.0D;
        double top = -(size - height) / 2.0D - 20.0D;
        double right = left + size;
        double bottom = top + size;

        if (lockUi != null && lockUi.brackets() != null && view.tracking()) {
            drawBrackets(graphics, player, lockUi.brackets(), left, top, right, bottom, width, height, fac, view);
        }
        // 画布外黑边（MCHR 四边黑条）
        if (left > 0.0D) {
            graphics.fill(0, 0, (int) Math.ceil(left), height, CANVAS_BACKDROP);
        }
        if (right < width) {
            graphics.fill((int) Math.floor(right), 0, width, height, CANVAS_BACKDROP);
        }
        if (top > 0.0D) {
            graphics.fill(0, 0, width, (int) Math.ceil(top), CANVAS_BACKDROP);
        }
        if (bottom < height) {
            graphics.fill(0, (int) Math.floor(bottom), width, height, CANVAS_BACKDROP);
        }
        graphics.blit(ui.scope().dayTexture(), (int) Math.round(left), (int) Math.round(top), size, size,
                0.0F, 0.0F, 1024, 1024, 1024, 1024);

        ResourceLocation overlay = ui.scope().overlayTexture();
        if (overlay != null) {
            if (!thermal) {
                drawSheetCrop(graphics, overlay, left, top, fac, 247, 211, 380, 350); // DAY
            }
            int zoomIndex = LauncherClientState.zoomIndex();
            if (zoomIndex == 0) {
                drawSheetCrop(graphics, overlay, left, top, fac, 387, 211, 510, 350); // WFOV
            }
            if (zoomIndex == spec.zoomLevels().size() - 1) {
                drawSheetCrop(graphics, overlay, left, top, fac, 511, 211, 645, 350); // NFOV
            }
            if (view.tracking()) {
                drawSheetCrop(graphics, overlay, left, top, fac, 643, 211, 775, 350); // SEEK
            }
            String icon = view.mode() == null ? null : view.mode().scopeIcon();
            if ("top".equals(icon)) {
                drawSheetCrop(graphics, overlay, left, top, fac, 768, 340, 890, 455); // TOP
            } else if ("direct".equals(icon)) {
                drawSheetCrop(graphics, overlay, left, top, fac, 768, 456, 890, 565); // DIR
            }
            if (!view.canFire()) {
                drawSheetCrop(graphics, overlay, left, top, fac, 379, 670, 511, 810); // HANG FIRE
            }
            if (!view.loaded()) {
                drawSheetCrop(graphics, overlay, left, top, fac, 512, 670, 645, 810); // 空弹 [MSL]
            }
            if (!view.locked()) {
                drawSheetCrop(graphics, overlay, left, top, fac, 646, 670, 776, 810); // 跟踪/未锁定
            }
            if (thermal) {
                drawSheetCrop(graphics, overlay, left, top, fac, 768, 562, 890, 694); // FLTR
            }
        }
        drawLockHud(graphics, font, player, spec, lockUi, view, width, height);
    }

    /** MCHR 毒刺：镜片贴图按 2 的幂放大到覆盖全屏，水平居中并上移 20 像素。 */
    private static void drawSeekerScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                        LauncherSpec.UiSpec ui, int width, int height) {
        LockView view = lockView(player, spec);
        double size = 512.0D;
        while (size < width || size < height) {
            size *= 2.0D;
        }
        double left = -(size - width) / 2.0D;
        double top = -(size - height) / 2.0D - 20.0D;
        int drawSize = (int) Math.round(size);
        graphics.blit(ui.scope().dayTexture(), (int) Math.round(left), (int) Math.round(top), drawSize, drawSize,
                0.0F, 0.0F, 16, 16, 16, 16);
        drawLockHud(graphics, font, player, spec, ui.lock(), view, width, height);
    }

    /** 两种镜片共用的锁定 HUD：按键提示 → 锁定进度条 → 距离文本 → 锁定后发射键提示（MCHR 顺序）。 */
    private static void drawLockHud(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                    LauncherSpec.LockUi lockUi, LockView view, int width, int height) {
        int centerX = width / 2;
        int centerY = height / 2;
        drawKeyHints(graphics, font, spec, centerX, centerY);
        if (lockUi == null) {
            return;
        }
        LauncherSpec.Bar bar = lockUi.bar();
        if (bar != null) {
            int x = centerX + bar.offsetX() - bar.width() / 2;
            int y = centerY + bar.offsetY();
            graphics.fill(x, y, x + bar.width(), y + bar.height(), bar.backgroundColor());
            int innerW = Math.max(0, bar.width() - 2);
            int innerH = Math.max(0, bar.height() - 2);
            int fill = (int) (innerW * Mth.clamp(view.progress(), 0.0F, 1.0F));
            if (fill > 0 && innerH > 0) {
                graphics.fill(x + 1, y + 1, x + 1 + fill, y + 1 + innerH, bar.fillColor());
            }
        }
        LauncherSpec.DistanceText distance = lockUi.distance();
        if (distance != null) {
            String text;
            int color;
            if (view.tracking()) {
                text = String.format(Locale.ROOT, distance.format(), view.horizontalDistance());
                color = view.canFire() ? distance.color() : distance.blockedColor();
            } else {
                text = distance.emptyText();
                color = distance.blockedColor();
            }
            graphics.drawCenteredString(font, text, centerX + distance.offsetX(),
                    centerY + distance.offsetY(), color);
        }
        if (view.locked()) {
            String attackKey = Minecraft.getInstance().options.keyAttack.getTranslatedKeyMessage().getString();
            graphics.drawCenteredString(font,
                    Component.translatable("hud.rvp_gadget.shot_key", attackKey),
                    centerX, centerY + 65, KEY_HINT_COLOR);
        }
    }

    private static void drawKeyHints(GuiGraphics graphics, Font font, LauncherSpec spec, int centerX, int centerY) {
        int labelX = centerX + 55;
        int valueX = labelX + 60;
        int topY = centerY + 40;
        if (spec.thermalAvailable()) {
            graphics.drawString(font, Component.translatable("hud.rvp_gadget.key_cam_mode"),
                    labelX, topY + 10, KEY_HINT_COLOR, false);
            graphics.drawString(font, LauncherKeyMappings.THERMAL.getTranslatedKeyMessage(),
                    valueX, topY + 10, KEY_HINT_COLOR, false);
        }
        if (spec.zoomLevels().size() > 1) {
            graphics.drawString(font, Component.translatable("hud.rvp_gadget.key_zoom"),
                    labelX, topY + 20, KEY_HINT_COLOR, false);
            graphics.drawString(font, LauncherKeyMappings.ZOOM.getTranslatedKeyMessage(),
                    valueX, topY + 20, KEY_HINT_COLOR, false);
        }
        if (spec.fireModes().size() > 1) {
            graphics.drawString(font, Component.translatable("hud.rvp_gadget.key_mode"),
                    labelX, topY + 30, KEY_HINT_COLOR, false);
            graphics.drawString(font, LauncherKeyMappings.MODE.getTranslatedKeyMessage(),
                    valueX, topY + 30, KEY_HINT_COLOR, false);
        }
    }

    /**
     * MCHR FGM-148 锁定框：目标屏幕点夹在画布内缩 280/370 区域；进度过半开始画贯穿屏幕的跟踪十字线；
     * 每 2*blinkTicks 刻的前半周期隐藏；四角折线半宽从 max 随进度收紧到目标屏幕包围盒（夹在 [min,max]），
     * 底角纵向半高按 MCHR 为收紧后半高的 1/6。绘制顺序在画布黑边与镜片之前。
     */
    private static void drawBrackets(GuiGraphics graphics, LocalPlayer player, LauncherSpec.Brackets brackets,
                                     double left, double top, double right, double bottom,
                                     int width, int height, double fac, LockView view) {
        double insetX = 280.0D * fac;
        double insetY = 370.0D * fac;
        double cx = LauncherClientState.lockScreenX();
        double cy = LauncherClientState.lockScreenY();
        if (!LauncherClientState.lockScreenValid()) {
            cx = width / 2.0D;
            cy = height / 2.0D;
        }
        double sx = Mth.clamp(cx, left + insetX, right - insetX);
        double sy = Mth.clamp(cy, top + insetY, bottom - insetY);
        int thickness = brackets.lineWidth();
        int color = brackets.color();
        if (view.progress() >= brackets.crosshairFrom()) {
            int lineY = (int) Math.round(sy);
            int lineX = (int) Math.round(sx);
            graphics.fill(0, lineY, width, lineY + thickness, color);
            graphics.fill(lineX, 0, lineX + thickness, height, color);
        }
        if (brackets.blinkTicks() > 0
                && (player.tickCount % (brackets.blinkTicks() * 2)) < brackets.blinkTicks()) {
            return;
        }
        double bx = LauncherClientState.lockBoxValid() ? LauncherClientState.lockBoxX() : cx - 65.0D;
        double by = LauncherClientState.lockBoxValid() ? LauncherClientState.lockBoxY() : cy + 50.0D;
        double dx = Math.abs(cx - bx);
        double dy = Math.abs(cy - by);
        double remain = 1.0D - Mth.clamp(view.progress(), 0.0F, 1.0F);
        dx = Mth.clamp(dx, brackets.minHalfWidth(), brackets.maxHalfWidth());
        dy = Mth.clamp(dy, brackets.minHalfHeight(), brackets.maxHalfHeight());
        dx += (brackets.maxHalfWidth() - dx) * remain;
        dy += (brackets.maxHalfHeight() - dy) * remain;
        double lx = brackets.cornerWidth();
        double ly = brackets.cornerHeight();
        segment(graphics, sx - dx, sy - dy + ly, sx - dx, sy - dy, thickness, color);
        segment(graphics, sx - dx, sy - dy, sx - dx + lx, sy - dy, thickness, color);
        segment(graphics, sx + dx, sy - dy + ly, sx + dx, sy - dy, thickness, color);
        segment(graphics, sx + dx, sy - dy, sx + dx - lx, sy - dy, thickness, color);
        double bottomDy = dy / 6.0D;
        segment(graphics, sx - dx, sy + bottomDy - ly, sx - dx, sy + bottomDy, thickness, color);
        segment(graphics, sx - dx, sy + bottomDy, sx - dx + lx, sy + bottomDy, thickness, color);
        segment(graphics, sx + dx, sy + bottomDy - ly, sx + dx, sy + bottomDy, thickness, color);
        segment(graphics, sx + dx, sy + bottomDy, sx + dx - lx, sy + bottomDy, thickness, color);
    }

    private static void segment(GuiGraphics graphics, double x1, double y1, double x2, double y2,
                                int thickness, int color) {
        int ax = (int) Math.round(Math.min(x1, x2));
        int ay = (int) Math.round(Math.min(y1, y2));
        int bx = (int) Math.round(Math.max(x1, x2));
        int by = (int) Math.round(Math.max(y1, y2));
        if (ax == bx) {
            graphics.fill(ax, ay, ax + thickness, by + thickness, color);
        } else {
            graphics.fill(ax, ay, bx + thickness, ay + thickness, color);
        }
    }

    private static void drawSheetCrop(GuiGraphics graphics, ResourceLocation sheet, double left, double top,
                                      double fac, int x1, int y1, int x2, int y2) {
        int dx = (int) Math.round(left + x1 * fac);
        int dy = (int) Math.round(top + y1 * fac);
        int dw = Math.max(1, (int) Math.round((x2 - x1) * fac));
        int dh = Math.max(1, (int) Math.round((y2 - y1) * fac));
        graphics.blit(sheet, dx, dy, dw, dh, x1, y1, x2 - x1, y2 - y1, 1024, 1024);
    }

    private static LockView lockView(LocalPlayer player, LauncherSpec spec) {
        LauncherSeeker.Result result = LauncherClientState.lockResult();
        boolean hasTarget = result.target() != null;
        boolean tracking = hasTarget && result.state() != null;
        float progress = tracking ? Mth.clamp(result.progress(), 0.0F, 1.0F) : 0.0F;
        LauncherSpec.FireMode mode = spec.mode(LauncherClientState.mode());
        if (mode == null) {
            mode = spec.defaultFireMode();
        }
        double horizontal = 0.0D;
        if (hasTarget) {
            Entity target = result.target();
            double dx = target.getX() - player.getX();
            double dz = target.getZ() - player.getZ();
            horizontal = Math.sqrt(dx * dx + dz * dz);
        }
        boolean canFire = !tracking || LauncherSpec.meetsMinRange(mode, horizontal);
        return new LockView(mode, tracking, result.locked() && tracking, progress, horizontal, canFire,
                LauncherClientState.loaded());
    }
}
