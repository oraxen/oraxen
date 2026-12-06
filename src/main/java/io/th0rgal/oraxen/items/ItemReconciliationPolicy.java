package io.th0rgal.oraxen.items;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Reconciliation policy applied by {@link ItemUpdater} when an item's stored
 * 64-bit {@code oraxen:schema_hash} no longer matches its compiled template.
 */
public enum ItemReconciliationPolicy {
    /**
     * Default policy: updates schema-defined fields while preserving player-modified
     * state (durability, custom PDC tags, enchantments, trims, renamed titles).
     */
    PRESERVE_USER_DATA,

    /**
     * Additive merge: keeps existing user data and only adds newly configured
     * schema fields without overwriting existing enchantments or lore.
     */
    MERGE_ADDITIVE,

    /**
     * Replaces the item's metadata with the compiled schema template (only preserving
     * stack amount and the {@code oraxen:id} / {@code oraxen:schema_hash} identity).
     */
    FORCE_SCHEMA,

    /**
     * Never updates this item (equivalent to {@code no_update: true}).
     */
    IGNORE;

    @NotNull
    public static ItemReconciliationPolicy parse(@Nullable String raw, boolean noUpdateFlag) {
        if (noUpdateFlag) {
            return IGNORE;
        }
        if (raw == null || raw.isBlank()) {
            return PRESERVE_USER_DATA;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (normalized) {
            case "PRESERVE_USER_DATA", "PRESERVE" -> PRESERVE_USER_DATA;
            case "MERGE_ADDITIVE", "MERGE" -> MERGE_ADDITIVE;
            case "FORCE_SCHEMA", "FORCE" -> FORCE_SCHEMA;
            case "IGNORE", "NONE", "NO_UPDATE" -> IGNORE;
            default -> PRESERVE_USER_DATA;
        };
    }
}
