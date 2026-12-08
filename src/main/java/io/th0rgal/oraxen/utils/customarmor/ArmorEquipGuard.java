package io.th0rgal.oraxen.utils.customarmor;

import io.th0rgal.oraxen.utils.VersionUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Validates custom armor equip transitions and resolves armor model strategy
 * across Minecraft versions ({@code minecraft:equippable} on 1.21.4+ vs legacy
 * shader/trim generators).
 */
public final class ArmorEquipGuard {

    public enum Strategy {
        EQUIPPABLE_COMPONENT,
        LEGACY_SHADER_OR_TRIM
    }

    private ArmorEquipGuard() {
    }

    @NotNull
    public static Strategy activeStrategy() {
        return VersionUtil.atOrAbove("1.21.4")
                ? Strategy.EQUIPPABLE_COMPONENT
                : Strategy.LEGACY_SHADER_OR_TRIM;
    }

    @Nullable
    public static NamespacedKey resolveAssetId(@Nullable String rawAssetId) {
        if (rawAssetId == null || rawAssetId.isBlank()) {
            return null;
        }
        String normalized = rawAssetId.trim().toLowerCase(Locale.ROOT);
        if (normalized.contains(":")) {
            return NamespacedKey.fromString(normalized);
        }
        return new NamespacedKey("oraxen", normalized);
    }

    public static boolean isArmorSlot(@Nullable EquipmentSlot slot) {
        return slot == EquipmentSlot.HEAD
                || slot == EquipmentSlot.CHEST
                || slot == EquipmentSlot.LEGS
                || slot == EquipmentSlot.FEET;
    }

    public static boolean canEquipInSlot(@Nullable EquipmentSlot expectedSlot, @Nullable EquipmentSlot targetSlot) {
        if (targetSlot == null) {
            return false;
        }
        if (expectedSlot == null) {
            return isArmorSlot(targetSlot);
        }
        return expectedSlot == targetSlot;
    }
}
