package org.ywzj.rvp.tactical.item;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.client.render.EquipmentItemRenderer;
import org.ywzj.rvp.tactical.data.EquipmentLang;
import org.ywzj.rvp.tactical.server.EquipmentService;

public class EquipmentItem extends Item {

    public EquipmentItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        EquipmentService.UseResult result = EquipmentService.INSTANCE.useItem(serverPlayer, stack);
        return result.succeeded() ? InteractionResultHolder.success(stack) : InteractionResultHolder.pass(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        return EquipmentStackData.readDefinitionId(stack)
                .map(id -> (Component) Component.translatable(EquipmentLang.key(id)))
                .orElseGet(() -> Component.translatable(getDescriptionId(stack)));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        EquipmentStackData.readDefinitionId(stack).ifPresent(id ->
                tooltip.add(Component.literal(id.toString()).withStyle(ChatFormatting.GRAY)));
    }

    /** 仅物理客户端调用：按栈内定义 ID 查显示定义的 2D 图标绘制。 */
    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {

            private EquipmentItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                Minecraft minecraft = Minecraft.getInstance();
                if (renderer == null) {
                    renderer = new EquipmentItemRenderer(
                            minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
                }
                return renderer;
            }

        });
    }
}
