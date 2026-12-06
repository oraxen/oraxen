package io.th0rgal.oraxen.items;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Set;

/**
 * Unified PDC persistence, anti-nesting guard, and audit helper for container
 * mechanics ({@code BackpackMechanic}, {@code StorageMechanic}).
 */
public final class PersistentContainerService {

    public static final NamespacedKey CONTAINER_SCHEMA_KEY = new NamespacedKey("oraxen", "container_schema");
    public static final NamespacedKey BACKPACK_CONTENTS_KEY = new NamespacedKey("oraxen", "backpack_contents");
    public static final NamespacedKey STORAGE_CONTENTS_KEY = new NamespacedKey("oraxen", "storage_contents");
    private static final Set<NamespacedKey> CONTAINER_KEYS = Set.of(
            CONTAINER_SCHEMA_KEY,
            BACKPACK_CONTENTS_KEY,
            STORAGE_CONTENTS_KEY
    );

    private PersistentContainerService() {
    }

    /**
     * Returns {@code true} if the item carries persistent container data and
     * must not be nested inside another backpack or storage container.
     */
    public static boolean isPersistentContainer(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey key : CONTAINER_KEYS) {
            if (pdc.has(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} if inserting {@code candidate} into a persistent
     * container should be blocked to prevent recursive container nesting.
     */
    public static boolean wouldNestContainer(@Nullable ItemStack candidate, @NotNull Set<String> containerItemIds, @Nullable String candidateOraxenId) {
        if (candidateOraxenId != null && containerItemIds.contains(candidateOraxenId)) {
            return true;
        }
        return isPersistentContainer(candidate);
    }

    /**
     * Audits a collection of items destined for a container and returns the number
     * of disallowed nested containers found.
     */
    public static int auditNestedContainers(@NotNull Collection<ItemStack> items) {
        int nested = 0;
        for (ItemStack item : items) {
            if (isPersistentContainer(item)) {
                nested++;
            }
        }
        return nested;
    }

    public static void tagContainerSchema(@NotNull ItemMeta meta, @NotNull String schemaId) {
        meta.getPersistentDataContainer().set(CONTAINER_SCHEMA_KEY, PersistentDataType.STRING, schemaId);
    }
}
