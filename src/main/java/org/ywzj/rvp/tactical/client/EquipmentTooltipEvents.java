package org.ywzj.rvp.tactical.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.data.LauncherSpecs;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.item.EquipmentStackData;

@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT)
public final class EquipmentTooltipEvents {

    private EquipmentTooltipEvents() {}

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        boolean shift = Screen.hasShiftDown();
        if (stack.getItem() instanceof EquipmentItem) {
            ResourceLocation id = EquipmentStackData.readDefinitionId(stack).orElse(null);
            LauncherSpec spec = LauncherSpecs.get(id).orElse(null);
            if (spec != null) {
                LauncherTooltips.appendLauncher(event.getToolTip(), id, spec, shift);
            } else if (id != null) {
                LauncherTooltips.appendEquipment(event.getToolTip(), id, shift);
            }
        } else {
            LauncherTooltips.appendAmmo(event.getToolTip(), stack.getItem(), shift);
        }
    }
}
