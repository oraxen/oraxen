package io.th0rgal.oraxen.configs;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Migrates settings only. Item and mechanic configurations must never pass through this migration. */
public final class SettingsMigration {
    private static final String CORE_SHADER_MIGRATION_PATH = "Pack.import.remove_core_shaders_from_imported_packs";
    private static final String INTERMEDIATE_CORE_SHADER_PATH = "pack.import.exclude.core-shaders";
    private static final String EXCLUDE_PATH = "pack.import.exclude";
    private static final String CORE_SHADER_GLOB = "**/assets/minecraft/shaders/core/**";
    private static final Map<String, String> PATHS = loadPaths();

    private static final YamlConfiguration LEGACY_DEFAULTS = loadLegacyDefaults();

    private static YamlConfiguration loadLegacyDefaults() {
        try (var input = Objects.requireNonNull(SettingsMigration.class.getResourceAsStream("/settings-legacy-defaults.yml"));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (java.io.IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private SettingsMigration() {
    }

    private static Map<String, String> loadPaths() {
        Map<String, String> paths = new LinkedHashMap<>();
        try (var input = Objects.requireNonNull(SettingsMigration.class.getResourceAsStream("/settings-migration.tsv"));
             var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            for (String line : reader.lines().filter(line -> !line.startsWith("#")).toList()) {
                String[] parts = line.split("\t", 2);
                paths.put(parts[0], parts[1]);
            }
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
        return paths;
    }

    static String newPath(String oldPath) {
        for (var entry : PATHS.entrySet()) {
            if (oldPath.equals(entry.getKey()) || oldPath.startsWith(entry.getKey() + "."))
                return entry.getValue() + oldPath.substring(entry.getKey().length());
        }
        return oldPath;
    }

    /** Explicit new values win conflicts. Defaults must not have been inserted yet. */
    public static boolean migrate(YamlConfiguration settings) {
        String before = settings.saveToString();
        String bypass = "custom-armor.equip-event-bypass";
        boolean explicitBypass = settings.contains(bypass, true);
        migrateCoreShaderExclusion(settings);
        flattenUpdater(settings, "updater.items", "update-items", "updater.item-options");
        flattenUpdater(settings, "updater.furniture", "update-furniture", "updater.furniture-options");
        // Newer legacy paths win over older ones when multiple shapes coexist.
        List<String> oldPaths = new java.util.ArrayList<>(settings.getKeys(true));
        oldPaths.sort(java.util.Comparator.comparingInt(SettingsMigration::migrationPrecedence));
        for (String oldPath : oldPaths) {
            Object value = settings.get(oldPath);
            if (value instanceof ConfigurationSection section && !section.getKeys(false).isEmpty()) continue;
            String newPath = newPath(oldPath);
            if (newPath.equals(oldPath)) continue;
            if (isChildOfList(settings, oldPath) || isChildOfList(settings, newPath)) continue;
            if (!settings.contains(newPath, true)) {
                boolean inverted = oldPath.equals("Pack.generation.disable_mcmeta_generation");
                if (inverted) value = !settings.getBoolean(oldPath);
                if (value instanceof ConfigurationSection)
                    settings.createSection(newPath);
                else
                    settings.set(newPath, value);
                settings.setComments(newPath, inverted
                        ? List.of("Generate pack.mcmeta and overlays. Disable to use your own file.")
                        : settings.getComments(oldPath));
                settings.setInlineComments(newPath, inverted ? List.of() : settings.getInlineComments(oldPath));
            }
            settings.set(oldPath, null);
        }
        if (!explicitBypass && LEGACY_DEFAULTS.getList(bypass).equals(settings.get(bypass)))
            removeLegacyKey(settings, bypass);
        removeBundledExamples(settings);
        settings.set("pack.dispatch.layer", null);
        if (settings.get("pack.dispatch.delay") instanceof Number delay && delay.doubleValue() == -1)
            settings.set("pack.dispatch.delay", "0s");

        // The old default filled five rows. Derive it from the row count on future edits.
        ConfigurationSection inventory = settings.getConfigurationSection("inventory");
        if (inventory != null && inventory.getInt("slots") == 45 && inventory.getInt("rows", 6) == 6)
            inventory.set("slots", null);

        if (settings.contains("custom-armor.auto-select-type", true)) {
            if (settings.getBoolean("custom-armor.auto-select-type")) {
                if ("COMPONENT".equalsIgnoreCase(settings.getString("custom-armor.type")))
                    settings.set("custom-armor.type", "AUTO");
            } else if (!settings.contains("custom-armor.type", true)) {
                settings.set("custom-armor.type", "COMPONENT");
            }
            settings.set("custom-armor.auto-select-type", null);
        }

        // Remove empty renamed containers without removing unrelated custom settings.
        List<String> keys = new java.util.ArrayList<>(settings.getKeys(true));
        java.util.Collections.reverse(keys);
        for (String path : keys) {
            ConfigurationSection section = settings.getConfigurationSection(path);
            if (section != null && section.getKeys(false).isEmpty()
                    && (!newPath(path).equals(path) || List.of("Plugin", "ConfigsTools", "Misc", "Pack", "utils", "configuration")
                    .stream().anyMatch(root -> path.equals(root) || path.startsWith(root + "."))))
                settings.set(path, null);
        }
        return !before.equals(settings.saveToString());
    }

    private static final Map<String, List<String>> LEGACY_INLINE_COMMENTS = Map.of(
            "custom-armor.type", List.of("Valid types are COMPONENT, TRIMS and NONE"),
            "pack.output.compression", List.of("see Deflater.class"),
            "updater.furniture-options.update-on-reload", List.of("If furniture should be updated on /oraxen reload items/all"),
            "pack.generation.model-data", List.of("1.21.4+ only. Requires Pack.custom_model_data. With both enabled, IDs take priority and floats provide the fallback.")
    );

    private static final Map<String, List<String>> LEGACY_BLOCK_COMMENTS = Map.of(
            "scoreboard.hide-background", List.of(
                    "This will hide the background of scoreboards (1.21.6 through 1.21.7 only)"),
            "pack.generation.model-data.ids", List.of(
                    "MODEL_DATA_IDS (default: false)",
                    "Uses custom_model_data.strings[0] = \"oraxen:<item_id>\"",
                    "Generates assets/minecraft/items/<material>.json using minecraft:select.",
                    "Only applies to items that explicitly set Pack.custom_model_data.",
                    "Good for plugins that read custom_model_data but want stable string identifiers.",
                    "Cannot be combined with model_data_float (they write to the same file)."),
            "pack.generation.model-data.float", List.of(
                    "MODEL_DATA_FLOAT (default: false)",
                    "Uses custom_model_data.floats[0] = <Pack.custom_model_data as float>",
                    "Generates assets/minecraft/items/<material>.json using minecraft:range_dispatch.",
                    "Only applies to items that explicitly set Pack.custom_model_data.",
                    "Also sets integer CustomModelData on items for plugin compatibility.",
                    "Cannot be combined with model_data_ids (they write to the same file).")
    );

    private static int migrationPrecedence(String path) {
        if (path.equals("scoreboard.numbers") || path.equals("scoreboard.background")) return 0;
        if (!path.isEmpty() && Character.isUpperCase(path.charAt(0))) return 2;
        return 1;
    }

    static void refreshBundledComments(YamlConfiguration config, YamlConfiguration defaults) {
        for (String path : LEGACY_DEFAULTS.getKeys(true)) {
            List<String> previous = LEGACY_DEFAULTS.getInlineComments(path);
            if (!previous.isEmpty() && previous.equals(config.getInlineComments(path)))
                config.setInlineComments(path, defaults.getInlineComments(path));
        }
        for (var entry : LEGACY_INLINE_COMMENTS.entrySet()) {
            String path = entry.getKey();
            if (entry.getValue().equals(config.getInlineComments(path)))
                config.setInlineComments(path, defaults.getInlineComments(path));
        }
        for (var entry : LEGACY_BLOCK_COMMENTS.entrySet()) {
            String path = entry.getKey();
            if (nonBlankLines(config.getComments(path)).equals(entry.getValue())) {
                config.setComments(path, defaults.getComments(path));
                if (config.getInlineComments(path).isEmpty())
                    config.setInlineComments(path, defaults.getInlineComments(path));
            }
        }
    }

    private static List<String> nonBlankLines(List<String> comments) {
        return comments.stream().filter(line -> line != null && !line.isBlank()).toList();
    }

    private static void removeBundledExamples(YamlConfiguration settings) {
        for (String name : List.of("bow", "crossbow", "shield")) {
            String path = "pack.generation.display." + name;
            if (settings.get(path) instanceof String value && ModelDisplays.isDefault(name, value))
                removeLegacyKey(settings, path);
        }

        // Compare whole sections so a customized message or command list stays intact.
        for (String status : LEGACY_DEFAULTS.getConfigurationSection("pack.receive").getKeys(false)) {
            for (String kind : List.of("commands", "message")) {
                String path = "pack.receive." + status + ".actions." + kind;
                ConfigurationSection bundled = LEGACY_DEFAULTS.getConfigurationSection(path);
                ConfigurationSection current = settings.getConfigurationSection(path);
                if (bundled != null && current != null && bundled.getValues(false).equals(current.getValues(false)))
                    removeLegacyKey(settings, path);
            }
        }
    }

    private static void flattenUpdater(YamlConfiguration settings, String path, String legacyKey, String options) {
        ConfigurationSection section = settings.getConfigurationSection(path);
        if (section == null) return;

        // Move sibling options before replacing the entire section with its switch.
        for (String key : section.getKeys(true)) {
            if (key.equals("enabled") || key.equals(legacyKey)) continue;
            String target = options + "." + key;
            if (settings.contains(target, true)) continue;
            if (section.isConfigurationSection(key)) settings.createSection(target);
            else settings.set(target, section.get(key));
            settings.setComments(target, section.getComments(key));
            settings.setInlineComments(target, section.getInlineComments(key));
        }

        String key = section.isBoolean("enabled") ? "enabled" : legacyKey;
        Boolean enabled = section.isBoolean(key) ? section.getBoolean(key) : null;
        settings.set(path, enabled);
        if (enabled != null) {
            if (!section.getComments(key).isEmpty()) settings.setComments(path, section.getComments(key));
            if (!section.getInlineComments(key).isEmpty()) settings.setInlineComments(path, section.getInlineComments(key));
        }
    }

    private static void migrateCoreShaderExclusion(YamlConfiguration settings) {
        Object explicitExclusions = settings.get(EXCLUDE_PATH);
        if (explicitExclusions instanceof List<?>) {
            // A list is the new format, including an explicitly empty list. Do not replace it.
            removeLegacyKey(settings, CORE_SHADER_MIGRATION_PATH);
            return;
        }

        Boolean intermediate = booleanValue(settings, INTERMEDIATE_CORE_SHADER_PATH);
        Boolean legacy = booleanValue(settings, CORE_SHADER_MIGRATION_PATH);
        Boolean selected = intermediate != null ? intermediate : legacy;
        if (selected == null || !canReplaceExclusions(settings, intermediate != null)) return;

        String sourcePath = intermediate != null ? INTERMEDIATE_CORE_SHADER_PATH : CORE_SHADER_MIGRATION_PATH;
        List<String> comments = settings.getComments(sourcePath);
        List<String> inlineComments = settings.getInlineComments(sourcePath);

        // Remove both spellings before writing the list. The current boolean lives below the
        // destination path, so its now-empty section must be cleared first.
        removeLegacyKey(settings, INTERMEDIATE_CORE_SHADER_PATH);
        removeLegacyKey(settings, CORE_SHADER_MIGRATION_PATH);
        settings.set(EXCLUDE_PATH, selected ? List.of(CORE_SHADER_GLOB) : List.of());
        settings.setComments(EXCLUDE_PATH, comments);
        settings.setInlineComments(EXCLUDE_PATH, inlineComments);
    }

    private static Boolean booleanValue(YamlConfiguration settings, String path) {
        Object value = settings.get(path);
        return value instanceof Boolean enabled ? enabled : null;
    }

    private static boolean canReplaceExclusions(YamlConfiguration settings, boolean hasIntermediateBoolean) {
        Object exclusions = settings.get(EXCLUDE_PATH);
        if (exclusions == null) return true;
        if (!(exclusions instanceof ConfigurationSection section)) return false;
        if (section.getKeys(false).isEmpty()) return true;
        return hasIntermediateBoolean && section.getKeys(false).equals(java.util.Set.of("core-shaders"));
    }

    private static void removeLegacyKey(YamlConfiguration settings, String path) {
        if (!settings.contains(path, true) || isChildOfList(settings, path)) return;
        settings.set(path, null);

        String parentPath = path;
        int separator;
        while ((separator = parentPath.lastIndexOf('.')) > 0) {
            parentPath = parentPath.substring(0, separator);
            ConfigurationSection parent = settings.getConfigurationSection(parentPath);
            if (parent == null || !parent.getKeys(false).isEmpty()) break;
            settings.set(parentPath, null);
        }
    }

    private static boolean isChildOfList(YamlConfiguration settings, String path) {
        int separator = path.indexOf('.');
        while (separator >= 0) {
            String parentPath = path.substring(0, separator);
            if (settings.get(parentPath) instanceof List<?>) return true;
            separator = path.indexOf('.', separator + 1);
        }
        return false;
    }
}
