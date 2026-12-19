package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.data.LauncherSpec;
import org.ywzj.rvp.tactical.item.EquipmentItem;
import org.ywzj.rvp.tactical.item.EquipmentStackData;

/**
 * 发射器第一人称渲染（TACZ 风格）：RenderHandEvent 接管原版手部渲染，按当前动画状态绘制 SBM 发射器模型，
 * 并把原版玩家真实皮肤手臂挂到模型 hand_r / hand_l 骨骼上（随动画运动）；开镜进入 2D 镜片后隐藏 3D 模型。
 */
@Mod.EventBusSubscriber(modid = TacticalEquipmentMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LauncherFirstPersonRenderer {

    /** 未单独标定比例时，放大模型并把握持点推远，保留握把与手的相对位置。 */
    private static final float VIEW_SCALE = 1.72F;
    /** 仅作用于第一人称无显式缩放的显示配置。 */
    private static final float VIEW_DISTANCE = 1.52F;
    /** 原版手型相对于握持骨的宽度补偿。 */
    private static final float HAND_SCALE = 0.96F;

    private LauncherFirstPersonRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (LauncherClientState.mounted(player)) {
            var item = event.getItemStack().getItem();
            if (item instanceof EquipmentItem || item instanceof org.ywzj.rvp.tactical.item.RemoteDetonatorItem) {
                event.setCanceled(true);
            }
            return;
        }
        ItemStack main = player.getMainHandItem();
        boolean holster = LauncherClientState.state() == LauncherClientState.AnimState.HOLSTER
                && LauncherClientState.holsterDefId() != null;
        boolean mainLauncher = main.getItem() instanceof EquipmentItem
                && LauncherSpecsLookup.isLauncher(main);
        // 收枪阶段主手可能已经切到别的物品或空手，仍必须接管第一人称手部来播放旧发射器的 holster。
        if (!holster && !mainLauncher) {
            return;
        }
        ResourceLocation defId = holster ? LauncherClientState.holsterDefId() : LauncherClientState.currentDefId();
        LauncherSpec spec = holster ? LauncherClientState.holsterSpec() : LauncherClientState.currentSpec();
        if (defId == null || spec == null) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            event.setCanceled(true);
            return;
        }
        event.setCanceled(true);
        if (LauncherClientState.isScopeActive() && !spec.ironSight()) {
            return;
        }
        EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(defId).orElse(null);
        if (entry == null || entry.model() == null) {
            return;
        }
        BakedModelInstance instance = LauncherClientState.sampleFrame(defId, spec, entry);
        if (instance == null) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            applyTransform(pose, entry.display(), instance, event.getPartialTick());
            drawArm(pose, event, player, instance, "hand_r", HumanoidArm.RIGHT);
            drawArm(pose, event, player, instance, "hand_l", HumanoidArm.LEFT);
            EquipmentModelRenderer.render(entry.model(), instance, pose, event.getMultiBufferSource(),
                    entry.display().texture(), event.getPackedLight());
        } finally {
            pose.popPose();
        }
    }

    private static void applyTransform(PoseStack pose, EquipmentDisplay display,
                                       BakedModelInstance instance, float partialTick) {
        EquipmentDisplay.Transform transform = display.transforms().get("first_person_right_hand");
        if (transform == null) {
            return;
        }
        if (transform.translation() != null) {
            double distance = transform.scale() == null ? VIEW_DISTANCE : 1.0;
            pose.translate(transform.translation().x() * distance, transform.translation().y() * distance,
                    transform.translation().z() * distance);
        }
        // 绕握持位置旋转，先于模型自身的轴向校正，避免绕相机大幅甩动。
        var run = LauncherClientState.sprintOffset(display, partialTick);
        if (run != LauncherSprintMotion.REST) {
            pose.translate(run.x(), run.y(), run.z());
            pose.mulPose(Axis.YP.rotationDegrees((float) run.yaw()));
            pose.mulPose(Axis.XP.rotationDegrees((float) run.pitch()));
            pose.mulPose(Axis.ZP.rotationDegrees((float) run.roll()));
        }
        if (transform.rotation() != null) {
            pose.mulPose(Axis.XP.rotationDegrees((float) transform.rotation().x()));
            pose.mulPose(Axis.YP.rotationDegrees((float) transform.rotation().y()));
            pose.mulPose(Axis.ZP.rotationDegrees((float) transform.rotation().z()));
        }
        if (transform.scale() != null) {
            pose.scale((float) transform.scale().x(), (float) transform.scale().y(), (float) transform.scale().z());
        } else {
            pose.scale(VIEW_SCALE, VIEW_SCALE, VIEW_SCALE);
        }
        composeView(pose, instance);
    }

    /** 统一校正自定义比例和默认比例下的瞄具中心，不改动相机、玩家或模型资源。 */
    private static void composeView(PoseStack pose, BakedModelInstance instance) {
        float phase = LauncherClientState.framePhase();
        var state = LauncherClientState.state();
        // 换弹轨迹由动作资源完整定义，尤其不能反向抵消向屏幕下缘的移动。
        boolean firing = state == LauncherClientState.AnimState.FIRE;
        if (!firing && state != LauncherClientState.AnimState.AIM_IN && state != LauncherClientState.AnimState.AIM_OUT) return;
        int lens = instance.getIndex("scope");
        if (lens < 0) lens = instance.getIndex("clu");
        if (lens < 0) return;
        var anchor = instance.getBone(lens).definition();
        Vector3f point = new Vector3f();
        if (anchor.rotateAroundPivot()) point.set(anchor.pivotX(), anchor.pivotY(), anchor.pivotZ());
        instance.getGlobalTransform(lens).transformPosition(point);
        pose.last().pose().transformPosition(point);
        // 举镜末段将光学组件的枢轴平滑移向画面中心，退镜反向淡出。
        float raised = firing ? 1 : state == LauncherClientState.AnimState.AIM_IN ? phase : 1 - phase;
        float t = Math.max(0, Math.min(1, (raised - 0.28F) / 0.46F));
        float weight = t * t * (3 - 2 * t);
        pose.last().pose().translateLocal(-point.x * weight, -point.y * weight, 0);
    }

    private static void drawArm(PoseStack pose, RenderHandEvent event, LocalPlayer player,
                                BakedModelInstance instance, String boneName, HumanoidArm arm) {
        int index = instance.getIndex(boneName);
        if (index < 0 || instance.getBone(index) == null) {
            return;
        }
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(renderer instanceof PlayerRenderer playerRenderer)) {
            return;
        }
        pose.pushPose();
        try {
            // 用 SBM 的完整骨链同时变换顶点与法线。原版手臂的原点在肩部，先把拳心移到握持骨。
            instance.mulGlobalTransform(pose, index);
            var grip = instance.getBone(index).definition();
            // SBM 绕枢轴旋转的骨骼在绑定姿态下矩阵为单位阵，挂接点还需要自身的枢轴坐标。
            if (grip.rotateAroundPivot()) pose.translate(grip.pivotX(), grip.pivotY(), grip.pivotZ());
            pose.translate(0, -0.55F / 16.0F, 0);
            boolean right = arm == HumanoidArm.RIGHT;
            boolean slim = "slim".equals(player.getModelName());
            pose.mulPose(Axis.YP.rotationDegrees(right ? 24.0F : -33.0F));
            pose.mulPose(Axis.XP.rotationDegrees(right ? 38.0F : 43.0F));
            pose.scale(HAND_SCALE, HAND_SCALE, HAND_SCALE);
            // 以手掌为局部原点。直接绘制皮肤层，避免原版持弓姿态对握持骨再做一次转动。
            float centerX = slim ? 0.5F : 1F;
            pose.translate((right ? centerX : -centerX) / 16.0F, -8.0F / 16.0F, 0);
            var model = playerRenderer.getModel();
            var skin = player.getSkinTextureLocation();
            drawPart(right ? model.rightArm : model.leftArm, pose, event, RenderType.entitySolid(skin));
            if (player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
                drawPart(right ? model.rightSleeve : model.leftSleeve, pose, event, RenderType.entityTranslucent(skin));
            }
        } finally {
            pose.popPose();
        }
    }

    /** 皮肤模型与第三人称共用，离开本次绘制前恢复原姿态及可见性。 */
    private static void drawPart(ModelPart part, PoseStack pose, RenderHandEvent event, RenderType layer) {
        var previous = part.storePose();
        boolean visible = part.visible;
        try {
            part.visible = true;
            part.loadPose(PartPose.ZERO);
            part.render(pose, event.getMultiBufferSource().getBuffer(layer), event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        } finally {
            part.loadPose(previous);
            part.visible = visible;
        }
    }

    /** 客户端发射器判定：读取道具定义 ID 在同步配置中的存在性。 */
    private static final class LauncherSpecsLookup {
        static boolean isLauncher(ItemStack stack) {
            return org.ywzj.rvp.tactical.data.LauncherSpecs.isLauncher(
                    EquipmentStackData.readDefinitionId(stack).orElse(null));
        }
    }
}
