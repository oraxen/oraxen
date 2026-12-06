package io.th0rgal.oraxen.items;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CraftRemainderTest {

    @Test
    void parsesAmountPerUse() {
        assertEquals(1, CraftRemainder.parse(Map.of("oraxen-item", "empty_jar")).amount());
        assertEquals(2, CraftRemainder.parse(Map.of("oraxen-item", "empty_jar", "amount", 2)).amount());
        assertEquals(2, CraftRemainder.parse(Map.of("oraxen-item", "empty_jar", "amount", 2.0)).amount());
    }

    @Test
    void rejectsInvalidAmounts() {
        for (Object amount : new Object[]{1.5, 0, -1, "2", 3_000_000_000L})
            assertThrows(IllegalArgumentException.class,
                    () -> CraftRemainder.parse(Map.of("oraxen-item", "empty_jar", "amount", amount)));
    }
}
