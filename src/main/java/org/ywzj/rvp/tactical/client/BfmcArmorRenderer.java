package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.renderer.BedrockModelRenderTypes;
import com.github.mcmodderanchor.simplebedrockmodel.v2.client.renderer.GeoArmorRendererV2;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeArmorModelInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * SBM 护甲渲染器：沿用 GeoArmorRendererV2 的玩家骨骼姿态复制，但忽略槽位裁剪，
 * 让一件胸甲/头盔也能显示模型里全部部位（FMUR 整身护甲效果）。
 *
 * <p>SBM 2.6.0 的 GeoArmorRendererV2.renderArmorToBuffer 使用单消费者 TreeArmorModelInstance.renderToBuffer，
 * 该重载只遍历 cube 通道；本模组护甲全为 poly_mesh，因此改为调用 MultiBufferSource 双 RenderType 重载。</p>
 */
public final class BfmcArmorRenderer extends GeoArmorRendererV2 {

    public BfmcArmorRenderer(TreeBedrockModel model, EquipmentSlot slot, ResourceLocation texture) {
        super(model, slot, texture);
    }

    @Override
    public void preparePose(LivingEntity entity, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
        super.preparePose(entity, stack, slot, original);
        TreeArmorModelInstance instance = getInstance();
        show(instance.getArmorHead());
        show(instance.getArmorBody());
        show(instance.getArmorLeftArm());
        show(instance.getArmorRightArm());
        show(instance.getArmorLeftLeg());
        show(instance.getArmorRightLeg());
        show(instance.getArmorLeftBoot());
        show(instance.getArmorRightBoot());
    }

    @Override
    public void renderArmorToBuffer(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                    int packedOverlay, float red, float green, float blue, float alpha) {
        float frameTime = Minecraft.getInstance().getFrameTime();
        poseStack.pushPose();
        try {
            if (livingEntity != null && equipmentSlot != null && original != null) {
                scaleModelForBaby(poseStack, livingEntity, frameTime, equipmentSlot, original);
            }
            ResourceLocation texture = getTexture();
            // poly_mesh 需要独立的三角形 RenderType；cube 通道为空但仍保留以兼容以后加入 cube 元素。
            getInstance().renderToBuffer(poseStack, bufferSource,
                    RenderType.armorCutoutNoCull(texture),
                    BedrockModelRenderTypes.polyMeshCutout(texture),
                    packedLight, packedOverlay, red, green, blue, alpha);
        } finally {
            poseStack.popPose();
        }
    }

    /** FMUR 同样不在第一人称显示自身护甲：屏蔽 SBM 默认的 RenderArmEvent 护甲手臂绘制。 */
    @Override
    public void renderFirstPersonArmorArm(AbstractClientPlayer player, HumanoidArm arm, PoseStack poseStack,
                                          MultiBufferSource bufferSource, int packedLight) {
    }

    private static void show(@Nullable BoneState bone) {
        if (bone != null) {
            bone.visible = true;
        }
    }
}
