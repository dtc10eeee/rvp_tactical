package org.ywzj.rvp.tactical.client.render;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.model.SlotModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.client.EquipmentClientDisplays;
import org.ywzj.rvp.tactical.client.EquipmentModelRenderer;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

/**
 * 通用道具物品渲染器：按栈内定义 ID 读取客户端显示定义与已烘焙 Bedrock 模型。
 * 仅在手持（第一/第三人称左右手）与掉落物上下文绘制 3D 模型（SBM + RVP 烘焙路径）；
 * 物品栏 GUI、展示框、头部等上下文绘制 2D 图标以控制渲染开销，缺图标时才回退 3D 模型。
 */
public class EquipmentItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static final SlotModel SLOT_MODEL = new SlotModel();

    public EquipmentItemRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet modelSet) {
        super(dispatcher, modelSet);
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(stack).orElse(null);
        if (entry == null) {
            return;
        }
        EquipmentDisplay display = entry.display();
        VehicleBedrockModel model = entry.model();
        if ((context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
                && model != null
                && org.ywzj.rvp.tactical.data.LauncherSpecs.isLauncher(
                        org.ywzj.rvp.tactical.item.EquipmentStackData.readDefinitionId(stack).orElse(null))) {
            renderLauncherThirdPerson(stack, model, display, context, poseStack, buffer, packedLight);
            return;
        }
        if (usesModel(context) && model != null) {
            renderModel(stack, model, display, context, poseStack, buffer, packedLight);
        } else if (display.icon() != null) {
            renderIcon(display.icon(), context, poseStack, buffer, packedLight, packedOverlay);
        } else if (model != null) {
            renderModel(stack, model, display, context, poseStack, buffer, packedLight);
        }
    }

    /** 只有手持与掉落物走 3D 模型；物品栏 GUI、展示框、头部等走 2D 图标。 */
    private static boolean usesModel(ItemDisplayContext context) {
        return switch (context) {
            case GROUND, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
                 THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
            default -> false;
        };
    }

    private static void renderModel(ItemStack stack, VehicleBedrockModel model, EquipmentDisplay display, ItemDisplayContext context,
                                    PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        try {
            // 局部原点移到物品中心，再按显示定义对应上下文的 T · Rx · Ry · Rz · S 施加变换
            poseStack.translate(0.5D, 0.5D, 0.5D);
            EquipmentDisplay.Transform transform = display.transforms().get(contextKey(context));
            if (transform != null) {
                if (transform.translation() != null) {
                    poseStack.translate(transform.translation().x(), transform.translation().y(), transform.translation().z());
                }
                if (transform.rotation() != null) {
                    poseStack.mulPose(Axis.XP.rotationDegrees((float) transform.rotation().x()));
                    poseStack.mulPose(Axis.YP.rotationDegrees((float) transform.rotation().y()));
                    poseStack.mulPose(Axis.ZP.rotationDegrees((float) transform.rotation().z()));
                }
                if (transform.scale() != null) {
                    poseStack.scale((float) transform.scale().x(), (float) transform.scale().y(), (float) transform.scale().z());
                }
            }
            // 掉落物和第三人称与主视角读取同一装填状态，空筒不能再露出弹头。
            var instance = bakedInstanceFor(stack, model);
            int missile = instance.getIndex("missile");
            if (missile >= 0) {
                instance.getBone(missile).visible = org.ywzj.rvp.tactical.item.LauncherStackData.isLoaded(stack);
            }
            EquipmentModelRenderer.render(model, instance, poseStack, buffer, display.texture(), packedLight);
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * 发射器第三人称渲染（对照 TACZ SbmGunTransforms.applyThirdPerson / SBW 骨骼挂点做法）：
     * 在 ItemInHandLayer 的手部空间里（-Z 为角色前方、+Y 向上），先抵消 ItemRenderer 对自定义模型统一施加的
     * -0.5 居中平移，再把模型绕 Y 转 180° 使 +Z 筒口朝前，并把右手握持骨 hand_r（左手上下文为 hand_l）
     * 对齐到手部原点。物品模型 JSON 的通用 display 变换已在 PassengerItemModel 中对发射器跳过，
     * third_person 变换只提供微调平移、旋转与缩放。
     */
    private static void renderLauncherThirdPerson(ItemStack stack, VehicleBedrockModel model, EquipmentDisplay display,
                                                  ItemDisplayContext context, PoseStack poseStack,
                                                  MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        try {
            poseStack.translate(0.5D, 0.5D, 0.5D);
            var instance = bakedInstanceFor(stack, model);
            int missile = instance.getIndex("missile");
            if (missile >= 0) {
                instance.getBone(missile).visible = org.ywzj.rvp.tactical.item.LauncherStackData.isLoaded(stack);
            }
            EquipmentDisplay.Transform transform = display.transforms().get(contextKey(context));
            float scale = transform != null && transform.scale() != null ? (float) transform.scale().x() : 1.0F;
            float offsetX = 0.0F;
            float offsetY = 0.0F;
            float offsetZ = 0.0F;
            if (transform != null && transform.translation() != null) {
                offsetX = (float) transform.translation().x();
                offsetY = (float) transform.translation().y();
                offsetZ = (float) transform.translation().z();
            }
            String anchorName = context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND ? "hand_l" : "hand_r";
            int anchor = instance.getIndex(anchorName);
            org.joml.Vector3f grip = new org.joml.Vector3f();
            if (anchor >= 0 && instance.getBone(anchor) != null) {
                var bone = instance.getBone(anchor).definition();
                if (bone.rotateAroundPivot()) {
                    grip.set(bone.pivotX(), bone.pivotY(), bone.pivotZ());
                }
                instance.getGlobalTransform(anchor).transformPosition(grip);
            }
            poseStack.translate(offsetX, offsetY, offsetZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            if (transform != null && transform.rotation() != null) {
                poseStack.mulPose(Axis.XP.rotationDegrees((float) transform.rotation().x()));
                poseStack.mulPose(Axis.YP.rotationDegrees((float) transform.rotation().y()));
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) transform.rotation().z()));
            }
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-grip.x, -grip.y, -grip.z);
            EquipmentModelRenderer.render(model, instance, poseStack, buffer, display.texture(), packedLight);
        } finally {
            poseStack.popPose();
        }
    }

    /** 静态展示复用按定义缓存的无姿态实例，避免手持/掉落物每帧重建整棵骨骼状态。 */
    private static BakedModelInstance bakedInstanceFor(ItemStack stack, VehicleBedrockModel model) {
        ResourceLocation defId = org.ywzj.rvp.tactical.item.EquipmentStackData.readDefinitionId(stack).orElse(null);
        BakedModelInstance cached = defId == null ? null : EquipmentClientDisplays.bakedInstance(defId);
        if (cached != null && model.getBakedModel() != null && cached.baseModel() == model.getBakedModel()) {
            return cached;
        }
        return model.createBakedInstance();
    }

    private static void renderIcon(ResourceLocation icon, ItemDisplayContext context, PoseStack poseStack,
                                   MultiBufferSource buffer, int packedLight, int packedOverlay) {
        poseStack.pushPose();
        try {
            poseStack.translate(0.5D, 0.5D, 0.5D);
            if (context == ItemDisplayContext.FIXED) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                poseStack.translate(0.0D, 0.0D, -0.5D);
            }
            VertexConsumer consumer = buffer.getBuffer(RenderType.entityTranslucent(icon));
            SLOT_MODEL.renderToBuffer(poseStack, consumer, packedLight, packedOverlay, 1.0F, 1.0F, 1.0F, 1.0F);
        } finally {
            poseStack.popPose();
        }
    }

    private static String contextKey(ItemDisplayContext context) {
        return switch (context) {
            case NONE -> "none";
            case GUI -> "gui";
            case FIXED -> "fixed";
            case GROUND -> "ground";
            case HEAD -> "head";
            case FIRST_PERSON_LEFT_HAND -> "first_person_left_hand";
            case FIRST_PERSON_RIGHT_HAND -> "first_person_right_hand";
            case THIRD_PERSON_LEFT_HAND -> "third_person_left_hand";
            case THIRD_PERSON_RIGHT_HAND -> "third_person_right_hand";
        };
    }
}
