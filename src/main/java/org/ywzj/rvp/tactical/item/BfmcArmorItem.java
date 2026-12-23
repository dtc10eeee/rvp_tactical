package org.ywzj.rvp.tactical.item;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.resource.BedrockModelResources;
import java.util.function.Consumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.client.BfmcArmorRenderer;

/** 单件胸甲/头盔即可显示整身 BFMC 护甲：SBM GeoArmorRendererV2 按玩家骨骼带动全部可见护甲骨。 */
public class BfmcArmorItem extends ArmorItem {

    private final BfmcArmorSet armorSet;

    public BfmcArmorItem(BfmcArmorSet armorSet, Properties properties) {
        super(ArmorMaterials.IRON, armorSet.armorType(), properties);
        this.armorSet = armorSet;
    }

    public BfmcArmorSet armorSet() {
        return armorSet;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private BfmcArmorRenderer renderer;
            private TreeBedrockModel rendererModel;
            private boolean loggedLookup;

            @Override
            public @NotNull HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack,
                                                                    EquipmentSlot slot, HumanoidModel<?> original) {
                TreeBedrockModel model = BedrockModelResources.getInstance().getTreeModel(armorSet.modelId());
                if (!loggedLookup) {
                    loggedLookup = true;
                    org.apache.logging.log4j.LogManager.getLogger("rvp_gadget").info(
                            "[rvp_gadget] BFMC 护甲模型查询 {} slot={} found={}",
                            armorSet.itemId(), slot, model != null);
                }
                if (model == null) {
                    return original;
                }
                if (renderer == null || rendererModel != model) {
                    renderer = new BfmcArmorRenderer(model, slot, armorSet.texture());
                    rendererModel = model;
                }
                renderer.preparePose(entity, stack, slot, original);
                return renderer;
            }
        });
    }

    @Override
    public @Nullable String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return armorSet.texture().toString();
    }
}
