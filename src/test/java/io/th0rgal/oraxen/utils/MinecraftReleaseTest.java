package io.th0rgal.oraxen.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftReleaseTest {

    @Test
    void protocolLookupsUseTheNewestReleaseAtOrBelowTheProtocol() {
        assertEquals(104, MinecraftRelease.getResourcePackFormatForProtocol(800));
        assertEquals(97, MinecraftRelease.getResourcePackFormatForProtocol(777));
        // Release candidates report snapshot protocols with bit 30 set.
        assertEquals(104, MinecraftRelease.getResourcePackFormatForProtocol(0x40000160));
        assertTrue(MinecraftRelease.isSnapshotProtocol(0x40000160));
        assertFalse(MinecraftRelease.isSnapshotProtocol(778));
        assertEquals(84, MinecraftRelease.getResourcePackFormatForProtocol(775));
        assertEquals(69, MinecraftRelease.getResourcePackFormatForProtocol(773));
        assertEquals(15, MinecraftRelease.getResourcePackFormatForProtocol(763));
        assertEquals(-1, MinecraftRelease.getResourcePackFormatForProtocol(0));

        assertEquals("26.4+", MinecraftRelease.getVersionStringForProtocol(800));
        assertEquals("26.1.2", MinecraftRelease.getVersionStringForProtocol(775));
        assertEquals("1.21.10", MinecraftRelease.getVersionStringForProtocol(773));
        assertEquals("Unknown (-1)", MinecraftRelease.getVersionStringForProtocol(-1));
    }

    @Test
    void versionLookupsShareTheProtocolTable() {
        assertEquals(773, MinecraftRelease.fromVersion(new MinecraftVersion("1.21.10")).getProtocol());
        assertEquals(775, MinecraftRelease.fromVersion(new MinecraftVersion("1.26.1")).getProtocol());
        assertEquals(775, MinecraftRelease.fromVersion(new MinecraftVersion("26")).getProtocol());
        assertEquals(777, MinecraftRelease.fromVersion(new MinecraftVersion("26.3")).getProtocol());
        assertEquals(778, MinecraftRelease.fromVersion(new MinecraftVersion("26.4")).getProtocol());
        assertEquals(778, MinecraftRelease.fromVersion(new MinecraftVersion("26.5")).getProtocol());
        assertNull(MinecraftRelease.fromVersion(new MinecraftVersion("1.6.4")));
    }
}
