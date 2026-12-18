package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.joml.Matrix4f;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.vehicle.client.render.util.GuiHelper;

/** 开镜显示只读取游戏状态。两套面板分别使用矩形设计画布和圆形透景区域。 */
public final class LauncherScopeOverlay implements IGuiOverlay {

    public static final LauncherScopeOverlay INSTANCE = new LauncherScopeOverlay();
    /** MCHR 黑色遮罩。 */
    private static final int BACKDROP = 0xFF000000;
    private static final int TEXT_ACCENT = 0xFF8DFFA6;
    private static final int TEXT_DIM = 0xFF9FB0A8;
    private static final int TEXT_WARN = 0xFFFFC24A;
    private static final int TEXT_ALERT = 0xFFFF5050;
    /** RVP_InfraredContactOverlay 同款绿色。 */
    private static final int CONTACT_GREEN = 0xFF76FF69;
    /** RVP_ClientHmdState 红外缩圈平滑常量。 */
    private static final float IR_BRACKET_MAX_SCALE = 1.1F;
    private static final float IR_BRACKET_LOCKED_SCALE = 0.5F;
    /** CLU 搜索与跟踪阶段的白色线框。 */
    private static final int SEARCH_WHITE = 0xFFFFFFFF;
    /** 复用原有图集的 14 个灯位，避免逐帧创建数组。 */
    private static final CluLayout.Lamp[] LAMPS = CluLayout.Lamp.values();
    /** MCHR stinger.png（2048）：透明圆窗中心 (1026, 1072)、半径 448。 */
    private static final float STINGER_TEX = 2048.0F;
    private static final float STINGER_CIRCLE_CX = 1026.0F;
    private static final float STINGER_CIRCLE_CY = 1072.0F;
    private static final float STINGER_CIRCLE_R = 448.0F;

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
        if (spec == null || spec.ironSight() || !LauncherClientState.isScopeActive()) {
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
            if (LauncherSpec.LAYOUT_OPTIC.equals(ui.scope().layout())) {
                drawOptic(graphics, mc.font, player, spec, width, height, partialTick);
            } else if (LauncherSpec.LAYOUT_SEEKER.equals(ui.scope().layout())) {
                drawSeekerScope(graphics, mc.font, player, spec, ui, width, height, partialTick);
            } else {
                drawCluScope(graphics, mc.font, player, spec, ui, width, height, thermal, partialTick);
            }
        } finally {
            graphics.flush();
            RenderSystem.disableBlend();
        }
    }

    /** GUI 的 fill/flush 会结束 RenderType 的混合状态，绘制透明纹理前必须重新设置。 */
    private static void beginTexture(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    private static void drawCluScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                     LauncherSpec.UiSpec ui, int width, int height, boolean thermal, float partial) {
        LockView view = lockView(player, spec, partial);
        float scale = CluLayout.scale(width, height);
        if (scale <= 0) return;
        float midX = width * 0.5F, midY = height * 0.5F;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(midX, midY, 0);
            pose.scale(scale, scale, 1);
            int edgeX = (int) Math.ceil(midX / scale) + 1;
            int edgeY = (int) Math.ceil(midY / scale) + 1;
            int w = CluLayout.HALF_W, h = CluLayout.HALF_H;
            // 遮住矩形透景区以外的全部画面，宽屏和窄屏均无漏光。
            graphics.fill(-edgeX, -edgeY, edgeX, -h, BACKDROP);
            graphics.fill(-edgeX, h, edgeX, edgeY, BACKDROP);
            graphics.fill(-edgeX, -h, -w, h, BACKDROP);
            graphics.fill(w, -h, edgeX, h, BACKDROP);
            beginTexture(graphics);
            ResourceLocation day = ui.scope().dayTexture();
            graphics.blit(day, -326, -272, 652, 544, 248, 334, 528, 356, 1024, 1024);
            for (var lamp : LAMPS) {
                graphics.blit(day, lamp.x - 70, lamp.y - 70, 140, 140,
                        lamp.u - 50, lamp.v - 50, 100, 100, 1024, 1024);
            }
            ResourceLocation overlay = ui.scope().overlayTexture();
            if (overlay != null) {
                int zoom = LauncherClientState.zoomIndex();
                int last = spec.zoomLevels().size() - 1;
                for (var lamp : LAMPS) {
                    if (lit(lamp, view, thermal, zoom, last)) {
                        graphics.blit(overlay, lamp.x - 77, lamp.y - 77, 154, 154,
                                lamp.u - 55, lamp.v - 55, 110, 110, 1024, 1024);
                    }
                }
            }
            // 只保留游戏中已有的不可用提示，不把普通提示冒充设备故障灯。
            if (!view.canFire()) {
                Component warning = Component.translatable("hud.rvp_gadget.too_close");
                pose.pushPose();
                pose.scale(2, 2, 1);
                graphics.drawCenteredString(font, warning, 0, h / 2 + 6, TEXT_WARN);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
        drawContacts(graphics, height, SEARCH_WHITE, (x, y) ->
                Math.abs(x - midX) <= (CluLayout.HALF_W - 12) * scale
                        && Math.abs(y - midY) <= (CluLayout.HALF_H - 12) * scale);
        if (ui.lock() != null && ui.lock().brackets() != null) {
            drawBrackets(graphics, ui.lock().brackets(), midX, midY, scale, view);
        }
        // 左下角灯圈以外留白，窄屏按可用宽度等比收缩。
        String[] lines = hints(spec).split("   ");
        int longest = 1;
        for (String s : lines) longest = Math.max(longest, font.width(s));
        float free = midX - 344 * scale - 9;
        float k = Math.min(1, Math.min(free / longest, (midY - 252 * scale - 8) / (12 * lines.length)));
        if (k <= 0) return;
        pose.pushPose();
        try {
            pose.translate(6, height - 6 - 12 * lines.length * k, 0);
            pose.scale(k, k, 1);
            for (int i = 0; i < lines.length; i++) graphics.drawString(font, lines[i], 0, 12 * i, TEXT_DIM);
        } finally {
            pose.popPose();
        }
    }

    /** 仅映射已有游戏状态。电池、自检和故障类灯位保留暗图。 */
    private static boolean lit(CluLayout.Lamp lamp, LockView view, boolean thermal, int zoom, int last) {
        return switch (lamp) {
            case DAY -> !thermal && zoom == 0;
            case WIDE -> zoom > 0 && zoom < last;
            case NARROW -> last > 0 && zoom == last;
            case FILTER -> thermal;
            case SEEK -> view.tracking();
            case TOP -> view.mode() != null && "top".equals(view.mode().id());
            case DIRECT -> view.mode() != null && "direct".equals(view.mode().id());
            case EMPTY -> !view.loaded();
            default -> false;
        };
    }

    /** 毒刺：MCHR stinger.png 圆窗按屏幕短边 94% 放大，圆窗中心严格对齐屏幕中心。 */
    private static void drawSeekerScope(GuiGraphics graphics, Font font, LocalPlayer player, LauncherSpec spec,
                                        LauncherSpec.UiSpec ui, int width, int height, float partial) {
        LockView view = lockView(player, spec, partial);
        double windowDiameter = Math.min(width, height) * 0.94D;
        double canvasSize = windowDiameter * STINGER_TEX / (2.0D * STINGER_CIRCLE_R);
        int drawSize = (int) Math.round(canvasSize);
        int cx = width / 2;
        int cy = height / 2;
        int drawLeft = (int) Math.round(cx - canvasSize * (STINGER_CIRCLE_CX / STINGER_TEX));
        int drawTop = (int) Math.round(cy - canvasSize * (STINGER_CIRCLE_CY / STINGER_TEX));
        int drawRight = drawLeft + drawSize;
        int drawBottom = drawTop + drawSize;
        if (drawLeft > 0) {
            graphics.fill(0, 0, drawLeft, height, BACKDROP);
        }
        if (drawRight < width) {
            graphics.fill(drawRight, 0, width, height, BACKDROP);
        }
        if (drawTop > 0) {
            graphics.fill(0, 0, width, drawTop, BACKDROP);
        }
        if (drawBottom < height) {
            graphics.fill(0, drawBottom, width, height, BACKDROP);
        }
        beginTexture(graphics);
        // 只跳过原图中心的锯齿圆环（含四个刻度），四块共享像素边界、保持外圈与读数不变。
        var tex = ui.scope().dayTexture();
        int x0 = drawLeft + Math.round(drawSize * 840 / STINGER_TEX);
        int x1 = drawLeft + Math.round(drawSize * 1208 / STINGER_TEX);
        int y0 = drawTop + Math.round(drawSize * 882 / STINGER_TEX);
        int y1 = drawTop + Math.round(drawSize * 1250 / STINGER_TEX);
        graphics.blit(tex, drawLeft, drawTop, drawSize, y0 - drawTop, 0, 0, 2048, 882, 2048, 2048);
        graphics.blit(tex, drawLeft, y1, drawSize, drawBottom - y1, 0, 1250, 2048, 798, 2048, 2048);
        graphics.blit(tex, drawLeft, y0, x0 - drawLeft, y1 - y0, 0, 882, 840, 368, 2048, 2048);
        graphics.blit(tex, x1, y0, drawRight - x1, y1 - y0, 1208, 882, 840, 368, 2048, 2048);
        drawSightRing(graphics, width * 0.5F, height * 0.5F, (float) windowDiameter);

        float aperture = (float) (windowDiameter * 0.5D) - 3.0F;
        drawContacts(graphics, height, CONTACT_GREEN, (x, y) -> {
            double dx = x - cx;
            double dy = y - cy;
            return dx * dx + dy * dy <= (double) aperture * aperture;
        });
        if (ui.lock() != null && ui.lock().seeker() != null) {
            drawSeekerLock(graphics, font, player, ui.lock().seeker(), view, cx, cy, partial, (float) (windowDiameter / 338.4D));
        }
        drawStatusHud(graphics, font, player, spec, view, width, height);
    }

    /** 横幅只采样中间正方形，镜外补黑，不把横幅拉成屏幕宽高比。 */
    private static void drawOptic(GuiGraphics g, Font font, LocalPlayer player, LauncherSpec spec,
                                  int width, int height, float partial) {
        int size = Math.round(Math.min(width, height) * 0.94F);
        int x = (width - size) / 2, y = (height - size) / 2;
        g.fill(0, 0, width, y, BACKDROP);
        g.fill(0, y + size, width, height, BACKDROP);
        g.fill(0, y, x, y + size, BACKDROP);
        g.fill(x + size, y, width, y + size, BACKDROP);
        beginTexture(g);
        g.blit(spec.ui().scope().dayTexture(), x, y, size, size, 768, 0, 512, 512, 2048, 512);
        drawStatusHud(g, font, player, spec, lockView(player, spec, partial), width, height);
    }

    /** 按物理像素设线宽，内外各一像素渐隐，避免 GUI 缩放使圆环变成实心粗线。 */
    private static void drawSightRing(GuiGraphics g, float cx, float cy, float diameter) {
        beginTexture(g);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f mat = new Matrix4f(g.pose().last().pose()).translate(cx, cy, 0);
        float pixel = (float) (1 / Minecraft.getInstance().getWindow().getGuiScale());
        float r = diameter * (158 / 896F);
        float half = Math.max(0.55F * pixel, diameter * 0.00082F);
        int ink = 0xA9081016;
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float x = 1, y = 0;
        for (int i = 1; i <= 192; i++) {
            double rad = i * Math.PI / 96;
            float u = (float) Math.cos(rad), v = (float) Math.sin(rad);
            arc(b, mat, x, y, u, v, r - half - pixel, r - half, ink & 0xFFFFFF, ink);
            arc(b, mat, x, y, u, v, r - half, r + half, ink, ink);
            arc(b, mat, x, y, u, v, r + half, r + half + pixel, ink, ink & 0xFFFFFF);
            x = u;
            y = v;
        }
        for (int sign : new int[]{-1, 1}) {
            rect(b, mat, -half, sign * r, half, sign * r * 1.075F, ink);
            rect(b, mat, sign * r, -half, sign * r * 1.075F, half, ink);
        }
        rect(b, mat, -2 * half, -2 * half, 2 * half, 2 * half, ink);
        BufferUploader.drawWithShader(b.end());
    }

    private static void arc(BufferBuilder b, Matrix4f m, float x, float y, float u, float v,
                            float lo, float hi, int inner, int outer) {
        b.vertex(m, x * lo, y * lo, 0).color(inner).endVertex();
        b.vertex(m, u * lo, v * lo, 0).color(inner).endVertex();
        b.vertex(m, u * hi, v * hi, 0).color(outer).endVertex();
        b.vertex(m, x * hi, y * hi, 0).color(outer).endVertex();
    }

    private static void drawContacts(GuiGraphics graphics, int guiHeight, int color, Clip clip) {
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
            polygon(builder, pose, (float) marker.x(), (float) marker.y(), radius, marker.friendly() ? 16 : 4, color);
        }
        var mesh = builder.endOrDiscardIfEmpty();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void polygon(BufferBuilder builder, Matrix4f pose, float x, float y, float radius, int sides, int color) {
        float lastX = x + radius;
        float lastY = y;
        for (int i = 1; i <= sides; i++) {
            double angle = 2.0 * Math.PI * i / sides;
            float nextX = x + (float) Math.cos(angle) * radius;
            float nextY = y + (float) Math.sin(angle) * radius;
            line(builder, pose, lastX, lastY, nextX, nextY, color);
            lastX = nextX;
            lastY = nextY;
        }
    }

    private static void line(BufferBuilder builder, Matrix4f pose, float x1, float y1, float x2, float y2, int color) {
        builder.vertex(pose, x1, y1, 0).color(color).endVertex();
        builder.vertex(pose, x2, y2, 0).color(color).endVertex();
    }

    /** 在设计画布上一次提交亚 GUI 像素的四边形，避免整数 fill 在高 GUI 缩放下变粗。 */
    private static void drawBrackets(GuiGraphics graphics, LauncherSpec.Brackets spec, float midX,
                                     float midY, float scale, LockView view) {
        boolean valid = view.tracking() && LauncherClientState.lockScreenValid();
        double x = valid ? (LauncherClientState.lockScreenX() - midX) / scale : 0;
        double y = valid ? (LauncherClientState.lockScreenY() - midY) / scale : 0;
        if (Math.abs(x) > CluLayout.HALF_W || Math.abs(y) > CluLayout.HALF_H) return;
        boolean box = valid && LauncherClientState.lockBoxValid();
        double halfW = box ? Math.abs(LauncherClientState.lockBoxX() - LauncherClientState.lockScreenX()) / scale : 0;
        double halfH = box ? Math.abs(LauncherClientState.lockBoxY() - LauncherClientState.lockScreenY()) / scale : 0;
        var frame = CluLayout.frame(x, y, halfW, halfH, view.progress(),
                spec.minHalfWidth(), spec.minHalfHeight(), spec.maxHalfWidth(), spec.maxHalfHeight());
        var window = Minecraft.getInstance().getWindow();
        double halfStroke = 0.5 * CluLayout.stroke(spec.lineWidth(), window.getWidth(), window.getHeight());
        int color = view.locked() ? spec.lockedColor() : SEARCH_WHITE;
        double cornerW = Math.min(frame.halfWidth(), spec.cornerWidth() * CluLayout.UNIT);
        double cornerH = Math.min(frame.halfHeight(), spec.cornerHeight() * CluLayout.UNIT);
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f matrix = new Matrix4f(graphics.pose().last().pose()).translate(midX, midY, 0).scale(scale, scale, 1);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double cx = frame.x(), cy = frame.y();
        // 搜索时白线延伸到框边，进度过半后贯穿窗口。无目标时保持可见，不按刻闪烁。
        boolean cross = view.progress() >= spec.crosshairFrom();
        for (int a = -1; a <= 1; a += 2) {
            double edge = cx + a * frame.halfWidth();
            rect(buffer, matrix, a * (CluLayout.HALF_W - 3), cy - halfStroke, cross ? cx : edge,
                    cy + halfStroke, color);
            rect(buffer, matrix, cx - halfStroke, a * (CluLayout.HALF_H - 3), cx + halfStroke,
                    cross ? cy : cy + a * frame.halfHeight(), color);
            for (int b = -1; b <= 1; b += 2) {
                double row = cy + b * frame.halfHeight();
                rect(buffer, matrix, edge + a * halfStroke, row - halfStroke,
                        edge - a * cornerW, row + halfStroke, color);
                rect(buffer, matrix, edge - halfStroke, row, edge + halfStroke, row - b * cornerH, color);
            }
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void rect(BufferBuilder buffer, Matrix4f matrix, double x1, double y1,
                             double x2, double y2, int color) {
        float l = (float) Math.min(x1, x2), r = (float) Math.max(x1, x2);
        float t = (float) Math.min(y1, y2), b = (float) Math.max(y1, y2);
        buffer.vertex(matrix, l, t, 0).color(color).endVertex();
        buffer.vertex(matrix, l, b, 0).color(color).endVertex();
        buffer.vertex(matrix, r, b, 0).color(color).endVertex();
        buffer.vertex(matrix, r, t, 0).color(color).endVertex();
    }

    /**
     * RVP_MissileOverlay 非头瞄红外弹同款：追踪期在画面中心画导引头小圈，
     * 半径随平滑进度从 maxRadius(15) 收缩到 progressRadius(8)，白色透明度呼吸；锁定后在目标屏幕位置画锁定红圈并闪烁。
     */
    private static void drawSeekerLock(GuiGraphics graphics, Font font, LocalPlayer player,
                                       LauncherSpec.SeekerCircle seeker, LockView view, int centerX, int centerY,
                                       float partial, float displayScale) {
        if (view.locked()) {
            double tx = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenX() : centerX;
            double ty = LauncherClientState.lockScreenValid() ? LauncherClientState.lockScreenY() : centerY;
            float wave = (float) Math.sin((player.tickCount + partial) / (seeker.pulsePeriodTicks() / 2.0D) * Math.PI);
            int alpha = wave > 0.0F ? 0xCC : 0xFF;
            int color = (seeker.lockedColor() & 0x00FFFFFF) | (alpha << 24);
            drawRing(graphics, tx, ty, (float) seeker.lockedRadius() * displayScale, (float) seeker.thickness(), color);
        } else if (view.tracking()) {
            float scale = LauncherClientState.irBracketScale(partial);
            float shrink = Mth.clamp((scale - IR_BRACKET_LOCKED_SCALE)
                    / (IR_BRACKET_MAX_SCALE - IR_BRACKET_LOCKED_SCALE), 0.0F, 1.0F);
            float radius = Mth.lerp(shrink, (float) seeker.progressRadius(), (float) seeker.maxRadius());
            float pulse = 0.4F + 0.2F * (float) Math.sin((player.tickCount + partial) / (seeker.pulsePeriodTicks() / 2.0D) * Math.PI);
            int alpha = Mth.clamp(Math.round(pulse * 255.0F), 0, 255);
            int color = (seeker.color() & 0x00FFFFFF) | (alpha << 24);
            drawRing(graphics, centerX, centerY, radius * displayScale, (float) seeker.thickness(), color);
            Component acquiring = Component.translatable("hud.rvp_gadget.acquiring");
            graphics.drawString(font, acquiring, centerX - font.width(acquiring) / 2, centerY + Math.round(18 * displayScale), 0xFFFFFFFF, true);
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
                                      LockView view, int width, int height) {
        String weaponName = player.getMainHandItem().getHoverName().getString();
        String modeName = view.mode() == null ? "" : Component.translatable(view.mode().nameKey()).getString();
        String zoom = String.format(Locale.ROOT, "x%.1f", spec.zoomLevels().get(LauncherClientState.zoomIndex()));
        String header = modeName.isEmpty() ? weaponName + "  |  " + zoom : weaponName + "  |  " + modeName + "  |  " + zoom;
        if (LauncherClientState.thermalOn()) {
            header += "  |  " + Component.translatable("hud.rvp_gadget.hint_thermal").getString();
        }

        String status;
        int statusColor;
        if (LauncherClientState.reloading()) {
            int pct = (int) Math.round(LauncherClientState.reloadProgress() * 100.0D);
            status = Component.translatable("hud.rvp_gadget.reloading").getString() + " " + pct + "%";
            statusColor = TEXT_WARN;
        } else if (view.mode() != null && view.mode().laserDesignator()) {
            status = Component.translatable("hud.rvp_gadget.designating").getString();
            statusColor = TEXT_ACCENT;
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
        // 以视口统一换算边距、字号和键位提示，长名称与状态各自保留间隔。
        String keys = hints(spec);
        float scale = Math.min(width / 760F, height / 428F);
        scale = Math.min(scale, width / (float) (36 + Math.max(font.width(header) + font.width(status), font.width(keys))));
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.scale(scale, scale, 1);
            graphics.drawString(font, header, 12, 10, TEXT_ACCENT, true);
            graphics.drawString(font, status, (int) (width / scale) - 12 - font.width(status), 10, statusColor, true);
            graphics.drawString(font, keys, 12, (int) (height / scale) - 19, TEXT_DIM, true);
        } finally {
            pose.popPose();
        }
    }

    private static String hints(LauncherSpec spec) {
        StringBuilder hints = new StringBuilder();
        appendHint(hints, LauncherKeyMappings.THERMAL, "hud.rvp_gadget.hint_thermal", spec.thermalAvailable());
        appendHint(hints, LauncherKeyMappings.ZOOM, "hud.rvp_gadget.hint_zoom", spec.zoomLevels().size() > 1);
        appendHint(hints, LauncherKeyMappings.MODE, "hud.rvp_gadget.hint_mode", spec.fireModes().size() > 1);
        appendHint(hints, LauncherKeyMappings.RELOAD, "hud.rvp_gadget.hint_reload", true);
        return hints.toString();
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

    private static LockView lockView(LocalPlayer player, LauncherSpec spec, float partial) {
        LauncherSeeker.Result result = LauncherClientState.lockResult();
        boolean hasTarget = result.target() != null;
        boolean tracking = hasTarget && result.state() != null;
        float progress = tracking ? Mth.clamp(LauncherClientState.lockProgress(partial), 0.0F, 1.0F) : 0.0F;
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
