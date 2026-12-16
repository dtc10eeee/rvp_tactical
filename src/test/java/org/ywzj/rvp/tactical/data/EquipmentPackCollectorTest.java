package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 资源扫描结果归并成 PackInput 的纯逻辑测试。 */
class EquipmentPackCollectorTest {

    private static final String EXTRA_BEACON = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":0,"
            + "\"lifetime_ticks\":1,\"components\":[{\"id\":\"light\",\"type\":\"pulse\",\"period_ticks\":2,\"on_ticks\":1}]}";

    private static ResourceLocation rl(String raw) {
        return new ResourceLocation(raw);
    }

    @Test
    void collectsMainAndSubPacks() {
        Map<ResourceLocation, String> manifests = new LinkedHashMap<>();
        manifests.put(rl("rvp_tactical:tactical/manifest.json"), Doc07SchemaCasesTest.load(1));
        manifests.put(rl("rvp_tactical_extra:tactical/manifest.json"), Doc07SchemaCasesTest.load(2));
        Map<ResourceLocation, String> equipment = new LinkedHashMap<>();
        equipment.put(rl("rvp_tactical:equipment/beacon.json"), Doc07SchemaCasesTest.load(3));
        equipment.put(rl("rvp_tactical:equipment/c4.json"), Doc07SchemaCasesTest.load(9));
        equipment.put(rl("rvp_tactical_extra:equipment/blue_beacon.json"), EXTRA_BEACON);

        EquipmentPackCollector.Result result = EquipmentPackCollector.collect(manifests, equipment);
        assertTrue(result.issues().isEmpty(), () -> result.issues().toString());
        assertEquals(2, result.packs().size());

        EquipmentCatalog catalog = EquipmentCatalog.build(1, result.packs(), null);
        assertEquals(3, catalog.definitions().size());
        assertTrue(catalog.definition(rl("rvp_tactical:beacon")).isPresent());
        assertTrue(catalog.definition(rl("rvp_tactical:c4")).isPresent());
        assertTrue(catalog.definition(rl("rvp_tactical_extra:blue_beacon")).isPresent());
    }

    @Test
    void malformedManifestReportedAndEquipmentKept() {
        Map<ResourceLocation, String> manifests = Map.of(
                rl("rvp_tactical:tactical/manifest.json"), "{\"schema_version\":1,\"revision\":0,\"requires\":{}}");
        Map<ResourceLocation, String> equipment = Map.of(
                rl("rvp_tactical:equipment/c4.json"), Doc07SchemaCasesTest.load(9));

        EquipmentPackCollector.Result result = EquipmentPackCollector.collect(manifests, equipment);
        assertEquals(1, result.issues().size());
        assertEquals("/revision", result.issues().get(0).path());
        assertEquals(1, result.packs().size());
        assertNull(result.packs().get(0).manifest());

        EquipmentValidationException e = assertThrows(EquipmentValidationException.class,
                () -> EquipmentCatalog.build(1, result.packs(), null));
        assertTrue(e.getMessage().contains("缺少包清单"));
    }

    @Test
    void strayEquipmentWithoutManifestFlaggedByCatalog() {
        Map<ResourceLocation, String> equipment = Map.of(
                rl("rvp_tactical:equipment/c4.json"), Doc07SchemaCasesTest.load(9));
        EquipmentPackCollector.Result result = EquipmentPackCollector.collect(Map.of(), equipment);
        assertTrue(result.issues().isEmpty());
        EquipmentValidationException e = assertThrows(EquipmentValidationException.class,
                () -> EquipmentCatalog.build(1, result.packs(), null));
        assertTrue(e.getMessage().contains("缺少必需主包") || e.getMessage().contains("缺少包清单"));
    }

    @Test
    void invalidPathsReported() {
        Map<ResourceLocation, String> manifests = Map.of(rl("rvp_tactical:other/manifest.json"), "{}");
        Map<ResourceLocation, String> equipment = Map.of(rl("rvp_tactical:items/c4.json"), "{}");
        EquipmentPackCollector.Result result = EquipmentPackCollector.collect(manifests, equipment);
        assertEquals(2, result.issues().size());
        assertTrue(result.issues().stream().anyMatch(i -> i.message().contains("非法清单路径")));
        assertTrue(result.issues().stream().anyMatch(i -> i.message().contains("非法道具路径")));
        assertTrue(result.packs().isEmpty());
    }
}
