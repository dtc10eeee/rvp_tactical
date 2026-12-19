package org.ywzj.rvp.tactical.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.client.screen.RVP_TacticalMapScreen;

/**
 * 反炮兵雷达危险标记在地图上的显示与生命周期：
 * 客户端每刻递减剩余时间；在 RVP 战术地图（{@link RVP_TacticalMapScreen}）打开时于对应世界坐标绘制红色危险标志与倒计时。
 * BFMC 地图可直接调用 {@code CounterBatteryRadarApi.clientMarkers()} 获取同一份标记。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CounterBatteryMapOverlay {

    private CounterBatteryMapOverlay() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            CounterBatteryClientState.tick();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CounterBatteryClientState.clear();
    }

    /** 重生或切换维度会替换客户端等级/维度，清掉旧标记；服务端随后补发新维度快照。 */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        CounterBatteryClientState.clear();
    }

    @SubscribeEvent
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof RVP_TacticalMapScreen map)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        List<CounterBatteryClientState.Marker> markers =
                CounterBatteryClientState.markersFor(mc.level.dimension().location());
        if (markers.isEmpty()) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        Font font = mc.font;
        int left = map.mapLeft();
        int top = map.mapTop();
        int right = map.mapRight();
        int bottom = map.mapBottom();
        boolean blink = mc.player != null && (mc.player.tickCount / 5) % 2 == 0;
        for (CounterBatteryClientState.Marker marker : markers) {
            int sx = (int) Math.floor(map.worldToScreenX(marker.x()));
            int sy = (int) Math.floor(map.worldToScreenY(marker.z()));
            if (sx < left || sx > right || sy < top || sy > bottom) {
                continue;
            }
            int color = marker.color();
            if (!blink) {
                color = (color & 0x00FFFFFF) | 0xA0000000;
            }
            drawDangerIcon(graphics, sx, sy, color);
            String text = String.format(Locale.ROOT, "%.1fs", marker.remainingTicks() / 20.0F);
            graphics.drawCenteredString(font, text, sx, sy + 12, color);
        }
    }

    private static void drawDangerIcon(GuiGraphics graphics, int x, int y, int color) {
        // 红色实心三角 + 中央感叹号，位置固定不随目标移动。
        for (int row = 0; row < 8; row++) {
            graphics.fill(x - row, y - 8 + row, x + row + 1, y - 7 + row, color);
        }
        graphics.fill(x, y - 6, x + 1, y - 2, 0xFF000000);
        graphics.fill(x, y - 1, x + 1, y, 0xFF000000);
    }
}
