package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.server.StructureModelObb;
import org.ywzj.vehicle.client.render.util.OBBRenderer;
import org.ywzj.vehicle.custom.CommonAssetsManager;
import org.ywzj.vehicle.vehicle.structure.OBB;

/**
 * F3+B 调试线框：原版只画实体 AABB，不会画本模组按结构模型算出的虚拟 OBB；
 * 这里在开启实体碰撞箱显示时，为已部署（待发）的 C4/地雷叠加绘制其结构模型 OBB。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentObbDebugRenderer {

    private static final float RED = 1.0F;
    private static final float GREEN = 0.55F;
    private static final float BLUE = 0.0F;

    private EquipmentObbDebugRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null
                || !mc.getEntityRenderDispatcher().shouldRenderHitBoxes()) {
            return;
        }
        float partialTick = event.getPartialTick();
        Vec3 cameraPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer buffer = bufferSource.getBuffer(RenderType.lines());
        boolean drew = false;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof RVP_BombEntity bomb) || !bomb.rvp$isDeployed()) {
                continue;
            }
            ResourceLocation weaponId = bomb.getWeaponId();
            if (weaponId == null) {
                continue;
            }
            ResourceLocation structureId = ClientEquipmentObbModels.structureModelFor(weaponId).orElse(null);
            if (structureId == null) {
                continue;
            }
            BedrockModel model = CommonAssetsManager.structureModelManager()
                    .getStructureModel(structureId).orElse(null);
            if (model == null) {
                continue;
            }
            Vec3 pos = bomb.getPosition(partialTick);
            float yRot = Mth.lerp(partialTick, bomb.yRotO, bomb.getYRot());
            float xRot = Mth.lerp(partialTick, bomb.xRotO, bomb.getXRot());
            List<OBB> obbs = StructureModelObb.worldObbs(model, pos, yRot, xRot, 0.0F);
            if (obbs.isEmpty()) {
                continue;
            }
            poseStack.pushPose();
            try {
                poseStack.translate(pos.x - cameraPos.x, pos.y - cameraPos.y, pos.z - cameraPos.z);
                OBBRenderer.INSTANCE.render(pos, obbs, poseStack, buffer, RED, GREEN, BLUE, 1.0F);
            } finally {
                poseStack.popPose();
            }
            drew = true;
        }
        if (drew) {
            bufferSource.endBatch(RenderType.lines());
        }
    }
}
