package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.compatibilities.provided.ecoitems.WrappedEcoItem;
import io.th0rgal.oraxen.compatibilities.provided.mythiccrucible.WrappedCrucibleItem;
import io.th0rgal.oraxen.utils.PluginUtils;
import net.Indyuce.mmoitems.MMOItems;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * An item selector such as {@code oraxen:ruby} or {@code {minecraft-type: BUCKET, amount: 2}}.
 * It is parsed once and built on demand, so it can reference Oraxen items that load later.
 */
public record ItemReference(Object item, int amount) {

    private static final List<String> SELECTORS = List.of(
            "oraxen-item", "crucible-item", "mmoitems-id", "ecoitem-id", "minecraft-type", "minecraft-item");

    public static ItemReference parse(Object input) {
        Map<String, Object> values = values(input);
        Object item = values.containsKey("item") ? values.get("item") : input;
        if (item instanceof String text) {
            if (text.startsWith("#")) throw new IllegalArgumentException("Item references cannot be tags");
            if (text.startsWith("minecraft:")) material(text.substring(10));
            else if (!text.startsWith("oraxen:"))
                throw new IllegalArgumentException("Item shorthand requires an oraxen: or minecraft: namespace: " + text);
        } else {
            Map<String, Object> selectors = values(item);
            if (SELECTORS.stream().noneMatch(key -> selector(selectors, key) != null))
                throw new IllegalArgumentException("Missing or unsupported item selector: " + selectors.keySet());
            Object type = selector(selectors, "minecraft-type");
            if (type != null) material(type.toString());
            item = selectors;
        }
        return new ItemReference(item, amount(values));
    }

    public static int amount(Map<String, Object> values) {
        Object amount = values.getOrDefault("amount", 1);
        if (!(amount instanceof Number number) || number.doubleValue() != number.intValue() || number.intValue() < 1)
            throw new IllegalArgumentException("Item amount must be a positive integer");
        return number.intValue();
    }

    @Nullable
    public String oraxenId() {
        if (item instanceof String text) return text.startsWith("oraxen:") ? text.substring(7) : null;
        return Objects.toString(selector(selectors(), "oraxen-item"), null);
    }

    @Nullable
    public ItemStack build() {
        return build(OraxenItems::getItemById);
    }

    /** Returns null when the plugin providing the item is not installed. */
    @Nullable
    public ItemStack build(Function<String, ItemBuilder> items) {
        ItemStack stack = create(items);
        if (stack == null) return null;
        stack = stack.clone();
        stack.setAmount(amount);
        return stack;
    }

    @Nullable
    private ItemStack create(Function<String, ItemBuilder> items) {
        String oraxen = oraxenId();
        if (oraxen != null) {
            ItemBuilder builder = items.apply(oraxen);
            if (builder == null) throw new IllegalArgumentException("Unknown Oraxen item: " + oraxen);
            return builder.build();
        }
        if (item instanceof String text) return new ItemStack(material(text.substring(10)));
        Map<String, Object> values = selectors();
        Object id;
        if ((id = selector(values, "crucible-item")) != null) return new WrappedCrucibleItem(id.toString()).build();
        if ((id = selector(values, "mmoitems-id")) != null) {
            if (!PluginUtils.isEnabled("MMOItems")) return null;
            return MMOItems.plugin.getItem(Objects.toString(selector(values, "mmoitems-type"), ""), id.toString());
        }
        if ((id = selector(values, "ecoitem-id")) != null) return new WrappedEcoItem(id.toString()).build();
        if ((id = selector(values, "minecraft-type")) != null) return new ItemStack(material(id.toString()));
        if ((id = selector(values, "minecraft-item")) instanceof ItemStack stack) return stack;
        if (id != null) {
            MemoryConfiguration section = new MemoryConfiguration();
            values.forEach(section::set);
            return section.getItemStack(values.containsKey("minecraft-item") ? "minecraft-item" : "minecraft_item");
        }
        throw new IllegalArgumentException("Missing or unsupported item selector: " + values.keySet());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> selectors() {
        return (Map<String, Object>) item;
    }

    /** Reads a selector by its hyphenated key or the underscored spelling used by components. */
    @Nullable
    public static Object selector(Map<String, Object> values, String key) {
        return values.containsKey(key) ? values.get(key) : values.get(key.replace('-', '_'));
    }

    public static Material material(String id) {
        Material material = Material.matchMaterial(id);
        if (material == null || material.isAir() || !material.isItem()) throw new IllegalArgumentException("Invalid item material: " + id);
        return material;
    }

    public static Map<String, Object> values(Object input) {
        if (input instanceof ConfigurationSection section) return section.getValues(false);
        if (input instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(key.toString(), value));
            return result;
        }
        return Map.of();
    }
}
