package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.mechanics.provided.gameplay.furniture.FurnitureFactory;
import io.th0rgal.oraxen.items.ItemMigrator;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.VectorUtils;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FurnitureConfigMigration {

    private FurnitureConfigMigration() {}

    /** Migrate furniture settings that depend on the original template values before templates are loaded. */
    public static Set<ConfigurationSection> migrateBarriers(List<ConfigurationSection> items) {
        Set<ConfigurationSection> updated = new LinkedHashSet<>();
        Map<String, ConfigurationSection> templates = new HashMap<>();
        for (ConfigurationSection item : items) {
            if (ItemMigrator.migrateUppercaseSections(item)) updated.add(item);
            ConfigurationSection furniture = OraxenYaml.getConfigurationSection(item, "mechanics.furniture");
            if (!item.isBoolean("template") || furniture == null) continue;
            templates.put(item.getName(), furniture);
        }

        updated.addAll(migrateAppearances(items));

        for (ConfigurationSection item : items) {
            ConfigurationSection furniture = OraxenYaml.getConfigurationSection(item, "mechanics.furniture");
            if (furniture == null) continue;
            ConfigurationSection template = templates.get(item.getString("template"));
            if (migrateLegacyProperties(furniture, template == null ? null : template.getString("type")))
                updated.add(item);
        }

        // Keep template maps intact until every child's partial overrides have been resolved.
        templates.replaceAll((id, furniture) -> {
            ConfigurationSection snapshot = new MemoryConfiguration();
            OraxenYaml.copyConfigurationSection(furniture, snapshot);
            return snapshot;
        });

        for (ConfigurationSection item : items) {
            ConfigurationSection furniture = OraxenYaml.getConfigurationSection(item, "mechanics.furniture");
            if (furniture == null) continue;
            ConfigurationSection template = templates.get(item.getString("template"));
            ConfigurationSection effective = furniture;
            if (template != null) {
                effective = new MemoryConfiguration();
                OraxenYaml.copyConfigurationSection(template, effective);
                OraxenYaml.copyConfigurationSection(furniture, effective);
            }
            if (migrateVectors(furniture, effective)) updated.add(item);
            if (template != null ? migrateInheritedBarriers(furniture, template) : migrateBarriers(furniture))
                updated.add(item);
        }
        return updated;
    }

    private static boolean migrateInheritedBarriers(ConfigurationSection furniture, ConfigurationSection template) {
        ConfigurationSection effective = new MemoryConfiguration();
        for (String key : List.of("barrier", "barriers"))
            effective.set(key, furniture.contains(key) ? furniture.get(key) : template.get(key));
        boolean barriersUpdated = migrateBarriers(effective);
        boolean updated = barriersUpdated && (furniture.contains("barrier") || furniture.contains("barriers"));
        if (updated) {
            furniture.set("barriers", effective.get("barriers"));
            furniture.set("barrier", null);
        }
        updated |= migrateLight(furniture, effective);
        return updated;
    }

    public static boolean migrate(ConfigurationSection item) {
        return migrate(item, null);
    }

    public static boolean migrate(ConfigurationSection item, String inheritedType) {
        if (item == null) return false;
        ConfigurationSection furniture = OraxenYaml.getConfigurationSection(item, "mechanics.furniture");
        if (furniture == null) return false;

        boolean updated = false;
        updated |= migrateLegacyProperties(furniture, inheritedType);
        updated |= migrateVectors(furniture, furniture);
        updated |= migrateHitbox(furniture);
        updated |= migrateSeat(furniture);
        updated |= migrateBarriers(furniture);
        updated |= migrateLight(furniture);
        return updated;
    }

    /** Copy effective pack settings onto concrete items without changing template inheritance. */
    public static Set<ConfigurationSection> migrateAppearances(List<ConfigurationSection> items) {
        Map<String, ConfigurationSection> templates = new HashMap<>();
        for (ConfigurationSection item : items)
            if (item.isBoolean("template")) templates.put(item.getName(), item);

        Map<ConfigurationSection, ConfigurationSection> snapshots = new LinkedHashMap<>();
        for (ConfigurationSection item : items)
            snapshots.put(item, effectiveAppearanceConfig(item, templates, new LinkedHashSet<>()));

        Set<ConfigurationSection> updated = new LinkedHashSet<>();
        snapshots.forEach((item, effective) -> {
            // Adding an appearance to a template would also change children that must be skipped.
            if (item.isBoolean("template")) return;
            ConfigurationSection furniture = OraxenYaml.getConfigurationSection(effective, "mechanics.furniture");
            ConfigurationSection pack = OraxenYaml.getConfigurationSection(effective, "pack");
            // Existing appearances, including inherited and empty ones, are authoritative.
            // Furniture using another item must keep that item's appearance.
            if (furniture == null || pack == null || furniture.contains("appearance")
                    || !furniture.getString("item", "").isEmpty()) return;
            ConfigurationSection localFurniture = OraxenYaml.getConfigurationSection(item, "mechanics.furniture");
            if (localFurniture == null) localFurniture = item.createSection("mechanics.furniture");
            copyAppearanceSection(pack, localFurniture.createSection("appearance"));
            updated.add(item);
        });
        return updated;
    }

    private static ConfigurationSection effectiveAppearanceConfig(ConfigurationSection item,
            Map<String, ConfigurationSection> templates, Set<String> visiting) {
        ConfigurationSection effective = new MemoryConfiguration();
        if (visiting.add(item.getName())) {
            ConfigurationSection template = templates.get(item.getString("template"));
            if (template != null)
                copyAppearanceSection(effectiveAppearanceConfig(template, templates, visiting), effective);
            visiting.remove(item.getName());
        }
        copyAppearanceSection(item, effective);
        return effective;
    }

    private static void copyAppearanceSection(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            String targetKey = OraxenYaml.getActualKey(target, key);
            if (targetKey == null) targetKey = key;
            ConfigurationSection child = source.getConfigurationSection(key);
            if (child != null) {
                ConfigurationSection targetChild = target.getConfigurationSection(targetKey);
                if (targetChild == null) targetChild = target.createSection(targetKey);
                copyAppearanceSection(child, targetChild);
            }
            else target.set(targetKey, copyAppearanceValue(source.get(key)));
            OraxenYaml.invalidateKeyCache(target);
        }
    }

    private static Object copyAppearanceValue(Object value) {
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            for (Object entry : list) copy.add(copyAppearanceValue(entry));
            return copy;
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            map.forEach((key, entry) -> copy.put(key, copyAppearanceValue(entry)));
            return copy;
        }
        return value;
    }

    private static boolean migrateLegacyProperties(ConfigurationSection furniture, String inheritedType) {
        ConfigurationSection displayProperties = furniture.getConfigurationSection("display_entity_properties");
        ConfigurationSection armorStandProperties = furniture.getConfigurationSection("armor_stand_properties");
        if (displayProperties == null && armorStandProperties == null) return false;

        ConfigurationSection properties = furniture.getConfigurationSection("properties");
        if (properties == null) properties = furniture.createSection("properties");
        boolean armorStand = isArmorStand(furniture, inheritedType);
        // Preserve the section selected by the legacy parser, including missing-axis defaults.
        mergeMissingProperties(properties, armorStand && armorStandProperties != null
                ? armorStandProperties : displayProperties);
        furniture.set("display_entity_properties", null);
        furniture.set("armor_stand_properties", null);
        return true;
    }

    private static boolean isArmorStand(ConfigurationSection furniture, String inheritedType) {
        String defaultType = FurnitureFactory.defaultFurnitureType != null
                ? FurnitureFactory.defaultFurnitureType.name() : "DISPLAY_ENTITY";
        return furniture.getString("type", inheritedType != null ? inheritedType : defaultType).equals("ARMOR_STAND");
    }

    private static boolean migrateVectors(ConfigurationSection furniture, ConfigurationSection effective) {
        ConfigurationSection properties = furniture.getConfigurationSection("properties");
        ConfigurationSection effectiveProperties = OraxenYaml.getConfigurationSection(effective, "properties");
        boolean updated = migrateVector(properties, effectiveProperties, "scale", 1, false);
        updated |= migrateVector(properties, effectiveProperties, "translation", 0, false);
        updated |= migrateVector(properties, effectiveProperties, "offset", 0, false);

        ConfigurationSection text = furniture.getConfigurationSection("text_entity");
        ConfigurationSection effectiveText = OraxenYaml.getConfigurationSection(effective, "text_entity");
        updated |= migrateVector(text, effectiveText, "scale", 1, true);
        updated |= migrateVector(text, effectiveText, "offset", 0, true);

        List<?> texts = furniture.getList("text_entities");
        if (texts == null) return updated;
        List<Object> migrated = new ArrayList<>(texts);
        boolean listUpdated = false;
        for (int i = 0; i < texts.size(); i++) {
            if (!(texts.get(i) instanceof Map<?, ?> entry)) continue;
            String scale = compactVector(entry.get("scale"), 1, true);
            String offset = compactVector(entry.get("offset"), 0, true);
            if (scale == null && offset == null) continue;

            Map<Object, Object> copy = new LinkedHashMap<>(entry);
            if (scale != null) copy.put("scale", scale);
            if (offset != null) copy.put("offset", offset);
            migrated.set(i, copy);
            listUpdated = true;
        }
        if (listUpdated) furniture.set("text_entities", migrated);
        return updated || listUpdated;
    }

    private static boolean migrateVector(ConfigurationSection section, ConfigurationSection effective,
            String key, int fallback, boolean allowList) {
        if (section == null || !section.contains(key)) return false;
        String compact = compactVector(OraxenYaml.getIgnoreCase(effective, key), fallback, allowList);
        if (compact == null) return false;
        section.set(key, compact);
        return true;
    }

    private static String compactVector(Object value, int fallback, boolean allowList) {
        if (value instanceof ConfigurationSection section) value = section.getValues(false);
        if (value instanceof Map<?, ?> map)
            return vectorAxis(map.get("x"), fallback) + "," + vectorAxis(map.get("y"), fallback)
                    + "," + vectorAxis(map.get("z"), fallback);
        // Text displays also accepted three-element lists.
        if (allowList && value instanceof List<?> list && list.size() == 3) {
            String compact = list.get(0) + "," + list.get(1) + "," + list.get(2);
            if (VectorUtils.parseCoordinates(compact) != null) return compact;
        }
        return null;
    }

    private static String vectorAxis(Object value, int fallback) {
        return value instanceof Number number ? number.toString() : Integer.toString(fallback);
    }

    private static boolean migrateHitbox(ConfigurationSection furniture) {
        ConfigurationSection hitbox = furniture.getConfigurationSection("hitbox");
        if (hitbox == null) return false;

        double width = hitbox.getDouble("width", 1.0), height = hitbox.getDouble("height", 1.0);
        // A non-positive legacy hitbox meant "no hitbox".
        if (!furniture.contains("hitboxes"))
            furniture.set("hitboxes", width > 0 && height > 0 ? List.of("0,0,0 " + width + "," + height) : List.of());
        furniture.set("hitbox", null);
        return true;
    }

    private static boolean migrateSeat(ConfigurationSection furniture) {
        ConfigurationSection seat = furniture.getConfigurationSection("seat");
        if (seat == null) return false;

        if (!furniture.contains("seats")) {
            String entry = "0," + (seat.getDouble("height") - 1) + ",0";
            if (seat.contains("yaw")) entry += " " + seat.getDouble("yaw");
            furniture.set("seats", List.of(entry));
        }
        furniture.set("seat", null);
        return true;
    }

    private static boolean migrateBarriers(ConfigurationSection furniture) {
        boolean updated = furniture.contains("barrier");
        List<Object> barriers = new ArrayList<>();
        if (furniture.getBoolean("barrier", false)) barriers.add("0,0,0");
        for (Object barrier : furniture.getList("barriers", List.of())) {
            if (barrier instanceof Map<?, ?> location) {
                barriers.add(coordinate(location, "x") + "," + coordinate(location, "y") + "," + coordinate(location, "z"));
                updated = true;
            } else if ("origin".equals(barrier)) {
                barriers.add("0,0,0");
                updated = true;
            } else barriers.add(barrier);
        }
        if (!updated) return false;

        furniture.set("barriers", barriers);
        furniture.set("barrier", null);
        return true;
    }

    private static boolean migrateLight(ConfigurationSection furniture) {
        return migrateLight(furniture, furniture);
    }

    private static boolean migrateLight(ConfigurationSection furniture, ConfigurationSection effectiveBarriers) {
        if (!furniture.contains("light")) return false;

        if (!furniture.contains("lights"))
            furniture.set("lights", legacyLights(effectiveBarriers, furniture.getInt("light")));
        furniture.set("light", null);
        return true;
    }

    private static void mergeMissingProperties(ConfigurationSection target, ConfigurationSection source) {
        if (source == null) return;
        for (String key : source.getKeys(false)) {
            ConfigurationSection child = source.getConfigurationSection(key);
            if (child != null) {
                if (!target.contains(key)) target.createSection(key);
                ConfigurationSection targetChild = target.getConfigurationSection(key);
                if (targetChild != null) mergeMissingProperties(targetChild, child);
            } else if (!target.contains(key)) {
                target.set(key, source.get(key));
            }
        }
    }

    /** The legacy light lit the base block and every barrier. */
    private static List<String> legacyLights(ConfigurationSection furniture, int level) {
        Set<String> offsets = new LinkedHashSet<>();
        offsets.add("0,0,0");
        for (Object barrier : furniture.getList("barriers", List.of()))
            if (barrier instanceof String offset)
                offsets.add(offset.trim().replaceAll("\\s*,\\s*", ","));

        List<String> lights = new ArrayList<>();
        for (String offset : offsets)
            lights.add(offset + " " + level);
        return lights;
    }

    private static int coordinate(Map<?, ?> location, String axis) {
        return location.get(axis) instanceof Number number ? number.intValue() : 0;
    }
}
