package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.OraxenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SettingsMigrationTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void removesLegacyCategoriesWithoutWritingInMemoryMigrations() throws Exception {
        Path file = Files.writeString(temporaryDirectory.resolve("settings.yml"), """
                general: {auto-update: {settings: false}}
                inventory-menu:
                  layout:
                    weapons: {slot: 1}
                    custom: {slot: 2}
                """);
        YamlConfiguration settings = SettingsFiles.read(file.toFile());
        SettingsUpdater.migrateBeforeDefaults(settings);
        assertTrue(settings.contains("inventory.layout.weapons"));

        SettingsFiles.removeInventoryCategories(settings, file.toFile(), Set.of("weapons"));

        assertFalse(settings.contains("inventory.layout.weapons"));
        YamlConfiguration saved = SettingsFiles.read(file.toFile());
        assertFalse(saved.contains("inventory"));
        assertFalse(saved.contains("inventory-menu.layout.weapons"));
        assertEquals(2, saved.getInt("inventory-menu.layout.custom.slot"));
    }

    @Test
    void invertsMcmetaDisableFlagInBothDirections() {
        for (boolean disabled : List.of(false, true)) {
            YamlConfiguration settings = new YamlConfiguration();
            settings.set("Pack.generation.disable_mcmeta_generation", disabled);
            assertTrue(SettingsMigration.migrate(settings));
            assertEquals(!disabled, settings.getBoolean("pack.generation.mcmeta"));
            assertFalse(settings.contains("Pack", true));
        }
    }

    @Test
    void explicitNewLeavesWinWhilePartialSectionsMerge() {
        YamlConfiguration settings = new YamlConfiguration();
        settings.set("Plugin.language", "german");
        settings.set("general.language", "french");
        settings.set("Pack.generation.disable_mcmeta_generation", false);
        settings.set("pack.generation.mcmeta", false);
        settings.set("Pack.receive.loaded.actions.sound.volume", 0.25);
        settings.set("pack.receive.loaded.actions.sound.pitch", 1.75);
        settings.set("inventory-menu.layout.My_Custom_ID.icon", "old_icon");
        settings.set("inventory-menu.layout.My_Custom_ID.name", "Old name");
        settings.set("inventory.layout.My_Custom_ID.icon", "new_icon");
        settings.set("inventory.layout.other_ID.slot", 21);
        settings.set("Plugin.custom_extension.enabled", false);

        assertTrue(SettingsMigration.migrate(settings));

        assertEquals("french", settings.getString("general.language"));
        assertFalse(settings.getBoolean("pack.generation.mcmeta"));
        assertEquals(0.25, settings.getDouble("pack.receive.loaded.actions.sound.volume"));
        assertEquals(1.75, settings.getDouble("pack.receive.loaded.actions.sound.pitch"));
        assertEquals("new_icon", settings.getString("inventory.layout.My_Custom_ID.icon"));
        assertEquals("Old name", settings.getString("inventory.layout.My_Custom_ID.name"));
        assertEquals(21, settings.getInt("inventory.layout.other_ID.slot"));
        assertFalse(settings.getBoolean("Plugin.custom_extension.enabled"));
        assertTrue(settings.contains("Plugin.custom_extension.enabled", true));
        assertFalse(settings.contains("Plugin.language", true));
        assertFalse(settings.contains("Pack", true));
        assertFalse(settings.contains("inventory-menu", true));
    }

    @Test
    void copiesCommentsAndRetainsExplicitNewComments() throws Exception {
        YamlConfiguration settings = new YamlConfiguration();
        settings.set("Plugin.language", "german");
        settings.setComments("Plugin.language", List.of("Custom language"));
        settings.setInlineComments("Plugin.language", List.of("Keep this comment"));
        settings.set("Plugin.formatting.chat", false);
        settings.setComments("Plugin.formatting.chat", List.of("Old comment"));
        settings.set("formatting.chat", true);
        settings.setComments("formatting.chat", List.of("New comment"));

        String modelData = "pack.generation.model-data";
        settings.createSection(modelData);
        settings.setInlineComments(modelData, List.of("1.21.4+ only. Requires Pack.custom_model_data. Enable at most one option."));

        SettingsMigration.migrate(settings);
        var defaults = resource("/settings.yml");
        SettingsMigration.refreshBundledComments(settings, defaults);
        assertEquals(defaults.getInlineComments(modelData), settings.getInlineComments(modelData));
        assertFalse(settings.getInlineComments(modelData).isEmpty());
        assertEquals(List.of("Custom language"), settings.getComments("general.language"));
        assertEquals(List.of("Keep this comment"), settings.getInlineComments("general.language"));
        assertEquals(List.of("New comment"), settings.getComments("formatting.chat"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void renamedLayoutAndCustomValuesSurviveDefaultMerge(boolean emptyLayout) throws Exception {
        YamlConfiguration settings = new YamlConfiguration();
        settings.loadFromString("inventory-menu: {layout: {}}");
        settings.set("Plugin.language", "german");
        settings.set("Pack.generation.disable_mcmeta_generation", true);
        if (!emptyLayout) settings.set("inventory-menu.layout.custom_ID.icon", "custom_icon");

        assertTrue(SettingsUpdater.migrateBeforeDefaults(settings));

        mergeSettingsDefaults(settings, resource("/settings.yml"));
        YamlConfiguration reloaded = new YamlConfiguration();
        reloaded.loadFromString(settings.saveToString());
        assertFalse(reloaded.contains("inventory-menu", true));
        ConfigurationSection layout = reloaded.getConfigurationSection("inventory.layout");
        assertNotNull(layout);
        YamlConfiguration defaults = resource("/settings.yml");
        assertEquals("german", reloaded.getString("general.language"));
        assertFalse(reloaded.getBoolean("pack.generation.mcmeta"));
        assertEquals(6, reloaded.getInt("inventory.rows"));
        assertEquals(defaults.get("pack.upload.s3.presigned-url-expiry"),
                reloaded.get("pack.upload.s3.presigned-url-expiry"));
        assertEquals(emptyLayout ? Set.of() : Set.of("custom_ID"), layout.getKeys(false));
        if (!emptyLayout) assertEquals("custom_icon", layout.getString("custom_ID.icon"));
        assertFalse(SettingsUpdater.migrateBeforeDefaults(reloaded));
    }

    @Test
    void emptyRenamedSectionsPreserveCommentsAndExplicitNewValues() throws Exception {
        YamlConfiguration settings = new YamlConfiguration();
        settings.loadFromString("inventory-menu: {layout: {}}");
        settings.setComments("inventory-menu.layout", List.of("No categories"));

        assertTrue(SettingsMigration.migrate(settings));
        assertEquals(List.of("No categories"), settings.getComments("inventory.layout"));

        settings.createSection("inventory-menu.layout");
        settings.set("inventory.layout.custom.icon", "custom_icon");
        settings.setComments("inventory.layout", List.of("Current layout"));
        assertTrue(SettingsMigration.migrate(settings));
        assertEquals("custom_icon", settings.getString("inventory.layout.custom.icon"));
        assertEquals(List.of("Current layout"), settings.getComments("inventory.layout"));
        assertFalse(settings.contains("inventory-menu", true));
    }

    @Test
    void secondMigrationLeavesSerializedContentAndSavedFileBytesUnchanged() throws Exception {
        YamlConfiguration settings = resource("/configs/settings-1.220.1.yml");
        assertTrue(SettingsMigration.migrate(settings));
        Path file = temporaryDirectory.resolve("settings.yml");
        settings.save(file.toFile());
        byte[] firstBytes = Files.readAllBytes(file);
        YamlConfiguration reloaded = YamlConfiguration.loadConfiguration(file.toFile());
        String firstSerialized = reloaded.saveToString();

        boolean changed = SettingsMigration.migrate(reloaded);
        assertFalse(changed);
        assertEquals(firstSerialized, reloaded.saveToString());
        reloaded.save(file.toFile());
        assertArrayEquals(firstBytes, Files.readAllBytes(file));
    }

    @Test
    void migratesProtectionSettingsWithNewestPathPrecedence() {
        for (boolean intermediateFirst : List.of(false, true)) {
            YamlConfiguration settings = new YamlConfiguration();
            if (intermediateFirst) settings.set("pack.obfuscation.type", "SIMPLE");
            settings.set("Pack.generation.obfuscation.type", "FULL");
            settings.set("Pack.generation.obfuscation.custom-option", "preserved");
            if (!intermediateFirst) settings.set("pack.obfuscation.type", "SIMPLE");
            settings.setComments("pack.obfuscation.type", List.of("Intermediate choice"));

            assertTrue(SettingsMigration.migrate(settings));
            assertEquals("SIMPLE", settings.getString("pack.protection.obfuscation.type"));
            assertEquals("preserved", settings.getString("pack.protection.obfuscation.custom-option"));
            assertEquals(List.of("Intermediate choice"), settings.getComments("pack.protection.obfuscation.type"));
            assertFalse(settings.contains("Pack", true));
            assertFalse(settings.contains("pack.obfuscation", true));

            settings.set("Pack.generation.obfuscation.type", "FULL");
            settings.set("pack.obfuscation.type", "SIMPLE");
            settings.set("pack.protection.obfuscation.type", "NONE");
            settings.set("pack.protection.size-spoofing", true);
            assertTrue(SettingsMigration.migrate(settings));
            assertEquals("NONE", settings.getString("pack.protection.obfuscation.type"));
            assertTrue(settings.getBoolean("pack.protection.size-spoofing"));
            assertFalse(SettingsMigration.migrate(settings));
        }
    }

    @Test
    void migratesBothCoreShaderBooleanPathsInBothDirections() {
        for (String oldPath : List.of(
                "Pack.import.remove_core_shaders_from_imported_packs",
                "pack.import.exclude.core-shaders")) {
            for (boolean enabled : List.of(false, true)) {
                YamlConfiguration settings = new YamlConfiguration();
                settings.set(oldPath, enabled);

                assertTrue(SettingsMigration.migrate(settings));
                assertEquals(enabled
                                ? List.of("**/assets/minecraft/shaders/core/**")
                                : List.of(),
                        settings.getList("pack.import.exclude"));
                assertFalse(settings.contains("Pack.import.remove_core_shaders_from_imported_packs", true));
                assertFalse(settings.contains("pack.import.exclude.core-shaders", true));
                String migrated = settings.saveToString();
                assertFalse(SettingsMigration.migrate(settings));
                assertEquals(migrated, settings.saveToString());
            }
        }
    }

    @Test
    void intermediateCoreShaderBooleanWinsConflicts() {
        for (boolean intermediateValue : List.of(false, true)) {
            YamlConfiguration settings = new YamlConfiguration();
            settings.set("Pack.import.remove_core_shaders_from_imported_packs", !intermediateValue);
            settings.set("pack.import.exclude.core-shaders", intermediateValue);

            assertTrue(SettingsMigration.migrate(settings));
            assertEquals(intermediateValue
                            ? List.of("**/assets/minecraft/shaders/core/**")
                            : List.of(),
                    settings.getList("pack.import.exclude"));
            assertFalse(settings.contains("Pack.import.remove_core_shaders_from_imported_packs", true));
            assertFalse(settings.contains("pack.import.exclude.core-shaders", true));
        }
    }

    @Test
    void explicitExclusionListsWinAndRemainUnchanged() {
        for (List<String> exclusions : List.<List<String>>of(
                List.of("custom/**/*.psd", "**/assets/minecraft/shaders/core/**"), List.of())) {
            YamlConfiguration settings = new YamlConfiguration();
            settings.set("pack.import.exclude", exclusions);
            settings.set("Pack.import.remove_core_shaders_from_imported_packs", true);

            assertTrue(SettingsMigration.migrate(settings));
            assertEquals(exclusions, settings.getList("pack.import.exclude"));
            assertFalse(settings.contains("Pack.import.remove_core_shaders_from_imported_packs", true));
            String migrated = settings.saveToString();
            assertFalse(SettingsMigration.migrate(settings));
            assertEquals(migrated, settings.saveToString());
        }
    }

    @Test
    void migratedExclusionsSurviveDefaultInsertionAndDefaultsFillOnlyMissingChoice() throws Exception {
        YamlConfiguration defaults = resource("/settings.yml");
        List<?> defaultExclusions = defaults.getList("pack.import.exclude");
        assertNotNull(defaultExclusions);
        assertFalse(defaultExclusions.isEmpty());

        // No old choice means the new defaults are inserted.
        YamlConfiguration defaultedSettings = new YamlConfiguration();
        assertFalse(SettingsMigration.migrate(defaultedSettings));
        mergeSettingsDefaults(defaultedSettings, defaults);
        assertEquals(defaultExclusions, defaultedSettings.getList("pack.import.exclude"));

        for (boolean enabled : List.of(false, true)) {
            YamlConfiguration settings = new YamlConfiguration();
            settings.set("Pack.import.remove_core_shaders_from_imported_packs", enabled);
            assertTrue(SettingsMigration.migrate(settings));
            List<?> expected = enabled
                    ? List.of("**/assets/minecraft/shaders/core/**")
                    : List.of();
            mergeSettingsDefaults(settings, defaults);
            assertEquals(expected, settings.getList("pack.import.exclude"));

            String withDefaults = settings.saveToString();
            YamlConfiguration reloaded = new YamlConfiguration();
            reloaded.loadFromString(withDefaults);
            String reloadedSerialized = reloaded.saveToString();
            assertFalse(SettingsMigration.migrate(reloaded));
            assertEquals(reloadedSerialized, reloaded.saveToString());
        }
    }

    private static void mergeSettingsDefaults(YamlConfiguration settings, YamlConfiguration defaults)
            throws Exception {
        OraxenPlugin plugin = mock(OraxenPlugin.class);
        when(plugin.getResource(anyString())).thenAnswer(invocation ->
                SettingsMigrationTest.class.getResourceAsStream("/" + invocation.getArgument(0)));
        ConfigsManager manager = new ConfigsManager(plugin);
        when(plugin.getConfigsManager()).thenReturn(manager);
        var updateDefaults = ConfigsManager.class.getDeclaredMethod("updateDefaultKeys",
                String.class, YamlConfiguration.class, YamlConfiguration.class);
        updateDefaults.setAccessible(true);
        try (var bukkit = mockStatic(Bukkit.class);
             var plugins = mockStatic(OraxenPlugin.class)) {
            plugins.when(OraxenPlugin::get).thenReturn(plugin);
            updateDefaults.invoke(manager, "settings.yml", settings, defaults);
        }
    }

    @Test
    void protectionDefaultsDisableSizeSpoofingAndObfuscation() throws Exception {
        YamlConfiguration defaults = resource("/settings.yml");
        assertEquals(false, defaults.get(Settings.PACK_SIZE_SPOOFING.getPath()));
        assertEquals("NONE", defaults.get(Settings.PACK_OBFUSCATION_TYPE.getPath()));
        assertFalse(defaults.contains("pack.obfuscation", true));
    }

    @Test
    void flattensUpdaterSwitchesAndKeepsCustomOptions() throws Exception {
        var defaults = resource("/settings.yml");
        assertEquals(true, defaults.get(Settings.UPDATE_ITEMS.getPath()));
        assertEquals(true, defaults.get(Settings.UPDATE_FURNITURE.getPath()));
        assertEquals(true, defaults.get(Settings.UPDATE_FURNITURE_ON_LOAD.getPath()));
        assertEquals(true, defaults.get(Settings.UPDATE_FURNITURE_ON_RELOAD.getPath()));

        var settings = new YamlConfiguration();
        settings.loadFromString("""
                updater:
                  items:
                    enabled: false # Keep disabled
                    override-item-lore: true
                  furniture: {update-furniture: true, update-on-load: false, update-on-reload: false}
                ItemUpdater: {update_items: true, update_items_on_reload: false}
                FurnitureUpdater: {update_on_load: true, update_on_reload: true}
                """);
        assertTrue(SettingsUpdater.migrateBeforeDefaults(settings));
        assertEquals(false, settings.get("updater.items"));
        assertEquals(List.of("Keep disabled"), settings.getInlineComments("updater.items"));
        assertEquals(true, settings.get("updater.furniture"));
        assertEquals(true, settings.get(Settings.OVERRIDE_ITEM_LORE.getPath()));
        assertEquals(false, settings.get(Settings.UPDATE_ITEMS_ON_RELOAD.getPath()));
        assertEquals(false, settings.get(Settings.UPDATE_FURNITURE_ON_LOAD.getPath()));
        assertEquals(false, settings.get(Settings.UPDATE_FURNITURE_ON_RELOAD.getPath()));
        assertFalse(SettingsUpdater.migrateBeforeDefaults(settings));

        var historical = new YamlConfiguration();
        historical.loadFromString("""
                FurnitureUpdater:
                  update_furniture: true
                  update_on_load: false
                  update_on_reload: false
                """);
        assertTrue(SettingsUpdater.migrateBeforeDefaults(historical));
        assertEquals(true, historical.get(Settings.UPDATE_FURNITURE.getPath()));
        assertEquals(false, historical.get(Settings.UPDATE_FURNITURE_ON_LOAD.getPath()));
        assertEquals(false, historical.get(Settings.UPDATE_FURNITURE_ON_RELOAD.getPath()));
        assertFalse(SettingsUpdater.migrateBeforeDefaults(historical));
    }

    @Test
    void movesOldSettingsAndPreservesOverridesAcrossRestarts() throws Exception {
        YamlConfiguration settings = new YamlConfiguration();
        settings.loadFromString("""
                general:
                  introduction: {console-sent: true}
                  formatting: {chat: false}
                formatting: {chat: true}
                configuration: {defaults: {assets: false}}
                custom-armor: {type: TRIMS, auto-select-type: true}
                utils:
                  armor-equip-event-bypass: []
                  display: {bow: '{"gui":{"scale":[1,1,1]}}'}
                updater: {items: {update-items: false}, furniture: {update-furniture: true}}
                pack:
                  generation: {location: custom.zip}
                  dispatch: {delay: -1, layer: proxy}
                  receive:
                    denied: {actions: {commands: {player: [retry]}}}
                inventory: {rows: 4, slots: 18, layout: {my_items: {slot: 2}}}
                """);
        SettingsUpdater.migrateBeforeDefaults(settings);
        SettingsFiles.migrateIntroductionMarker(settings, temporaryDirectory.toFile());
        assertTrue(Files.exists(temporaryDirectory.resolve(".introduction-sent")));
        assertFalse(settings.contains("general.introduction.console-sent"));
        assertTrue(settings.getBoolean("formatting.chat"));
        assertEquals(false, settings.get("general.defaults.assets"));
        assertEquals("TRIMS", settings.getString("custom-armor.type"));
        assertEquals(List.of(), settings.get("custom-armor.equip-event-bypass"));
        assertEquals("{\"gui\":{\"scale\":[1,1,1]}}", settings.getString("pack.generation.display.bow"));
        assertEquals(false, settings.get("updater.items"));
        assertEquals(true, settings.get("updater.furniture"));
        assertEquals("custom.zip", settings.getString("pack.output.location"));
        assertEquals("0s", settings.getString("pack.dispatch.delay"));
        assertFalse(settings.contains("pack.dispatch.layer"));
        assertEquals(List.of("retry"), settings.getStringList("pack.receive.denied.actions.commands.player"));
        assertEquals(4, settings.getInt("inventory.rows"));
        assertEquals(18, settings.getInt("inventory.slots"));
        assertEquals(2, settings.getInt("inventory.layout.my_items.slot"));
        assertFalse(SettingsUpdater.migrateBeforeDefaults(settings));
    }

    @Test
    void readsLegacySettingsWithoutWritingWhenAutoUpdateIsOff() throws Exception {
        YamlConfiguration settings = resource("/configs/settings-1.220.1.yml");
        settings.set("general.auto-update.settings", false);
        SettingsUpdater.migrateBeforeDefaults(settings);
        SettingsFiles.migrateIntroductionMarker(settings, temporaryDirectory.toFile());
        assertEquals("<gold>Custom inventory", settings.getString("inventory.title"));
        assertEquals(36, settings.getInt("inventory.slots"));
        assertFalse(Files.exists(temporaryDirectory.resolve(".introduction-sent")));
    }

    @Test
    void dropsDefaultFiveRowSlotsLimitDuringMigration() {
        YamlConfiguration settings = new YamlConfiguration();
        settings.set("inventory.rows", 6);
        settings.set("inventory.slots", 45);
        assertTrue(SettingsUpdater.migrateBeforeDefaults(settings));
        assertFalse(settings.contains("inventory.slots"));
    }

    @Test
    void migratesScoreboardHideFlagsWithNewestPrecedence() {
        YamlConfiguration settings = new YamlConfiguration();
        settings.set("Misc.hide_scoreboard_numbers", false);
        settings.set("utils.hide.scoreboard.numbers", false);
        settings.set("scoreboard.numbers", true);
        settings.set("Misc.hide_scoreboard_background", true);
        settings.set("utils.hide.scoreboard.background", false);

        assertTrue(SettingsMigration.migrate(settings));
        assertTrue(settings.getBoolean("scoreboard.hide-numbers"));
        assertFalse(settings.getBoolean("scoreboard.hide-background"));
        assertFalse(settings.contains("scoreboard.numbers", true));
        assertFalse(settings.contains("scoreboard.background", true));
        assertFalse(settings.contains("utils", true));
        assertFalse(settings.contains("Misc", true));

        settings.set("scoreboard.numbers", false);
        settings.set("utils.hide.scoreboard.background", true);
        assertTrue(SettingsMigration.migrate(settings));
        assertTrue(settings.getBoolean("scoreboard.hide-numbers"));
        assertFalse(settings.getBoolean("scoreboard.hide-background"));
        assertFalse(SettingsMigration.migrate(settings));
    }

    @Test
    void refreshesStaleLegacyCommentsWhilePreservingCustomComments() throws Exception {
        YamlConfiguration settings = resource("/configs/settings-1.220.1.yml");
        settings.setInlineComments("Plugin.language", List.of("Custom language note"));
        YamlConfiguration defaults = resource("/settings.yml");

        SettingsMigration.migrate(settings);
        SettingsMigration.refreshBundledComments(settings, defaults);

        assertEquals("AUTO", settings.getString("custom-armor.type"));
        assertEquals(defaults.getInlineComments("custom-armor.type"), settings.getInlineComments("custom-armor.type"));
        assertEquals(defaults.getInlineComments("pack.output.compression"), settings.getInlineComments("pack.output.compression"));
        assertEquals(defaults.getInlineComments("updater.furniture-options.update-on-reload"),
                settings.getInlineComments("updater.furniture-options.update-on-reload"));
        assertEquals(List.of(), settings.getComments("scoreboard.hide-background"));
        assertEquals(defaults.getInlineComments("scoreboard.hide-background"),
                settings.getInlineComments("scoreboard.hide-background"));
        assertEquals(List.of(), settings.getComments("pack.generation.model-data.ids"));
        assertEquals(List.of(), settings.getComments("pack.generation.model-data.float"));
        assertEquals(defaults.getInlineComments("pack.generation.model-data.ids"),
                settings.getInlineComments("pack.generation.model-data.ids"));
        assertEquals(defaults.getInlineComments("pack.generation.model-data.float"),
                settings.getInlineComments("pack.generation.model-data.float"));
        assertEquals(List.of("Custom language note"), settings.getInlineComments("general.language"));
    }

    @Test
    void dropsBundledBypassOnlyAtLegacyPaths() throws Exception {
        String path = "custom-armor.equip-event-bypass";
        var bundled = resource("/settings-legacy-defaults.yml").getStringList(path);
        var settings = new YamlConfiguration();
        settings.set("utils.armor-equip-event-bypass", bundled);
        SettingsUpdater.migrateBeforeDefaults(settings);
        assertFalse(settings.contains(path));

        settings.set(path, bundled);
        SettingsUpdater.migrateBeforeDefaults(settings);
        assertEquals(bundled, settings.get(path));
    }

    private static YamlConfiguration resource(String path) throws Exception {
        try (var input = Objects.requireNonNull(SettingsMigrationTest.class.getResourceAsStream(path));
             var reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

}
