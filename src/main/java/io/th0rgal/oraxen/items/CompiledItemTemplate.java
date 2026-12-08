package io.th0rgal.oraxen.items;

import org.jetbrains.annotations.NotNull;

/**
 * Immutable compiled representation of an Oraxen item schema.
 *
 * <p>The 64-bit {@link #schemaFingerprint()} allows {@link ItemUpdater} to check
 * whether an existing {@code ItemStack} is already up to date in O(1) via a single
 * {@code long == long} comparison against PDC key {@code oraxen:schema_hash}.
 */
public record CompiledItemTemplate(
        @NotNull String itemId,
        long schemaFingerprint,
        @NotNull ItemReconciliationPolicy policy
) {

    public boolean matchesFingerprint(long storedFingerprint) {
        return this.schemaFingerprint == storedFingerprint;
    }

    public boolean shouldIgnoreUpdates() {
        return policy == ItemReconciliationPolicy.IGNORE;
    }
}
