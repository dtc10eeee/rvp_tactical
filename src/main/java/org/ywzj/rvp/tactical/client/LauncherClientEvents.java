package org.ywzj.rvp.tactical.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.ywzj.rvp.client.state.RVP_ClientHitlState;
import org.ywzj.rvp.client.state.RVP_ClientIff;
import org.ywzj.rvp.client.state.RVP_ClientProjectileRenderInterpolator;
import org.ywzj.rvp.iff.api.RVP_EnumIffRelation;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.compat.LauncherSeeker;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.vehicle.client.shader.ThermalHandler;
import org.ywzj.vehicle.entity.vehicle.AbstractVehicle;

/** 发射器客户端杂项事件：tick 状态机、开镜 FOV、锁定/目标标记投影、热成像同步与自身过滤、登出清理。 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LauncherClientEvents {

    private record ContactCandidate(Entity entity, boolean friendly) {}

    private static long contactScanTime = Long.MIN_VALUE;
    private static double contactScanRange = -1.0D;
    private static List<ContactCandidate> contactCandidates = List.of();

    /** 发射器热成像持有期间让 LV 的本地载具玩家状态机认为热成像未开启，避免它每刻 setActive(false) 关闭并重建处理链。 */
    private static final java.lang.reflect.Field THERMAL_ACTIVE_FIELD = resolveThermalActiveField();
    private static boolean thermalActiveFaked;

    private static java.lang.reflect.Field resolveThermalActiveField() {
        try {
            var field = ThermalHandler.class.getDeclaredField("isActive");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private LauncherClientEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerTickBeforeVehicle(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player != Minecraft.getInstance().player
                || !event.player.level().isClientSide) {
            return;
        }
        thermalActiveFaked = false;
        if (!LauncherClientState.ownsThermal() || THERMAL_ACTIVE_FIELD == null) {
            return;
        }
        try {
            if (THERMAL_ACTIVE_FIELD.getBoolean(null)) {
                THERMAL_ACTIVE_FIELD.setBoolean(null, false);
                thermalActiveFaked = true;
            }
        } catch (IllegalAccessException ignored) {
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTickAfterVehicle(TickEvent.PlayerTickEvent event) {
        if (!thermalActiveFaked || event.phase != TickEvent.Phase.END
                || event.player != Minecraft.getInstance().player) {
            return;
        }
        thermalActiveFaked = false;
        if (THERMAL_ACTIVE_FIELD == null) {
            return;
        }
        try {
            THERMAL_ACTIVE_FIELD.setBoolean(null, true);
        } catch (IllegalAccessException ignored) {
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            LauncherClientState.tick();
        }
    }

    @SubscribeEvent
    public static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (event.isAttack() && mc.screen == null && mc.player != null && LauncherClientState.onHipAttack(mc.player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    /** 第三人称视角禁止举镜：直接取消持发射器主手的右键使用，避免进入瞄准/使用状态。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseItem(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) {
            return;
        }
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        var stack = player.getMainHandItem();
        if (stack.getItem() instanceof org.ywzj.rvp.tactical.item.EquipmentItem
                && org.ywzj.rvp.tactical.data.LauncherSpecs.isLauncher(
                        org.ywzj.rvp.tactical.item.EquipmentStackData.readDefinitionId(stack).orElse(null))) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov()) HipFireReticle.fov(event.getFOV());
        if (!LauncherClientState.isScopeActive()) {
            return;
        }
        LauncherSpec spec = LauncherClientState.currentSpec();
        if (spec == null) {
            return;
        }
        double zoom = spec.zoomLevels().get(LauncherClientState.zoomIndex());
        if (zoom > 1.001D) {
            // 投影倍率由半视角的正切决定，使不同基础 FOV 下的 4× 和 8× 一致。
            event.setFOV(EquipmentHudLayout.zoomFov(event.getFOV(), zoom));
        }
    }

    /** 开镜时隐藏原版准星与底部物品栏/状态条（含经验、血量、饥饿、护甲、骑乘血量、物品名提示）。 */
    private static final ResourceLocation OVERLAY_SELECTED_ITEM_NAME = new ResourceLocation("minecraft", "selected_item_name");
    private static final ResourceLocation OVERLAY_ITEM_NAME = new ResourceLocation("minecraft", "item_name");
    private static final ResourceLocation OVERLAY_EXPERIENCE_LEVEL = new ResourceLocation("minecraft", "experience_level");
    private static final ResourceLocation OVERLAY_JUMP_MOUNT_HEALTH = new ResourceLocation("minecraft", "jump_mount_health");

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        ResourceLocation id = event.getOverlay().id();
        // 电视制导接管镜头后，手持道具状态会清空。直接依赖视频会话，不依赖当前物品和开镜状态。
        if (RVP_ClientHitlState.isActive()) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && !player.isPassenger() && (id.equals(VanillaGuiOverlay.CROSSHAIR.id())
                    || id.equals(VanillaGuiOverlay.HOTBAR.id())
                    || id.equals(OVERLAY_SELECTED_ITEM_NAME) || id.equals(OVERLAY_ITEM_NAME))) {
                event.setCanceled(true);
            }
            return;
        }
        if (!LauncherClientState.isScopeActive()) {
            if (id.equals(VanillaGuiOverlay.CROSSHAIR.id()) && HipFireReticle.visible()) event.setCanceled(true);
            return;
        }
        // 机瞄保留原版状态栏，只移除叠在标尺上的原版准星。
        if (LauncherClientState.currentSpec().ironSight()) {
            if (id.equals(VanillaGuiOverlay.CROSSHAIR.id())) event.setCanceled(true);
            return;
        }
        // 只收起被动聊天消息，玩家打开聊天界面后仍可正常查看和输入。
        if (Minecraft.getInstance().screen != null) return;
        if (id.equals(VanillaGuiOverlay.CHAT_PANEL.id())
                || id.equals(VanillaGuiOverlay.CROSSHAIR.id())
                || id.equals(VanillaGuiOverlay.HOTBAR.id())
                || id.equals(OVERLAY_SELECTED_ITEM_NAME)
                || id.equals(OVERLAY_ITEM_NAME)
                || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
                || id.equals(OVERLAY_EXPERIENCE_LEVEL)
                || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
                || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())
                || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.MOUNT_HEALTH.id())
                || id.equals(OVERLAY_JUMP_MOUNT_HEALTH)) {
            event.setCanceled(true);
        }
    }

    /**
     * 热成像重绘会再次渲染场景内所有实体（LV ThermalHandler 不跳过本地玩家），
     * 导致第一人称热像画面出现史蒂夫头像/身体；这里在渲染本地玩家实体前取消。
     */
    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && event.getEntity() == mc.player && LauncherClientState.isScopeActive()
                && LauncherClientState.thermalOn() && ThermalHandler.isActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        // LV 每刻都会在非载具炮镜时关闭热成像，渲染前再断言一次，确保发射器热成像整帧生效。
        LauncherClientState.syncThermal();
        if (!LauncherClientState.isScopeActive()) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
            LauncherClientState.setContacts(List.of());
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        LauncherSpec spec = LauncherClientState.currentSpec();
        if (player == null || mc.level == null || spec == null
                || spec.ironSight() || spec.ui() != null && LauncherSpec.LAYOUT_OPTIC.equals(spec.ui().scope().layout())) {
            LauncherClientState.setContacts(List.of());
            return;
        }
        Vec3 cameraPos = event.getCamera().getPosition();
        Matrix4f viewProjection = new Matrix4f(event.getProjectionMatrix())
                .mul(event.getPoseStack().last().pose());
        double guiWidth = mc.getWindow().getGuiScaledWidth();
        double guiHeight = mc.getWindow().getGuiScaledHeight();

        Entity target = LauncherClientState.lockResult().target();
        if (target == null) {
            LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
        } else {
            // 线框和敌我标记都读本帧插值位置，不使用每秒只更新 20 次的逻辑坐标。
            Vec3 center = renderCenter(target, event.getPartialTick());
            double[] centerScreen = project(viewProjection, cameraPos, center, guiWidth, guiHeight, 1.02F);
            if (centerScreen == null) {
                LauncherClientState.setLockScreen(0.0D, 0.0D, 0.0D, 0.0D, false, false);
            } else {
                // 在相机平面上投影半尺寸，避免世界坐标对角线在转身时缩成零宽。
                Vec3 boxPoint = center.add(new Vec3(event.getCamera().getLeftVector()).scale(target.getBbWidth() * 0.5))
                        .add(new Vec3(event.getCamera().getUpVector()).scale(target.getBbHeight() * 0.5));
                double[] boxScreen = project(viewProjection, cameraPos, boxPoint, guiWidth, guiHeight, 4.0F);
                if (boxScreen != null) {
                    LauncherClientState.setLockScreen(centerScreen[0], centerScreen[1],
                            boxScreen[0], boxScreen[1], true, true);
                } else {
                    LauncherClientState.setLockScreen(centerScreen[0], centerScreen[1],
                            0.0D, 0.0D, true, false);
                }
            }
        }
        LauncherClientState.setContacts(collectContacts(mc, player, spec, cameraPos, viewProjection,
                guiWidth, guiHeight, event.getPartialTick()));
    }

    /** 开镜视场（屏幕内）的友军/敌军目标投影：IFF 关系来自 RVP_ClientIff，位置用 RVP 逐帧渲染中心插值。 */
    private static List<LauncherClientState.ContactMarker> collectContacts(Minecraft mc, LocalPlayer player,
                                                                           LauncherSpec spec, Vec3 cameraPos,
                                                                           Matrix4f viewProjection,
                                                                           double guiWidth, double guiHeight,
                                                                           float partialTick) {
        double range = spec.ui() == null || spec.ui().contacts() == null ? 0.0D : spec.ui().contacts().range();
        if (range <= 0.0D || mc.level == null) {
            contactCandidates = List.of();
            contactScanTime = Long.MIN_VALUE;
            return List.of();
        }
        long gameTime = mc.level.getGameTime();
        if (gameTime < contactScanTime || gameTime - contactScanTime >= 4L
                || contactScanRange != range) {
            contactCandidates = scanContactCandidates(mc, player, range);
            contactScanTime = gameTime;
            contactScanRange = range;
        }
        List<LauncherClientState.ContactMarker> markers = new ArrayList<>();
        for (ContactCandidate candidate : contactCandidates) {
            Entity root = candidate.entity();
            if (root.level() != mc.level || !root.isAlive() || root.distanceToSqr(player) > range * range) {
                continue;
            }
            Vec3 center = renderCenter(root, partialTick);
            double[] screen = project(viewProjection, cameraPos, center, guiWidth, guiHeight, 1.0F);
            if (screen == null) {
                continue;
            }
            markers.add(new LauncherClientState.ContactMarker(screen[0], screen[1], candidate.friendly()));
        }
        return markers;
    }

    /** 每 5 刻左右扫描一次范围内的友军/敌军候选（IFF 来自 RVP_ClientIff），逐帧只做投影与距离过滤。 */
    private static List<ContactCandidate> scanContactCandidates(Minecraft mc, LocalPlayer player, double range) {
        List<ContactCandidate> candidates = new ArrayList<>();
        if (mc.level == null) {
            return candidates;
        }
        Set<Integer> seen = new HashSet<>();
        AABB area = player.getBoundingBox().inflate(range);
        for (Entity entity : mc.level.getEntities(player, area, Entity::isAlive)) {
            Entity root = LauncherSeeker.root(entity);
            if (root == player || !seen.add(root.getId())) {
                continue;
            }
            if (!(root instanceof LivingEntity) && !(root instanceof AbstractVehicle)) {
                continue;
            }
            RVP_EnumIffRelation relation = RVP_ClientIff.relation(root);
            boolean friendly = relation == RVP_EnumIffRelation.FRIENDLY || relation == RVP_EnumIffRelation.OWN;
            boolean hostile = relation == RVP_EnumIffRelation.HOSTILE;
            if (friendly || hostile) {
                candidates.add(new ContactCandidate(root, friendly));
            }
        }
        return candidates;
    }

    private static Vec3 renderCenter(Entity entity, float partialTick) {
        try {
            // 与 RVP 的远距载具渲染轨迹保持一致。
            return RVP_ClientProjectileRenderInterpolator.resolveRenderCenter(entity, partialTick);
        } catch (RuntimeException ignored) {
            return entity.getPosition(partialTick).add(0, entity.getBbHeight() * 0.5, 0);
        }
    }

    private static double[] project(Matrix4f viewProjection, Vec3 cameraPos, Vec3 world,
                                    double guiWidth, double guiHeight, float maxNdc) {
        Vector4f clip = viewProjection.transform(new Vector4f(
                (float) (world.x - cameraPos.x),
                (float) (world.y - cameraPos.y),
                (float) (world.z - cameraPos.z), 1.0F));
        if (clip.w <= 1.0E-4F || Math.abs(clip.w) < 1.0E-4F) {
            return null;
        }
        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;
        if (ndcX < -maxNdc || ndcX > maxNdc || ndcY < -maxNdc || ndcY > maxNdc) {
            return null;
        }
        return new double[]{(ndcX * 0.5D + 0.5D) * guiWidth, (0.5D - ndcY * 0.5D) * guiHeight};
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        thermalActiveFaked = false;
        LauncherClientState.reset();
        contactCandidates = List.of();
        contactScanTime = Long.MIN_VALUE;
        contactScanRange = -1.0D;
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        // 新世界/新服务器重新开始，避免沿用上一会话的候选实体引用。
        contactCandidates = List.of();
        contactScanTime = Long.MIN_VALUE;
        contactScanRange = -1.0D;
    }

    /** 重生或切换维度会替换 LocalPlayer/ClientLevel，清空本地发射器展示状态并等待服务端状态包重建。 */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        thermalActiveFaked = false;
        LauncherClientState.reset();
        contactCandidates = List.of();
        contactScanTime = Long.MIN_VALUE;
        contactScanRange = -1.0D;
    }
}
