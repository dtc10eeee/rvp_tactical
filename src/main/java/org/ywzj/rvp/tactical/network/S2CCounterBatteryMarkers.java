package org.ywzj.rvp.tactical.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import org.ywzj.rvp.tactical.client.CounterBatteryClientState;

/** 反炮兵雷达危险标记同步：服务端按同阵营过滤后整包下发当前维度全部可见标记（剩余刻数倒计时）。 */
public record S2CCounterBatteryMarkers(ResourceLocation dimension, List<Entry> markers) {

    public record Entry(long id, double x, double y, double z, int remainingTicks, int totalTicks, int color) {}

    public static void encode(S2CCounterBatteryMarkers message, FriendlyByteBuf buf) {
        buf.writeResourceLocation(message.dimension());
        buf.writeVarInt(message.markers().size());
        for (Entry entry : message.markers()) {
            buf.writeLong(entry.id());
            buf.writeDouble(entry.x());
            buf.writeDouble(entry.y());
            buf.writeDouble(entry.z());
            buf.writeVarInt(entry.remainingTicks());
            buf.writeVarInt(entry.totalTicks());
            buf.writeInt(entry.color());
        }
    }

    public static S2CCounterBatteryMarkers decode(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        int size = buf.readVarInt();
        List<Entry> markers = new ArrayList<>(Math.min(size, 256));
        for (int i = 0; i < size; i++) {
            markers.add(new Entry(buf.readLong(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readVarInt(), buf.readVarInt(), buf.readInt()));
        }
        return new S2CCounterBatteryMarkers(dimension, markers);
    }

    public static void handle(S2CCounterBatteryMarkers message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> CounterBatteryClientState.replace(message.dimension(), message.markers()));
        context.get().setPacketHandled(true);
    }
}
