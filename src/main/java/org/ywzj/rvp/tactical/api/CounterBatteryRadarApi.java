package org.ywzj.rvp.tactical.api;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.ywzj.rvp.iff.api.RVP_EnumIffRelation;
import org.ywzj.rvp.iff.api.RVP_IffApi;
import org.ywzj.rvp.tactical.client.CounterBatteryClientState;
import org.ywzj.rvp.tactical.data.EquipmentComponent;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.entity.PlacedDeviceEntity;
import org.ywzj.rvp.tactical.server.CounterBatteryRadarService;
import org.ywzj.rvp.tactical.server.ServerEquipmentCatalog;

/**
 * 对外公开 API（供 RVP 战术地图、BFMC 地图等接入）：
 * <ul>
 *   <li>反炮兵雷达危险标记：{@link #clientMarkers()} / {@link #clientMarkers(ResourceLocation)}（客户端），
 *       {@link #serverMarkers(ServerLevel)}（服务端）；标记位置固定不移动，剩余刻数由客户端倒计时维护；</li>
 *   <li>阵营判定灯：{@link #relation(Entity, Entity)}、{@link #sameFaction(Entity, Entity)} 与
 *       {@link #factionLampColor(RVP_EnumIffRelation)}，与 RVP 权威 IFF 同源；</li>
 *   <li>反辐射导弹（ARM）辐射源列表：{@link #serverEmitters(ServerLevel)} / {@link #clientEmitters(ResourceLocation)}。
 *       注意：RVP 现行 ARM 导引头只扫描 AbstractVehicle 的雷达/APS 伪辐射源，接入本模组雷达站仍需 RVP 侧
 *       提供外部辐射源注册/扫描入口（已在 docs/17 记录），本 API 已把数据结构与位置准备好。</li>
 * </ul>
 */
public final class CounterBatteryRadarApi {

    public static final int LAMP_FRIENDLY = 0xFF5CFF8C;
    public static final int LAMP_HOSTILE = 0xFFFF4040;
    public static final int LAMP_UNKNOWN = 0xFFFFC24A;

    /** 固定危险标记（客户端/服务端通用视图；剩余时间单位 Tick）。 */
    public record DangerMarker(long id, ResourceLocation dimension, double x, double y, double z,
                               int remainingTicks, int totalTicks, int color) {
    }

    /** 反炮兵雷达站作为反辐射导弹（ARM）弱辐射源/可锁定目标的视图。 */
    public record RadarEmitter(UUID deviceId, UUID ownerId, ResourceLocation dimension, Vec3 position,
                               double range, boolean armLockable) {
    }

    private CounterBatteryRadarApi() {}

    /** 客户端当前维度可见的反炮兵危险标记（BFMC/战术地图可直接读取绘制）。 */
    public static List<DangerMarker> clientMarkers() {
        List<DangerMarker> result = new ArrayList<>();
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) {
            return result;
        }
        ResourceLocation dimension = mc.level.dimension().location();
        for (CounterBatteryClientState.Marker marker
                : CounterBatteryClientState.markersFor(dimension)) {
            result.add(new DangerMarker(marker.id(), dimension, marker.x(), marker.y(), marker.z(),
                    marker.remainingTicks(), marker.totalTicks(), marker.color()));
        }
        return result;
    }

    /** 客户端按维度读取危险标记。 */
    public static List<DangerMarker> clientMarkers(ResourceLocation dimension) {
        List<DangerMarker> result = new ArrayList<>();
        for (CounterBatteryClientState.Marker marker : CounterBatteryClientState.markersFor(dimension)) {
            result.add(new DangerMarker(marker.id(), dimension, marker.x(), marker.y(), marker.z(),
                    marker.remainingTicks(), marker.totalTicks(), marker.color()));
        }
        return result;
    }

    /** 服务端读取当前维度全部有效危险标记（不区分阵营，调用方自行按需过滤）。 */
    public static List<DangerMarker> serverMarkers(ServerLevel level) {
        List<DangerMarker> result = new ArrayList<>();
        long gameTime = level.getGameTime();
        ResourceLocation dimension = level.dimension().location();
        for (CounterBatteryRadarService.ActiveMarker marker : CounterBatteryRadarService.activeMarkers(level)) {
            int remaining = (int) Math.max(0L, marker.expireTick() - gameTime);
            if (remaining <= 0) {
                continue;
            }
            result.add(new DangerMarker(marker.id(), dimension, marker.position().x, marker.position().y,
                    marker.position().z, remaining, marker.durationTicks(), marker.color()));
        }
        return result;
    }

    /** 服务端读取当前维度反炮兵雷达站辐射源（供 ARM 接入方查询）。 */
    public static List<RadarEmitter> serverEmitters(ServerLevel level) {
        List<RadarEmitter> result = new ArrayList<>();
        ResourceLocation dimension = level.dimension().location();
        for (PlacedDeviceEntity device : CounterBatteryRadarService.activeRadars(level)) {
            EquipmentDefinition definition = ServerEquipmentCatalog.current()
                    .definition(device.getDefinitionId()).orElse(null);
            EquipmentComponent.CounterBatteryRadar radar = null;
            if (definition != null) {
                for (var component : definition.components()) {
                    if (component instanceof EquipmentComponent.CounterBatteryRadar r) {
                        radar = r;
                        break;
                    }
                }
            }
            if (radar == null || device.getOwnerUuid() == null) {
                continue;
            }
            result.add(new RadarEmitter(device.getUUID(), device.getOwnerUuid(), dimension,
                    device.position(), radar.range(), true));
        }
        return result;
    }

    /** 客户端读取当前维度反炮兵雷达站辐射源（由客户端实体同步数据还原；为后续 ARM HUD 接入口预留）。 */
    public static List<RadarEmitter> clientEmitters(ResourceLocation dimension) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || !dimension.equals(mc.level.dimension().location())) {
            return List.of();
        }
        List<RadarEmitter> result = new ArrayList<>();
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof PlacedDeviceEntity device && device.getOwnerUuid() != null) {
                result.add(new RadarEmitter(device.getUUID(), device.getOwnerUuid(), dimension,
                        device.position(), 0.0D, true));
            }
        }
        return result;
    }

    /** 与 RVP 权威 IFF 相同的关系查询（服务端；客户端请用 RVP_ClientIff）。 */
    public static RVP_EnumIffRelation relation(@Nullable Entity observer, @Nullable Entity target) {
        if (observer == null || target == null) {
            return RVP_EnumIffRelation.UNKNOWN;
        }
        return RVP_IffApi.relation(observer, target);
    }

    public static boolean sameFaction(@Nullable Entity a, @Nullable Entity b) {
        if (a == null || b == null) {
            return false;
        }
        if (a == b) {
            return true;
        }
        RVP_EnumIffRelation relation = RVP_IffApi.relation(a, b);
        return relation == RVP_EnumIffRelation.OWN || relation == RVP_EnumIffRelation.FRIENDLY;
    }

    /** 地图阵营判定灯颜色（友军绿、敌军红、未知黄，与 RVP 战术地图配色一致）。 */
    public static int factionLampColor(RVP_EnumIffRelation relation) {
        return switch (relation) {
            case OWN, FRIENDLY -> LAMP_FRIENDLY;
            case HOSTILE -> LAMP_HOSTILE;
            case UNKNOWN -> LAMP_UNKNOWN;
        };
    }

    public static int factionLampColor(@Nullable Entity observer, @Nullable Entity target) {
        return factionLampColor(relation(observer, target));
    }
}
