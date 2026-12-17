package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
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
import org.joml.Matrix4f;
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

    private LauncherFirstPersonRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        boolean mainLauncher = main.getItem() instanceof EquipmentItem
                && LauncherSpecsLookup.isLauncher(main);
        if (!mainLauncher) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            event.setCanceled(true);
            return;
        }
        event.setCanceled(true);
        if (LauncherClientState.isScopeActive()) {
            return;
        }
        boolean holster = LauncherClientState.state() == LauncherClientState.AnimState.HOLSTER;
        ResourceLocation defId = holster ? LauncherClientState.holsterDefId() : LauncherClientState.currentDefId();
        LauncherSpec spec = holster ? LauncherClientState.holsterSpec() : LauncherClientState.currentSpec();
        if (defId == null || spec == null) {
            return;
        }
        EquipmentClientDisplays.ClientEntry entry = EquipmentClientDisplays.entry(defId).orElse(null);
        if (entry == null || entry.model() == null) {
            return;
        }
        BakedModelInstance instance = LauncherClientState.animInstance(defId);
        if (instance == null) {
            instance = EquipmentClientDisplays.newBakedInstance(defId);
        }
        if (instance == null) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            applyTransform(pose, entry.display(), "first_person_right_hand");
            entry.model().renderToBuffer(instance, pose, event.getMultiBufferSource(),
                    entry.display().texture(), event.getPackedLight());
            drawArm(pose, event, player, instance, "hand_r", HumanoidArm.RIGHT);
            drawArm(pose, event, player, instance, "hand_l", HumanoidArm.LEFT);
        } finally {
            pose.popPose();
        }
    }

    private static void applyTransform(PoseStack pose, EquipmentDisplay display, String context) {
        EquipmentDisplay.Transform transform = display.transforms().get(context);
        if (transform == null) {
            return;
        }
        if (transform.translation() != null) {
            pose.translate(transform.translation().x(), transform.translation().y(), transform.translation().z());
        }
        if (transform.rotation() != null) {
            pose.mulPose(Axis.XP.rotationDegrees((float) transform.rotation().x()));
            pose.mulPose(Axis.YP.rotationDegrees((float) transform.rotation().y()));
            pose.mulPose(Axis.ZP.rotationDegrees((float) transform.rotation().z()));
        }
        if (transform.scale() != null) {
            pose.scale((float) transform.scale().x(), (float) transform.scale().y(), (float) transform.scale().z());
        }
    }

    private static void drawArm(PoseStack pose, RenderHandEvent event, LocalPlayer player,
                                BakedModelInstance instance, String boneName, HumanoidArm arm) {
        int index = instance.getIndex(boneName);
        if (index < 0 || instance.getBone(index) == null) {
            return;
        }
        Matrix4f boneTransform = instance.getGlobalTransform(index);
        if (boneTransform == null) {
            return;
        }
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(renderer instanceof PlayerRenderer playerRenderer)) {
            return;
        }
        pose.pushPose();
        try {
            pose.mulPoseMatrix(boneTransform);
            // 与饰品/TACZ 同款：模型 +Y 贴面，原版手臂模型朝向需绕 Z 转 180°
            pose.mulPose(Axis.ZP.rotationDegrees(180.0F));
            if (arm == HumanoidArm.RIGHT) {
                playerRenderer.renderRightHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
            } else {
                playerRenderer.renderLeftHand(pose, event.getMultiBufferSource(), event.getPackedLight(), player);
            }
        } finally {
            pose.popPose();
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
