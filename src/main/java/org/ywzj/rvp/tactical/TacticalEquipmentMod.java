package org.ywzj.rvp.tactical;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.rvp.tactical.registry.EquipmentRegistries;
import org.ywzj.rvp.tactical.registry.TacticalPackInstaller;

@Mod(TacticalEquipmentMod.MOD_ID)
public final class TacticalEquipmentMod {

    public static final String MOD_ID = "rvp_gadget";

    public TacticalEquipmentMod(FMLJavaModLoadingContext context) {
        // 与 LV/RVP 载具包同款：首启把 jar 内嵌内容包自解压到游戏目录 rvp_gadget/（外部可编辑覆盖）
        TacticalPackInstaller.ensureInstalled();
        IEventBus modBus = context.getModEventBus();
        TacticalNetwork.init();
        EquipmentRegistries.register(modBus);
    }
}
