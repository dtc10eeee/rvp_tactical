package org.ywzj.rvp.tactical.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** S2CLauncherState 线格式往返：装填重同步包必须保留总刻数与已进行刻数。 */
class LauncherStatePacketTest {

    @Test
    void reloadStartRoundTripKeepsElapsedTicks() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CLauncherState start = new S2CLauncherState(S2CLauncherState.Kind.RELOAD_START, 7, 3,
                new ResourceLocation("rvp_gadget:pzf3"), false, "rocket", 120, 45);
        start.encode(buf);
        S2CLauncherState decoded = S2CLauncherState.decode(buf);
        assertEquals(S2CLauncherState.Kind.RELOAD_START, decoded.kind());
        assertEquals(7, decoded.holderEntityId());
        assertEquals(3, decoded.slot());
        assertEquals(new ResourceLocation("rvp_gadget:pzf3"), decoded.definitionId());
        assertFalse(decoded.loaded());
        assertEquals("rocket", decoded.mode());
        assertEquals(120, decoded.reloadTicks());
        assertEquals(45, decoded.reloadElapsedTicks());
    }

    @Test
    void legacySevenArgConstructorDefaultsElapsedToZero() {
        S2CLauncherState done = new S2CLauncherState(S2CLauncherState.Kind.RELOAD_DONE, 1, 0,
                new ResourceLocation("rvp_gadget:pzf3"), true, "rocket", 0);
        assertEquals(0, done.reloadElapsedTicks());
    }

    @Test
    void equipmentTabRoundTripKeepsDefinitionOrder() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CEquipmentTab tab = new S2CEquipmentTab(java.util.List.of(
                new ResourceLocation("rvp_gadget:c4"),
                new ResourceLocation("rvp_gadget:pzf3")));
        S2CEquipmentTab.encode(tab, buf);
        assertEquals(tab, S2CEquipmentTab.decode(buf));
    }

    @Test
    void equipmentTabRoundTripKeepsTooltipMeta() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CEquipmentTab tab = new S2CEquipmentTab(
                java.util.List.of(new ResourceLocation("rvp_gadget:c4")),
                java.util.Map.of(new ResourceLocation("rvp_gadget:c4"),
                        new org.ywzj.rvp.tactical.data.EquipmentClientCatalog.Meta(
                                new ResourceLocation("rvp_gadget:c4"), true)));
        S2CEquipmentTab.encode(tab, buf);
        assertEquals(tab, S2CEquipmentTab.decode(buf));
    }
}
