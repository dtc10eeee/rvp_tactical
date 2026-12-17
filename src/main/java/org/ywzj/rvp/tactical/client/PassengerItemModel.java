package org.ywzj.rvp.tactical.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/** Forge 在物品覆盖阶段提供持有者，在变换阶段提供展示上下文。只隐藏该乘员的手持模型。 */
final class PassengerItemModel extends BakedModelWrapper<BakedModel> {
    /** 此模型只处理乘员，背包、快捷栏与掉落物仍交给原模型。 */
    private final BakedModel passenger;
    /** 保留资源包原有的物品覆盖。 */
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, ClientLevel level, LivingEntity holder, int seed) {
            var resolved = originalModel.getOverrides().resolve(originalModel, stack, level, holder, seed);
            if (holder == null || !holder.isPassenger() || resolved == null) return resolved;
            return resolved == originalModel ? passenger : forPassenger(resolved);
        }
    };

    private PassengerItemModel(BakedModel model) {
        super(model);
        passenger = forPassenger(model);
    }

    @Override
    public ItemOverrides getOverrides() {
        return overrides;
    }

    static void register(ModelEvent.ModifyBakingResult event) {
        for (String id : List.of("equipment", "c4_remote")) {
            var key = new ModelResourceLocation(TacticalEquipmentMod.MOD_ID, id, "inventory");
            event.getModels().computeIfPresent(key, (k, model) -> new PassengerItemModel(model));
        }
    }

    private static BakedModel forPassenger(BakedModel model) {
        return new BakedModelWrapper<>(model) {
            @Override
            public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
                return switch (context) {
                    case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
                         THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> this;
                    default -> originalModel.applyTransform(context, pose, left);
                };
            }

            @Override
            public boolean isCustomRenderer() {
                return false;
            }

            @Override
            public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
                return List.of();
            }
        };
    }
}
