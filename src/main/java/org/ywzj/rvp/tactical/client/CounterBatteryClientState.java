package org.ywzj.rvp.tactical.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.ywzj.rvp.tactical.network.S2CCounterBatteryMarkers;

/** 客户端危险标记状态：由反炮兵雷达 S2C 包整体替换，每客户端刻递减剩余时间。 */
public final class CounterBatteryClientState {

    public record Marker(long id, double x, double y, double z, int remainingTicks, int totalTicks, int color) {}

    private static ResourceLocation dimension;
    private static List<Marker> markers = List.of();

    private CounterBatteryClientState() {}

    public static void replace(ResourceLocation levelDimension, List<S2CCounterBatteryMarkers.Entry> entries) {
        dimension = levelDimension;
        List<Marker> next = new ArrayList<>();
        if (entries != null) {
            for (S2CCounterBatteryMarkers.Entry entry : entries) {
                if (entry.remainingTicks() > 0) {
                    next.add(new Marker(entry.id(), entry.x(), entry.y(), entry.z(),
                            entry.remainingTicks(), entry.totalTicks(), entry.color()));
                }
            }
        }
        markers = List.copyOf(next);
    }

    public static void tick() {
        if (markers.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (dimension != null && mc.level != null
                && !dimension.equals(mc.level.dimension().location())) {
            markers = List.of();
            return;
        }
        List<Marker> next = new ArrayList<>(markers.size());
        for (Marker marker : markers) {
            int remaining = marker.remainingTicks() - 1;
            if (remaining > 0) {
                next.add(new Marker(marker.id(), marker.x(), marker.y(), marker.z(),
                        remaining, marker.totalTicks(), marker.color()));
            }
        }
        markers = List.copyOf(next);
    }

    public static List<Marker> markers() {
        Minecraft mc = Minecraft.getInstance();
        if (dimension != null && mc.level != null && !dimension.equals(mc.level.dimension().location())) {
            return List.of();
        }
        return markers;
    }

    public static List<Marker> markersFor(ResourceLocation levelDimension) {
        if (dimension == null || !dimension.equals(levelDimension)) {
            return List.of();
        }
        return markers;
    }

    public static void clear() {
        dimension = null;
        markers = List.of();
    }
}
