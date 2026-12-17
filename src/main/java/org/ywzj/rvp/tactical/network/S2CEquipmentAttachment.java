package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.ClientEquipmentAttachments;

/** 贴附在载具上的道具渲染挂点同步：按饰品同款骨挂点信息让客户端把模型直接挂在宿主骨骼变换上（零延迟、跟炮塔转）。 */
public final class S2CEquipmentAttachment {

    private final boolean attach;
    private final int bombEntityId;
    private final int hostEntityId;
    private final ResourceLocation definitionId;
    private final String baseBoneName;
    private final Vec3 offsetFromBone;
    private final float selfXRot;
    private final float selfYRot;
    private final float selfZRot;
    private final float scale;

    public S2CEquipmentAttachment(boolean attach, int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                                  String baseBoneName, Vec3 offsetFromBone,
                                  float selfXRot, float selfYRot, float selfZRot, float scale) {
        this.attach = attach;
        this.bombEntityId = bombEntityId;
        this.hostEntityId = hostEntityId;
        this.definitionId = definitionId;
        this.baseBoneName = baseBoneName;
        this.offsetFromBone = offsetFromBone;
        this.selfXRot = selfXRot;
        this.selfYRot = selfYRot;
        this.selfZRot = selfZRot;
        this.scale = scale;
    }

    public static S2CEquipmentAttachment set(int bombEntityId, int hostEntityId, ResourceLocation definitionId,
                                             String baseBoneName, Vec3 offsetFromBone,
                                             float selfXRot, float selfYRot, float selfZRot, float scale) {
        return new S2CEquipmentAttachment(true, bombEntityId, hostEntityId, definitionId,
                baseBoneName, offsetFromBone, selfXRot, selfYRot, selfZRot, scale);
    }

    public static S2CEquipmentAttachment remove(int bombEntityId) {
        return new S2CEquipmentAttachment(false, bombEntityId, -1, new ResourceLocation("minecraft", "air"),
                "", Vec3.ZERO, 0.0F, 0.0F, 0.0F, 1.0F);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(attach);
        buf.writeVarInt(bombEntityId);
        if (!attach) {
            return;
        }
        buf.writeVarInt(hostEntityId);
        buf.writeResourceLocation(definitionId);
        buf.writeUtf(baseBoneName == null ? "" : baseBoneName);
        buf.writeDouble(offsetFromBone.x);
        buf.writeDouble(offsetFromBone.y);
        buf.writeDouble(offsetFromBone.z);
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
        String baseBoneName = buf.readUtf();
        Vec3 offsetFromBone = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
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
            if (attach) {
                ClientEquipmentAttachments.put(bombEntityId, hostEntityId, definitionId, baseBoneName, offsetFromBone,
                        selfXRot, selfYRot, selfZRot, scale);
            } else {
                ClientEquipmentAttachments.remove(bombEntityId);
            }
        }));
        context.setPacketHandled(true);
    }
}
