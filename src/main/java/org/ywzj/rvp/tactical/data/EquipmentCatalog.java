package org.ywzj.rvp.tactical.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 已发布的不可变道具目录快照。
 *
 * <p>构建时整批校验：包清单依赖、循环、重复 ID、定义与显示格式、显示资源跨包声明；
 * 任一错误都不发布（抛出 {@link EquipmentValidationException}），因此不存在半份目录。</p>
 */
public final class EquipmentCatalog {

    public static final String MAIN_NAMESPACE = "rvp_gadget";
    private static final String VANILLA_NAMESPACE = "minecraft";
    private static final Pattern NAMESPACE = Pattern.compile("^[a-z0-9_.-]{1,64}$");
    private static final Pattern RELATIVE_JSON = Pattern.compile("^[a-z0-9_.-]+(/[a-z0-9_.-]+)*[.]json$");

    /** 包内一份定义文件，{@code path} 相对 {@code data/<namespace>/equipment/}。 */
    public record EquipmentFile(String path, String json) {
    }

    /** 包内一份显示文件，{@code path} 相对 {@code assets/<namespace>/display/equipment/}。 */
    public record DisplayFile(String path, String json) {
    }

    public record PackInput(String namespace, PackManifest manifest,
                            List<EquipmentFile> equipment, List<DisplayFile> displays) {
        public PackInput {
            equipment = equipment == null ? List.of() : List.copyOf(equipment);
            displays = displays == null ? List.of() : List.copyOf(displays);
        }
    }

    /** 上游 RVP 武器外键解析接口；为 null 时只做结构校验（占位 ID 可通过，但不能正式发布）。 */
    @FunctionalInterface
    public interface WeaponResolver {
        boolean exists(ResourceLocation weaponId);
    }

    private final int generation;
    private final Map<String, PackManifest> manifests;
    private final Map<ResourceLocation, EquipmentDefinition> definitions;
    private final Map<ResourceLocation, EquipmentDisplay> displays;

    private EquipmentCatalog(int generation, Map<String, PackManifest> manifests,
                             Map<ResourceLocation, EquipmentDefinition> definitions,
                             Map<ResourceLocation, EquipmentDisplay> displays) {
        this.generation = generation;
        this.manifests = Collections.unmodifiableMap(new LinkedHashMap<>(manifests));
        this.definitions = Collections.unmodifiableMap(new LinkedHashMap<>(definitions));
        this.displays = Collections.unmodifiableMap(new LinkedHashMap<>(displays));
    }

    public int generation() {
        return generation;
    }

    public Map<String, PackManifest> manifests() {
        return manifests;
    }

    public Map<ResourceLocation, EquipmentDefinition> definitions() {
        return definitions;
    }

    public Map<ResourceLocation, EquipmentDisplay> displays() {
        return displays;
    }

    public Optional<EquipmentDefinition> definition(ResourceLocation id) {
        return Optional.ofNullable(definitions.get(id));
    }

    public Optional<EquipmentDisplay> display(ResourceLocation id) {
        return Optional.ofNullable(displays.get(id));
    }

    public boolean isEmpty() {
        return definitions.isEmpty();
    }

    /**
     * 整批构建目录。{@code weaponResolver} 非空时核对原生定义的 RVP 武器外键。
     *
     * @throws EquipmentValidationException 任意校验错误，包含全部已收集问题
     */
    public static EquipmentCatalog build(int generation, List<PackInput> packs,
                                         @Nullable WeaponResolver weaponResolver) {
        List<ValidationIssue> issues = new ArrayList<>();
        Map<String, PackInput> byNamespace = new LinkedHashMap<>();
        for (PackInput pack : packs) {
            String ns = pack.namespace();
            if (ns == null || !NAMESPACE.matcher(ns).matches()) {
                issues.add(new ValidationIssue("catalog", "", "包 namespace 必须匹配 ^[a-z0-9_.-]{1,64}$: " + ns));
                continue;
            }
            if (byNamespace.putIfAbsent(ns, pack) != null) {
                issues.add(new ValidationIssue("catalog", "", "重复的包 namespace: " + ns));
            }
        }
        if (byNamespace.isEmpty()) {
            return new EquipmentCatalog(generation, Map.of(), Map.of(), Map.of());
        }
        if (!byNamespace.containsKey(MAIN_NAMESPACE)) {
            issues.add(new ValidationIssue("catalog", "", "缺少必需主包 " + MAIN_NAMESPACE));
        }

        // 清单依赖：自依赖、缺失依赖、版本不足
        Map<String, PackManifest> manifests = new LinkedHashMap<>();
        for (PackInput pack : byNamespace.values()) {
            String ns = pack.namespace();
            PackManifest manifest = pack.manifest();
            if (manifest == null) {
                issues.add(new ValidationIssue("data/" + ns + "/tactical/manifest.json", "", "缺少包清单"));
                continue;
            }
            manifests.put(ns, manifest);
            String manifestOrigin = "data/" + ns + "/tactical/manifest.json";
            for (Map.Entry<String, Integer> entry : manifest.requires().entrySet()) {
                String dep = entry.getKey();
                String entryPath = "/requires/" + dep;
                if (dep.equals(ns)) {
                    issues.add(new ValidationIssue(manifestOrigin, entryPath, "包不能依赖自身"));
                    continue;
                }
                PackInput dependency = byNamespace.get(dep);
                if (dependency == null) {
                    issues.add(new ValidationIssue(manifestOrigin, entryPath, "依赖的包不存在: " + dep));
                    continue;
                }
                if (dependency.manifest() == null) {
                    continue;
                }
                if (dependency.manifest().revision() < entry.getValue()) {
                    issues.add(new ValidationIssue(manifestOrigin, entryPath,
                            "依赖版本不足: 要求 >= " + entry.getValue() + "，实际 " + dependency.manifest().revision()));
                }
            }
        }

        detectCycles(byNamespace, issues);

        // 子包必须（传递）依赖主包；同时算出每个包可引用的命名空间集合
        Map<String, Set<String>> allowedNamespaces = new HashMap<>();
        for (PackInput pack : byNamespace.values()) {
            String ns = pack.namespace();
            Set<String> closure = new LinkedHashSet<>();
            collectDependencies(ns, byNamespace, closure, new LinkedHashSet<>());
            if (!ns.equals(MAIN_NAMESPACE) && !closure.contains(MAIN_NAMESPACE) && byNamespace.containsKey(MAIN_NAMESPACE)) {
                issues.add(new ValidationIssue("data/" + ns + "/tactical/manifest.json", "/requires",
                        "子包必须声明依赖主包 " + MAIN_NAMESPACE));
            }
            closure.add(ns);
            closure.add(VANILLA_NAMESPACE);
            allowedNamespaces.put(ns, closure);
        }

        Map<ResourceLocation, EquipmentDefinition> definitions = new LinkedHashMap<>();
        Map<ResourceLocation, EquipmentDisplay> displays = new LinkedHashMap<>();
        for (PackInput pack : byNamespace.values()) {
            String ns = pack.namespace();
            for (EquipmentFile file : pack.equipment()) {
                String origin = "data/" + ns + "/equipment/" + file.path();
                ResourceLocation id = fileId(issues, ns, file.path(), origin);
                if (id == null) {
                    continue;
                }
                try {
                    EquipmentDefinition definition = EquipmentCodec.decode(origin, id, file.json());
                    if (definitions.containsKey(id)) {
                        issues.add(new ValidationIssue(origin, "", "重复的定义 ID: " + id));
                        continue;
                    }
                    if (definition.isNative() && weaponResolver != null
                            && !weaponResolver.exists(definition.rvpWeapon())) {
                        issues.add(new ValidationIssue(origin, "/rvp_weapon",
                                "引用的 RVP 武器不存在: " + definition.rvpWeapon()));
                    }
                    if (definition.launcher() != null && weaponResolver != null) {
                        for (LauncherSpec.FireMode mode : definition.launcher().fireModes()) {
                            if (!weaponResolver.exists(mode.weapon())) {
                                issues.add(new ValidationIssue(origin, "/launcher/fire_modes/" + mode.id() + "/rvp_weapon",
                                        "引用的 RVP 武器不存在: " + mode.weapon()));
                            }
                        }
                    }
                    checkReference(issues, origin, "/structure_model", definition.structureModel(),
                            allowedNamespaces.getOrDefault(ns, Set.of(ns, VANILLA_NAMESPACE)));
                    definitions.put(id, definition);
                } catch (EquipmentValidationException e) {
                    issues.addAll(e.issues());
                }
            }
            for (DisplayFile file : pack.displays()) {
                String origin = "assets/" + ns + "/display/equipment/" + file.path();
                ResourceLocation id = fileId(issues, ns, file.path(), origin);
                if (id == null) {
                    continue;
                }
                try {
                    EquipmentDisplay display = DisplayCodec.decode(origin, file.json());
                    if (displays.containsKey(id)) {
                        issues.add(new ValidationIssue(origin, "", "重复的显示 ID: " + id));
                        continue;
                    }
                    Set<String> allowed = allowedNamespaces.getOrDefault(ns, Set.of(ns, VANILLA_NAMESPACE));
                    checkReference(issues, origin, "/model", display.model(), allowed);
                    checkReference(issues, origin, "/texture", display.texture(), allowed);
                    checkReference(issues, origin, "/icon", display.icon(), allowed);
                    checkReference(issues, origin, "/animations", display.animations(), allowed);
                    checkReference(issues, origin, "/sounds/deploy", display.deploySound(), allowed);
                    checkReference(issues, origin, "/sounds/recover", display.recoverSound(), allowed);
                    displays.put(id, display);
                } catch (EquipmentValidationException e) {
                    issues.addAll(e.issues());
                }
            }
        }

        if (!issues.isEmpty()) {
            throw new EquipmentValidationException(issues);
        }
        return new EquipmentCatalog(generation, manifests, definitions, displays);
    }

    private static ResourceLocation fileId(List<ValidationIssue> issues, String namespace, String path, String origin) {
        if (path == null || path.isEmpty() || path.length() > 160 || !RELATIVE_JSON.matcher(path).matches()) {
            issues.add(new ValidationIssue(origin, "", "非法资源路径: " + path));
            return null;
        }
        String relative = path.substring(0, path.length() - ".json".length());
        for (String segment : relative.split("/")) {
            if (segment.equals(".") || segment.equals("..")) {
                issues.add(new ValidationIssue(origin, "", "非法资源路径，不能包含单独的 . 或 .. 段: " + path));
                return null;
            }
        }
        return new ResourceLocation(namespace, relative);
    }

    private static void checkReference(List<ValidationIssue> issues, String origin, String path,
                                       @Nullable ResourceLocation reference, Set<String> allowed) {
        if (reference == null) {
            return;
        }
        if (!allowed.contains(reference.getNamespace())) {
            issues.add(new ValidationIssue(origin, path, "引用的命名空间未声明依赖: " + reference.getNamespace()));
        }
    }

    private static void collectDependencies(String namespace, Map<String, PackInput> byNamespace,
                                            Set<String> result, Set<String> visiting) {
        PackInput pack = byNamespace.get(namespace);
        if (pack == null || pack.manifest() == null || !visiting.add(namespace)) {
            return;
        }
        for (String dep : pack.manifest().requires().keySet()) {
            if (byNamespace.containsKey(dep) && result.add(dep)) {
                collectDependencies(dep, byNamespace, result, visiting);
            }
        }
        visiting.remove(namespace);
    }

    private static void detectCycles(Map<String, PackInput> byNamespace, List<ValidationIssue> issues) {
        Map<String, Integer> state = new HashMap<>();
        for (String ns : byNamespace.keySet()) {
            List<String> stack = new ArrayList<>();
            dfsCycle(ns, byNamespace, state, stack, issues);
        }
    }

    private static void dfsCycle(String namespace, Map<String, PackInput> byNamespace,
                                 Map<String, Integer> state, List<String> stack, List<ValidationIssue> issues) {
        int current = state.getOrDefault(namespace, 0);
        if (current == 2) {
            return;
        }
        if (current == 1) {
            int start = stack.indexOf(namespace);
            List<String> cycle = new ArrayList<>(stack.subList(start, stack.size()));
            cycle.add(namespace);
            issues.add(new ValidationIssue("data/" + namespace + "/tactical/manifest.json", "/requires",
                    "循环依赖: " + String.join(" -> ", cycle)));
            return;
        }
        state.put(namespace, 1);
        stack.add(namespace);
        PackInput pack = byNamespace.get(namespace);
        if (pack != null && pack.manifest() != null) {
            for (String dep : pack.manifest().requires().keySet()) {
                if (byNamespace.containsKey(dep)) {
                    dfsCycle(dep, byNamespace, state, stack, issues);
                }
            }
        }
        stack.remove(stack.size() - 1);
        state.put(namespace, 2);
    }
}
