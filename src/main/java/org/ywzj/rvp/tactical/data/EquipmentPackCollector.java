package org.ywzj.rvp.tactical.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 把服务端 ResourceManager 扫到的原始文件按 namespace 归并成 {@link EquipmentCatalog.PackInput}。
 *
 * <p>输入键为资源 ID：清单 {@code <ns>:tactical/manifest.json}，定义 {@code <ns>:equipment/<path>.json}。
 * 这里只做归并与格式转发，不校验内容；内容错误留给 {@link EquipmentCatalog#build} 汇总。</p>
 */
public final class EquipmentPackCollector {

    public record Result(List<EquipmentCatalog.PackInput> packs, List<ValidationIssue> issues) {
        public Result {
            packs = List.copyOf(packs);
            issues = List.copyOf(issues);
        }
    }

    private static final String MANIFEST_PATH = "tactical/manifest.json";
    private static final String EQUIPMENT_PREFIX = "equipment/";

    private EquipmentPackCollector() {}

    public static Result collect(Map<ResourceLocation, String> manifestFiles, Map<ResourceLocation, String> equipmentFiles) {
        List<ValidationIssue> issues = new ArrayList<>();
        Map<String, PackManifest> manifests = new LinkedHashMap<>();
        Map<String, List<EquipmentCatalog.EquipmentFile>> equipment = new LinkedHashMap<>();
        Set<String> namespaces = new LinkedHashSet<>();

        for (ResourceLocation key : sortedKeys(manifestFiles)) {
            String namespace = key.getNamespace();
            String origin = "data/" + namespace + "/" + MANIFEST_PATH;
            if (!MANIFEST_PATH.equals(key.getPath())) {
                issues.add(new ValidationIssue(origin, "", "非法清单路径: " + key));
                continue;
            }
            namespaces.add(namespace);
            try {
                manifests.put(namespace, ManifestCodec.decode(origin, manifestFiles.get(key)));
            } catch (EquipmentValidationException e) {
                issues.addAll(e.issues());
            }
        }

        for (ResourceLocation key : sortedKeys(equipmentFiles)) {
            String namespace = key.getNamespace();
            String path = key.getPath();
            String origin = "data/" + namespace + "/" + path;
            if (!path.startsWith(EQUIPMENT_PREFIX) || !path.endsWith(".json")
                    || path.length() <= EQUIPMENT_PREFIX.length() + ".json".length()) {
                issues.add(new ValidationIssue(origin, "", "非法道具路径: " + path));
                continue;
            }
            String relative = path.substring(EQUIPMENT_PREFIX.length());
            namespaces.add(namespace);
            equipment.computeIfAbsent(namespace, ignored -> new ArrayList<>())
                    .add(new EquipmentCatalog.EquipmentFile(relative, equipmentFiles.get(key)));
        }

        List<EquipmentCatalog.PackInput> packs = new ArrayList<>();
        for (String namespace : namespaces) {
            packs.add(new EquipmentCatalog.PackInput(namespace, manifests.get(namespace),
                    equipment.getOrDefault(namespace, List.of()), List.of()));
        }
        return new Result(packs, issues);
    }

    private static List<ResourceLocation> sortedKeys(Map<ResourceLocation, String> files) {
        List<ResourceLocation> keys = new ArrayList<>(files.keySet());
        keys.sort(Comparator.comparing(ResourceLocation::toString));
        return keys;
    }
}
