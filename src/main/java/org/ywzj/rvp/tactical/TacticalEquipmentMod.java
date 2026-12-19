package org.ywzj.rvp.tactical;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.rvp.tactical.registry.EquipmentRegistries;
import org.ywzj.rvp.tactical.server.TacticalConfig;

@Mod(TacticalEquipmentMod.MOD_ID)
public final class TacticalEquipmentMod {

    public static final String MOD_ID = "rvp_gadget";

    public TacticalEquipmentMod(FMLJavaModLoadingContext context) {
        // 内容包直接内置于 jar 标准 data/ 与 assets/ 路径，不再自解压外部目录。
        IEventBus modBus = context.getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, TacticalConfig.SPEC, "rvp_gadget-common.toml");
        TacticalNetwork.init();
        EquipmentRegistries.register(modBus);
    }
}
