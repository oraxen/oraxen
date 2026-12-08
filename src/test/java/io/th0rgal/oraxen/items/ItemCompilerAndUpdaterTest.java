package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.utils.customarmor.ArmorEquipGuard;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ItemCompilerAndUpdaterTest {

    @Test
    void parsesAllFourReconciliationPolicies() {
        assertEquals(ItemReconciliationPolicy.PRESERVE_USER_DATA, ItemReconciliationPolicy.parse(null, false));
        assertEquals(ItemReconciliationPolicy.PRESERVE_USER_DATA, ItemReconciliationPolicy.parse("preserve-user-data", false));
        assertEquals(ItemReconciliationPolicy.MERGE_ADDITIVE, ItemReconciliationPolicy.parse("merge_additive", false));
        assertEquals(ItemReconciliationPolicy.FORCE_SCHEMA, ItemReconciliationPolicy.parse("FORCE_SCHEMA", false));
        assertEquals(ItemReconciliationPolicy.IGNORE, ItemReconciliationPolicy.parse("ignore", false));
        assertEquals(ItemReconciliationPolicy.IGNORE, ItemReconciliationPolicy.parse("FORCE_SCHEMA", true));
    }

    @Test
    void compiledTemplateMatchesFingerprintInConstantTime() {
        CompiledItemTemplate template = new CompiledItemTemplate(
                "ruby_sword",
                0x1234_5678_9ABC_DEF0L,
                ItemReconciliationPolicy.PRESERVE_USER_DATA
        );
        assertTrue(template.matchesFingerprint(0x1234_5678_9ABC_DEF0L));
        assertFalse(template.matchesFingerprint(0x1234_5678_9ABC_DEF1L));
        assertFalse(template.shouldIgnoreUpdates());

        CompiledItemTemplate ignored = new CompiledItemTemplate(
                "legacy_item",
                42L,
                ItemReconciliationPolicy.IGNORE
        );
        assertTrue(ignored.shouldIgnoreUpdates());
    }

    @Test
    void persistentContainerServiceDetectsNestedContainerById() {
        Set<String> containerIds = Set.of("small_backpack", "large_backpack");
        assertTrue(PersistentContainerService.wouldNestContainer(null, containerIds, "small_backpack"));
        assertFalse(PersistentContainerService.wouldNestContainer(null, containerIds, "ruby_sword"));
        assertFalse(PersistentContainerService.isPersistentContainer(null));
    }

    @Test
    void armorEquipGuardResolvesAssetIdsAndSlots() {
        assertEquals(new NamespacedKey("oraxen", "ruby"), ArmorEquipGuard.resolveAssetId("ruby"));
        assertEquals(new NamespacedKey("custom", "obsidian"), ArmorEquipGuard.resolveAssetId("custom:obsidian"));
        assertNull(ArmorEquipGuard.resolveAssetId("   "));

        assertTrue(ArmorEquipGuard.isArmorSlot(EquipmentSlot.HEAD));
        assertTrue(ArmorEquipGuard.isArmorSlot(EquipmentSlot.CHEST));
        assertTrue(ArmorEquipGuard.isArmorSlot(EquipmentSlot.LEGS));
        assertTrue(ArmorEquipGuard.isArmorSlot(EquipmentSlot.FEET));
        assertFalse(ArmorEquipGuard.isArmorSlot(EquipmentSlot.HAND));
    }

    @Test
    void armorEquipGuardValidatesExpectedSlots() {
        assertTrue(ArmorEquipGuard.canEquipInSlot(EquipmentSlot.HEAD, EquipmentSlot.HEAD));
        assertFalse(ArmorEquipGuard.canEquipInSlot(EquipmentSlot.HEAD, EquipmentSlot.CHEST));
        assertTrue(ArmorEquipGuard.canEquipInSlot(null, EquipmentSlot.FEET));
        assertFalse(ArmorEquipGuard.canEquipInSlot(null, EquipmentSlot.OFF_HAND));
        assertFalse(ArmorEquipGuard.canEquipInSlot(EquipmentSlot.HEAD, null));
    }
}
