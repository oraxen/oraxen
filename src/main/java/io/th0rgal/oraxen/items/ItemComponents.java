package io.th0rgal.oraxen.items;

import io.th0rgal.oraxen.compatibilities.provided.ecoitems.WrappedEcoItem;
import io.th0rgal.oraxen.compatibilities.provided.mythiccrucible.WrappedCrucibleItem;
import io.th0rgal.oraxen.nms.NMSHandler;
import io.th0rgal.oraxen.nms.NMSHandlers;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.MinecraftVersion;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.Indyuce.mmoitems.MMOItems;
import org.apache.commons.lang3.math.NumberUtils;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.FoodComponent;
import org.bukkit.inventory.meta.components.JukeboxPlayableComponent;
import org.bukkit.inventory.meta.components.ToolComponent;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

public final class ItemComponents {

    private static final Set<String> CUSTOM_REMAINDERS = Set.of(
            "oraxen_item", "crucible_item", "mmoitems_id", "ecoitem_id", "minecraft_type", "minecraft_item");

    private final ConfigurationSection section;
    private final Material type;

    public ItemComponents(final ConfigurationSection section, final Material type) {
        this.section = section;
        this.type = type;
    }

    public void apply(final ItemBuilder item, final ConfigurationSection mergedSection) {
        parseDataComponents(item, mergedSection);
    }

    private void parseDataComponents(final ItemBuilder item, final ConfigurationSection section) {
        if (section.contains("name"))
            applyItemName(item, section, "name");
        if (section.contains("custom-name"))
            applyItemName(item, section, "custom-name");

        final ConfigurationSection components = section.getConfigurationSection("components");
        applyRemainingComponents(item, components);
    }

    /**
     * A non-string value (e.g. an accidental section or list) makes {@code getString} return
     * null; skip it with a warning instead of NPEing and aborting the item's remaining
     * parse stages.
     */
    private void applyItemName(final ItemBuilder item, final ConfigurationSection configSection, final String key) {
        final String name = configSection.getString(key);
        if (name == null) {
            Logs.logWarning("Invalid non-text \"" + key + "\" value for item \"" + this.section.getName() + "\"; skipping it.");
            return;
        }
        if (key.equals("name") && VersionUtil.atOrAbove("1.20.5"))
            item.setItemName(AdventureUtils.parseMiniMessage(name));
        else
            item.setDisplayName(name);
    }

    private void applyRemainingComponents(final ItemBuilder item, final ConfigurationSection components) {
        if (components == null || !VersionUtil.atOrAbove("1.20.5"))
            return;

        if (!VersionUtil.atOrAbove("1.21.2")) {
            handleLegacyComponents(item, components);
            return;
        }

        Translated translated = translate(components.getValues(false), section.getName(), MinecraftVersion.getCurrentVersion());
        NMSHandler handler = NMSHandlers.getHandler();
        translated.values().forEach((key, value) -> {
            switch (key) {
                case "durability" -> applyDurability(item, value);
                case "max_stack_size" -> {
                    if (value instanceof Number size && size.intValue() == size.doubleValue()
                            && size.intValue() >= 1 && size.intValue() <= 99)
                        item.setMaxStackSize(size.intValue());
                    else
                        Logs.logWarning("Invalid max_stack_size for item '" + section.getName() + "'. Expected an integer from 1 to 99.");
                }
                case "use_remainder" -> {
                    Map<String, Object> map = componentMap(value);
                    if (map != null && !Collections.disjoint(map.keySet(), CUSTOM_REMAINDERS))
                        parseUseRemainderComponent(item, map);
                    else
                        handler.setComponent(item, key, value);
                }
                case "painting_variant" -> {
                    // The painting listener also needs the configured ID for placement and drops.
                    if (value instanceof String variant) item.setPaintingVariant(variant);
                    else handler.setComponent(item, key, value);
                }
                default -> handler.setComponent(item, key, value);
            }
        });
        translated.removals().forEach(item::unsetComponent);
    }

    record Translated(Map<String, Object> values, Set<String> removals) {}

    static Translated translate(Map<String, Object> input, String itemId, MinecraftVersion version) {
        Map<String, Object> values = new LinkedHashMap<>();
        input.forEach((key, value) -> values.put(NMSHandler.normalizeComponentKey(key), value));
        Set<String> removals = new LinkedHashSet<>();
        if (values.remove("unset_components") instanceof List<?> list)
            for (Object entry : list)
                if (entry instanceof String key)
                    removals.add(NMSHandler.normalizeComponentKey(key));

        if (version.getMajor() == 1 && version.getMinor() >= 26)
            version = new MinecraftVersion(version.getMinor(), version.getBuild(), 0);
        boolean modernTooltip = version.isAtLeast(new MinecraftVersion("1.21.5"));
        if (version.isAtLeast(new MinecraftVersion("26.3"))) {
            Object swing = values.remove("swing_animation");
            if (swing != null) {
                values.putIfAbsent("attack_animation", swing);
                values.putIfAbsent("interact_animation", swing);
            }
            if (removals.remove("swing_animation"))
                removals.addAll(List.of("attack_animation", "interact_animation"));
            values.remove("map_color");
            removals.remove("map_color");
        }

        if (values.remove("fire_resistant") instanceof Boolean fireResistant && !values.containsKey("damage_resistant")) {
            if (fireResistant)
                values.put("damage_resistant", "#minecraft:is_fire");
            else
                removals.add("damage_resistant");
        }
        translateFlag(values, removals, "glider");
        if (modernTooltip)
            translateFlag(values, removals, "unbreakable");
        else
            translateFlag(values, removals, "hide_tooltip");

        alias(values, "enchantable", Number.class, "value");
        alias(values, "repairable", String.class, "items");
        alias(values, "repairable", List.class, "items");
        alias(values, "tooltip_display", List.class, "hidden_components");
        if (values.get("damage_resistant") instanceof String tag)
            values.put("damage_resistant", Map.of("types", "#" + resourceId(tag)));
        if (values.get("rarity") instanceof String rarity)
            values.put("rarity", rarity.toLowerCase(Locale.ROOT));
        boolean assetId = version.isAtLeast(new MinecraftVersion("1.21.4"));
        if (assetId && values.get("custom_model_data") instanceof Number modelData)
            values.put("custom_model_data", Map.of("floats", List.of(modelData)));

        translateMap(values, "food", food -> {
            food.putIfAbsent("nutrition", 0);
            food.putIfAbsent("saturation", 0);
        });
        translateMap(values, "consumable", consumable -> {
            if (consumable.get("animation") instanceof String animation)
                consumable.put("animation", animation.toLowerCase(Locale.ROOT));
            // Resource-pack sounds do not need a registered sound event.
            if (consumable.get("sound") instanceof String sound && !resourceId(sound).startsWith("minecraft:"))
                consumable.put("sound", Map.of("sound_id", resourceId(sound)));
            translateEffects(consumable, "on_consume_effects");
        });
        translateMap(values, "death_protection", death -> translateEffects(death, "death_effects"));
        translateMap(values, "tool", tool -> translateTool(tool, modernTooltip));
        translateMap(values, "equippable", equip -> translateEquippable(equip, assetId));
        translateMap(values, "use_cooldown", cooldown -> {
            Object group = cooldown.remove("group");
            cooldown.putIfAbsent("cooldown_group", group != null ? group : "oraxen:" + itemId.toLowerCase(Locale.ROOT));
            if ("".equals(cooldown.get("cooldown_group")))
                cooldown.remove("cooldown_group");
            cooldown.putIfAbsent("seconds", 1);
        });
        translateJukebox(values, modernTooltip);
        if (modernTooltip && values.remove("hide_tooltip") instanceof Boolean hide) {
            values.putIfAbsent("tooltip_display", Map.of());
            translateMap(values, "tooltip_display", tooltip -> tooltip.putIfAbsent("hide_tooltip", hide));
        }
        if (modernTooltip && removals.remove("hide_tooltip")) {
            values.putIfAbsent("tooltip_display", Map.of());
            translateMap(values, "tooltip_display", tooltip -> tooltip.put("hide_tooltip", false));
        }
        return new Translated(values, removals);
    }

    private static void translateFlag(Map<String, Object> values, Set<String> removals, String key) {
        if (values.get(key) instanceof Boolean flag) {
            if (flag)
                values.put(key, Map.of());
            else {
                values.remove(key);
                removals.add(key);
            }
        }
    }

    private static void alias(Map<String, Object> values, String key, Class<?> type, String field) {
        Object value = values.get(key);
        if (type.isInstance(value))
            values.put(key, Map.of(field, value));
    }

    private static Map<String, Object> stringMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    private static Map<String, Object> componentMap(Object value) {
        if (value instanceof ConfigurationSection section)
            return section.getValues(false);
        return value instanceof Map<?, ?> map ? stringMap(map) : null;
    }

    private static void translateMap(Map<String, Object> values, String key, Consumer<Map<String, Object>> translator) {
        Map<String, Object> map = componentMap(values.get(key));
        if (map == null) return;
        translator.accept(map);
        values.put(key, map);
    }

    private static String resourceId(String value) {
        String id = value.toLowerCase(Locale.ROOT);
        if (id.startsWith("#")) id = id.substring(1);
        return id.contains(":") ? id : "minecraft:" + id;
    }

    static String paintingVariantId(String variant) {
        return (variant.contains(":") ? variant : "oraxen:" + variant).toLowerCase(Locale.ROOT);
    }

    private static Object normalizeId(Object value) {
        if (!(value instanceof String id)) return value;
        return (id.startsWith("#") ? "#" : "") + resourceId(id);
    }

    private static void translateEffects(Map<String, Object> component, String field) {
        if (!(component.get(field) instanceof List<?> effects)) return;
        component.put(field, effects.stream().map(value -> {
            Map<String, Object> effect = componentMap(value);
            if (effect == null || !(effect.get("type") instanceof String type)) return value;
            String id = resourceId(type);
            effect.put("type", id);
            if (id.equals("minecraft:apply_effects") && effect.get("effects") instanceof Map<?, ?> legacy)
                effect.put("effects", legacy.entrySet().stream().map(entry -> legacyEffect(entry.getKey(), entry.getValue())).toList());
            return effect;
        }).toList());
    }

    private static Object legacyEffect(Object id, Object value) {
        Map<String, Object> effect = componentMap(value);
        if (effect == null) return value;
        return Map.of("id", normalizeId(String.valueOf(id)),
                "duration", NumberUtils.toInt(String.valueOf(effect.get("duration")), 1) * 20,
                "amplifier", NumberUtils.toInt(String.valueOf(effect.get("amplifier")), 0),
                "ambient", Boolean.parseBoolean(String.valueOf(effect.getOrDefault("ambient", false))),
                "show_particles", Boolean.parseBoolean(String.valueOf(effect.getOrDefault("show_particles", true))),
                "show_icon", Boolean.parseBoolean(String.valueOf(effect.getOrDefault("show_icon", true))));
    }

    private static void translateTool(Map<String, Object> tool, boolean supportsCreativeFlag) {
        if (!supportsCreativeFlag) tool.remove("can_destroy_blocks_in_creative");
        tool.putIfAbsent("rules", List.of());
        if (!(tool.get("rules") instanceof List<?> rules)) return;
        List<Object> translated = new ArrayList<>();
        for (Object entry : rules) {
            Map<String, Object> rule = componentMap(entry);
            if (rule == null || rule.containsKey("blocks")) {
                translated.add(entry);
                continue;
            }
            List<String> blocks = ruleIds(rule, "", "material", "materials");
            List<String> tags = ruleIds(rule, "#", "tag", "tags");
            if (blocks.isEmpty() && tags.isEmpty()) {
                translated.add(entry);
                continue;
            }
            rule.putIfAbsent("speed", 1);
            rule.putIfAbsent("correct_for_drops", false);
            if (!blocks.isEmpty()) {
                rule.put("blocks", blocks);
                translated.add(new LinkedHashMap<>(rule));
            }
            // A vanilla rule selects either a list of block IDs or one tag.
            for (String tag : tags) {
                rule.put("blocks", tag);
                translated.add(new LinkedHashMap<>(rule));
            }
        }
        tool.put("rules", translated);
    }

    private static List<String> ruleIds(Map<String, Object> rule, String prefix, String singular, String plural) {
        List<String> ids = new ArrayList<>();
        if (rule.remove(singular) instanceof String id)
            ids.add(prefix + resourceId(id));
        if (rule.remove(plural) instanceof List<?> list)
            for (Object entry : list)
                if (entry instanceof String id)
                    ids.add(prefix + resourceId(id));
        return ids;
    }

    private static void translateEquippable(Map<String, Object> equip, boolean assetId) {
        if (equip.get("slot") instanceof String slot)
            equip.put("slot", switch (slot.toLowerCase(Locale.ROOT)) {
                case "hand", "main_hand" -> "mainhand";
                case "off_hand" -> "offhand";
                default -> slot.toLowerCase(Locale.ROOT);
            });
        Object model = equip.remove("model");
        Object asset = equip.remove("asset_id");
        if (asset != null || model != null)
            equip.put(assetId ? "asset_id" : "model", asset != null ? asset : model);
        Object entities = equip.remove("allowed_entity_types");
        if (entities instanceof List<?> list) {
            if (list.isEmpty()) return;
            entities = list.size() == 1 && list.getFirst() instanceof String id && id.startsWith("#")
                    ? id : list.stream().map(ItemComponents::normalizeId).toList();
        }
        if (entities != null)
            equip.putIfAbsent("allowed_entities", normalizeId(entities));
    }

    private static void translateJukebox(Map<String, Object> values, boolean modernTooltip) {
        Object value = values.get("jukebox_playable");
        Map<String, Object> mapping = componentMap(value);
        if (mapping == null && !(value instanceof String)) return;
        if (mapping != null && !mapping.containsKey("song") && !mapping.containsKey("song_key")) return;
        Object song = mapping == null ? value : mapping.getOrDefault("song", mapping.get("song_key"));
        Object show = mapping == null ? true : mapping.getOrDefault("show_in_tooltip", true);
        if (song == null || show == null) return;
        if (!modernTooltip) {
            values.put("jukebox_playable", Map.of("song", song, "show_in_tooltip", show));
            return;
        }
        values.put("jukebox_playable", song);
        if (Boolean.FALSE.equals(show)) {
            values.putIfAbsent("tooltip_display", Map.of());
            translateMap(values, "tooltip_display", tooltip -> {
                Object existing = tooltip.getOrDefault("hidden_components", List.of());
                if (existing instanceof List<?> list) {
                    List<Object> hidden = new ArrayList<>(list);
                    hidden.add("minecraft:jukebox_playable");
                    tooltip.put("hidden_components", hidden);
                }
            });
        }
    }

    private void applyDurability(ItemBuilder item, Object value) {
        Map<String, Object> data = componentMap(value);
        if (data == null) {
            item.setDurability(value instanceof Number number ? Math.max(0, number.intValue()) : 1);
            return;
        }
        item.setDamagedOnBlockBreak(Boolean.TRUE.equals(data.get("damage_block_break")));
        item.setDamagedOnEntityHit(Boolean.TRUE.equals(data.get("damage_entity_hit")));
        item.setDurability(Math.max(1, NumberUtils.toInt(String.valueOf(data.get("value")), 1)));
    }

    private void handleLegacyComponents(final ItemBuilder item, final ConfigurationSection components) {

        if (OraxenYaml.contains(components, "durability")) {
            item.setDamagedOnBlockBreak(OraxenYaml.getBoolean(components, "durability.damage_block_break"));
            item.setDamagedOnEntityHit(OraxenYaml.getBoolean(components, "durability.damage_entity_hit"));
            item.setDurability(Math.max(OraxenYaml.getInt(components, "durability.value"),
                    OraxenYaml.getInt(components, "durability", 1)));
        }
        if (OraxenYaml.contains(components, "fire_resistant"))
            item.setFireResistant(OraxenYaml.getBoolean(components, "fire_resistant"));
        if (OraxenYaml.contains(components, "hide_tooltip"))
            item.setHideToolTip(OraxenYaml.getBoolean(components, "hide_tooltip"));
        if (OraxenYaml.contains(components, "max_stack_size"))
            item.setMaxStackSize(OraxenYaml.getInt(components, "max_stack_size"));
        if (OraxenYaml.contains(components, "enchantment_glint_override"))
            item.setEnchantmentGlintOverride(OraxenYaml.getBoolean(components, "enchantment_glint_override"));

        Optional.ofNullable(OraxenYaml.getConfigurationSection(components, "food"))
                .ifPresent(food -> parseFoodComponent(item, food));

        Optional.ofNullable(OraxenYaml.getConfigurationSection(components, "tool"))
                .ifPresent(toolSection -> parseToolComponent(item, toolSection));

        if (!VersionUtil.atOrAbove("1.21"))
            return;

        Optional.ofNullable(OraxenYaml.getString(components, "painting_variant"))
                .ifPresent(item::setPaintingVariant);

        final ConfigurationSection jukeboxSection = OraxenYaml.getConfigurationSection(components, "jukebox_playable");
        if (jukeboxSection != null) {
            try {
                final JukeboxPlayableComponent jukeboxPlayable = new ItemStack(Material.MUSIC_DISC_CREATOR)
                        .getItemMeta()
                        .getJukeboxPlayable();

                try {
                    jukeboxPlayable.setShowInTooltip(jukeboxSection.getBoolean("show_in_tooltip"));
                } catch (final NoSuchMethodError e) {
                    Logs.logWarning(
                            "Error setting jukebox show_in_tooltip: This method is not available in your server version");
                    Logs.debug(e);
                }

                try {
                    jukeboxPlayable.setSongKey(NamespacedKey.fromString(jukeboxSection.getString("song_key", "")));
                } catch (final NoSuchMethodError e) {
                    Logs.logWarning(
                            "Error setting jukebox song_key: This method is not available in your server version");
                    Logs.debug(e);
                }

                item.setJukeboxPlayable(jukeboxPlayable);
            } catch (final Exception e) {
                Logs.logWarning("Failed to create JukeboxPlayableComponent for item: " + section.getName());
                Logs.debug(e);
            }
        }

    }

    @SuppressWarnings("UnstableApiUsage")
    private void parseFoodComponent(final ItemBuilder item, final ConfigurationSection foodSection) {
        final FoodComponent foodComponent = new ItemStack(item.getType()).getItemMeta().getFood();
        if (!(foodSection.get("nutrition") instanceof Number))
            Logs.logWarning("Food component of item \"" + section.getName() + "\" has no valid nutrition value, using 0.");
        foodComponent.setNutrition(Math.max(foodSection.getInt("nutrition"), 0));
        foodComponent.setSaturation(Math.max((float) foodSection.getDouble("saturation", 0.0), 0f));
        foodComponent.setCanAlwaysEat(foodSection.getBoolean("can_always_eat", false));
        item.setFoodComponent(foodComponent);
    }

    private void parseUseRemainderComponent(final ItemBuilder item, final Map<?, ?> remainder) {
        final ItemStack result;
        final int amount = remainder.get("amount") instanceof Number number ? number.intValue() : 1;

        if (remainder.get("oraxen_item") instanceof String id) {
            item.deferUseRemainder(id, amount);
            return;
        } else if (remainder.get("crucible_item") instanceof String id)
            result = new WrappedCrucibleItem(id).build();
        else if (remainder.get("mmoitems_id") instanceof String id && remainder.get("mmoitems_type") instanceof String mmoType)
            result = MMOItems.plugin.getItem(mmoType, id);
        else if (remainder.get("ecoitem_id") instanceof String id)
            result = new WrappedEcoItem(id).build();
        else if (remainder.get("minecraft_type") instanceof String id) {
            final Material material = OraxenYaml.getMaterial(id);
            if (material == null || material.isAir())
                return;
            result = new ItemStack(material);
        } else if (remainder.get("minecraft_item") instanceof ItemStack stack)
            result = stack.clone();
        else return;

        if (result != null) result.setAmount(amount);
        item.setUseRemainder(result);
    }

    @SuppressWarnings({ "UnstableApiUsage", "unchecked" })
    private void parseToolComponent(final ItemBuilder item, @NotNull final ConfigurationSection toolSection) {
        final ToolComponent toolComponent = new ItemStack(type).getItemMeta().getTool();
        toolComponent.setDamagePerBlock(Math.max(toolSection.getInt("damage_per_block", 1), 0));
        toolComponent.setDefaultMiningSpeed(Math.max((float) toolSection.getDouble("default_mining_speed", 1.0), 0f));

        for (final Map<?, ?> ruleEntry : toolSection.getMapList("rules")) {
            final float speed = NumberUtils.toFloat(String.valueOf(ruleEntry.get("speed")), 1f);
            final boolean correctForDrops = Boolean.parseBoolean(String.valueOf(ruleEntry.get("correct_for_drops")));
            final Set<Material> materials = new HashSet<>();
            final Set<Tag<Material>> tags = new HashSet<>();

            if (ruleEntry.containsKey("material")) {
                try {
                    final Material material = OraxenYaml.getMaterial(String.valueOf(ruleEntry.get("material")));
                    if (material == null)
                        throw new IllegalArgumentException("Unknown material");
                    if (material.isBlock())
                        materials.add(material);
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing rule-entry in " + section.getName());
                    Logs.logWarning("Malformed \"material\"-section");
                    Logs.debug(e);
                }
            }

            if (ruleEntry.containsKey("materials")) {
                try {
                    final List<String> materialIds = (List<String>) ruleEntry.get("materials");
                    for (final String materialId : materialIds) {
                        final Material material = OraxenYaml.getMaterial(materialId);
                        if (material == null)
                            throw new IllegalArgumentException("Unknown material");
                        if (material.isBlock())
                            materials.add(material);
                    }
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing rule-entry in " + section.getName());
                    Logs.logWarning("Malformed \"materials\"-section");
                    Logs.debug(e);
                }
            }

            if (ruleEntry.containsKey("tag")) {
                try {
                    final NamespacedKey tagKey = NamespacedKey.fromString(String.valueOf(ruleEntry.get("tag")));
                    if (tagKey != null)
                        tags.add(Bukkit.getTag(Tag.REGISTRY_BLOCKS, tagKey, Material.class));
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing rule-entry in " + section.getName());
                    Logs.logWarning("Malformed \"tag\"-section");
                    Logs.debug(e);
                }
            }

            if (ruleEntry.containsKey("tags")) {
                try {
                    for (final String tagString : (List<String>) ruleEntry.get("tags")) {
                        final NamespacedKey tagKey = NamespacedKey.fromString(tagString);
                        if (tagKey != null)
                            tags.add(Bukkit.getTag(Tag.REGISTRY_BLOCKS, tagKey, Material.class));
                    }
                } catch (final Exception e) {
                    Logs.logWarning("Error parsing rule-entry in " + section.getName());
                    Logs.logWarning("Malformed \"tags\"-section");
                    Logs.debug(e);
                }
            }

            if (!materials.isEmpty())
                toolComponent.addRule(materials, speed, correctForDrops);
            for (final Tag<Material> tag : tags)
                toolComponent.addRule(tag, speed, correctForDrops);
        }

        item.setToolComponent(toolComponent);
    }

}
