package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.registries.ForgeRegistries;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.tactical.item.RemoteDetonatorItem;

/** 道具状态条。沿用展示定义的图标，同一通用物品按道具定义而非物品类型计数。 */
final class EquipmentStatusOverlay {
    /** 位于原版快捷栏之上，开镜后交给镜内提示。 */
    static final IGuiOverlay INSTANCE = (gui, graphics, partial, width, height) -> render(graphics, width, height);
    /** 基准宽度，以 GUI 像素计。 */
    private static final int WIDTH = EquipmentHudLayout.WIDTH;

    private EquipmentStatusOverlay() {}

    private static void render(GuiGraphics g, int width, int height) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.options.hideGui || mc.screen != null || p.isSpectator()
                || LauncherClientState.mounted(p) || LauncherClientState.isScopeActive()) return;
        ItemStack stack = p.getMainHandItem();
        ResourceLocation id = EquipmentStackData.readDefinitionId(stack).orElse(null);
        boolean remote = stack.getItem() instanceof RemoteDetonatorItem;
        if (id == null && !remote) return;
        var entry = id == null ? null : EquipmentClientDisplays.entry(id).orElse(null);
        var spec = id != null && id.equals(LauncherClientState.currentDefId()) ? LauncherClientState.currentSpec() : null;
        String hint;
        String quantity;
        String reserve = "";
        int accent = 0xFF8CE8D4;
        float progress = 1;
        if (spec != null) {
            var mode = spec.mode(LauncherClientState.mode());
            if (mode == null) mode = spec.defaultFireMode();
            var ammo = ForgeRegistries.ITEMS.getValue(spec.ammoItem());
            int stock = ammo == null ? 0 : p.getInventory().countItem(ammo);
            reserve = Integer.toString(stock);
            quantity = LauncherClientState.loaded() ? "1" : "0";
            if (LauncherClientState.reloading()) {
                accent = 0xFFFFCB78;
                progress = (float) LauncherClientState.reloadProgress();
                hint = I18n.get("hud.rvp_gadget.reloading") + "  " + Math.round(progress * 100) + "%";
            } else if (!LauncherClientState.loaded()) {
                accent = 0xFFFFCB78;
                progress = 0;
                hint = "[" + LauncherKeyMappings.RELOAD.getTranslatedKeyMessage().getString() + "] "
                        + I18n.get("hud.rvp_gadget.hint_reload");
            } else {
                hint = mode == null ? "" : I18n.get(mode.nameKey());
            }
        } else {
            String action = remote ? "hud.rvp_gadget.remote" : id.toLanguageKey("hud");
            hint = "[" + mc.options.keyUse.getTranslatedKeyMessage().getString() + "] "
                    + I18n.get(I18n.exists(action) ? action : "hud.rvp_gadget.use");
            int count = 0;
            if (!remote) {
                for (ItemStack item : p.getInventory().items) {
                    if (item.is(stack.getItem()) && id.equals(EquipmentStackData.readDefinitionId(item).orElse(null))) {
                        count += item.getCount();
                    }
                }
            }
            quantity = remote ? "" : p.getAbilities().instabuild ? "∞" : Integer.toString(count);
        }
        var layout = EquipmentHudLayout.fit(width, height);
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(layout.x(), layout.y(), 0);
            pose.scale(layout.scale(), layout.scale(), 1);
            g.fill(0, 0, WIDTH, 36, 0xAF10191F);
            g.fill(0, 35, WIDTH, 36, 0x703C585A);
            g.fill(0, 35, Math.round(WIDTH * progress), 36, accent);
            g.fill(0, 0, 2, 10, accent);
            g.fill(107, 7, 108, 28, 0x55738C98);
            if (entry != null && entry.display().icon() != null) {
                g.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                g.blit(entry.display().icon(), 5, 5, 24, 24, 0, 0, 24, 24, 24, 24);
                RenderSystem.disableBlend();
            } else {
                g.renderItem(stack, 8, 9);
            }
            text(g, stack.getHoverName(), 32, 7, 72, 0xFFF2F6F6);
            text(g, Component.literal(hint), 32, 20, 72, accent);
            float numberScale = Math.min(1.65F, 29F / Math.max(1, mc.font.width(quantity)));
            pose.pushPose();
            pose.translate(113, 6, 0);
            pose.scale(numberScale, numberScale, 1);
            g.drawString(mc.font, quantity, 0, 0, 0xFFFFFFFF);
            pose.popPose();
            if (!reserve.isEmpty()) g.drawString(mc.font, reserve, 141 - mc.font.width(reserve), 21, 0xFFB5C8CC);
        } finally {
            pose.popPose();
        }
    }

    private static void text(GuiGraphics g, Component value, int x, int y, int width, int color) {
        var font = Minecraft.getInstance().font;
        float s = Math.min(1, (float) width / Math.max(1, font.width(value)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(s, s, 1);
        g.drawString(font, value, 0, 0, color);
        g.pose().popPose();
    }
}
