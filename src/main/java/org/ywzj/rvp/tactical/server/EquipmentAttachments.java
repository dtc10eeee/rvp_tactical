package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.network.S2CEquipmentAttachment;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 贴附道具的服务端挂点登记：记录每枚已贴到载具上的道具相对宿主的饰品同款挂点
 * （骨名 + 骨局部偏移 + 局部旋转/缩放），并广播给客户端做无网络延迟的宿主骨骼跟随渲染。
 * 服务端只有 OBB 命中信息时（飞行弹体贴载具/放置兜底）登记宿主局部空间的表面吸附提示，
 * 由客户端在宿主渲染网格上就地解析骨挂点（渲染侧吸附）；客户端渲染不再依赖 RVP 弹体位置同步，
 * 服务端弹体仍负责触发/爆炸/殉爆等玩法。
 */
public final class EquipmentAttachments {

    /** 宿主局部模型空间的表面吸附提示：命中位置、朝外法线、飞行来向。 */
    public record SnapHint(Vec3 localPos, Vec3 localNormal, Vec3 localApproach) {}

    public record Attachment(UUID bombUuid, int bombEntityId, UUID hostUuid, int hostEntityId,
                             ResourceLocation definitionId, ResourceLocation dimension,
                             String baseBoneName, Vec3 offsetFromBone,
                             float selfXRot, float selfYRot, float selfZRot, float scale,
                             @Nullable SnapHint snapHint) {
    }

    private static final Map<UUID, Attachment> ATTACHMENTS = new HashMap<>();

    private EquipmentAttachments() {}

    /** 停服/退图时丢弃全部挂点登记，避免整合服跨世界残留。 */
    public static void clear() {
        ATTACHMENTS.clear();
    }

    /** 按客户端饰品射线命中得到的 HitBone 挂点登记（根/骨挂点由 HitBone 决定）。 */
    public static void attach(RVP_BombEntity bomb, AbstractVehicle host, ResourceLocation definitionId,
                              String baseBoneName, Vec3 offsetFromBone,
                              float selfXRot, float selfYRot, float selfZRot, float scale) {
        Attachment attachment = new Attachment(bomb.getUUID(), bomb.getId(), host.getUUID(), host.getId(),
                definitionId, bomb.level().dimension().location(), baseBoneName == null ? "" : baseBoneName,
                offsetFromBone == null ? Vec3.ZERO : offsetFromBone,
                selfXRot, selfYRot, selfZRot, scale, null);
        registerAndBroadcast(bomb, attachment);
    }

    /**
     * 没有客户端 HitBone 信息时（飞行弹体贴到载具或服务端 OBB 兜底放置）：登记宿主局部模型空间的
     * 表面吸附提示（OBB 命中点、朝外法线、飞行来向），由客户端渲染侧在宿主网格上按来向/最近开阔面
     * 解析成饰品同款骨挂点；客户端拿不到网格时按提示回退根挂点绘制。
     */
    public static void attachPendingSnap(RVP_BombEntity bomb, AbstractVehicle host, ResourceLocation definitionId,
                                         Vec3 worldPos, Vec3 worldNormal, Vec3 worldApproach) {
        Quaternionf inverse = new Quaternionf(host.rotYXZ()).invert();
        Vector3f root = host.centerOffset.toVector3f();
        Vec3 hostPos = host.position();
        // 与客户端网格射线同口径：模型点 = rot⁻¹·(世界点 - 宿主位置 - 根偏移) + 根偏移。
        Vector3f localPos = new Vector3f(
                (float) (worldPos.x - hostPos.x),
                (float) (worldPos.y - hostPos.y),
                (float) (worldPos.z - hostPos.z));
        localPos.sub(root);
        inverse.transform(localPos);
        localPos.add(root);
        Vector3f localNormal = new Vector3f((float) worldNormal.x, (float) worldNormal.y, (float) worldNormal.z);
        inverse.transform(localNormal);
        if (localNormal.lengthSquared() > 1.0E-10F) {
            localNormal.normalize();
        } else {
            localNormal.set(0.0F, 1.0F, 0.0F);
        }
        Vector3f localApproach = new Vector3f((float) worldApproach.x, (float) worldApproach.y,
                (float) worldApproach.z);
        inverse.transform(localApproach);
        if (localApproach.lengthSquared() > 1.0E-10F) {
            localApproach.normalize();
        } else {
            localApproach.set(localNormal).negate();
        }
        SnapHint hint = new SnapHint(
                new Vec3(localPos.x, localPos.y, localPos.z),
                new Vec3(localNormal.x, localNormal.y, localNormal.z),
                new Vec3(localApproach.x, localApproach.y, localApproach.z));
        registerAndBroadcast(bomb, new Attachment(bomb.getUUID(), bomb.getId(), host.getUUID(), host.getId(),
                definitionId, bomb.level().dimension().location(), "", Vec3.ZERO, 0.0F, 0.0F, 0.0F, 1.0F, hint));
    }

    /** 仅保留仍存活的弹体挂点，其余广播移除（弹体被引爆/移除/消失时调用）。 */
    public static void retain(Set<UUID> aliveBombs) {
        if (ATTACHMENTS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Attachment>> iterator = ATTACHMENTS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Attachment> entry = iterator.next();
            if (aliveBombs.contains(entry.getKey())) {
                continue;
            }
            iterator.remove();
            broadcastToDimension(entry.getValue().dimension(),
                    S2CEquipmentAttachment.remove(entry.getValue().bombEntityId()));
        }
    }

    public static void syncAllTo(ServerPlayer player) {
        ResourceLocation dimension = player.serverLevel().dimension().location();
        for (Attachment attachment : ATTACHMENTS.values()) {
            // 实体 ID 仅在各自维度内唯一，跨维度挂点不能发给不在该维度的玩家。
            if (!dimension.equals(attachment.dimension())) {
                continue;
            }
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packetOf(attachment));
        }
    }

    private static void registerAndBroadcast(RVP_BombEntity bomb, Attachment attachment) {
        ATTACHMENTS.put(attachment.bombUuid(), attachment);
        if (bomb.level() instanceof ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packetOf(attachment));
            }
        }
    }

    private static void broadcastToDimension(ResourceLocation dimension, S2CEquipmentAttachment message) {
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.serverLevel().dimension().location().equals(dimension)) {
                TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
            }
        }
    }

    private static S2CEquipmentAttachment packetOf(Attachment attachment) {
        SnapHint hint = attachment.snapHint();
        if (hint != null) {
            return S2CEquipmentAttachment.setPendingSnap(attachment.bombEntityId(), attachment.hostEntityId(),
                    attachment.definitionId(), hint.localPos(), hint.localNormal(), hint.localApproach());
        }
        return S2CEquipmentAttachment.set(attachment.bombEntityId(), attachment.hostEntityId(),
                attachment.definitionId(), attachment.baseBoneName(), attachment.offsetFromBone(),
                attachment.selfXRot(), attachment.selfYRot(), attachment.selfZRot(), attachment.scale());
    }
}
