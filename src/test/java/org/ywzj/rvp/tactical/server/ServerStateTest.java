package org.ywzj.rvp.tactical.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 关联账本与冷却表的纯逻辑测试。 */
class ServerStateTest {

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft:overworld");
    private static final ResourceLocation NETHER = new ResourceLocation("minecraft:the_nether");
    private static final ResourceLocation C4 = new ResourceLocation("rvp_gadget:c4");

    @Test
    void ledgerRecordsAndFiltersByOwnerAndDimension() {
        DeliveryLedger ledger = new DeliveryLedger();
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();
        UUID instance = UUID.randomUUID();
        UUID entity1 = UUID.randomUUID();
        UUID entity2 = UUID.randomUUID();

        long op1 = ledger.nextOperationId();
        long op2 = ledger.nextOperationId();
        assertEquals(1L, op1);
        assertEquals(2L, op2);
        ledger.link(new DeliveryLedger.DeliveryLink(op1, ownerA, C4, instance, entity1, OVERWORLD, 100L));
        ledger.link(new DeliveryLedger.DeliveryLink(op2, ownerA, C4, instance, entity2, NETHER, 120L));
        ledger.link(new DeliveryLedger.DeliveryLink(3L, ownerB, C4, UUID.randomUUID(), UUID.randomUUID(), OVERWORLD, 130L));

        assertEquals(2, ledger.linksOf(ownerA).size());
        assertEquals(1, ledger.linksOf(ownerA, OVERWORLD).size());
        assertEquals(entity1, ledger.linksOf(ownerA, OVERWORLD).get(0).entityId());
        assertEquals(1, ledger.linksOf(ownerA, NETHER).size());
        assertEquals(1, ledger.linksOf(ownerB, OVERWORLD).size());
        assertEquals(3, ledger.size());

        assertTrue(ledger.unlink(ownerA, entity1));
        assertFalse(ledger.unlink(ownerA, entity1));
        assertEquals(1, ledger.linksOf(ownerA).size());
        assertTrue(ledger.linksOf(ownerA, OVERWORLD).isEmpty());

        ledger.clear();
        assertEquals(0, ledger.size());
    }

    @Test
    void reloadElapsedTracksRemainingTicks() {
        assertEquals(0, LauncherService.reloadElapsedTicks(100L, 220L, 120));
        assertEquals(60, LauncherService.reloadElapsedTicks(160L, 220L, 120));
        assertEquals(120, LauncherService.reloadElapsedTicks(220L, 220L, 120));
        assertEquals(120, LauncherService.reloadElapsedTicks(500L, 220L, 120));
        assertEquals(0, LauncherService.reloadElapsedTicks(0L, 120L, 0));
    }

    @Test
    void cooldownSharedPerPlayerAndDefinition() {
        UseCooldown cooldown = new UseCooldown();
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        ResourceLocation mine = new ResourceLocation("rvp_gadget:at_mine");

        assertTrue(cooldown.ready(player, C4, 100L));
        assertEquals(0L, cooldown.remaining(player, C4, 100L));

        cooldown.mark(player, C4, 100L, 20);
        assertFalse(cooldown.ready(player, C4, 100L));
        assertFalse(cooldown.ready(player, C4, 119L));
        assertEquals(10L, cooldown.remaining(player, C4, 110L));
        assertTrue(cooldown.ready(player, C4, 120L));
        // 其他定义与其他玩家不受影响
        assertTrue(cooldown.ready(player, mine, 100L));
        assertTrue(cooldown.ready(other, C4, 100L));

        // cooldownTicks = 0 清除冷却
        cooldown.mark(player, C4, 105L, 0);
        assertTrue(cooldown.ready(player, C4, 105L));

        cooldown.mark(player, C4, 200L, 40);
        cooldown.prune(239L);
        assertFalse(cooldown.ready(player, C4, 239L));
        cooldown.prune(240L);
        assertTrue(cooldown.ready(player, C4, 240L));
        assertEquals(0, cooldown.size());

        cooldown.mark(player, C4, 300L, 100);
        cooldown.removePlayer(player);
        assertTrue(cooldown.ready(player, C4, 300L));
    }
}
