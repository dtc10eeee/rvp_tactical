package org.ywzj.rvp.tactical.client.render;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.client.ClientEquipmentAttachments;
import org.ywzj.rvp.tactical.client.ClientEquipmentObbModels;
import org.ywzj.rvp.tactical.client.EquipmentClientDisplays;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 道具弹体模型渲染器：RVP 武器 display 已改为空模型（只隐藏其自身渲染），这里接管渲染。
 * <ul>
 *   <li>贴在载具上的道具：按服务端同步的饰品同款骨挂点（骨名/骨局部偏移/局部旋转）直接乘宿主载具
 *       当前渲染姿态与骨骼全局变换绘制，零网络延迟并跟随炮塔等骨骼运动；</li>
 *   <li>飞行中或落在地面的道具：按实体位置与朝向绘制道具显示定义模型。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentEntityRenderer {

    private EquipmentEntityRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        float partialTick = event.getPartialTick();
        Vec3 cameraPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        boolean drew = false;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof RVP_BombEntity bomb)) {
                continue;
            }
            ResourceLocation definitionId = resolveDefinitionId(bomb);
            if (definitionId == null) {
                continue;
            }
            EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(definitionId).orElse(null);
            if (entry == null || entry.model() == null) {
                continue;
            }
            BakedModelInstance instance = EquipmentClientDisplays.bakedInstance(definitionId);
            if (instance == null) {
                continue;
            }
            ResourceLocation texture = entry.display().texture();
            ClientEquipmentAttachments.ClientAttachment attachment = ClientEquipmentAttachments.get(bomb.getId());
            if (attachment != null && renderAttached(level, bomb.getId(), attachment, entry.model(), instance, texture,
                    poseStack, bufferSource, partialTick, cameraPos)) {
                drew = true;
                continue;
            }
            renderAtEntity(bomb, entry.model(), instance, texture, poseStack, bufferSource, level, partialTick, cameraPos);
            drew = true;
        }
        if (drew) {
            bufferSource.endBatch();
        }
    }

    private static ResourceLocation resolveDefinitionId(RVP_BombEntity bomb) {
        ResourceLocation weaponId = bomb.getWeaponId();
        if (weaponId == null) {
            return null;
        }
        ResourceLocation definitionId = ClientEquipmentObbModels.definitionForWeapon(weaponId).orElse(null);
        if (definitionId != null) {
            return definitionId;
        }
        return EquipmentClientDisplays.entry(weaponId).isPresent() ? weaponId : null;
    }

    /** 饰品 DecorationUnit 同款姿态：宿主位置/姿态 → 骨骼全局变换 → 骨局部偏移/缩放/旋转 → 道具模型。 */
    private static boolean renderAttached(ClientLevel level, int bombEntityId,
                                          ClientEquipmentAttachments.ClientAttachment attachment,
                                          VehicleBedrockModel model, BakedModelInstance instance,
                                          ResourceLocation texture, PoseStack poseStack,
                                          MultiBufferSource.BufferSource bufferSource, float partialTick,
                                          Vec3 cameraPos) {
        Entity hostEntity = level.getEntity(attachment.hostEntityId());
        if (!(hostEntity instanceof AbstractVehicle host) || !host.isAlive()) {
            return false;
        }
        attachment = ClientEquipmentAttachments.resolveSnap(bombEntityId, host, attachment);
        Vec3 hostPos = host.getPosition(partialTick);
        Quaternionf hostRotation = host.rotYXZ(partialTick);
        Vec3 root = host.centerOffset;
        BakedModelInstance vehicleInstance = host.getVehicleModelInstance();
        int boneIndex = -1;
        String boneName = attachment.baseBoneName();
        if (boneName != null && !boneName.isEmpty()) {
            // 骨挂点找不到对应骨骼时退回实体位置渲染，避免用骨局部偏移按根空间错误摆放。
            if (vehicleInstance == null) {
                return false;
            }
            int index = vehicleInstance.getIndex(boneName);
            if (index < 0 || vehicleInstance.getBone(index) == null) {
                return false;
            }
            boneIndex = index;
        }
        int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(host, partialTick);
        poseStack.pushPose();
        try {
            poseStack.translate(hostPos.x - cameraPos.x, hostPos.y - cameraPos.y, hostPos.z - cameraPos.z);
            poseStack.rotateAround(hostRotation, (float) root.x, (float) root.y, (float) root.z);
            if (boneIndex >= 0) {
                vehicleInstance.mulGlobalTransform(poseStack, boneIndex);
            }
            Vec3 offset = attachment.offsetFromBone();
            poseStack.translate(offset.x, offset.y, offset.z);
            poseStack.scale(attachment.scale(), attachment.scale(), attachment.scale());
            poseStack.mulPose(attachment.localRotation());
            model.renderToBuffer(instance, poseStack, bufferSource, texture, light);
        } finally {
            poseStack.popPose();
        }
        return true;
    }

    private static void renderAtEntity(RVP_BombEntity bomb, VehicleBedrockModel model, BakedModelInstance instance,
                                       ResourceLocation texture, PoseStack poseStack,
                                       MultiBufferSource.BufferSource bufferSource, ClientLevel level,
                                       float partialTick, Vec3 cameraPos) {
        Vec3 pos = bomb.getPosition(partialTick);
        float yaw = Mth.rotLerp(partialTick, bomb.yRotO, bomb.getYRot());
        float pitch = Mth.rotLerp(partialTick, bomb.xRotO, bomb.getXRot());
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(bomb.getLightProbePosition(partialTick)));
        poseStack.pushPose();
        try {
            poseStack.translate(pos.x - cameraPos.x, pos.y - cameraPos.y, pos.z - cameraPos.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
            model.renderToBuffer(instance, poseStack, bufferSource, texture, light);
        } finally {
            poseStack.popPose();
        }
    }
}
