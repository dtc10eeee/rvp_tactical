package org.ywzj.rvp.tactical.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.BoneIndexProvider;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockAnimationFile;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.client.resource.vehicle.RVP_BedrockBackend;
import org.ywzj.rvp.client.resource.vehicle.RVP_VehicleModelFactory;
import org.ywzj.rvp.tactical.data.DisplayCodec;
import org.ywzj.rvp.tactical.data.EquipmentDisplay;
import org.ywzj.rvp.tactical.data.EquipmentValidationException;
import org.ywzj.vehicle.client.resource.vehicle.VehicleBedrockModel;
import org.ywzj.vehicle.custom.serialize.GsonUtil;

/**
 * 客户端道具显示定义与 Bedrock 模型重载监听：读取 {@code assets/<ns>/display/equipment/**.json}
 * 及其引用的 {@code assets/<ns>/models/bedrock/**.json}，准备阶段只解析，应用阶段用 RVP 烘焙路径
 * 生成 3D 模型并整代发布。显示定义任一错误则保留上一代；单个模型缺失/烘焙失败只回退图标，不拖垮整批。
 */
public final class EquipmentDisplayReloadListener
        extends SimplePreparableReloadListener<EquipmentDisplayReloadListener.Prepared> {

    public static final EquipmentDisplayReloadListener INSTANCE = new EquipmentDisplayReloadListener();
    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    /** 多材质合图后网格含分角 UV 和法线，单独限制模型，保持配置和动画原上限。 */
    private static final int MAX_MODEL_BYTES = 4 * 1024 * 1024;
    private static final int MAX_FILE_BYTES = 512 * 1024;
    private static final String DISPLAY_PREFIX = "display/equipment/";
    private static final String MODEL_PREFIX = "models/bedrock/";

    public record Prepared(Map<ResourceLocation, EquipmentDisplay> displays,
                           Map<ResourceLocation, BedrockModelPOJO> models,
                           Map<ResourceLocation, BedrockAnimationFile> animationFiles,
                           boolean failed) {
    }

    private EquipmentDisplayReloadListener() {}

    @Override
    protected Prepared prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, EquipmentDisplay> result = new LinkedHashMap<>();
        boolean failed = false;
        for (Map.Entry<ResourceLocation, Resource> entry : manager.listResources("display/equipment",
                id -> id.getPath().endsWith(".json")).entrySet()) {
            ResourceLocation key = entry.getKey();
            String path = key.getPath();
            String origin = "assets/" + key.getNamespace() + "/" + path;
            if (!path.startsWith(DISPLAY_PREFIX) || !path.endsWith(".json")
                    || path.length() <= DISPLAY_PREFIX.length() + ".json".length()) {
                LOGGER.warn("[rvp_gadget] 忽略非法显示路径: {}", origin);
                failed = true;
                continue;
            }
            ResourceLocation id = new ResourceLocation(key.getNamespace(),
                    path.substring(DISPLAY_PREFIX.length(), path.length() - ".json".length()));
            try (InputStream in = entry.getValue().open()) {
                byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES) {
                    LOGGER.error("[rvp_gadget] 显示定义超过大小上限 {} 字节: {}", MAX_FILE_BYTES, origin);
                    failed = true;
                    continue;
                }
                EquipmentDisplay display = DisplayCodec.decode(origin, new String(bytes, StandardCharsets.UTF_8));
                if (result.put(id, display) != null) {
                    LOGGER.error("[rvp_gadget] 重复的显示定义 ID: {} ({})", id, origin);
                    failed = true;
                }
            } catch (IOException | EquipmentValidationException e) {
                LOGGER.error("[rvp_gadget] 显示定义解析失败 {}: {}", origin, e.getMessage());
                failed = true;
            }
        }

        Map<ResourceLocation, BedrockModelPOJO> models = new LinkedHashMap<>();
        Set<ResourceLocation> modelIds = new LinkedHashSet<>();
        for (EquipmentDisplay display : result.values()) {
            modelIds.add(display.model());
        }
        for (ResourceLocation modelId : modelIds) {
            ResourceLocation resourceId = new ResourceLocation(modelId.getNamespace(),
                    MODEL_PREFIX + modelId.getPath() + ".json");
            Resource resource = manager.getResource(resourceId).orElse(null);
            if (resource == null) {
                LOGGER.error("[rvp_gadget] 找不到道具模型文件: {}", resourceId);
                continue;
            }
            try (InputStream in = resource.open()) {
                byte[] bytes = in.readNBytes(MAX_MODEL_BYTES + 1);
                if (bytes.length > MAX_MODEL_BYTES) {
                    LOGGER.error("[rvp_gadget] 模型文件超过大小上限 {} 字节: {}", MAX_MODEL_BYTES, resourceId);
                    continue;
                }
                String json = new String(bytes, StandardCharsets.UTF_8);
                BedrockModelPOJO pojo;
                if (json.contains("\"scope\"")) {
                    // 只修改本次重载的临时文档，沿用本体解析器与 RVP 的模型烘焙流程。
                    var document = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
                    ScopeLensMesh.prepare(document);
                    pojo = GsonUtil.GSON.fromJson(document, BedrockModelPOJO.class);
                } else {
                    pojo = GsonUtil.GSON.fromJson(json, BedrockModelPOJO.class);
                }
                if (pojo == null) {
                    LOGGER.error("[rvp_gadget] 道具模型解析为空: {}", resourceId);
                    continue;
                }
                models.put(modelId, pojo);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("[rvp_gadget] 道具模型解析失败 {}: {}", resourceId, e.getMessage());
            }
        }
        Map<ResourceLocation, BedrockAnimationFile> animationFiles = new LinkedHashMap<>();
        Set<ResourceLocation> animationIds = new LinkedHashSet<>();
        for (EquipmentDisplay display : result.values()) {
            if (display.animations() != null) {
                animationIds.add(display.animations());
            }
        }
        for (ResourceLocation animationId : animationIds) {
            ResourceLocation resourceId = new ResourceLocation(animationId.getNamespace(),
                    "animations/bedrock/" + animationId.getPath() + ".json");
            Resource resource = manager.getResource(resourceId).orElse(null);
            if (resource == null) {
                // 模型/动画可后补；缺失时按静态模型渲染，不影响本轮显示定义发布
                LOGGER.warn("[rvp_gadget] 找不到道具动画文件: {}", resourceId);
                continue;
            }
            try (InputStream in = resource.open()) {
                byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES) {
                    LOGGER.error("[rvp_gadget] 动画文件超过大小上限 {} 字节: {}", MAX_FILE_BYTES, resourceId);
                    continue;
                }
                BedrockAnimationFile pojo = GsonUtil.GSON.fromJson(
                        new String(bytes, StandardCharsets.UTF_8), BedrockAnimationFile.class);
                if (pojo == null || pojo.getAnimations() == null) {
                    LOGGER.error("[rvp_gadget] 道具动画解析为空: {}", resourceId);
                    continue;
                }
                animationFiles.put(animationId, pojo);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("[rvp_gadget] 道具动画解析失败 {}: {}", resourceId, e.getMessage());
            }
        }
        return new Prepared(result, models, animationFiles, failed);
    }

    @Override
    protected void apply(Prepared prepared, ResourceManager manager, ProfilerFiller profiler) {
        if (prepared.failed()) {
            LOGGER.error("[rvp_gadget] 客户端显示定义存在错误，保留上一代（{} 条）", EquipmentClientDisplays.all().size());
            return;
        }
        Map<ResourceLocation, VehicleBedrockModel> baked = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, BedrockModelPOJO> entry : prepared.models().entrySet()) {
            try {
                baked.put(entry.getKey(),
                        RVP_VehicleModelFactory.createVehicleModel(entry.getValue(), java.util.List.of(), RVP_BedrockBackend.RVP));
            } catch (RuntimeException e) {
                LOGGER.error("[rvp_gadget] 道具模型烘焙失败 {}: {}", entry.getKey(), e.toString());
            }
        }
        Map<ResourceLocation, Map<String, BedrockAnimation>> animationsByDefinition = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, EquipmentDisplay> entry : prepared.displays().entrySet()) {
            EquipmentDisplay display = entry.getValue();
            VehicleBedrockModel model = baked.get(display.model());
            BedrockAnimationFile file = display.animations() == null ? null : prepared.animationFiles().get(display.animations());
            if (model == null || file == null) {
                continue;
            }
            BoneIndexProvider provider = model.getBakedModel() != null ? model.getBakedModel() : model;
            Map<String, BedrockAnimation> animations = new LinkedHashMap<>();
            for (Map.Entry<String, com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockAnimationPOJO> anim
                    : file.getAnimations().entrySet()) {
                try {
                    animations.put(anim.getKey(),
                            BedrockAnimation.createAnimation(anim.getKey(), anim.getValue(), provider));
                } catch (RuntimeException e) {
                    LOGGER.error("[rvp_gadget] 道具动画绑定失败 {}/{}: {}", entry.getKey(), anim.getKey(), e.toString());
                }
            }
            animationsByDefinition.put(entry.getKey(), animations);
        }
        EquipmentClientDisplays.publish(prepared.displays(), baked, animationsByDefinition);
        LOGGER.info("[rvp_gadget] 客户端显示定义已加载：{} 条，3D 模型 {} 个，动画 {} 条",
                prepared.displays().size(), baked.size(), animationsByDefinition.values().stream().mapToInt(Map::size).sum());
    }
}
