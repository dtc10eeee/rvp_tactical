package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientEquipmentAttachments;

/**
 * 贴附在载具上的道具渲染挂点同步：按饰品同款骨挂点信息让客户端把模型直接挂在宿主骨骼变换上（零延迟、跟炮塔转）。
 * 服务端只有 OBB 命中信息时（投掷命中/放置兜底）改发宿主局部空间的表面吸附提示（命中点/法线/来向），
 * 由客户端在宿主渲染网格上就地解析骨挂点；客户端解析失败则按提示回退根挂点绘制。
 */
public final class S2CEquipmentAttachment {

    private final boolean attach;
    private final int bombEntityId;
    private final int hostEntityId;
    private final ResourceLocation definitionId;
    private final boolean surfaceSnap;
    private final String baseBoneName;
    private final Vec3 offsetFromBone;
    private final float selfXRot;
    private final float selfYRot;
    private final float selfZRot;
    private final float scale;
    private final Vec3 snapPos;
    private final Vec3 snapNormal;
    private final Vec3 snapApproach;

    private S2CEquipmentAttachment(boolean attach, int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                                   boolean surfaceSnap, String baseBoneName, Vec3 offsetFromBone,
                                   float selfXRot, float selfYRot, float selfZRot, float scale,
                                   Vec3 snapPos, Vec3 snapNormal, Vec3 snapApproach) {
        this.attach = attach;
        this.bombEntityId = bombEntityId;
        this.hostEntityId = hostEntityId;
        this.definitionId = definitionId;
        this.surfaceSnap = surfaceSnap;
        this.baseBoneName = baseBoneName;
        this.offsetFromBone = offsetFromBone;
        this.selfXRot = selfXRot;
        this.selfYRot = selfYRot;
        this.selfZRot = selfZRot;
        this.scale = scale;
        this.snapPos = snapPos;
        this.snapNormal = snapNormal;
        this.snapApproach = snapApproach;
    }

    public static S2CEquipmentAttachment set(int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                                             String baseBoneName, Vec3 offsetFromBone,
                                             float selfXRot, float selfYRot, float selfZRot, float scale) {
        return new S2CEquipmentAttachment(true, bombEntityId, hostEntityId, definitionId, false,
                baseBoneName, offsetFromBone, selfXRot, selfYRot, selfZRot, scale,
                Vec3.ZERO, Vec3.ZERO, Vec3.ZERO);
    }

    /** 表面吸附提示（宿主局部模型空间）：命中位置、朝外法线与飞行来向，客户端在渲染网格上解析成骨挂点。 */
    public static S2CEquipmentAttachment setPendingSnap(int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                                                        Vec3 localPos, Vec3 localNormal, Vec3 localApproach) {
        return new S2CEquipmentAttachment(true, bombEntityId, hostEntityId, definitionId, true, "",
                Vec3.ZERO, 0.0F, 0.0F, 0.0F, 1.0F,
                localPos == null ? Vec3.ZERO : localPos,
                localNormal == null ? Vec3.ZERO : localNormal,
                localApproach == null ? Vec3.ZERO : localApproach);
    }

    public static S2CEquipmentAttachment remove(int bombEntityId) {
        return new S2CEquipmentAttachment(false, bombEntityId, -1, new ResourceLocation("minecraft", "air"), false,
                "", Vec3.ZERO, 0.0F, 0.0F, 0.0F, 1.0F, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(attach);
        buf.writeVarInt(bombEntityId);
        if (!attach) {
            return;
        }
        buf.writeVarInt(hostEntityId);
        buf.writeResourceLocation(definitionId);
        buf.writeBoolean(surfaceSnap);
        if (surfaceSnap) {
            writeVec(buf, snapPos);
            writeVec(buf, snapNormal);
            writeVec(buf, snapApproach);
            return;
        }
        buf.writeUtf(baseBoneName == null ? "" : baseBoneName);
        writeVec(buf, offsetFromBone);
        buf.writeFloat(selfXRot);
        buf.writeFloat(selfYRot);
        buf.writeFloat(selfZRot);
        buf.writeFloat(scale);
    }

    public static S2CEquipmentAttachment decode(FriendlyByteBuf buf) {
        boolean attach = buf.readBoolean();
        int bombEntityId = buf.readVarInt();
        if (!attach) {
            return remove(bombEntityId);
        }
        int hostEntityId = buf.readVarInt();
        ResourceLocation definitionId = buf.readResourceLocation();
        boolean surfaceSnap = buf.readBoolean();
        if (surfaceSnap) {
            Vec3 localPos = readVec(buf);
            Vec3 localNormal = readVec(buf);
            Vec3 localApproach = readVec(buf);
            return setPendingSnap(bombEntityId, hostEntityId, definitionId, localPos, localNormal, localApproach);
        }
        String baseBoneName = buf.readUtf();
        Vec3 offsetFromBone = readVec(buf);
        float selfXRot = buf.readFloat();
        float selfYRot = buf.readFloat();
        float selfZRot = buf.readFloat();
        float scale = buf.readFloat();
        return set(bombEntityId, hostEntityId, definitionId, baseBoneName, offsetFromBone,
                selfXRot, selfYRot, selfZRot, scale);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (!attach) {
                ClientEquipmentAttachments.remove(bombEntityId);
                return;
            }
            if (surfaceSnap) {
                ClientEquipmentAttachments.putSnap(bombEntityId, hostEntityId, definitionId,
                        snapPos, snapNormal, snapApproach);
            } else {
                ClientEquipmentAttachments.put(bombEntityId, hostEntityId, definitionId, baseBoneName, offsetFromBone,
                        selfXRot, selfYRot, selfZRot, scale);
            }
        }));
        context.setPacketHandled(true);
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 vec) {
        buf.writeDouble(vec.x);
        buf.writeDouble(vec.y);
        buf.writeDouble(vec.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
