package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.server.EquipmentVehicleInteractHandler;

/**
 * 客户端饰品同款射线命中结果：右键载具放置时上行命中点/法线，以及饰品 HitBone 的骨名/骨局部偏移/局部旋转，
 * 服务端按该点生成贴附弹体，并把骨挂点同步给客户端做无延迟渲染。
 */
public final class C2SPlaceOnVehicle {

    private final int vehicleId;
    private final boolean hasSurface;
    private final Vec3 hitPos;
    private final Vec3 normal;
    private final InteractionHand hand;
    private final boolean hasBoneAttachment;
    private final String baseBoneName;
    private final Vec3 offsetFromBone;
    private final float selfXRot;
    private final float selfYRot;
    private final float selfZRot;
    private final float scale;

    public C2SPlaceOnVehicle(int vehicleId, boolean hasSurface, Vec3 hitPos, Vec3 normal, InteractionHand hand,
                             boolean hasBoneAttachment, String baseBoneName, Vec3 offsetFromBone,
                             float selfXRot, float selfYRot, float selfZRot, float scale) {
        this.vehicleId = vehicleId;
        this.hasSurface = hasSurface;
        this.hitPos = hitPos;
        this.normal = normal;
        this.hand = hand;
        this.hasBoneAttachment = hasBoneAttachment;
        this.baseBoneName = baseBoneName;
        this.offsetFromBone = offsetFromBone;
        this.selfXRot = selfXRot;
        this.selfYRot = selfYRot;
        this.selfZRot = selfZRot;
        this.scale = scale;
    }

    public int vehicleId() {
        return vehicleId;
    }

    public boolean hasSurface() {
        return hasSurface;
    }

    public Vec3 hitPos() {
        return hitPos;
    }

    public Vec3 normal() {
        return normal;
    }

    public InteractionHand hand() {
        return hand;
    }

    public boolean hasBoneAttachment() {
        return hasBoneAttachment;
    }

    public String baseBoneName() {
        return baseBoneName;
    }

    public Vec3 offsetFromBone() {
        return offsetFromBone;
    }

    public float selfXRot() {
        return selfXRot;
    }

    public float selfYRot() {
        return selfYRot;
    }

    public float selfZRot() {
        return selfZRot;
    }

    public float scale() {
        return scale;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(vehicleId);
        buf.writeBoolean(hasSurface);
        buf.writeDouble(hitPos.x);
        buf.writeDouble(hitPos.y);
        buf.writeDouble(hitPos.z);
        buf.writeDouble(normal.x);
        buf.writeDouble(normal.y);
        buf.writeDouble(normal.z);
        buf.writeEnum(hand);
        buf.writeBoolean(hasBoneAttachment);
        if (hasBoneAttachment) {
            buf.writeUtf(baseBoneName == null ? "" : baseBoneName);
            buf.writeDouble(offsetFromBone.x);
            buf.writeDouble(offsetFromBone.y);
            buf.writeDouble(offsetFromBone.z);
            buf.writeFloat(selfXRot);
            buf.writeFloat(selfYRot);
            buf.writeFloat(selfZRot);
            buf.writeFloat(scale);
        }
    }

    public static C2SPlaceOnVehicle decode(FriendlyByteBuf buf) {
        int vehicleId = buf.readVarInt();
        boolean hasSurface = buf.readBoolean();
        Vec3 hitPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 normal = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        InteractionHand hand = buf.readEnum(InteractionHand.class);
        boolean hasBoneAttachment = buf.readBoolean();
        String baseBoneName = "";
        Vec3 offsetFromBone = Vec3.ZERO;
        float selfXRot = 0.0F;
        float selfYRot = 0.0F;
        float selfZRot = 0.0F;
        float scale = 1.0F;
        if (hasBoneAttachment) {
            baseBoneName = buf.readUtf();
            offsetFromBone = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            selfXRot = buf.readFloat();
            selfYRot = buf.readFloat();
            selfZRot = buf.readFloat();
            scale = buf.readFloat();
        }
        return new C2SPlaceOnVehicle(vehicleId, hasSurface, hitPos, normal, hand,
                hasBoneAttachment, baseBoneName, offsetFromBone, selfXRot, selfYRot, selfZRot, scale);
    }

    public void handle(Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> EquipmentVehicleInteractHandler.handleClientSurface(player, this));
        }
        context.setPacketHandled(true);
    }
}
