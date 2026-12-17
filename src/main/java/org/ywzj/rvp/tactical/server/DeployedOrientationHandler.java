package org.ywzj.rvp.tactical.server;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;

/**
 * 待发 C4 的贴面姿态修正（附属侧，不改 RVP）：RVP 弹体飞行时俯仰随速度，落地进入待发态后
 * 实体朝向仍保持落地瞬间的俯冲角，模型会一半陷入方块面。这里在服务端每刻跟踪账本中自己的
 * 弹体：飞行时记录上一刻位置，一旦观察到 {@code rvp$isDeployed()} 变真，就用
 * “上一刻位置 − 当前落点” 反推贴附面朝外法线，调用原版 {@code setRot} 把模型底面转正贴合表面。
 * 地雷（deploy_on_spawn 出生即部署）没有飞行位置，直接按顶面朝上保持正立。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeployedOrientationHandler {

    private static final Map<UUID, Vec3> lastFlyingPos = new HashMap<>();
    /** 主动放置（方块面/载具表面）时已知的朝外法线，待发态首刻优先按它定姿态。 */
    private static final Map<UUID, Vec3> expectedSurfaceNormals = new HashMap<>();
    private static final Set<UUID> handled = new HashSet<>();

    private DeployedOrientationHandler() {}

    /** 放置入口登记弹体应贴合的表面朝外法线（载具 OBB 命中法线 / 方块命中面法线）。 */
    public static void expectSurfaceNormal(UUID entityId, Vec3 outwardNormal) {
        expectedSurfaceNormals.put(entityId, outwardNormal.normalize());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        List<DeliveryLedger.DeliveryLink> links = EquipmentService.INSTANCE.deliveryLedger().allLinks();
        if (links.isEmpty()) {
            if (!lastFlyingPos.isEmpty() || !handled.isEmpty() || !expectedSurfaceNormals.isEmpty()) {
                lastFlyingPos.clear();
                handled.clear();
                expectedSurfaceNormals.clear();
            }
            return;
        }
        MinecraftServer server = event.getServer();
        Set<UUID> aliveLinks = new HashSet<>();
        for (DeliveryLedger.DeliveryLink link : links) {
            ServerLevel level = levelOf(server, link);
            if (level == null) {
                continue;
            }
            Entity entity = level.getEntity(link.entityId());
            if (!(entity instanceof RVP_BombEntity bomb) || !bomb.isAlive()) {
                continue;
            }
            UUID id = link.entityId();
            aliveLinks.add(id);
            if (bomb.rvp$isDeployed()) {
                if (!handled.add(id)) {
                    continue;
                }
                Vec3 previous = lastFlyingPos.remove(id);
                Vec3 expected = expectedSurfaceNormals.remove(id);
                Vec3 normal = expected != null
                        ? expected
                        : previous != null ? previous.subtract(bomb.position()) : new Vec3(0.0D, 1.0D, 0.0D);
                DeployOrientation.PitchYaw pose = DeployOrientation.forNormal(
                        normal.x, normal.y, normal.z, bomb.getYRot());
                bomb.setYRot(pose.yaw());
                bomb.setXRot(pose.pitch());
            } else {
                handled.remove(id);
                lastFlyingPos.put(id, bomb.position());
            }
        }
        if (lastFlyingPos.size() > aliveLinks.size()) {
            lastFlyingPos.keySet().retainAll(aliveLinks);
        }
        if (handled.size() > aliveLinks.size()) {
            handled.retainAll(aliveLinks);
        }
        if (expectedSurfaceNormals.size() > aliveLinks.size()) {
            expectedSurfaceNormals.keySet().retainAll(aliveLinks);
        }
    }

    private static ServerLevel levelOf(MinecraftServer server, DeliveryLedger.DeliveryLink link) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().equals(link.dimension())) {
                return level;
            }
        }
        return null;
    }
}
