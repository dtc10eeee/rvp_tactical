package org.ywzj.rvp.tactical.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class EquipmentStackDataTest {

    private static final ResourceLocation C4 = new ResourceLocation("rvp_tactical:c4");

    @Test
    void previewRoundTrip() {
        EquipmentStackData preview = EquipmentStackData.preview(C4);
        assertTrue(preview.isPreview());
        CompoundTag tag = preview.write();
        assertEquals(Optional.of(preview), EquipmentStackData.read(tag));
    }

    @Test
    void instanceRoundTrip() {
        UUID uuid = UUID.randomUUID();
        EquipmentStackData data = new EquipmentStackData(new ResourceLocation("rvp_tactical:equipment/sub/c4"), uuid, 3);
        assertFalse(data.isPreview());
        assertEquals(Optional.of(data), EquipmentStackData.read(data.write()));
    }

    @Test
    void invalidTagsRejected() {
        CompoundTag wrongFormat = EquipmentStackData.preview(C4).write();
        wrongFormat.putInt("format", 2);
        assertTrue(EquipmentStackData.read(wrongFormat).isEmpty());

        CompoundTag badId = EquipmentStackData.preview(C4).write();
        badId.putString("definition", "Not A Valid Id");
        assertTrue(EquipmentStackData.read(badId).isEmpty());

        CompoundTag missingDefinition = EquipmentStackData.preview(C4).write();
        missingDefinition.remove("definition");
        assertTrue(EquipmentStackData.read(missingDefinition).isEmpty());

        CompoundTag previewWithRevision = EquipmentStackData.preview(C4).write();
        previewWithRevision.putInt("revision", 5);
        assertTrue(EquipmentStackData.read(previewWithRevision).isEmpty());

        CompoundTag instanceWithoutRevision = EquipmentStackData.preview(C4).write();
        instanceWithoutRevision.putUUID("instance", UUID.randomUUID());
        assertTrue(EquipmentStackData.read(instanceWithoutRevision).isEmpty());
    }

    @Test
    void invalidConstructionRejected() {
        assertThrows(IllegalArgumentException.class, () -> new EquipmentStackData(C4, UUID.randomUUID(), 0));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentStackData(C4, null, 1));
    }
}
