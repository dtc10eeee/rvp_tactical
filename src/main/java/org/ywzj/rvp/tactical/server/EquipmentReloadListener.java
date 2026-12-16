package org.ywzj.rvp.tactical.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.data.EquipmentCatalog;
import org.ywzj.rvp.tactical.data.EquipmentPackCollector;
import org.ywzj.rvp.tactical.data.EquipmentValidationException;
import org.ywzj.rvp.tactical.data.ValidationIssue;

/**
 * 服务端道具数据重载监听：从资源管理器读取 {@code data/<ns>/tactical/manifest.json}
 * 与 {@code data/<ns>/equipment/**.json}，整批校验后发布新一代目录；失败保留上一代。
 */
public final class EquipmentReloadListener
        extends SimplePreparableReloadListener<EquipmentReloadListener.Prepared> {

    public static final EquipmentReloadListener INSTANCE = new EquipmentReloadListener();
    private static final Logger LOGGER = LogManager.getLogger("rvp_tactical");
    /** 单个数据文件字节上限（防御性预算）。 */
    private static final int MAX_FILE_BYTES = 256 * 1024;

    public record Prepared(Map<ResourceLocation, String> manifests,
                           Map<ResourceLocation, String> equipment,
                           List<ValidationIssue> readIssues) {
    }

    private EquipmentReloadListener() {}

    @Override
    protected Prepared prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<ValidationIssue> issues = new ArrayList<>();
        Map<ResourceLocation, String> manifests = readAll(manager, "tactical",
                id -> id.getPath().equals("tactical/manifest.json"), issues);
        Map<ResourceLocation, String> equipment = readAll(manager, "equipment",
                id -> id.getPath().endsWith(".json"), issues);
        return new Prepared(manifests, equipment, issues);
    }

    @Override
    protected void apply(Prepared prepared, ResourceManager manager, ProfilerFiller profiler) {
        EquipmentPackCollector.Result collected =
                EquipmentPackCollector.collect(prepared.manifests(), prepared.equipment());
        List<ValidationIssue> issues = new ArrayList<>(prepared.readIssues());
        issues.addAll(collected.issues());
        int nextGeneration = ServerEquipmentCatalog.nextGeneration();
        try {
            EquipmentCatalog catalog = EquipmentCatalog.build(nextGeneration, collected.packs(), null);
            if (!issues.isEmpty()) {
                throw new EquipmentValidationException(issues);
            }
            ServerEquipmentCatalog.publish(catalog);
            LOGGER.info("[rvp_tactical] 道具目录第 {} 代发布：定义 {} 份，包清单 {} 个",
                    catalog.generation(), catalog.definitions().size(), catalog.manifests().size());
        } catch (EquipmentValidationException e) {
            LOGGER.error("[rvp_tactical] 道具目录校验失败（{} 条），保留第 {} 代目录:\n{}",
                    e.issues().size(), ServerEquipmentCatalog.current().generation(), e.getMessage());
        }
    }

    private static Map<ResourceLocation, String> readAll(ResourceManager manager, String prefix,
                                                         Predicate<ResourceLocation> filter,
                                                         List<ValidationIssue> issues) {
        Map<ResourceLocation, String> result = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
        for (Map.Entry<ResourceLocation, Resource> entry : manager.listResources(prefix, filter).entrySet()) {
            ResourceLocation id = entry.getKey();
            String origin = "data/" + id.getNamespace() + "/" + id.getPath();
            try (InputStream in = entry.getValue().open()) {
                byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
                if (bytes.length > MAX_FILE_BYTES) {
                    issues.add(new ValidationIssue(origin, "", "文件超过大小上限 " + MAX_FILE_BYTES + " 字节"));
                    continue;
                }
                result.put(id, new String(bytes, StandardCharsets.UTF_8));
            } catch (IOException e) {
                issues.add(new ValidationIssue(origin, "", "读取失败: " + e.getMessage()));
            }
        }
        return result;
    }
}
