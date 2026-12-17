package org.ywzj.rvp.tactical.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 手持战术道具右键载具时的交互拦截：不判定上车/不打开载具交互，统一转为道具动作——
 * 投掷式（C4）直接投出；放置式（地雷）由服务端在载具表面外侧生成并贴附到该载具（见 EquipmentService#useOnVehicle）。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentVehicleInteractHandler {

    private EquipmentVehicleInteractHandler() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof EquipmentItem)) {
            return;
        }
        Entity root = resolveRoot(event.getTarget());
        if (!(root instanceof AbstractVehicle vehicle)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentService.INSTANCE.useOnVehicle(player, stack, vehicle);
        }
    }

    private static Entity resolveRoot(Entity entity) {
        Entity current = entity;
        int guard = 0;
        while (current instanceof PartEntity<?> part && guard++ < 8) {
            current = part.getParent();
        }
        return current;
    }
}
