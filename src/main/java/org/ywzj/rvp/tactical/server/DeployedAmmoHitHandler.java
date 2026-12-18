package org.ywzj.rvp.tactical.server;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;
import org.ywzj.rvp.entity.projectile.RVP_BaseBullet;
import org.ywzj.rvp.entity.projectile.RVP_BombEntity;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.vehicle.custom.CommonAssetsManager;
import org.ywzj.vehicle.vehicle.structure.OBB;

/**
 * 待发弹“被弹药命中”判定（附属侧）：装备配了 {@code structure_model} 的待发弹（C4 与地雷，
 * 结构模型与 LV 本体载具读 {@code *.structure.json} 同一套）生成世界系 OBB；每刻取待发弹附近
 * 飞行中的 RVP 弹体（排除待发态自身），用上一刻位置→当前位置线段与 OBB 求交，命中即走 RVP 公开的
 * 原生起爆链；对当刻击中即消失的弹体，用上一刻记录的位置+速度补算最后一段位移，避免漏判。
 * 压炸（载具驶近触发）由 RVP 武器 JSON 的 deployment_data.proximity_trigger 走 RVP AABB，不在这里。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeployedAmmoHitHandler {

    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    private static final Set<ResourceLocation> warnedMissingModels = new HashSet<>();
    /** 查找附近飞行弹体的粗查半径，单位格；覆盖高速弹药单刻位移，实际命中只看线段与 OBB 求交。 */
    private static final double QUERY_REACH = 48.0D;
    /** 待发弹 OBB 外扩量，单位格；避免边界浮点误差导致擦边不触发。 */
    private static final float OBB_INFLATE = 0.05F;

    /** 上一刻记录的在待发弹附近的 RVP 弹体位置与速度，用于弹体本刻消失时补算其最后一段位移。 */
    private record ProjectileSample(ServerLevel level, Vec3 pos, Vec3 delta) {}

    private record Target(UUID owner, UUID entityId, RVP_BombEntity bomb, List<OBB> obbs, Vec3 pos) {}

    private static final Map<UUID, ProjectileSample> projectileSamples = new HashMap<>();

    private DeployedAmmoHitHandler() {}

    /** 停服/退图时清空保存的弹体位置样本（含旧世界 ServerLevel 引用）。 */
    public static void clearRuntimeState() {
        projectileSamples.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        DeliveryLedger ledger = EquipmentService.INSTANCE.deliveryLedger();
        if (ledger.isEmpty()) {
            if (!projectileSamples.isEmpty()) {
                projectileSamples.clear();
            }
            return;
        }
        List<DeliveryLedger.DeliveryLink> links = ledger.allLinks();
        if (links.isEmpty()) {
            if (!projectileSamples.isEmpty()) {
                projectileSamples.clear();
            }
            return;
        }
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        MinecraftServer server = event.getServer();
        Map<ServerLevel, List<Target>> targetsByLevel = new HashMap<>();
        for (DeliveryLedger.DeliveryLink link : links) {
            EquipmentDefinition definition = catalog.definition(link.definitionId()).orElse(null);
            if (definition == null || !definition.isNative() || definition.structureModel() == null) {
                continue;
            }
            ServerLevel level = levelOf(server, link);
            if (level == null) {
                continue;
            }
            Entity entity = level.getEntity(link.entityId());
            if (!(entity instanceof RVP_BombEntity bomb) || !bomb.isAlive() || !bomb.rvp$isDeployed()) {
                continue;
            }
            BedrockModel structure = CommonAssetsManager.structureModelManager()
                    .getStructureModel(definition.structureModel()).orElse(null);
            if (structure == null) {
                if (warnedMissingModels.add(definition.structureModel())) {
                    LOGGER.warn("[rvp_gadget] 弹药命中判定找不到结构模型: {}", definition.structureModel());
                }
                continue;
            }
            Vec3 pos = bomb.position();
            List<OBB> obbs = StructureModelObb.worldObbs(structure, pos, bomb.getYRot(), bomb.getXRot(), OBB_INFLATE);
            if (obbs.isEmpty()) {
                continue;
            }
            targetsByLevel.computeIfAbsent(level, ignored -> new ArrayList<>())
                    .add(new Target(link.owner(), link.entityId(), bomb, obbs, pos));
        }

        for (Map.Entry<ServerLevel, List<Target>> entry : targetsByLevel.entrySet()) {
            checkProjectileHits(entry.getKey(), entry.getValue());
        }
        if (!projectileSamples.isEmpty()) {
            projectileSamples.entrySet().removeIf(sample -> !targetsByLevel.containsKey(sample.getValue().level()));
        }
    }

    private static void checkProjectileHits(ServerLevel level, List<Target> targets) {
        Map<UUID, RVP_BaseBullet> nearby = new HashMap<>();
        for (Target target : targets) {
            Vec3 pos = target.pos();
            AABB search = new AABB(pos.x - QUERY_REACH, pos.y - QUERY_REACH, pos.z - QUERY_REACH,
                    pos.x + QUERY_REACH, pos.y + QUERY_REACH, pos.z + QUERY_REACH);
            for (RVP_BaseBullet projectile : level.getEntitiesOfClass(RVP_BaseBullet.class, search)) {
                if (projectile == target.bomb() || !projectile.isAlive()) {
                    continue;
                }
                if (projectile instanceof RVP_BombEntity other && other.rvp$isDeployed()) {
                    continue;
                }
                nearby.putIfAbsent(projectile.getUUID(), projectile);
            }
        }

        // 上一刻在附近、本刻已消失的弹体：按“最后位置 + 最后速度”补算它消失那刻的位移段
        List<UUID> vanished = new ArrayList<>();
        for (Map.Entry<UUID, ProjectileSample> sampleEntry : projectileSamples.entrySet()) {
            ProjectileSample sample = sampleEntry.getValue();
            if (sample.level() != level || nearby.containsKey(sampleEntry.getKey())) {
                continue;
            }
            Entity entity = level.getEntity(sampleEntry.getKey());
            if (entity == null || !entity.isAlive()) {
                vanished.add(sampleEntry.getKey());
                Target hit = findHit(targets, sample.pos(), sample.pos().add(sample.delta()));
                if (hit != null) {
                    detonateTarget(level, hit);
                }
            }
        }
        for (UUID id : vanished) {
            projectileSamples.remove(id);
        }

        for (Map.Entry<UUID, RVP_BaseBullet> entry : nearby.entrySet()) {
            RVP_BaseBullet projectile = entry.getValue();
            Vec3 end = projectile.position();
            Vec3 delta = projectile.getDeltaMovement();
            ProjectileSample previous = projectileSamples.get(entry.getKey());
            Vec3 start = previous != null && previous.level() == level ? previous.pos() : end.subtract(delta);
            projectileSamples.put(entry.getKey(), new ProjectileSample(level, end, delta));
            Target hit = findHit(targets, start, end);
            if (hit != null) {
                detonateTarget(level, hit);
            }
        }
    }

    private static Target findHit(List<Target> targets, Vec3 start, Vec3 end) {
        Vector3f from = start.toVector3f();
        Vector3f to = end.toVector3f();
        for (Target target : targets) {
            for (OBB obb : target.obbs()) {
                if (obb.clip(from, to).isPresent()) {
                    return target;
                }
            }
        }
        return null;
    }

    private static void detonateTarget(ServerLevel level, Target target) {
        if (RVPEquipmentAdapter.detonate(level, target.entityId())) {
            EquipmentService.INSTANCE.deliveryLedger().unlink(target.owner(), target.entityId());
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
