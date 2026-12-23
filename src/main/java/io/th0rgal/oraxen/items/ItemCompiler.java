package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.utils.CustomModelDataHelper;
import io.th0rgal.oraxen.utils.PotionUtils;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles {@link ItemBuilder} definitions into immutable {@link CompiledItemTemplate}
 * records with deterministic 64-bit SHA-256-truncated schema fingerprints.
 */
public final class ItemCompiler {

    public static final NamespacedKey SCHEMA_HASH_KEY = new NamespacedKey("oraxen", "schema_hash");
    private static final int SCHEMA_VERSION = 2;

    private ItemCompiler() {
    }

    @NotNull
    public static CompiledItemTemplate compile(@NotNull String itemId, @NotNull ItemBuilder builder) {
        boolean noUpdate = builder.hasOraxenMeta() && builder.getOraxenMeta().isNoUpdate();
        ItemReconciliationPolicy policy = ItemReconciliationPolicy.parse(null, noUpdate);
        long fingerprint = computeFingerprint(itemId, builder, policy);
        return new CompiledItemTemplate(itemId, fingerprint, policy);
    }

    public static long computeFingerprint(
            @NotNull String itemId,
            @NotNull ItemBuilder builder,
            @NotNull ItemReconciliationPolicy policy
    ) {
        ItemStack template = builder.build();
        return computeStackFingerprint(
                itemId,
                template,
                builder.unsetComponents(),
                builder.isUnstackable(),
                policy,
                builder.genericComponents(),
                builder.persistentDataEntries()
        );
    }

    public static long computeStackFingerprint(
            @NotNull String itemId,
            @NotNull ItemStack stack,
            @NotNull Set<String> unsetComponents,
            boolean unstackable,
            @NotNull ItemReconciliationPolicy policy
    ) {
        return computeStackFingerprint(itemId, stack, unsetComponents, unstackable, policy, Map.of(), Map.of());
    }

    public static long computeStackFingerprint(
            @NotNull String itemId,
            @NotNull ItemStack stack,
            @NotNull Set<String> unsetComponents,
            boolean unstackable,
            @NotNull ItemReconciliationPolicy policy,
            @NotNull Map<String, Object> genericComponents,
            @NotNull Map<PersistentDataSpace, Object> persistentDataEntries
    ) {
        MessageDigest digest = newSha256();
        feed(digest, "v", String.valueOf(SCHEMA_VERSION));
        feed(digest, "id", itemId);
        feed(digest, "policy", policy.name());
        feed(digest, "material", stack.getType().name());
        feed(digest, "unstackable", String.valueOf(unstackable));

        List<String> sortedUnset = new ArrayList<>(unsetComponents);
        sortedUnset.sort(String::compareTo);
        for (String unset : sortedUnset) {
            feed(digest, "unset", unset);
        }

        if (!genericComponents.isEmpty()) {
            genericComponents.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> feed(digest, "component:" + entry.getKey(), formatValue(entry.getValue())));
        }

        if (!persistentDataEntries.isEmpty()) {
            persistentDataEntries.entrySet().stream()
                    .sorted(Comparator.comparing(entry -> entry.getKey().namespacedKey().toString()
                            + ":" + entry.getKey().dataType().getClass().getName()))
                    .forEach(entry -> feed(digest, "pdc:" + entry.getKey().namespacedKey(),
                            formatValue(entry.getValue())));
        }

        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            feed(digest, "unbreakable", String.valueOf(meta.isUnbreakable()));
            Integer cmd = CustomModelDataHelper.getCustomModelData(meta);
            if (cmd != null) {
                feed(digest, "cmd", cmd.toString());
            }
            if (meta.hasDisplayName()) {
                feed(digest, "displayName", String.valueOf(meta.displayName()));
            }
            if (meta.hasLore() && meta.lore() != null) {
                feed(digest, "lore", meta.lore().toString());
            }
            if (!meta.getEnchants().isEmpty()) {
                meta.getEnchants().entrySet().stream()
                        .sorted(Comparator.comparing(e -> e.getKey().getKey().toString()))
                        .forEach(e -> feed(digest, "ench:" + e.getKey().getKey(), String.valueOf(e.getValue())));
            }
            if (meta.hasAttributeModifiers() && meta.getAttributeModifiers() != null) {
                feed(digest, "attrs", meta.getAttributeModifiers().toString());
            }
            if (!meta.getItemFlags().isEmpty()) {
                meta.getItemFlags().stream()
                        .map(ItemFlag::name)
                        .sorted()
                        .forEach(flag -> feed(digest, "flag", flag));
            }
            feedMetaSpecificProperties(digest, meta);
            feedModernComponents(digest, meta);
        }

        byte[] hash = digest.digest();
        return ByteBuffer.wrap(hash, 0, Long.BYTES).getLong();
    }

    private static void feedMetaSpecificProperties(MessageDigest digest, ItemMeta meta) {
        if (meta instanceof LeatherArmorMeta leather) {
            feed(digest, "leatherColor", String.valueOf(leather.getColor().asRGB()));
        } else if (meta instanceof PotionMeta potion) {
            if (potion.hasColor() && potion.getColor() != null) {
                feed(digest, "potionColor", String.valueOf(potion.getColor().asRGB()));
            }
            try {
                PotionType potionType = PotionUtils.getPotionType(potion);
                if (potionType != null) {
                    feed(digest, "potionType", potionType.name());
                }
            } catch (NoSuchMethodError | UnsupportedOperationException ignored) {
                // Pre-1.20.2 server or mock without potion metadata support.
            }
            if (!potion.getCustomEffects().isEmpty()) {
                feed(digest, "potionEffects", potion.getCustomEffects().toString());
            }
        } else if (meta instanceof MapMeta map && map.hasColor() && map.getColor() != null) {
            feed(digest, "mapColor", String.valueOf(map.getColor().asRGB()));
        } else if (meta instanceof FireworkEffectMeta firework && firework.hasEffect() && firework.getEffect() != null) {
            feed(digest, "firework", firework.getEffect().toString());
        } else if (meta instanceof ArmorMeta armor && armor.hasTrim() && armor.getTrim() != null) {
            feed(digest, "trim", armor.getTrim().getPattern().key() + ":" + armor.getTrim().getMaterial().key());
        }
    }

    private static void feedModernComponents(MessageDigest digest, ItemMeta meta) {
        try {
            if (meta instanceof Damageable damageable && damageable.hasMaxDamage()) {
                feed(digest, "maxDamage", String.valueOf(damageable.getMaxDamage()));
            }
            if (meta.hasItemName()) {
                feed(digest, "itemName", String.valueOf(meta.itemName()));
            }
            if (meta.hasMaxStackSize()) {
                feed(digest, "maxStack", String.valueOf(meta.getMaxStackSize()));
            }
            if (meta.hasEnchantmentGlintOverride()) {
                feed(digest, "glint", String.valueOf(meta.getEnchantmentGlintOverride()));
            }
            if (meta.hasRarity()) {
                feed(digest, "rarity", meta.getRarity().name());
            }
            if (meta.hasFood()) {
                feed(digest, "food", String.valueOf(meta.getFood()));
            }
            if (meta.hasTool()) {
                feed(digest, "tool", String.valueOf(meta.getTool()));
            }
            if (meta.isFireResistant()) {
                feed(digest, "fireResistant", "true");
            }
            if (meta.isHideTooltip()) {
                feed(digest, "hideTooltip", "true");
            }
        } catch (NoSuchMethodError ignored) {
            // Older server APIs without 1.20.5/1.20.6 component methods.
        }
        try {
            if (meta.hasJukeboxPlayable()) {
                feed(digest, "jukeboxPlayable", String.valueOf(meta.getJukeboxPlayable()));
            }
        } catch (NoSuchMethodError ignored) {
            // Older server APIs without 1.21 component methods.
        }
        try {
            if (meta.hasItemModel() && meta.getItemModel() != null) {
                feed(digest, "itemModel", meta.getItemModel().toString());
            }
            if (meta.hasTooltipStyle() && meta.getTooltipStyle() != null) {
                feed(digest, "tooltipStyle", meta.getTooltipStyle().toString());
            }
            if (meta.hasEquippable()) {
                feed(digest, "equippable", String.valueOf(meta.getEquippable()));
            }
            if (meta.hasUseCooldown()) {
                feed(digest, "useCooldown", String.valueOf(meta.getUseCooldown()));
            }
            if (meta.hasDamageResistant() && meta.getDamageResistant() != null) {
                feed(digest, "damageResistant", meta.getDamageResistant().getKey().toString());
            }
            if (meta.hasUseRemainder()) {
                feed(digest, "useRemainder", String.valueOf(meta.getUseRemainder()));
            }
            if (meta.hasEnchantable()) {
                feed(digest, "enchantable", String.valueOf(meta.getEnchantable()));
            }
            if (meta.isGlider()) {
                feed(digest, "glider", "true");
            }
        } catch (NoSuchMethodError ignored) {
            // Older server APIs without 1.21.2+ component methods.
        }
        try {
            CustomModelDataHelper.ComponentData cmdData = CustomModelDataHelper.getComponentData(meta);
            if (cmdData != null) {
                if (!cmdData.floats().isEmpty()) {
                    feed(digest, "cmdFloats", cmdData.floats().toString());
                }
                if (!cmdData.strings().isEmpty()) {
                    feed(digest, "cmdStrings", cmdData.strings().toString());
                }
                if (!cmdData.flags().isEmpty()) {
                    feed(digest, "cmdFlags", cmdData.flags().toString());
                }
                if (!cmdData.colors().isEmpty()) {
                    feed(digest, "cmdColors", cmdData.colors().toString());
                }
            }
        } catch (NoSuchMethodError | NoClassDefFoundError ignored) {
            // Older server APIs without 1.21.4+ custom model data components.
        }
    }

    private static String formatValue(@Nullable Object value) {
        if (value == null) return "null";
        if (value instanceof byte[] bytes) return Arrays.toString(bytes);
        if (value instanceof int[] ints) return Arrays.toString(ints);
        if (value instanceof long[] longs) return Arrays.toString(longs);
        if (value instanceof Object[] array) return Arrays.deepToString(array);
        return String.valueOf(value);
    }

    @Nullable
    public static Long readSchemaHash(@Nullable ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (!pdc.has(SCHEMA_HASH_KEY, PersistentDataType.LONG)) {
            return null;
        }
        return pdc.get(SCHEMA_HASH_KEY, PersistentDataType.LONG);
    }

    public static void stampSchemaHash(@NotNull ItemMeta meta, long fingerprint) {
        meta.getPersistentDataContainer().set(SCHEMA_HASH_KEY, PersistentDataType.LONG, fingerprint);
    }

    private static void feed(MessageDigest digest, String key, String value) {
        digest.update(key.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '=');
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
