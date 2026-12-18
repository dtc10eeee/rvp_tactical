package org.ywzj.rvp.tactical.client.render;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.ywzj.rvp.tactical.client.EquipmentClientDisplays;
import org.ywzj.rvp.tactical.client.EquipmentModelRenderer;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.entity.PlacedDeviceEntity;

/**
 * 自管放置设备实体渲染：按实体同步的定义 ID 复用显示定义的已烘焙模型，
 * 优先使用 {@code deployed} 展示变换（缺省回退 {@code ground}）。
 * 真实设备模型到位前使用占位模型；即使模型缺失也只跳过绘制，不能因缺少渲染器崩溃。
 */
public final class PlacedDeviceRenderer extends EntityRenderer<PlacedDeviceEntity> {

    public PlacedDeviceRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(PlacedDeviceEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
        if (entity.isInvisible()) {
            return;
        }
        EquipmentClientDisplays.ClientEntry entry =
                EquipmentClientDisplays.entry(entity.getDefinitionId()).orElse(null);
        if (entry == null || entry.model() == null) {
            return;
        }
        BakedModelInstance instance = EquipmentClientDisplays.bakedInstance(entity.getDefinitionId());
        if (instance == null) {
            return;
        }
        EquipmentDisplay.Transform transform = entry.display().transforms().get("deployed");
        if (transform == null) {
            transform = entry.display().transforms().get("ground");
        }
        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(
                    -Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
            if (transform != null) {
                if (transform.translation() != null) {
                    poseStack.translate(transform.translation().x(), transform.translation().y(),
                            transform.translation().z());
                }
                if (transform.rotation() != null) {
                    poseStack.mulPose(Axis.XP.rotationDegrees((float) transform.rotation().x()));
                    poseStack.mulPose(Axis.YP.rotationDegrees((float) transform.rotation().y()));
                    poseStack.mulPose(Axis.ZP.rotationDegrees((float) transform.rotation().z()));
                }
                if (transform.scale() != null) {
                    poseStack.scale((float) transform.scale().x(), (float) transform.scale().y(),
                            (float) transform.scale().z());
                }
            }
            EquipmentModelRenderer.render(entry.model(), instance, poseStack, buffer,
                    entry.display().texture(), packedLight);
        } finally {
            poseStack.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(PlacedDeviceEntity entity) {
        return EquipmentClientDisplays.entry(entity.getDefinitionId())
                .map(entry -> entry.display().texture())
                .orElseGet(() -> new ResourceLocation("minecraft", "textures/entity/steve.png"));
    }
}
