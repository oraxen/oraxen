package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.api.OraxenItems;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/** The item returned to the crafter for each use of an ingredient, replacing the vanilla remainder. */
public record CraftRemainder(@Nullable String oraxenItem, @Nullable Material material, int amount) {

    public static CraftRemainder parse(Object value) {
        Map<String, Object> values = value instanceof ConfigurationSection section ? section.getValues(false)
                : value instanceof Map<?, ?> map ? stringKeys(map) : null;
        if (values == null) throw new IllegalArgumentException("Expected an item selector");
        Object amountValue = selector(values, "amount");
        if (amountValue == null) amountValue = 1;
        if (!(amountValue instanceof Number number) || number.doubleValue() != number.intValue() || number.intValue() < 1)
            throw new IllegalArgumentException("amount must be a positive integer");
        int amount = number.intValue();
        Object oraxen = selector(values, "oraxen-item"), minecraft = selector(values, "minecraft-type");
        if (oraxen != null && minecraft == null) return new CraftRemainder(oraxen.toString(), null, amount);
        if (minecraft != null && oraxen == null) return new CraftRemainder(null, material(minecraft.toString()), amount);
        throw new IllegalArgumentException("Set either oraxen-item or minecraft-type");
    }

    /** Returns the remainder of {@code uses} crafts with this ingredient, or null when nothing is returned. */
    @Nullable
    public static ItemStack of(ItemStack ingredient, int uses) {
        CraftRemainder custom = of(ingredient);
        if (custom != null) return custom.create(uses);
        Material vanilla = ingredient.getType().getCraftingRemainingItem();
        return vanilla == null ? null : new ItemStack(vanilla, uses);
    }

    public static boolean hasCustom(ItemStack[] matrix) {
        for (ItemStack item : matrix) if (item != null && !item.isEmpty() && of(item) != null) return true;
        return false;
    }

    @Nullable
    private static CraftRemainder of(ItemStack ingredient) {
        ItemBuilder builder = OraxenItems.getBuilderByItem(ingredient);
        return builder == null || !builder.hasOraxenMeta() ? null : builder.getOraxenMeta().getCraftRemainder();
    }

    @Nullable
    private ItemStack create(int uses) {
        ItemStack item;
        if (oraxenItem == null) item = new ItemStack(material);
        else {
            ItemBuilder builder = OraxenItems.getItemById(oraxenItem);
            if (builder == null) return null;
            item = builder.build();
        }
        item.setAmount(amount * uses);
        return item;
    }

    private static Material material(String id) {
        Material material = Material.matchMaterial(id);
        if (material == null || material.isAir() || !material.isItem())
            throw new IllegalArgumentException("Invalid item material " + id);
        return material;
    }

    private static Object selector(Map<String, Object> values, String key) {
        return values.containsKey(key) ? values.get(key) : values.get(key.replace('-', '_'));
    }

    private static Map<String, Object> stringKeys(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(key.toString(), value));
        return result;
    }
}
