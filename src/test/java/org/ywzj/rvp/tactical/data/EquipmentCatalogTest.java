package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 目录整批校验：依赖、循环、重复、跨包引用与外键。 */
class EquipmentCatalogTest {

    private static final String EXTRA_BEACON = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":0,"
            + "\"lifetime_ticks\":1,\"components\":[{\"id\":\"light\",\"type\":\"pulse\",\"period_ticks\":2,\"on_ticks\":1}]}";

    private static EquipmentCatalog.PackInput main(PackManifest manifest,
                                                   List<EquipmentCatalog.EquipmentFile> equipment,
                                                   List<EquipmentCatalog.DisplayFile> displays) {
        return new EquipmentCatalog.PackInput("rvp_tactical", manifest, equipment, displays);
    }

    private static PackManifest manifest(int revision, Map<String, Integer> requires) {
        return new PackManifest(1, revision, requires);
    }

    private static EquipmentValidationException reject(List<EquipmentCatalog.PackInput> packs,
                                                       EquipmentCatalog.WeaponResolver resolver) {
        return assertThrows(EquipmentValidationException.class, () -> EquipmentCatalog.build(1, packs, resolver));
    }

    private static void assertIssue(EquipmentValidationException e, String fragment) {
        assertTrue(e.issues().stream().anyMatch(issue -> issue.format().contains(fragment)),
                "未找到包含[" + fragment + "]的错误:\n" + e.getMessage());
    }

    @Test
    void buildsValidMainAndSubPack() {
        String c4 = Doc07SchemaCasesTest.load(9).replace("example:payload_a", "rvp_tactical:c4_weapon");
        EquipmentCatalog.PackInput main = main(
                manifest(2, Map.of()),
                List.of(
                        new EquipmentCatalog.EquipmentFile("beacon.json", Doc07SchemaCasesTest.load(3)),
                        new EquipmentCatalog.EquipmentFile("c4.json", c4),
                        new EquipmentCatalog.EquipmentFile("nested/mine.json",
                                Doc07SchemaCasesTest.load(10).replace("example:payload_b", "rvp_tactical:mine_weapon"))),
                List.of(new EquipmentCatalog.DisplayFile("beacon.json", Doc07SchemaCasesTest.load(4))));
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of("rvp_tactical", 1)),
                List.of(new EquipmentCatalog.EquipmentFile("blue_beacon.json", EXTRA_BEACON)),
                List.of());

        EquipmentCatalog catalog = EquipmentCatalog.build(7, List.of(main, sub),
                id -> id.getNamespace().equals("rvp_tactical"));

        assertEquals(7, catalog.generation());
        assertEquals(4, catalog.definitions().size());
        assertTrue(catalog.definition(new ResourceLocation("rvp_tactical:beacon")).isPresent());
        assertTrue(catalog.definition(new ResourceLocation("rvp_tactical:c4")).isPresent());
        assertTrue(catalog.definition(new ResourceLocation("rvp_tactical:nested/mine")).isPresent());
        assertTrue(catalog.definition(new ResourceLocation("rvp_tactical_extra:blue_beacon")).isPresent());
        assertEquals(1, catalog.displays().size());
        assertTrue(catalog.display(new ResourceLocation("rvp_tactical:beacon")).isPresent());
        assertEquals(2, catalog.manifests().size());
        assertFalse(catalog.isEmpty());
    }

    @Test
    void emptyInputYieldsEmptyCatalog() {
        EquipmentCatalog catalog = EquipmentCatalog.build(3, List.of(), null);
        assertTrue(catalog.isEmpty());
        assertEquals(3, catalog.generation());
    }

    @Test
    void weaponResolverEnforced() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()),
                List.of(new EquipmentCatalog.EquipmentFile("at_mine.json", Doc07SchemaCasesTest.load(10))),
                List.of());

        // 无解析器：占位外键只做结构校验，可以通过
        assertNotNull(EquipmentCatalog.build(1, List.of(main), null));

        // 有解析器：占位外键不存在则整批拒绝，错误带来源与指针
        EquipmentValidationException e = reject(List.of(main), id -> false);
        assertEquals(1, e.issues().size());
        assertEquals("data/rvp_tactical/equipment/at_mine.json", e.issues().get(0).origin());
        assertEquals("/rvp_weapon", e.issues().get(0).path());
        assertIssue(e, "引用的 RVP 武器不存在: example:payload_b");
    }

    @Test
    void missingMainPackRejected() {
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of("rvp_tactical", 1)),
                List.of(new EquipmentCatalog.EquipmentFile("blue_beacon.json", EXTRA_BEACON)), List.of());
        assertIssue(reject(List.of(sub), null), "缺少必需主包 rvp_tactical");
    }

    @Test
    void subPackMustRequireMain() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()), List.of(), List.of());
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of()), List.of(), List.of());
        assertIssue(reject(List.of(main, sub), null), "子包必须声明依赖主包 rvp_tactical");
    }

    @Test
    void selfDependencyRejected() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of("rvp_tactical", 1)), List.of(), List.of());
        assertIssue(reject(List.of(main), null), "包不能依赖自身");
    }

    @Test
    void missingDependencyRejected() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of("rvp_other", 1)), List.of(), List.of());
        assertIssue(reject(List.of(main), null), "依赖的包不存在: rvp_other");
    }

    @Test
    void dependencyVersionInsufficientRejected() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()), List.of(), List.of());
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of("rvp_tactical", 3)), List.of(), List.of());
        assertIssue(reject(List.of(main, sub), null), "依赖版本不足: 要求 >= 3，实际 1");
    }

    @Test
    void cycleRejected() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of("rvp_tactical_extra", 1)), List.of(), List.of());
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of("rvp_tactical", 1)), List.of(), List.of());
        assertIssue(reject(List.of(main, sub), null), "循环依赖");
    }

    @Test
    void duplicateNamespaceRejected() {
        EquipmentCatalog.PackInput a = main(manifest(1, Map.of()), List.of(), List.of());
        EquipmentCatalog.PackInput b = main(manifest(1, Map.of()), List.of(), List.of());
        assertIssue(reject(List.of(a, b), null), "重复的包 namespace: rvp_tactical");
    }

    @Test
    void duplicateDefinitionIdRejected() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()),
                List.of(
                        new EquipmentCatalog.EquipmentFile("c4.json", Doc07SchemaCasesTest.load(9)),
                        new EquipmentCatalog.EquipmentFile("c4.json", Doc07SchemaCasesTest.load(9))),
                List.of());
        assertIssue(reject(List.of(main), null), "重复的定义 ID: rvp_tactical:c4");
    }

    @Test
    void undeclaredNamespaceReferenceRejected() {
        String foreignDisplay = Doc07SchemaCasesTest.load(4)
                .replace("rvp_tactical:equipment/beacon", "rvp_other:equipment/beacon");
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()),
                List.of(),
                List.of(new EquipmentCatalog.DisplayFile("beacon.json", foreignDisplay)));
        EquipmentValidationException e = reject(List.of(main), null);
        assertEquals("/model", e.issues().get(0).path());
        assertIssue(e, "引用的命名空间未声明依赖: rvp_other");

        // 子包引用主包资源是允许的（子包声明了依赖主包）
        EquipmentCatalog.PackInput validMain = main(manifest(1, Map.of()),
                List.of(new EquipmentCatalog.EquipmentFile("beacon.json", Doc07SchemaCasesTest.load(3))),
                List.of());
        EquipmentCatalog.PackInput sub = new EquipmentCatalog.PackInput("rvp_tactical_extra",
                manifest(1, Map.of("rvp_tactical", 1)),
                List.of(),
                List.of(new EquipmentCatalog.DisplayFile("beacon.json", Doc07SchemaCasesTest.load(4))));
        EquipmentCatalog catalog = EquipmentCatalog.build(1, List.of(validMain, sub), null);
        assertTrue(catalog.display(new ResourceLocation("rvp_tactical_extra:beacon")).isPresent());
    }

    @Test
    void invalidFilePathRejected() {
        EquipmentCatalog.PackInput traversal = main(manifest(1, Map.of()),
                List.of(new EquipmentCatalog.EquipmentFile("../c4.json", Doc07SchemaCasesTest.load(9))), List.of());
        assertIssue(reject(List.of(traversal), null), "非法资源路径");

        EquipmentCatalog.PackInput dotSegment = main(manifest(1, Map.of()),
                List.of(new EquipmentCatalog.EquipmentFile("a/./c4.json", Doc07SchemaCasesTest.load(9))), List.of());
        assertIssue(reject(List.of(dotSegment), null), "非法资源路径");
    }

    @Test
    void aggregatesMultipleIssues() {
        EquipmentCatalog.PackInput main = main(manifest(1, Map.of()),
                List.of(
                        new EquipmentCatalog.EquipmentFile("c4.json",
                                Doc07SchemaCasesTest.load(9).replace("\"speed_blocks_per_tick\":1", "\"speed_blocks_per_tick\":0")),
                        new EquipmentCatalog.EquipmentFile("at_mine.json",
                                Doc07SchemaCasesTest.load(10).replace("\"placeable\"", "\"unknown\""))),
                List.of());
        EquipmentValidationException e = reject(List.of(main), null);
        assertEquals(2, e.issues().size());
        assertIssue(e, "data/rvp_tactical/equipment/c4.json /throw/speed_blocks_per_tick");
        assertIssue(e, "data/rvp_tactical/equipment/at_mine.json /kind");
    }
}
