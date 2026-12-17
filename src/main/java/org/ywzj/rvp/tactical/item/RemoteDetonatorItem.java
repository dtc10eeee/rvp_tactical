package org.ywzj.rvp.tactical.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.ywzj.rvp.tactical.server.EquipmentService;

/** 遥控起爆器：右键引爆自己名下最早投放的一枚有效 C4（旧版 FMUR 语义）。 */
public class RemoteDetonatorItem extends Item {

    public RemoteDetonatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isPassenger()) return InteractionResultHolder.pass(stack);
        if (level.isClientSide()) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        boolean detonated = EquipmentService.INSTANCE.triggerRemote(serverPlayer);
        return detonated ? InteractionResultHolder.success(stack) : InteractionResultHolder.pass(stack);
    }
}
