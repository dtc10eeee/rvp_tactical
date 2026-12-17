package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 07 号文档的 12 份 JSON 样例：8 份有效通过、17 个负例被拒绝。 */
class Doc07SchemaCasesTest {

    static String load(int index) {
        String name = String.format("/doc07/case%02d.json", index);
        try (InputStream in = Doc07SchemaCasesTest.class.getResourceAsStream(name)) {
            assertNotNull(in, "缺少测试资源 " + name);
            // 07 评审稿样例沿用旧命名空间 rvp_tactical，测试加载时统一换成当前命名空间 rvp_gadget
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("rvp_tactical", "rvp_gadget");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static ResourceLocation id(String raw) {
        return new ResourceLocation(raw);
    }

    @Test
    void validCasesPass() {
        ManifestCodec.decode("case01", load(1));
        ManifestCodec.decode("case02", load(2));

        EquipmentDefinition beacon = EquipmentCodec.decode("case03", id("rvp_gadget:beacon"), load(3));
        assertFalse(beacon.isNative());
        assertEquals(EquipmentKind.PLACEABLE, beacon.kind());
        assertEquals(2, beacon.components().size());

        EquipmentDisplay display = DisplayCodec.decode("case04", load(4));
        assertEquals(id("rvp_gadget:equipment/beacon"), display.model());
        assertEquals(id("rvp_gadget:textures/equipment/beacon.png"), display.texture());
        assertEquals(id("rvp_gadget:equipment/beacon.animation"), display.animations());
        assertEquals(4, display.transforms().size());
        assertEquals(new EquipmentDisplay.Vector3(20, 35, 0), display.transforms().get("gui").rotation());
        assertEquals(id("minecraft:block.stone.place"), display.deploySound());
        assertEquals(id("minecraft:entity.item.pickup"), display.recoverSound());

        EquipmentDefinition marker = EquipmentCodec.decode("case07", id("rvp_gadget:signal_marker"), load(7));
        assertEquals(EquipmentKind.THROWABLE, marker.kind());
        assertEquals(1, marker.components().size());
        assertNotNull(marker.throwSpec());
        assertEquals(1.0, marker.throwSpec().speedBlocksPerTick());
        assertFalse(marker.throwSpec().inheritMotion());

        EquipmentDefinition respawn = EquipmentCodec.decode("case08", id("rvp_gadget:respawn_beacon"), load(8));
        assertEquals(EquipmentKind.PLACEABLE, respawn.kind());
        EquipmentComponent.RespawnPoint rally = (EquipmentComponent.RespawnPoint) respawn.components().get(1);
        assertEquals(EquipmentComponent.RespawnPoint.Audience.OWNER_OR_SQUAD, rally.audience());
        assertEquals(3, rally.uses());
        assertTrue(rally.surviveOwnerDeath());
        assertNull(respawn.rvpWeapon());

        EquipmentDefinition c4 = EquipmentCodec.decode("case09", id("rvp_gadget:c4"), load(9));
        assertTrue(c4.isNative());
        assertEquals(EquipmentKind.THROWABLE, c4.kind());
        assertEquals(10, c4.cooldownTicks());
        assertEquals(id("example:payload_a"), c4.rvpWeapon());
        assertNull(c4.lifetimeTicks());
        assertTrue(c4.components().isEmpty());
        assertNotNull(c4.throwSpec());

        EquipmentDefinition mine = EquipmentCodec.decode("case10", id("rvp_gadget:at_mine"), load(10));
        assertTrue(mine.isNative());
        assertEquals(EquipmentKind.PLACEABLE, mine.kind());
        assertEquals(id("example:payload_b"), mine.rvpWeapon());
        assertNull(mine.throwSpec());
    }

    @Test
    void seventeenNegativeCasesRejected() {
        String c1 = load(1);
        String c3 = load(3);
        String c4 = load(4);
        String c7 = load(7);
        String c8 = load(8);
        String c9 = load(9);
        String c10 = load(10);
        List<Runnable> badCases = new ArrayList<>();
        // 与 07 号文档 PowerShell 负例逐条对应（顺序一致）
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:beacon"), c3.replace("\"kind\"", "\"extra\":1,\"kind\"")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:beacon"), c3.replace("1200,", "0,")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:beacon"), c3.replace("\"owner\"", "\"any\"")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:beacon"), c3.replace("\"pulse\"", "\"other\"")));
        badCases.add(() -> DisplayCodec.decode("neg", c4.replace("0.8,0.8,0.8", "0,0.8,0.8")));
        badCases.add(() -> DisplayCodec.decode("neg", c4.replace("beacon.png", "beacon.bmp")));
        badCases.add(() -> ManifestCodec.decode("neg", c1.replace("\"revision\":1", "\"revision\":0")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:signal_marker"), c7.replace("\"throwable\"", "\"unknown\"")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:respawn_beacon"), c8.replace("\"placeable\"", "\"throwable\"")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:respawn_beacon"), c8.replace("\"uses\":3", "\"uses\":0")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:c4"), c9.replace("\"speed_blocks_per_tick\":1", "\"speed_blocks_per_tick\":0")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:c4"), c9.replace("\"throw\":", "\"bad\":")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:c4"), c9.replace("\"rvp_weapon\":", "\"lifetime_ticks\":20,\"rvp_weapon\":")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:at_mine"), c10.replace("\"placeable\"", "\"throwable\"")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:at_mine"), c10.replace("\"rvp_weapon\":", "\"throw\":{\"speed_blocks_per_tick\":1,\"inherit_motion\":false},\"rvp_weapon\":")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:at_mine"), c10.replace("example:payload_b", "bad id")));
        badCases.add(() -> EquipmentCodec.decode("neg", id("rvp_gadget:at_mine"), c10.replace("\"rvp_weapon\":", "\"projectile_data\":{},\"rvp_weapon\":")));

        assertEquals(17, badCases.size());
        for (int i = 0; i < badCases.size(); i++) {
            final int index = i;
            assertThrows(EquipmentValidationException.class, badCases.get(i)::run, "负例 #" + (index + 1) + " 未拒绝");
        }
    }

    @Test
    void negativeErrorsCarryPointer() {
        String c3 = load(3);
        EquipmentValidationException duplicateId = assertThrows(EquipmentValidationException.class, () ->
                EquipmentCodec.decode("beacon.json", id("rvp_gadget:beacon"),
                        c3.replace("\"id\":\"pickup\"", "\"id\":\"light\"")));
        assertEquals("/components/1/id", duplicateId.issues().get(0).path());
        assertEquals("beacon.json", duplicateId.issues().get(0).origin());

        EquipmentValidationException onEqualsPeriod = assertThrows(EquipmentValidationException.class, () ->
                EquipmentCodec.decode("beacon.json", id("rvp_gadget:beacon"),
                        c3.replace("\"on_ticks\":5", "\"on_ticks\":20")));
        assertEquals("/components/0/on_ticks", onEqualsPeriod.issues().get(0).path());

        EquipmentValidationException unknownField = assertThrows(EquipmentValidationException.class, () ->
                EquipmentCodec.decode("c4.json", id("rvp_gadget:c4"),
                        load(9).replace("\"rvp_weapon\":", "\"projectile_data\":{},\"rvp_weapon\":")));
        assertEquals("/projectile_data", unknownField.issues().get(0).path());
        assertTrue(unknownField.getMessage().contains("c4.json"));
    }
}
