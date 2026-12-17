package org.ywzj.rvp.tactical.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.server.EquipmentVehicleInteractHandler;

/** 客户端饰品同款 mesh 射线命中结果：右键载具放置时上行命中点/法线，服务端按该点生成贴附弹体。 */
public final class C2SPlaceOnVehicle {

    private final int vehicleId;
    private final boolean hasSurface;
    private final Vec3 hitPos;
    private final Vec3 normal;
    private final InteractionHand hand;

    public C2SPlaceOnVehicle(int vehicleId, boolean hasSurface, Vec3 hitPos, Vec3 normal, InteractionHand hand) {
        this.vehicleId = vehicleId;
        this.hasSurface = hasSurface;
        this.hitPos = hitPos;
        this.normal = normal;
        this.hand = hand;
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
    }

    public static C2SPlaceOnVehicle decode(FriendlyByteBuf buf) {
        int vehicleId = buf.readVarInt();
        boolean hasSurface = buf.readBoolean();
        Vec3 hitPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 normal = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        InteractionHand hand = buf.readEnum(InteractionHand.class);
        return new C2SPlaceOnVehicle(vehicleId, hasSurface, hitPos, normal, hand);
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
