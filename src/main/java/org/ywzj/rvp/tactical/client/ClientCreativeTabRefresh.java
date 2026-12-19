package org.ywzj.rvp.tactical.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/** 道具目录同步后强制重建客户端创造栏，让新同步的预览栈在已缓存的标签页里立即生效。 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientCreativeTabRefresh {

    private static boolean pending;

    private ClientCreativeTabRefresh() {}

    public static void request() {
        pending = true;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !pending) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        pending = false;
        boolean permissions = mc.player.hasPermissions(2);
        // 翻转权限标记以绕过原版参数缓存，下一次打开创造栏时会按真实权限再重建一次。
        CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), !permissions,
                mc.level.registryAccess());
    }
}
