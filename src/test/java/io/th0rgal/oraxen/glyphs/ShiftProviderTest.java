package io.th0rgal.oraxen.glyphs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShiftProviderTest {

    @Test
    void shiftStringClampsExtremeValuesWithoutOverflow() {
        ShiftProvider provider = new ShiftProvider();

        String max = provider.getShiftString(Integer.MAX_VALUE);
        String min = provider.getShiftString(Integer.MIN_VALUE);

        assertEquals(provider.getShiftString(ShiftProvider.MAX_ABS_SHIFT), max);
        assertEquals(provider.getShiftString(-ShiftProvider.MAX_ABS_SHIFT), min);
        assertTrue(max.length() <= 32);
        assertTrue(min.length() <= 32);
        assertEquals("", provider.getShiftString(0));
    }
}
