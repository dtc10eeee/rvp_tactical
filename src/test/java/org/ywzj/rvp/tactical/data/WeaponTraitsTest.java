package org.ywzj.rvp.tactical.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

/** 武器层属性 tactical_data 解析测试。 */
class WeaponTraitsTest {

    private static WeaponTraits parse(String json) {
        JsonObject obj = StrictJson.parse("weapon.json", json).getAsJsonObject();
        return WeaponTraits.fromWeaponJson("weapon.json", obj);
    }

    @Test
    void absentOrEmptyIsNone() {
        assertEquals(WeaponTraits.NONE, parse("{\"type\":\"rvp:bomb\"}"));
        assertEquals(WeaponTraits.NONE, parse("{\"tactical_data\":{}}"));
        assertEquals(WeaponTraits.NONE, parse("{\"tactical_data\":{\"remote_detonatable\":false}}"));
    }

    @Test
    void remoteFlagParsed() {
        WeaponTraits c4 = parse("{\"tactical_data\":{\"remote_detonatable\":true}}");
        assertEquals(true, c4.remoteDetonatable());
    }

    @Test
    void invalidShapesRejected() {
        assertThrows(EquipmentValidationException.class, () -> parse("{\"tactical_data\":true}"));
        assertThrows(EquipmentValidationException.class,
                () -> parse("{\"tactical_data\":{\"remote_detonatable\":\"yes\"}}"));
        assertThrows(EquipmentValidationException.class,
                () -> parse("{\"tactical_data\":{\"unknown\":true}}"));
    }
}
