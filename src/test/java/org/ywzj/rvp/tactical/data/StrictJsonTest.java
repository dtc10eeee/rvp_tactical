package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 严格 JSON 解析与 schema 之外的业务校验。 */
class StrictJsonTest {

    private static final ResourceLocation ID = new ResourceLocation("rvp_tactical:c4");
    private static final String C4 = "{\"schema_version\":1,\"kind\":\"throwable\",\"cooldown_ticks\":10,"
            + "\"throw\":{\"speed_blocks_per_tick\":1,\"inherit_motion\":false},\"rvp_weapon\":\"example:payload_a\"}";

    private static String errorPath(Runnable action) {
        return assertThrows(EquipmentValidationException.class, action::run).issues().get(0).path();
    }

    @Test
    void duplicateKeyRejected() {
        EquipmentValidationException e = assertThrows(EquipmentValidationException.class, () ->
                StrictJson.parse("dup.json", "{\"a\":1,\"a\":2}"));
        assertEquals("/a", e.issues().get(0).path());
        assertTrue(e.issues().get(0).message().contains("重复键"));

        String dupKind = "{\"schema_version\":1,\"kind\":\"throwable\",\"kind\":\"placeable\",\"cooldown_ticks\":10,\"rvp_weapon\":\"a:b\"}";
        assertEquals("/kind", errorPath(() -> EquipmentCodec.decode("dup.json", ID, dupKind)));

        String dupThrow = C4.replace("\"inherit_motion\":false", "\"inherit_motion\":false,\"inherit_motion\":true");
        assertEquals("/throw/inherit_motion", errorPath(() -> EquipmentCodec.decode("dup.json", ID, dupThrow)));
    }

    @Test
    void malformedJsonRejected() {
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{"));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{\"a\":1,}"));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{\"a\":1} extra"));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", ""));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{\"a\":NaN}"));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{\"a\":Infinity}"));
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("bad.json", "{'a':1}"));
    }

    @Test
    void nestingDepthLimited() {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < StrictJson.MAX_DEPTH + 2; i++) {
            deep.append('[');
        }
        for (int i = 0; i < StrictJson.MAX_DEPTH + 2; i++) {
            deep.append(']');
        }
        String json = deep.toString();
        assertThrows(EquipmentValidationException.class, () -> StrictJson.parse("deep.json", json));
    }

    @Test
    void nullAndWrongTypesRejected() {
        assertEquals("/throw/inherit_motion", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"inherit_motion\":false", "\"inherit_motion\":null"))));
        assertEquals("/throw/inherit_motion", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"inherit_motion\":false", "\"inherit_motion\":\"false\""))));
        assertEquals("/throw/speed_blocks_per_tick", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"speed_blocks_per_tick\":1", "\"speed_blocks_per_tick\":\"1\""))));
        assertEquals("/cooldown_ticks", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"cooldown_ticks\":10", "\"cooldown_ticks\":1.5"))));
        assertEquals("/schema_version", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"schema_version\":1", "\"schema_version\":2"))));
        assertEquals("/schema_version", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"schema_version\":1", "\"schema_version\":\"1\""))));
        assertEquals("/rvp_weapon", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"rvp_weapon\":\"example:payload_a\"", "\"rvp_weapon\":null"))));
        assertEquals("/kind", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"kind\":\"throwable\"", "\"kind\":null"))));
    }

    @Test
    void numericBoundsRejected() {
        assertEquals("/throw/speed_blocks_per_tick", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"speed_blocks_per_tick\":1", "\"speed_blocks_per_tick\":16.01"))));
        assertEquals("/throw/speed_blocks_per_tick", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"speed_blocks_per_tick\":1", "\"speed_blocks_per_tick\":-1"))));
        assertEquals("/cooldown_ticks", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"cooldown_ticks\":10", "\"cooldown_ticks\":12001"))));
        assertEquals("/cooldown_ticks", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                C4.replace("\"cooldown_ticks\":10", "\"cooldown_ticks\":-1"))));
        // 整数 1.0 属于合法整数
        EquipmentDefinition ok = EquipmentCodec.decode("t.json", ID, C4.replace("\"cooldown_ticks\":10", "\"cooldown_ticks\":10.0"));
        assertEquals(10, ok.cooldownTicks());
    }

    @Test
    void idRulesEnforced() {
        for (String bad : new String[]{"no_namespace", "Upper:case", "a:/lead", "a:trail/", "a:seg//x", "a:./x", "a:x/..", "a\\b:c", "a:b c"}) {
            assertEquals("/rvp_weapon", errorPath(() -> EquipmentCodec.decode("t.json", ID,
                    C4.replace("example:payload_a", bad))), "应拒绝 ID " + bad);
        }
        EquipmentDefinition ok = EquipmentCodec.decode("t.json", ID, C4.replace("example:payload_a", "a_b.c-d:e_f.g-h/i1"));
        assertEquals("a_b.c-d:e_f.g-h/i1", ok.rvpWeapon().toString());
    }

    private static final String BEACON = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":10,\"lifetime_ticks\":1200,"
            + "\"components\":[{\"id\":\"light\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5},"
            + "{\"id\":\"pickup\",\"type\":\"recover\",\"access\":\"owner\"}]}";
    private static final String MARKER = "{\"schema_version\":1,\"kind\":\"throwable\","
            + "\"throw\":{\"speed_blocks_per_tick\":1,\"inherit_motion\":false},"
            + "\"cooldown_ticks\":10,\"lifetime_ticks\":200,"
            + "\"components\":[{\"id\":\"signal\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5}]}";

    @Test
    void managedComponentRulesEnforced() {
        ResourceLocation beaconId = new ResourceLocation("rvp_tactical:beacon");
        ResourceLocation markerId = new ResourceLocation("rvp_tactical:signal_marker");

        // 两个 pulse 不允许
        String twoPulses = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":10,\"lifetime_ticks\":1200,"
                + "\"components\":[{\"id\":\"light\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5},"
                + "{\"id\":\"light2\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5}]}";
        assertEquals("/components", errorPath(() -> EquipmentCodec.decode("b.json", beaconId, twoPulses)));

        // 没有 pulse 不允许
        String noPulse = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":10,\"lifetime_ticks\":1200,"
                + "\"components\":[{\"id\":\"pickup\",\"type\":\"recover\",\"access\":\"owner\"}]}";
        assertEquals("/components", errorPath(() -> EquipmentCodec.decode("b.json", beaconId, noPulse)));

        // 放置式禁止 throw
        assertEquals("/throw", errorPath(() -> EquipmentCodec.decode("b.json", beaconId,
                BEACON.replace("\"cooldown_ticks\":10,", "\"cooldown_ticks\":10,\"throw\":{\"speed_blocks_per_tick\":1,\"inherit_motion\":false},"))));

        // 放置式缺 lifetime_ticks
        assertEquals("/lifetime_ticks", errorPath(() -> EquipmentCodec.decode("b.json", beaconId,
                BEACON.replace(",\"lifetime_ticks\":1200", ""))));

        // 投掷式自管只允许 pulse，且必须带 throw
        assertEquals("/components/0/type", errorPath(() -> EquipmentCodec.decode("m.json", markerId,
                MARKER.replace("{\"id\":\"signal\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5}",
                        "{\"id\":\"signal\",\"type\":\"recover\",\"access\":\"owner\"}"))));
        assertEquals("/throw", errorPath(() -> EquipmentCodec.decode("m.json", markerId,
                MARKER.replace("\"throw\":{\"speed_blocks_per_tick\":1,\"inherit_motion\":false},", ""))));
        assertEquals("/components", errorPath(() -> EquipmentCodec.decode("m.json", markerId,
                MARKER.replace("\"components\":[{\"id\":\"signal\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5}]",
                        "\"components\":[{\"id\":\"signal\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5},"
                                + "{\"id\":\"signal2\",\"type\":\"pulse\",\"period_ticks\":20,\"on_ticks\":5}]"))));
    }
}
