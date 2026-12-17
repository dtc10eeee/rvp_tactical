package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.vehicle.client.render.util.GuiHelper;

/**
 * 发射器开镜 HUD（全部按 MC GUI 缩放坐标绘制，随窗口分辨率自适应）：
 * <ul>
 *   <li>标枪 {@code clu}：居中大矩形窗口（透明分划贴图）+ 随锁定进度收紧的四角锁定框；</li>
 *   <li>毒刺 {@code seeker}：居中大圆镜（贴图自带深色遮罩）+ 原样移植 RVP 红外弹缩圈锁定（15→8 平滑收缩，锁定红圈闪烁）；</li>
 *   <li>视场内敌我目标标记（EODAS 风格）：友军空心圆（16 边）、敌军菱形（4 边），颜色与线框算法沿用 RVP_InfraredContactOverlay；</li>
 *   <li>顶部小字状态栏、底部按键提示全部放在镜片外或暗边内，不遮挡画面与准星；热成像直接显示 LV/RVP 热成像后处理画面。</li>
 * </ul>
 */
public final class LauncherScopeOverlay implements IGuiOverlay {

    public static final LauncherScopeOverlay INSTANCE = new LauncherScopeOverlay();
    private static final int BACKDROP = 0xFF05090A;
    private static final int ACCENT = 0xFF6CFF8A;
    private static final int ACCENT_DIM = 0x8028D448;
    private static final int TEXT_ACCENT = 0xFF8DFFA6;
    private static final int TEXT_DIM = 0xFF9FB0A8;
    private static final int TEXT_WARN = 0xFFFFC24A;
    private static final int TEXT_ALERT = 0xFFFF5050;
    /** RVP_InfraredContactOverlay 同款绿色。 */
    private static final int CONTACT_GREEN = 0xFF76FF69;
    /** RVP RVP_ClientHmdState 红外缩圈平滑常量。 */
    private static final float IR_BRACKET_MAX_SCALE = 1.1F;
    private static final float IR_BRACKET_LOCKED_SCALE = 0.5F;

    private LauncherScopeOverlay() {}

    private record LockView(LauncherSpec.FireMode mode, boolean tracking, boolean locked, float progress,
                            boolean canFire, boolean loaded) {}

    @FunctionalInterface
    private interface Clip {
        boolean contains(double x, double y);
    }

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
            if (LauncherSpec.LAYOUT_SEEKER.equals(ui.scope().layout())) {
                drawSeekerScope(graphics, mc.font, player, spec, ui, width, height, thermal);
            } else {
                drawCluScope(graphics, mc.font, player, spec, ui, width, height, thermal);
            }
        } finally {
            RenderSystem.disableBlend();
        }
    }

    /** 标枪：居中大矩形窗，四周暗色遮罩，透明底分划贴图叠在窗口中央。 */
    private static void drawCluScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                     LauncherSpec.UiSpec ui, int width, int height, boolean thermal) {
        LockView view = lockView(player, spec);
        int marginX = Math.max(18, Math.round(width * 0.055F));
        int marginY = Math.max(16, Math.round(height * 0.075F));
        if (marginX > width / 5) {
            marginX = width / 5;
        }
        if (marginY > height / 5) {
            marginY = height / 5;
        }
        int left = marginX;
        int top = marginY;
        int right = width - marginX;
        int bottom = height - marginY;
        graphics.fill(0, 0, width, top, BACKDROP);
        graphics.fill(0, bottom, width, height, BACKDROP);
        graphics.fill(0, top, left, bottom, BACKDROP);
        graphics.fill(right, top, width, bottom, BACKDROP);
        drawApertureFrame(graphics, left, top, right, bottom);

        int size = Math.max(8, Math.min(right - left, bottom - top));
        int cx = (left + right) / 2;
        int cy = (top + bottom) / 2;
        graphics.blit(ui.scope().dayTexture(), cx - size / 2, cy - size / 2, size, size,
                0.0F, 0.0F, 1024, 1024, 1024, 1024);

        drawContacts(graphics, height, (x, y) ->
                x >= left + 4 && x <= right - 4 && y >= top + 4 && y <= bottom - 4);
        if (ui.lock() != null && ui.lock().brackets() != null) {
            drawBrackets(graphics, player, ui.lock().brackets(), left, top, right, bottom, view);
        }
        drawStatusHud(graphics, font, player, spec, view, thermal,
                left, right, Math.max(2, (top - 8) / 2), bottom + Math.max(2, (height - bottom - 8) / 2));
    }

    /** 毒刺：居中大圆镜（贴图自带圆外深色遮罩与分划），叠加 RVP 红外弹缩圈锁定动画。 */
    private static void drawSeekerScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                        LauncherSpec.UiSpec ui, int width, int height, boolean thermal) {
        LockView view = lockView(player, spec);
        int size = Math.max(8, Math.min(width, height));
        int left = (width - size) / 2;
        int top = (height - size) / 2;
        if (left > 0) {
            graphics.fill(0, 0, left, height, BACKDROP);
            graphics.fill(left + size, 0, width, height, BACKDROP);
        }
        if (top > 0) {
            graphics.fill(0, 0, width, top, BACKDROP);
            graphics.fill(0, top + size, width, height, BACKDROP);
        }
        graphics.blit(ui.scope().dayTexture(), left, top, size, size, 0.0F, 0.0F, 1024, 1024, 1024, 1024);

        int cx = width / 2;
        int cy = height / 2;
        float aperture = size * 486.0F / 1024.0F - 6.0F;
        drawContacts(graphics, height, (x, y) -> {
            double dx = x - cx;
            double dy = y - cy;
            return dx * dx + dy * dy <= (double) aperture * aperture;
        });
        if (ui.lock() != null && ui.lock().seeker() != null) {
            drawSeekerLock(graphics, font, player, ui.lock().seeker(), view, cx, cy);
        }
        drawStatusHud(graphics, font, player, spec, view, thermal, 14, width - 14, 10, height - 18);
    }

    private static void drawApertureFrame(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.fill(left, top - 1, right, top, ACCENT_DIM);
        graphics.fill(left, bottom, right, bottom + 1, ACCENT_DIM);
        graphics.fill(left - 1, top, left, bottom, ACCENT_DIM);
        graphics.fill(right, top, right + 1, bottom, ACCENT_DIM);
        int len = Math.max(12, Math.min(26, (right - left) / 26));
        int t = 2;
        graphics.fill(left, top, left + len, top + t, ACCENT);
        graphics.fill(left, top, left + t, top + len, ACCENT);
        graphics.fill(right - len, top, right, top + t, ACCENT);
        graphics.fill(right - t, top, right, top + len, ACCENT);
        graphics.fill(left, bottom - t, left + len, bottom, ACCENT);
        graphics.fill(left, bottom - len, left + t, bottom, ACCENT);
        graphics.fill(right - len, bottom - t, right, bottom, ACCENT);
        graphics.fill(right - t, bottom - len, right, bottom, ACCENT);
    }

    /** EODAS 风格敌我目标标记：友军 16 边形空心圆，敌军 4 边菱形；线框始终绿色，与 RVP_InfraredContactOverlay 一致。 */
    private static void drawContacts(GuiGraphics graphics, int guiHeight, Clip clip) {
        List<LauncherClientState.ContactMarker> contacts = LauncherClientState.contacts();
        if (contacts.isEmpty()) {
            return;
        }
        graphics.flush();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f pose = graphics.pose().last().pose();
        float radius = Math.max(2.4F, guiHeight * 0.0088F);
        for (LauncherClientState.ContactMarker marker : contacts) {
            if (!clip.contains(marker.x(), marker.y())) {
                continue;
            }
            polygon(builder, pose, (float) marker.x(), (float) marker.y(), radius, marker.friendly() ? 16 : 4);
        }
        var mesh = builder.endOrDiscardIfEmpty();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void polygon(BufferBuilder builder, Matrix4f pose, float x, float y, float radius, int sides) {
        float lastX = x + radius;
        float lastY = y;
        for (int i = 1; i <= sides; i++) {
            double angle = 2.0 * Math.PI * i / sides;
            float nextX = x + (float) Math.cos(angle) * radius;
            float nextY = y + (float) Math.sin(angle) * radius;
            line(builder, pose, lastX, lastY, nextX, nextY);
            lastX = nextX;
            lastY = nextY;
        }
    }

    private static void line(BufferBuilder builder, Matrix4f pose, float x1, float y1, float x2, float y2) {
        builder.vertex(pose, x1, y1, 0).color(CONTACT_GREEN).endVertex();
        builder.vertex(pose, x2, y2, 0).color(CONTACT_GREEN).endVertex();
    }

    /**
     * 标枪四角锁定框：夹在镜片窗口内，随锁定进度从 max 半宽/半高收紧到目标屏幕包围盒尺寸；
     * 进度过半绘制贯穿窗口的跟踪十字线；追踪期按 blinkTicks 闪烁，锁定后常亮并切 lockedColor。
     */
    private static void drawBrackets(GuiGraphics graphics, LocalPlayer player, LauncherSpec.Brackets brackets,
                                     int left, int top, int right, int bottom, LockView view) {
        int centerX = (left + right) / 2;
        int centerY = (top + bottom) / 2;
        double cx = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenX() : centerX;
        double cy = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenY() : centerY;
        double inset = 18.0D;
        double sx = Mth.clamp(cx, left + inset, right - inset);
        double sy = Mth.clamp(cy, top + inset, bottom - inset);
        int thickness = brackets.lineWidth();
        int color = view.locked() ? brackets.lockedColor() : brackets.color();
        if (view.progress() >= brackets.crosshairFrom()) {
            int crossColor = (color & 0x00FFFFFF) | 0x99000000;
            int lineY = (int) Math.round(sy);
            int lineX = (int) Math.round(sx);
            graphics.fill(left, lineY, right, lineY + thickness, crossColor);
            graphics.fill(lineX, top, lineX + thickness, bottom, crossColor);
        }
        if (!view.locked() && brackets.blinkTicks() > 0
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
        segment(graphics, sx - dx, sy + dy - ly, sx - dx, sy + dy, thickness, color);
        segment(graphics, sx - dx, sy + dy, sx - dx + lx, sy + dy, thickness, color);
        segment(graphics, sx + dx, sy + dy - ly, sx + dx, sy + dy, thickness, color);
        segment(graphics, sx + dx, sy + dy, sx + dx - lx, sy + dy, thickness, color);
    }

    /**
     * RVP_MissileOverlay 非头瞄红外弹同款：追踪期在画面中心画导引头小圈，
     * 半径随平滑进度从 maxRadius(15) 收缩到 progressRadius(8)，白色透明度呼吸；锁定后在目标屏幕位置画锁定红圈并闪烁。
     */
    private static void drawSeekerLock(GuiGraphics graphics, Font font, LocalPlayer player,
                                       LauncherSpec.SeekerCircle seeker, LockView view, int centerX, int centerY) {
        if (view.locked()) {
            double tx = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenX() : centerX;
            double ty = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenY() : centerY;
            float wave = (float) Math.sin(player.tickCount / (seeker.pulsePeriodTicks() / 2.0D) * Math.PI);
            int alpha = wave > 0.0F ? 0xCC : 0xFF;
            int color = (seeker.lockedColor() & 0x00FFFFFF) | (alpha << 24);
            drawRing(graphics, tx, ty, (float) seeker.lockedRadius(), (float) seeker.thickness(), color);
        } else if (view.tracking()) {
            float scale = LauncherClientState.irBracketScale();
            float shrink = Mth.clamp((scale - IR_BRACKET_LOCKED_SCALE)
                    / (IR_BRACKET_MAX_SCALE - IR_BRACKET_LOCKED_SCALE), 0.0F, 1.0F);
            float radius = Mth.lerp(shrink, (float) seeker.progressRadius(), (float) seeker.maxRadius());
            float pulse = 0.4F + 0.2F * (float) Math.sin(player.tickCount / (seeker.pulsePeriodTicks() / 2.0D) * Math.PI);
            int alpha = Mth.clamp(Math.round(pulse * 255.0F), 0, 255);
            int color = (seeker.color() & 0x00FFFFFF) | (alpha << 24);
            drawRing(graphics, centerX, centerY, radius, (float) seeker.thickness(), color);
            Component acquiring = Component.translatable("hud.rvp_gadget.acquiring");
            graphics.drawString(font, acquiring, centerX - font.width(acquiring) / 2, centerY + 18, 0xFFFFFFFF, true);
        }
    }

    private static void drawRing(GuiGraphics graphics, double x, double y, float radius, float thickness, int color) {
        graphics.flush();
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, 0.0D);
            GuiHelper.drawCircle(pose, 0.0F, 0.0F, radius, color, thickness, 0.0F, 0.0F);
        } finally {
            pose.popPose();
        }
    }

    private static void drawStatusHud(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                      LockView view, boolean thermal,
                                      int leftX, int rightX, int topY, int bottomY) {
        String weaponName = player.getMainHandItem().getHoverName().getString();
        String modeName = view.mode() == null ? "" : Component.translatable(view.mode().nameKey()).getString();
        String zoom = String.format(Locale.ROOT, "x%.1f", spec.zoomLevels().get(LauncherClientState.zoomIndex()));
        String header = modeName.isEmpty() ? weaponName + "  |  " + zoom : weaponName + "  |  " + modeName + "  |  " + zoom;
        graphics.drawString(font, header, leftX, topY, TEXT_ACCENT, true);

        String status;
        int statusColor;
        if (LauncherClientState.reloading()) {
            int pct = (int) Math.round(LauncherClientState.reloadProgress() * 100.0D);
            status = Component.translatable("hud.rvp_gadget.reloading").getString() + " " + pct + "%";
            statusColor = TEXT_WARN;
        } else if (!view.loaded()) {
            status = Component.translatable("hud.rvp_gadget.empty").getString();
            statusColor = TEXT_WARN;
        } else if (spec.lockRequired()) {
            if (view.tracking() && view.locked()) {
                status = Component.translatable("hud.rvp_gadget.locked").getString();
                statusColor = TEXT_ALERT;
            } else if (view.tracking()) {
                status = Component.translatable("hud.rvp_gadget.tracking").getString();
                statusColor = TEXT_ACCENT;
            } else {
                status = Component.translatable("hud.rvp_gadget.searching").getString();
                statusColor = TEXT_DIM;
            }
        } else {
            status = Component.translatable("hud.rvp_gadget.ready").getString();
            statusColor = TEXT_ACCENT;
        }
        if (view.tracking() && !view.canFire()) {
            status = status + "  |  " + Component.translatable("hud.rvp_gadget.too_close").getString();
            statusColor = TEXT_ALERT;
        }
        graphics.drawString(font, status, rightX - font.width(status), topY, statusColor, true);

        StringBuilder hints = new StringBuilder();
        appendHint(hints, LauncherKeyMappings.THERMAL, "hud.rvp_gadget.hint_thermal", spec.thermalAvailable());
        appendHint(hints, LauncherKeyMappings.ZOOM, "hud.rvp_gadget.hint_zoom", spec.zoomLevels().size() > 1);
        appendHint(hints, LauncherKeyMappings.MODE, "hud.rvp_gadget.hint_mode", spec.fireModes().size() > 1);
        appendHint(hints, LauncherKeyMappings.RELOAD, "hud.rvp_gadget.hint_reload", true);
        if (hints.length() > 0) {
            graphics.drawString(font, hints.toString(), leftX, bottomY, TEXT_DIM, true);
        }
        if (spec.thermalAvailable()) {
            String thermalText = Component.translatable(thermal
                    ? "hud.rvp_gadget.thermal_on" : "hud.rvp_gadget.thermal_off").getString();
            graphics.drawString(font, thermalText, rightX - font.width(thermalText), bottomY,
                    thermal ? TEXT_WARN : TEXT_DIM, true);
        }
    }

    private static void appendHint(StringBuilder builder, KeyMapping key, String labelKey, boolean condition) {
        if (!condition) {
            return;
        }
        if (builder.length() > 0) {
            builder.append("   ");
        }
        builder.append('[').append(key.getTranslatedKeyMessage().getString()).append("] ")
                .append(Component.translatable(labelKey).getString());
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
        return new LockView(mode, tracking, result.locked() && tracking, progress, canFire, LauncherClientState.loaded());
    }
}
