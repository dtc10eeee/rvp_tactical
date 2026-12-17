package org.ywzj.rvp.tactical.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/**
 * 客户端持有的“待发弹实体 → 宿主载具骨挂点”映射（服务端 S2CEquipmentAttachment 同步）。
 * 挂点语义与饰品 DecorationUnit 完全一致：baseBoneName + 骨局部 offset + 局部欧拉旋转，
 * 渲染时直接乘宿主载具当前渲染姿态与骨骼全局变换，因此没有实体网络延迟且跟随炮塔等骨骼转动。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientEquipmentAttachments {

    public record ClientAttachment(int hostEntityId, ResourceLocation definitionId, String baseBoneName,
                                   Vec3 offsetFromBone, float scale, Quaternionf localRotation) {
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
                safeScale, localRotation));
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
    }
}
