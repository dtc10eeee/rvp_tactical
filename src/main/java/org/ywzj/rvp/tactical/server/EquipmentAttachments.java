package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.network.S2CEquipmentAttachment;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/**
 * 贴附道具的服务端挂点登记：记录每枚已贴到载具上的道具相对宿主的饰品同款挂点
 * （骨名 + 骨局部偏移 + 局部旋转/缩放），并广播给客户端做无网络延迟的宿主骨骼跟随渲染。
 * 客户端渲染不再依赖 RVP 弹体位置同步；服务端弹体仍负责触发/爆炸/殉爆等玩法。
 */
public final class EquipmentAttachments {

    public record Attachment(UUID bombUuid, int bombEntityId, UUID hostUuid, int hostEntityId,
                             ResourceLocation definitionId, String baseBoneName, Vec3 offsetFromBone,
                             float selfXRot, float selfYRot, float selfZRot, float scale) {
    }

    private static final Map<UUID, Attachment> ATTACHMENTS = new HashMap<>();

    private EquipmentAttachments() {}

    /** 按客户端饰品射线命中得到的 HitBone 挂点登记（根/骨挂点由 HitBone 决定）。 */
    public static void attach(RVP_BombEntity bomb, AbstractVehicle host, ResourceLocation definitionId,
                              String baseBoneName, Vec3 offsetFromBone,
                              float selfXRot, float selfYRot, float selfZRot, float scale) {
        Attachment attachment = new Attachment(bomb.getUUID(), bomb.getId(), host.getUUID(), host.getId(),
                definitionId, baseBoneName == null ? "" : baseBoneName,
                offsetFromBone == null ? Vec3.ZERO : offsetFromBone,
                selfXRot, selfYRot, selfZRot, scale);
        ATTACHMENTS.put(attachment.bombUuid(), attachment);
        TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), S2CEquipmentAttachment.set(
                attachment.bombEntityId(), attachment.hostEntityId(), attachment.definitionId(),
                attachment.baseBoneName(), attachment.offsetFromBone(),
                attachment.selfXRot(), attachment.selfYRot(), attachment.selfZRot(), attachment.scale()));
    }

    /**
     * 没有客户端 HitBone 信息时（服务端 OBB 兜底放置或飞行弹体贴到载具），按停靠点相对载具模型空间
     * 生成根挂点（baseBoneName 为空）：模型 +Y 对齐表面法线，和载具渲染姿态同步，无网络延迟。
     */
    public static void attachRoot(RVP_BombEntity bomb, AbstractVehicle host, ResourceLocation definitionId,
                                  Vec3 worldPos, Vec3 worldNormal) {
        Quaternionf hostRotation = host.rotYXZ();
        Vector3f root = host.centerOffset.toVector3f();
        Vec3 hostPos = host.position();
        Vector3f localOffset = new Vector3f(
                (float) (worldPos.x - hostPos.x),
                (float) (worldPos.y - hostPos.y),
                (float) (worldPos.z - hostPos.z));
        localOffset.sub(root);
        new Quaternionf(hostRotation).invert().transform(localOffset);
        localOffset.add(root);

        Vector3f localNormal = new Vector3f((float) worldNormal.x, (float) worldNormal.y, (float) worldNormal.z);
        new Quaternionf(hostRotation).invert().transform(localNormal);
        if (localNormal.lengthSquared() > 1.0E-10F) {
            localNormal.normalize();
        } else {
            localNormal.set(0.0F, 1.0F, 0.0F);
        }
        // 饰品挂点约定：局部旋转把模型 +Z 转到法线；本模组模型 +Y 为贴面方向，先绕 X 预转 +90° 把 +Y 转到 +Z。
        Quaternionf localRotation = new Quaternionf()
                .rotationTo(new Vector3f(0.0F, 0.0F, 1.0F), localNormal)
                .mul(new Quaternionf().rotationX((float) (Math.PI / 2.0D)));
        Vector3f euler = new Vector3f();
        localRotation.getEulerAnglesYXZ(euler);
        float selfXRot = (float) Math.toDegrees(euler.x);
        float selfYRot = (float) Math.toDegrees(-euler.y);
        float selfZRot = (float) Math.toDegrees(euler.z);
        attach(bomb, host, definitionId, "", new Vec3(localOffset.x, localOffset.y, localOffset.z),
                selfXRot, selfYRot, selfZRot, 1.0F);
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
            TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(),
                    S2CEquipmentAttachment.remove(entry.getValue().bombEntityId()));
        }
    }

    public static void syncAllTo(ServerPlayer player) {
        for (Attachment attachment : ATTACHMENTS.values()) {
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    S2CEquipmentAttachment.set(attachment.bombEntityId(), attachment.hostEntityId(),
                            attachment.definitionId(), attachment.baseBoneName(), attachment.offsetFromBone(),
                            attachment.selfXRot(), attachment.selfYRot(), attachment.selfZRot(), attachment.scale()));
        }
    }
}
