package org.ywzj.rvp.tactical.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
import org.ywzj.rvp.tactical.data.StrictJson;
import org.ywzj.rvp.tactical.data.ValidationIssue;
import org.ywzj.rvp.tactical.data.WeaponTraits;
import org.ywzj.rvp.tactical.data.EquipmentDefinition;
import java.util.Map;

/**
 * 服务端道具数据重载监听：从资源管理器读取 {@code data/<ns>/tactical/manifest.json}、
 * {@code data/<ns>/equipment/**.json} 与带 {@code tactical_data} 的 {@code data/<ns>/weapons/**.json}，
 * 整批校验后发布新一代目录与武器层属性；失败保留上一代。
 */
public final class EquipmentReloadListener
        extends SimplePreparableReloadListener<EquipmentReloadListener.Prepared> {

    public static final EquipmentReloadListener INSTANCE = new EquipmentReloadListener();
    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    /** 单个数据文件字节上限（防御性预算）。 */
    private static final int MAX_FILE_BYTES = 256 * 1024;
    private static final String WEAPON_PREFIX = "weapons/";

    public record Prepared(Map<ResourceLocation, String> manifests,
                           Map<ResourceLocation, String> equipment,
                           Map<ResourceLocation, WeaponTraits> weaponTraits,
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
        Map<ResourceLocation, WeaponTraits> weaponTraits = readWeaponTraits(manager, issues);
        return new Prepared(manifests, equipment, weaponTraits, issues);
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
            ServerWeaponTraits.publish(prepared.weaponTraits());
            org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog.publish(
                    org.ywzj.rvp.tactical.data.EquipmentCreativeCatalog.visibleIds(catalog));
            Map<ResourceLocation, org.ywzj.rvp.tactical.data.LauncherSpec> launcherSpecs = new LinkedHashMap<>();
            for (EquipmentDefinition definition : catalog.definitions().values()) {
                if (definition.launcher() != null) {
                    launcherSpecs.put(definition.id(), definition.launcher());
                }
            }
            org.ywzj.rvp.tactical.data.LauncherSpecs.publish(launcherSpecs);
            LOGGER.info("[rvp_gadget] 道具目录第 {} 代发布：定义 {} 份，包清单 {} 个，武器属性 {} 条",
                    catalog.generation(), catalog.definitions().size(), catalog.manifests().size(),
                    prepared.weaponTraits().size());
        } catch (EquipmentValidationException e) {
            LOGGER.error("[rvp_gadget] 道具目录校验失败（{} 条），保留第 {} 代目录:\n{}",
                    e.issues().size(), ServerEquipmentCatalog.current().generation(), e.getMessage());
        }
    }

    /** 读取武器 JSON 顶层可选 {@code tactical_data} 属性块（仅解析含该键的文件，其余 RVP 武器不受影响）。 */
    private static Map<ResourceLocation, WeaponTraits> readWeaponTraits(ResourceManager manager, List<ValidationIssue> issues) {
        Map<ResourceLocation, WeaponTraits> result = new LinkedHashMap<>();
        Map<ResourceLocation, String> files = readAll(manager, "weapons",
                id -> id.getPath().endsWith(".json"), issues);
        for (Map.Entry<ResourceLocation, String> entry : files.entrySet()) {
            String text = entry.getValue();
            if (text == null || !text.contains("\"" + WeaponTraits.KEY + "\"")) {
                continue;
            }
            ResourceLocation key = entry.getKey();
            String path = key.getPath();
            String origin = "data/" + key.getNamespace() + "/" + path;
            if (!path.startsWith(WEAPON_PREFIX) || !path.endsWith(".json")
                    || path.length() <= WEAPON_PREFIX.length() + ".json".length()) {
                issues.add(new ValidationIssue(origin, "", "非法武器路径: " + path));
                continue;
            }
            ResourceLocation weaponId = new ResourceLocation(key.getNamespace(),
                    path.substring(WEAPON_PREFIX.length(), path.length() - ".json".length()));
            try {
                com.google.gson.JsonElement parsed = StrictJson.parse(origin, text);
                if (!parsed.isJsonObject()) {
                    issues.add(new ValidationIssue(origin, "", "武器 JSON 必须是对象"));
                    continue;
                }
                WeaponTraits traits = WeaponTraits.fromWeaponJson(origin, parsed.getAsJsonObject());
                if (traits.remoteDetonatable()) {
                    result.put(weaponId, traits);
                }
            } catch (EquipmentValidationException e) {
                issues.addAll(e.issues());
            }
        }
        return result;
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
