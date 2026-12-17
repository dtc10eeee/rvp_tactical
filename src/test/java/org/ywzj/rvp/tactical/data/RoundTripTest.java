package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 15 号文档：定义、清单与显示的双向编解码往返；省略的可选字段保持省略。 */
class RoundTripTest {

    private static ResourceLocation id(String raw) {
        return new ResourceLocation(raw);
    }

    private static List<String> keys(JsonObject obj) {
        return new ArrayList<>(obj.keySet());
    }

    @Test
    void equipmentRoundTrip() {
        ResourceLocation[] ids = {
                id("rvp_tactical:beacon"), id("rvp_tactical:signal_marker"),
                id("rvp_tactical:respawn_beacon"), id("rvp_tactical:c4"), id("rvp_tactical:at_mine")};
        int[] cases = {3, 7, 8, 9, 10};
        for (int i = 0; i < cases.length; i++) {
            EquipmentDefinition original = EquipmentCodec.decode("case", ids[i], Doc07SchemaCasesTest.load(cases[i]));
            JsonObject encoded = EquipmentCodec.encode(original);
            EquipmentDefinition roundTrip = EquipmentCodec.decode("case", ids[i], encoded.toString());
            assertEquals(original, roundTrip, "样例 " + cases[i] + " 往返不一致");
        }
    }

    @Test
    void optionalFieldsStayOmitted() {
        JsonObject c4 = EquipmentCodec.encode(
                EquipmentCodec.decode("case", id("rvp_tactical:c4"), Doc07SchemaCasesTest.load(9)));
        assertEquals(List.of("schema_version", "kind", "cooldown_ticks", "throw", "rvp_weapon"), keys(c4));
        assertFalse(c4.has("lifetime_ticks"));
        assertFalse(c4.has("components"));

        JsonObject mine = EquipmentCodec.encode(
                EquipmentCodec.decode("case", id("rvp_tactical:at_mine"), Doc07SchemaCasesTest.load(10)));
        assertEquals(List.of("schema_version", "kind", "cooldown_ticks", "rvp_weapon"), keys(mine));
        assertFalse(mine.has("throw"));

        JsonObject beacon = EquipmentCodec.encode(
                EquipmentCodec.decode("case", id("rvp_tactical:beacon"), Doc07SchemaCasesTest.load(3)));
        assertEquals(List.of("schema_version", "kind", "cooldown_ticks", "lifetime_ticks", "components"), keys(beacon));

        JsonObject marker = EquipmentCodec.encode(
                EquipmentCodec.decode("case", id("rvp_tactical:signal_marker"), Doc07SchemaCasesTest.load(7)));
        assertEquals(List.of("schema_version", "kind", "cooldown_ticks", "throw", "lifetime_ticks", "components"), keys(marker));

        JsonArray components = beacon.getAsJsonArray("components");
        assertEquals(List.of("id", "type", "period_ticks", "on_ticks"), keys(components.get(0).getAsJsonObject()));
        assertEquals(List.of("id", "type", "access"), keys(components.get(1).getAsJsonObject()));
        JsonObject respawn = EquipmentCodec.encode(
                EquipmentCodec.decode("case", id("rvp_tactical:respawn_beacon"), Doc07SchemaCasesTest.load(8)));
        assertEquals(List.of("id", "type", "audience", "uses", "survive_owner_death"),
                keys(respawn.getAsJsonArray("components").get(1).getAsJsonObject()));
    }

    @Test
    void manifestRoundTrip() {
        for (int i : new int[]{1, 2}) {
            PackManifest original = ManifestCodec.decode("case", Doc07SchemaCasesTest.load(i));
            JsonObject encoded = ManifestCodec.encode(original);
            assertEquals(List.of("schema_version", "revision", "requires"), keys(encoded));
            PackManifest roundTrip = ManifestCodec.decode("case", encoded.toString());
            assertEquals(original, roundTrip);
            assertEquals(original.requires().keySet(), roundTrip.requires().keySet());
        }
    }

    @Test
    void displayRoundTrip() {
        EquipmentDisplay original = DisplayCodec.decode("case", Doc07SchemaCasesTest.load(4));
        JsonObject encoded = DisplayCodec.encode(original);
        assertEquals(List.of("schema_version", "type", "bedrock_backend", "model", "texture",
                "animations", "transforms", "sounds"), keys(encoded));
        EquipmentDisplay roundTrip = DisplayCodec.decode("case", encoded.toString());
        assertEquals(original, roundTrip);
        assertNotNull(original.transforms().get("gui").scale());
        assertEquals(new EquipmentDisplay.Vector3(0.1, -0.1, 0), original.transforms().get("first_person_right_hand").translation());
    }

    @Test
    void displayOptionalFieldsOmitted() {
        String minimal = "{\"schema_version\":1,\"type\":\"rvp_tactical:equipment\",\"bedrock_backend\":\"rvp\","
                + "\"model\":\"rvp_tactical:equipment/c4\",\"texture\":\"rvp_tactical:textures/equipment/c4.png\"}";
        EquipmentDisplay display = DisplayCodec.decode("min", minimal);
        JsonObject encoded = DisplayCodec.encode(display);
        assertEquals(List.of("schema_version", "type", "bedrock_backend", "model", "texture"), keys(encoded));
        assertTrue(display.transforms().isEmpty());
        assertEquals(null, display.animations());
        assertEquals(null, display.deploySound());
    }

    @Test
    void structureModelRoundTrip() {
        String mine = "{\"schema_version\":1,\"kind\":\"placeable\",\"cooldown_ticks\":10,"
                + "\"structure_model\":\"rvp_tactical:equipment/at_mine\",\"rvp_weapon\":\"rvp_tactical:at_mine\"}";
        ResourceLocation id = id("rvp_tactical:at_mine");
        EquipmentDefinition original = EquipmentCodec.decode("mine.json", id, mine);
        JsonObject encoded = EquipmentCodec.encode(original);
        assertEquals(List.of("schema_version", "kind", "cooldown_ticks", "structure_model", "rvp_weapon"), keys(encoded));
        assertEquals(original, EquipmentCodec.decode("mine.json", id, encoded.toString()));
    }

    @Test
    void langKeyMapping() {
        assertEquals("equipment.rvp_tactical.beacon",
                EquipmentLang.key(new ResourceLocation("rvp_tactical:beacon")));
        assertEquals("equipment.rvp_tactical.equipment.beacon",
                EquipmentLang.key(new ResourceLocation("rvp_tactical:equipment/beacon")));
        assertEquals("equipment.rvp_tactical_extra.beacon",
                EquipmentLang.key(new ResourceLocation("rvp_tactical_extra:beacon")));
    }
}
