package io.th0rgal.oraxen.items;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ItemReferenceTest {

    @Test
    void parsesSelectorsAndShorthand() {
        assertEquals("empty_jar", ItemReference.parse(Map.of("oraxen-item", "empty_jar")).oraxenId());
        assertEquals("empty_jar", ItemReference.parse(Map.of("oraxen_item", "empty_jar")).oraxenId());
        assertEquals("empty_jar", ItemReference.parse("oraxen:empty_jar").oraxenId());
        assertNull(ItemReference.parse(Map.of("item", "minecraft:bucket", "amount", 2)).oraxenId());
        assertEquals(2, ItemReference.parse(Map.of("minecraft-type", "BUCKET", "amount", 2.0)).amount());
    }

    @Test
    void rejectsInvalidReferences() {
        for (Object amount : new Object[]{1.5, 0, -1, "2", 3_000_000_000L})
            assertThrows(IllegalArgumentException.class,
                    () -> ItemReference.parse(Map.of("oraxen-item", "empty_jar", "amount", amount)));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse(Map.of("amount", 2)));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse(Map.of("unknown-item", "x")));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse("empty_jar"));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse("#minecraft:planks"));
        assertThrows(IllegalArgumentException.class, () -> ItemReference.parse(Map.of("minecraft-type", "NOT_A_MATERIAL")));
    }
}
