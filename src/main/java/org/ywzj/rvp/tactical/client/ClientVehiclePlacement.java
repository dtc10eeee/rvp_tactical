package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.client.decoration.RVP_DecorationMeshRaycast;
import org.ywzj.rvp.tactical.item.EquipmentStackData;
import org.ywzj.rvp.tactical.network.C2SPlaceOnVehicle;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.util.VectorUtil;

/**
 * 客户端饰品同款表面取点与挂点提取：按相机射线先调用本体 {@link VectorUtil#hitBone}（方块/混合模型），
 * 未命中时再调用 RVP 的 {@link RVP_DecorationMeshRaycast} 对烘焙 poly_mesh 三角形求交；除世界命中点与
 * 朝外法线外，还把饰品放置同款的骨名/骨局部偏移/局部欧拉旋转（按本模组 +Y 贴面约定绕 X 预转 90°）
 * 随 {@link C2SPlaceOnVehicle} 发给服务端，供客户端零延迟骨骼跟随渲染。
 */
public final class ClientVehiclePlacement {

    /** 与饰品放置同距离，单位格。 */
    private static final double RAY_DISTANCE = 8.0D;
    /** 与饰品放置同前向，用于从 HitBone.rotation() 还原局部法线（该四元数把 +Z 转到命中面法线）。 */
    private static final Vec3 DECORATION_FORWARD = new Vec3(0.0D, 0.0D, 1.0D);
    /** 本模组模型以 +Y 为贴面法线，饰品挂点以 +Z 为法线，需绕 X 预转 +90° 使 +Y→+Z。 */
    private static final Quaternionf Y_UP_TO_Z_FORWARD = new Quaternionf().rotationX((float) (Math.PI / 2.0D));

    private ClientVehiclePlacement() {}

    public static void sendSurfaceHit(AbstractVehicle vehicle, InteractionHand hand, ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) {
            return;
        }
        // 只有放置式（地雷）需要客户端取点；投掷式（C4）由服务端按普通投掷处理，不发命中包避免跨道具误配。
        if (!EquipmentStackData.readDefinitionId(stack)
                .map(ClientEquipmentObbModels::isPlaceable).orElse(false)) {
            return;
        }
        Vec3 hitPos = null;
        Vec3 normal = null;
        boolean hasBoneAttachment = false;
        String baseBoneName = "";
        Vec3 offsetFromBone = Vec3.ZERO;
        float selfXRot = 0.0F;
        float selfYRot = 0.0F;
        float selfZRot = 0.0F;
        float scale = 1.0F;
        BakedModelInstance modelInstance = vehicle.getVehicleModelInstance();
        if (modelInstance != null) {
            Vec3 start = mc.gameRenderer.getMainCamera().getPosition();
            Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
            Vec3 end = start.add(look.scale(RAY_DISTANCE));
            VectorUtil.HitBone hitBone = null;
            try {
                hitBone = VectorUtil.hitBone(vehicle, start, end, DECORATION_FORWARD);
                if (hitBone == null) {
                    hitBone = RVP_DecorationMeshRaycast.raycast(vehicle, start, end, DECORATION_FORWARD);
                }
            } catch (RuntimeException ignored) {
                hitBone = null;
            }
            if (hitBone != null) {
                hitPos = hitBone.position();
                normal = worldNormal(vehicle, modelInstance, hitBone, start, hitPos);
                if (normal != null) {
                    hasBoneAttachment = true;
                    baseBoneName = hitBone.boneName() == null ? "" : hitBone.boneName();
                    offsetFromBone = hitBone.offset();
                    Quaternionf localRotation = localAttachmentRotation(hitBone.rotation());
                    Vector3f euler = new Vector3f();
                    localRotation.getEulerAnglesYXZ(euler);
                    selfXRot = (float) Math.toDegrees(euler.x);
                    selfYRot = (float) Math.toDegrees(-euler.y);
                    selfZRot = (float) Math.toDegrees(euler.z);
                }
            }
        }
        boolean hasSurface = hitPos != null && normal != null;
        TacticalNetwork.CHANNEL.sendToServer(new C2SPlaceOnVehicle(vehicle.getId(), hasSurface,
                hasSurface ? hitPos : Vec3.ZERO, hasSurface ? normal : Vec3.ZERO, hand,
                hasBoneAttachment, baseBoneName, offsetFromBone, selfXRot, selfYRot, selfZRot, scale));
    }

    /** 饰品挂点局部旋转（+Z 对齐命中面法线）叠加本模组 +Y 贴面预转，放置式与渲染侧吸附共用同一口径。 */
    static Quaternionf localAttachmentRotation(Quaternionf hitRotation) {
        return new Quaternionf(hitRotation).mul(Y_UP_TO_Z_FORWARD);
    }

    /** 把 HitBone 的骨局部法线经骨骼全局旋转与载具姿态换算到世界系，并保证朝向相机一侧。 */
    private static Vec3 worldNormal(AbstractVehicle vehicle, BakedModelInstance modelInstance,
                                    VectorUtil.HitBone hitBone, Vec3 cameraPos, Vec3 hitPos) {
        Vector3f localNormal = hitBone.rotation().transform(new Vector3f(0.0F, 0.0F, 1.0F));
        if (localNormal.lengthSquared() < 1.0E-10F) {
            return fallbackNormal(cameraPos, hitPos);
        }
        localNormal.normalize();
        Vector3f modelNormal = new Vector3f(localNormal);
        if (hitBone.attachmentBoneIndex() >= 0) {
            Matrix4f boneToModel = modelInstance.getGlobalTransform(hitBone.attachmentBoneIndex());
            if (boneToModel != null) {
                Quaternionf boneRotation = new Quaternionf();
                boneToModel.getUnnormalizedRotation(boneRotation);
                if (boneRotation.lengthSquared() > 1.0E-10F) {
                    boneRotation.normalize();
                    modelNormal = boneRotation.transform(new Vector3f(localNormal));
                }
            }
        }
        Vector3f worldNormal = vehicle.rotYXZ().transform(modelNormal);
        if (worldNormal.lengthSquared() < 1.0E-10F) {
            return fallbackNormal(cameraPos, hitPos);
        }
        worldNormal.normalize();
        Vec3 normal = new Vec3(worldNormal.x, worldNormal.y, worldNormal.z);
        Vec3 toCamera = cameraPos.subtract(hitPos);
        if (toCamera.lengthSqr() > 1.0E-8D && normal.dot(toCamera) < 0.0D) {
            normal = normal.scale(-1.0D);
        }
        return normal;
    }

    private static Vec3 fallbackNormal(Vec3 cameraPos, Vec3 hitPos) {
        Vec3 toCamera = cameraPos.subtract(hitPos);
        return toCamera.lengthSqr() > 1.0E-8D ? toCamera.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
    }
}
