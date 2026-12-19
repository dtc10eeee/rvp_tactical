package org.ywzj.rvp.tactical.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.util.VectorUtil;

/**
 * 客户端持有的“待发弹实体 → 宿主载具挂点”映射（服务端 S2CEquipmentAttachment 同步）。
 * 挂点语义与饰品 DecorationUnit 完全一致：baseBoneName + 骨局部 offset + 局部欧拉旋转，
 * 渲染时直接乘宿主载具当前渲染姿态与骨骼全局变换，因此没有实体网络延迟且跟随炮塔等骨骼转动。
 * 服务端只有 OBB 命中信息时收到的是宿主局部空间的表面吸附提示（SnapHint），渲染首帧起在客户端
 * 烘焙渲染网格上解析成骨挂点并缓存；解析不到网格时按提示回退根挂点绘制。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientEquipmentAttachments {

    /** 渲染侧表面吸附提示（宿主局部模型空间）：OBB 命中位置、朝外法线、飞行来向。 */
    public record SnapHint(Vec3 localPos, Vec3 localNormal, Vec3 localApproach) {}

    public record ClientAttachment(int hostEntityId, ResourceLocation definitionId, String baseBoneName,
                                   Vec3 offsetFromBone, float scale, Quaternionf localRotation,
                                   @Nullable SnapHint snapHint) {
    }

    private static final Map<Integer, ClientAttachment> ATTACHMENTS = new ConcurrentHashMap<>();

    private ClientEquipmentAttachments() {}

    public static void put(int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                           String baseBoneName, Vec3 offsetFromBone,
                           float selfXRot, float selfYRot, float selfZRot, float scale) {
        float safeScale = (Float.isFinite(scale) && scale > 1.0E-4F) ? scale : 1.0F;
        Quaternionf localRotation = new Quaternionf().rotateYXZ(
                (float) Math.toRadians(-selfYRot),
                (float) Math.toRadians(selfXRot),
                (float) Math.toRadians(selfZRot));
        ATTACHMENTS.put(bombEntityId, new ClientAttachment(hostEntityId, definitionId,
                baseBoneName == null ? "" : baseBoneName, offsetFromBone == null ? Vec3.ZERO : offsetFromBone,
                safeScale, localRotation, null));
    }

    /** 宿主局部空间的表面吸附提示（服务端只有 OBB 命中信息时下发），等渲染网格可用时就地解析骨挂点。 */
    public static void putSnap(int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                               Vec3 localPos, Vec3 localNormal, Vec3 localApproach) {
        SnapHint hint = new SnapHint(
                localPos == null ? Vec3.ZERO : localPos,
                localNormal == null ? Vec3.ZERO : localNormal,
                localApproach == null ? Vec3.ZERO : localApproach);
        ATTACHMENTS.put(bombEntityId, new ClientAttachment(hostEntityId, definitionId, "", Vec3.ZERO, 1.0F,
                new Quaternionf(), hint));
    }

    /**
     * 把表面吸附提示解析成饰品同款骨挂点（客户端本地网格求点，零往返）。宿主渲染模型尚未就绪时
     * 本帧只按提示根挂点兜底且不缓存，模型就绪后仍会继续解析；网格求点未命中则缓存根挂点兜底。
     */
    public static ClientAttachment resolveSnap(int bombEntityId, AbstractVehicle host, ClientAttachment attachment) {
        SnapHint hint = attachment.snapHint();
        if (hint == null) {
            return attachment;
        }
        if (host.getVehicleModelInstance() == null || host.getVehicleModelInstance().baseModel() == null) {
            return rootFallbackAttachment(attachment, hint);
        }
        VectorUtil.HitBone hit = ClientMeshSnap.find(host, hint);
        ClientAttachment resolved = hit == null
                ? rootFallbackAttachment(attachment, hint)
                : new ClientAttachment(attachment.hostEntityId(), attachment.definitionId(),
                        hit.boneName() == null ? "" : hit.boneName(), hit.offset(), 1.0F,
                        ClientVehiclePlacement.localAttachmentRotation(hit.rotation()), null);
        ATTACHMENTS.replace(bombEntityId, attachment, resolved);
        return resolved;
    }

    /** 网格解析失败时的根挂点兜底：模型空间点与法线直接取服务端提示，姿态口径与饰品 +Y 贴面一致。 */
    private static ClientAttachment rootFallbackAttachment(ClientAttachment attachment, SnapHint hint) {
        Vector3f localNormal = hint.localNormal().toVector3f();
        if (localNormal.lengthSquared() < 1.0E-10F) {
            localNormal.set(0.0F, 1.0F, 0.0F);
        } else {
            localNormal.normalize();
        }
        Quaternionf localRotation = ClientVehiclePlacement.localAttachmentRotation(
                new Quaternionf().rotationTo(new Vector3f(0.0F, 0.0F, 1.0F), localNormal));
        return new ClientAttachment(attachment.hostEntityId(), attachment.definitionId(), "", hint.localPos(),
                1.0F, localRotation, null);
    }

    public static void remove(int bombEntityId) {
        ATTACHMENTS.remove(bombEntityId);
    }

    public static ClientAttachment get(int bombEntityId) {
        return ATTACHMENTS.get(bombEntityId);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ATTACHMENTS.clear();
        ClientEquipmentObbModels.clear();
        org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog.clear();
        org.ywzj.rvp.tactical.data.EquipmentClientCatalog.clear();
    }

    /** 重生/切换维度后实体 ID 空间随 ClientLevel 改变，清空旧挂点；服务端会补发当前维度挂点。 */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        ATTACHMENTS.clear();
    }
}
