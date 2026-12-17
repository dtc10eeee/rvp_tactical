package org.ywzj.rvp.tactical;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.ywzj.rvp.tactical.registry.EquipmentRegistries;

@Mod(TacticalEquipmentMod.MOD_ID)
public final class TacticalEquipmentMod {

    public static final String MOD_ID = "rvp_gadget";

    public TacticalEquipmentMod(FMLJavaModLoadingContext context) {
        IEventBus modBus = context.getModEventBus();
        EquipmentRegistries.register(modBus);
    }
}
