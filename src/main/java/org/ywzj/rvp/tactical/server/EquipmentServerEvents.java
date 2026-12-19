package org.ywzj.rvp.tactical.server;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.RVPEquipmentAdapter;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import org.ywzj.rvp.tactical.network.S2CEquipmentObbMap;
import org.ywzj.rvp.tactical.network.S2CEquipmentTab;
import org.ywzj.rvp.tactical.network.S2CLauncherCatalog;
import org.ywzj.rvp.tactical.network.TacticalNetwork;

@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentServerEvents {

    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");

    private EquipmentServerEvents() {}

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(EquipmentReloadListener.INSTANCE);
    }

    /** 数据包同步时把“武器 ID → 结构模型 ID / 道具定义 ID”与放置式定义集合发给客户端。 */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        Map<ResourceLocation, ResourceLocation> mapping = new LinkedHashMap<>();
        Set<ResourceLocation> placeables = new LinkedHashSet<>();
        Map<ResourceLocation, ResourceLocation> definitionsByWeapon = new LinkedHashMap<>();
        for (EquipmentDefinition definition : ServerEquipmentCatalog.current().definitions().values()) {
            if (definition.isNative()) {
                definitionsByWeapon.put(definition.rvpWeapon(), definition.id());
                if (definition.structureModel() != null) {
                    mapping.put(definition.rvpWeapon(), definition.structureModel());
                }
                if (definition.kind() == org.ywzj.rvp.tactical.data.EquipmentKind.PLACEABLE) {
                    placeables.add(definition.id());
                }
            }
        }
        if (mapping.isEmpty() && placeables.isEmpty() && definitionsByWeapon.isEmpty()) {
            return;
        }
        S2CEquipmentObbMap message = new S2CEquipmentObbMap(mapping, placeables, definitionsByWeapon);
        S2CLauncherCatalog launcherCatalog = S2CLauncherCatalog.fromSpecs(
                org.ywzj.rvp.tactical.data.LauncherSpecs.all());
        S2CEquipmentTab equipmentTab = S2CEquipmentTab.fromCatalog(ServerEquipmentCatalog.current());
        if (event.getPlayer() != null) {
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), message);
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), launcherCatalog);
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), equipmentTab);
        } else {
            TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), message);
            TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), launcherCatalog);
            TacticalNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), equipmentTab);
        }
    }

    /** 玩家登录/重生时补发当前所有贴附挂点与发射器配置。 */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentAttachments.syncAllTo(player);
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    S2CLauncherCatalog.fromSpecs(org.ywzj.rvp.tactical.data.LauncherSpecs.all()));
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    S2CEquipmentTab.fromCatalog(ServerEquipmentCatalog.current()));
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentAttachments.syncAllTo(player);
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    S2CLauncherCatalog.fromSpecs(org.ywzj.rvp.tactical.data.LauncherSpecs.all()));
            TacticalNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    S2CEquipmentTab.fromCatalog(ServerEquipmentCatalog.current()));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LauncherDesignation.clear(player.getUUID());
            LauncherService.INSTANCE.clearPlayer(player);
            EquipmentService.INSTANCE.clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onChangeWorld(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LauncherDesignation.clear(player.getUUID());
            LauncherService.INSTANCE.clearMotion(player.getUUID());
            // 客户端切换维度会清空旧挂点，补发玩家新维度内仍存活的载具贴附挂点。
            EquipmentAttachments.syncAllTo(player);
        }
    }

    @SubscribeEvent
    public static void onStop(net.minecraftforge.event.server.ServerStoppingEvent event) {
        // 停服前先为在线玩家结束装填并退还预扣弹药，再清空静态表。
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            LauncherService.INSTANCE.clearPlayer(player);
        }
        LauncherDesignation.clearAll();
        LauncherService.INSTANCE.clearAll();
        EquipmentService.INSTANCE.clearRuntimeState();
        EquipmentAttachments.clear();
        EquipmentVehicleInteractHandler.clearRuntimeState();
        DeployedAmmoHitHandler.clearRuntimeState();
        DeployedOrientationHandler.clearRuntimeState();
    }

    /** 玩家死亡时中止装填并退还预扣弹药（在掉落物品前放回背包，随死亡掉落保存），并按配置处理其已投放弹药。 */
    @SubscribeEvent
    public static void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide()) {
            LauncherService.INSTANCE.clearPlayer(player);
            LauncherDesignation.clear(player.getUUID());
            EquipmentService.INSTANCE.onOwnerDeath(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            LauncherService.INSTANCE.tick(event.getServer());
        }
    }

    /** 服务端启动完成后（上游武器索引已应用）核对原生道具的 RVP 武器外键并输出诊断。 */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // 在母包注册完成后接入无武器站的单兵弹体。
        LauncherDesignation.install();
        EquipmentCatalog catalog = ServerEquipmentCatalog.current();
        for (EquipmentDefinition definition : catalog.definitions().values()) {
            if (!definition.isNative()) {
                continue;
            }
            if (definition.launcher() != null) {
                var launcher = definition.launcher();
                double hintTicks = launcher.eventTime("reload_complete", launcher.reloadTicks() / 20.0D) * 20.0D;
                if (Math.abs(hintTicks - launcher.reloadTicks()) > 0.5D) {
                    LOGGER.warn("[rvp_gadget] 发射器 {} 的 reload_ticks={} 与动画 reload_complete={} 秒不一致",
                            definition.id(), launcher.reloadTicks(),
                            launcher.eventTime("reload_complete", launcher.reloadTicks() / 20.0D));
                }
                for (org.ywzj.rvp.tactical.data.LauncherSpec.FireMode mode : launcher.fireModes()) {
                    if (RVPEquipmentAdapter.resolveWeapon(mode.weapon()).isEmpty()) {
                        LOGGER.warn("[rvp_gadget] 发射器 {} 模式 {} 引用的 RVP 武器不可用: {}",
                                definition.id(), mode.id(), mode.weapon());
                    } else {
                        LOGGER.info("[rvp_gadget] 发射器 {} 模式 {} 已解析 RVP 武器: {}（装填 {} 刻）",
                                definition.id(), mode.id(), mode.weapon(), launcher.reloadTicks());
                    }
                }
            }
            if (RVPEquipmentAdapter.resolveWeapon(definition.rvpWeapon()).isEmpty()) {
                LOGGER.warn("[rvp_gadget] 原生道具 {} 引用的 RVP 武器不可用: {}",
                        definition.id(), definition.rvpWeapon());
            } else {
                LOGGER.info("[rvp_gadget] 原生道具 {} 已解析 RVP 武器: {}",
                        definition.id(), definition.rvpWeapon());
            }
            if (definition.structureModel() != null) {
                boolean present = org.ywzj.vehicle.custom.CommonAssetsManager.structureModelManager()
                        .getStructureModel(definition.structureModel()).isPresent();
                if (present) {
                    LOGGER.info("[rvp_gadget] 道具 {} 结构模型已加载: {}",
                            definition.id(), definition.structureModel());
                } else {
                    LOGGER.warn("[rvp_gadget] 道具 {} 结构模型缺失: {}",
                            definition.id(), definition.structureModel());
                }
            }
        }
    }
}
