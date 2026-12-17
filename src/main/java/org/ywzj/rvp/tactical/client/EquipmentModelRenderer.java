package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.ywzj.vehicle.client.render.ModRenderTypes;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;

/** 第一人称、第三人称与掉落物共用同一条镜片材质路径。 */
public final class EquipmentModelRenderer {
    /** 双面薄片的单面不透明度，保留原纹理色调与已有 alpha。 */
    private static final float GLASS_ALPHA = 0.32F;

    private EquipmentModelRenderer() {}

    public static void render(VehicleBedrockModel model, BakedModelInstance instance, PoseStack pose,
                              MultiBufferSource buffer, ResourceLocation texture, int light) {
        int index = instance.getIndex(ScopeLensMesh.GLASS);
        var lens = index < 0 ? null : instance.getBone(index);
        if (lens == null || !lens.visible) {
            model.renderToBuffer(instance, pose, buffer, texture, light);
            return;
        }
        lens.visible = false;
        try {
            // 先交给 RVP 画不透明主体，避免 cutout 留下实心镜面。
            model.renderToBuffer(instance, pose, buffer, texture, light);
        } finally {
            lens.visible = true;
        }
        // 本体透明材质区分四边形与三角形，沿用 SBM 的父骨变换和光照。
        instance.renderSingleBone(pose, index, buffer, ModRenderTypes.cubeTransparent(texture),
                ModRenderTypes.polyMeshTransparent(texture), light, OverlayTexture.NO_OVERLAY,
                1.0F, 1.0F, 1.0F, GLASS_ALPHA, false);
    }
}
