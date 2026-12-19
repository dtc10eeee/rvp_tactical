package org.ywzj.rvp.tactical.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.data.EquipmentComponent;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.entity.PlacedDeviceEntity;
import org.ywzj.rvp.tactical.network.S2CCounterBatteryMarkers;
import org.ywzj.rvp.tactical.network.TacticalNetwork;
import org.ywzj.rvp.weapon.data.RVP_EnumWeaponKind;
import org.ywzj.rvp.weapon.data.RVP_WeaponData;
import org.ywzj.vehicle.api.event.VehicleFireEvent;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;
import org.ywzj.vehicle.vehicle.weapon.AbstractVehicleWeapon;

/**
 * 反炮兵雷达站服务端逻辑：
 * 监听载具开火事件，对每座在范围冷却就绪的雷达检查目标载具是否
 * <ul>
 *   <li>与放置者非同阵营；</li>
 *   <li>离地高度 ≥ min_altitude（默认 5 格）；</li>
 *   <li>以 ≥ min_caliber（默认 25 mm）的 RVP machinegun 射击，或发射 RVP rocket / missile；</li>
 * </ul>
 * 命中条件时在开火载具当时位置生成固定危险标记（默认 100 刻 / 5 秒），雷达进入 7 秒（140 刻）冷却，
 * 并把对放置者同阵营玩家可见的标记快照下发客户端；同时通过 {@code CounterBatteryRadarApi} 暴露给地图模组。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CounterBatteryRadarService {

    public static final int DEFAULT_MARKER_COLOR = 0xFFFF4040;
    private static final AtomicLong MARKER_IDS = new AtomicLong(1L);
    private static final Map<ServerLevel, Map<UUID, PlacedDeviceEntity>> RADARS = new IdentityHashMap<>();
    private static final Map<ServerLevel, List<ActiveMarker>> MARKERS = new IdentityHashMap<>();
    private static final Map<ServerLevel, Map<UUID, Long>> COOLDOWNS = new IdentityHashMap<>();

    public record ActiveMarker(long id, UUID radarId, UUID ownerId, @Nullable String ownerTag,
                               Vec3 position, long expireTick, int durationTicks, int color) {
    }

    private CounterBatteryRadarService() {}

    public static void register(PlacedDeviceEntity device) {
        if (!(device.level() instanceof ServerLevel level) || device.isRemoved()) {
            return;
        }
        RADARS.computeIfAbsent(level, ignored -> new HashMap<>()).put(device.getUUID(), device);
    }

    public static void unregister(PlacedDeviceEntity device) {
        if (!(device.level() instanceof ServerLevel level)) {
            return;
        }
        Map<UUID, PlacedDeviceEntity> devices = RADARS.get(level);
        if (devices != null) {
            devices.remove(device.getUUID());
        }
        Map<UUID, Long> cooldowns = COOLDOWNS.get(level);
        if (cooldowns != null) {
            cooldowns.remove(device.getUUID());
        }
    }

    /** 当前维度全部雷达站（供 ARM 接口与调试查询）。 */
    public static List<PlacedDeviceEntity> activeRadars(ServerLevel level) {
        Map<UUID, PlacedDeviceEntity> devices = RADARS.get(level);
        if (devices == null || devices.isEmpty()) {
            return List.of();
        }
        List<PlacedDeviceEntity> result = new ArrayList<>();
        for (PlacedDeviceEntity device : devices.values()) {
            if (device != null && !device.isRemoved() && radarComponent(device) != null) {
                result.add(device);
            }
        }
        return result;
    }

    public static List<ActiveMarker> activeMarkers(ServerLevel level) {
        List<ActiveMarker> markers = MARKERS.get(level);
        return markers == null ? List.of() : List.copyOf(markers);
    }

    @Nullable
    private static EquipmentComponent.CounterBatteryRadar radarComponent(PlacedDeviceEntity device) {
        EquipmentDefinition definition = ServerEquipmentCatalog.current().definition(device.getDefinitionId()).orElse(null);
        if (definition == null) {
            return null;
        }
        for (EquipmentComponent component : definition.components()) {
            if (component instanceof EquipmentComponent.CounterBatteryRadar radar) {
                return radar;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onVehicleFire(VehicleFireEvent.Post event) {
        if (event.isClientSide()) {
            return;
        }
        AbstractVehicle vehicle = event.getVehicle();
        if (vehicle == null || vehicle.isRemoved() || vehicle.isDestroyed() || !(vehicle.level() instanceof ServerLevel level)) {
            return;
        }
        Map<UUID, PlacedDeviceEntity> devices = RADARS.get(level);
        if (devices == null || devices.isEmpty()) {
            return;
        }
        long gameTime = level.getGameTime();
        // 先记录本次开火是否满足任一雷达的口径门槛（武器类型 + 口径）。
        AbstractVehicleWeapon<?> weapon = event.getWeapon();
        if (weapon == null) {
            return;
        }
        RVP_WeaponData weaponData = weapon.getData() instanceof RVP_WeaponData data ? data : null;
        if (weaponData == null) {
            return;
        }
        boolean rocketOrMissile = weaponData.getWeaponKind() == RVP_EnumWeaponKind.ROCKET
                || weaponData.getWeaponKind() == RVP_EnumWeaponKind.MISSILE;
        Float caliber = weaponData.getCaliber();
        if (!rocketOrMissile && (weaponData.getWeaponKind() != RVP_EnumWeaponKind.MACHINEGUN
                || caliber == null)) {
            return;
        }
        Iterator<PlacedDeviceEntity> iterator = devices.values().iterator();
        boolean added = false;
        while (iterator.hasNext()) {
            PlacedDeviceEntity device = iterator.next();
            if (device == null || device.isRemoved()) {
                iterator.remove();
                continue;
            }
            EquipmentComponent.CounterBatteryRadar radar = radarComponent(device);
            if (radar == null) {
                continue;
            }
            if (!rocketOrMissile && caliber < radar.minCaliber()) {
                continue;
            }
            if (!DeviceFactions.isNonFriendly(device, vehicle)) {
                continue;
            }
            if (device.distanceToSqr(vehicle) > radar.range() * radar.range()) {
                continue;
            }
            if (!isAboveGround(level, vehicle, radar.minAltitude())) {
                continue;
            }
            Map<UUID, Long> cooldowns = COOLDOWNS.computeIfAbsent(level, ignored -> new HashMap<>());
            long readyAt = cooldowns.getOrDefault(device.getUUID(), Long.MIN_VALUE);
            if (gameTime < readyAt) {
                continue;
            }
            cooldowns.put(device.getUUID(), gameTime + Math.max(0, radar.cooldownTicks()));
            if (device.getOwnerUuid() == null) {
                continue;
            }
            ActiveMarker marker = new ActiveMarker(MARKER_IDS.getAndIncrement(), device.getUUID(),
                    device.getOwnerUuid(), device.getOwnerTag(), vehicle.position(),
                    gameTime + Math.max(1, radar.markDurationTicks()), Math.max(1, radar.markDurationTicks()),
                    DEFAULT_MARKER_COLOR);
            MARKERS.computeIfAbsent(level, ignored -> new ArrayList<>()).add(marker);
            added = true;
        }
        if (added) {
            broadcast(level);
        }
    }

    private static boolean isAboveGround(ServerLevel level, AbstractVehicle vehicle, double minAltitude) {
        int bx = Mth.floor(vehicle.getX());
        int bz = Mth.floor(vehicle.getZ());
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        return vehicle.getBoundingBox().minY - ground >= minAltitude;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (ServerLevel level : server.getAllLevels()) {
            List<ActiveMarker> markers = MARKERS.get(level);
            if (markers == null || markers.isEmpty()) {
                continue;
            }
            long gameTime = level.getGameTime();
            boolean changed = markers.removeIf(marker -> marker.expireTick() <= gameTime);
            if (changed) {
                if (markers.isEmpty()) {
                    MARKERS.remove(level);
                }
                broadcast(level);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof PlacedDeviceEntity device) {
            unregister(device);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendTo(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendTo(player);
        }
    }

    /** 切换维度后客户端已清空旧维度标记，补发新维度的可见标记快照。 */
    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendTo(player);
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        RADARS.clear();
        MARKERS.clear();
        COOLDOWNS.clear();
    }

    private static void broadcast(ServerLevel level) {
        if (!MARKERS.containsKey(level)) {
            for (ServerPlayer player : level.players()) {
                TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new S2CCounterBatteryMarkers(level.dimension().location(), List.of()));
            }
            return;
        }
        for (ServerPlayer player : level.players()) {
            sendTo(player);
        }
    }

    public static void sendTo(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<ActiveMarker> markers = MARKERS.get(level);
        List<S2CCounterBatteryMarkers.Entry> entries = new ArrayList<>();
        if (markers != null && !markers.isEmpty()) {
            long gameTime = level.getGameTime();
            for (ActiveMarker marker : markers) {
                int remaining = (int) Math.max(0L, marker.expireTick() - gameTime);
                if (remaining <= 0) {
                    continue;
                }
                if (!DeviceFactions.isMarkerVisibleTo(player, marker.ownerId(), marker.ownerTag())) {
                    continue;
                }
                entries.add(new S2CCounterBatteryMarkers.Entry(marker.id(), marker.position().x,
                        marker.position().y, marker.position().z, remaining, marker.durationTicks(), marker.color()));
            }
        }
        ResourceLocation dimension = level.dimension().location();
        TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new S2CCounterBatteryMarkers(dimension, entries));
    }
}
