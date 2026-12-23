package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.glyphs.AnimatedGlyph;
import io.th0rgal.oraxen.glyphs.Glyph;
import io.th0rgal.oraxen.glyphs.GlyphGrid;
import io.th0rgal.oraxen.glyphs.ReferenceGlyph;
import io.th0rgal.oraxen.items.ItemBuilder;
import io.th0rgal.oraxen.items.ItemLoader;
import io.th0rgal.oraxen.items.ItemMigrator;
import io.th0rgal.oraxen.items.ItemTemplate;
import io.th0rgal.oraxen.items.ItemValidator;
import io.th0rgal.oraxen.items.ModelData;
import io.th0rgal.oraxen.mechanics.provided.gameplay.block.VariationRegistry;
import io.th0rgal.oraxen.pack.generation.DuplicationHandler;
import io.th0rgal.oraxen.sounds.SoundConfigMigration;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.OraxenYaml;
import io.th0rgal.oraxen.utils.Utils;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.apache.commons.io.FileUtils;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ConfigsManager {

    /**
     * Static cache for grid glyph unicodes to preserve across reloads when
     * DISABLE_AUTOMATIC_GLYPH_CODE is true. This prevents grid glyphs from
     * getting different character assignments on each plugin reload.
     */
    private static final Map<String, List<String>> GRID_GLYPH_UNICODE_CACHE = new ConcurrentHashMap<>();

    /**
     * Clears the grid glyph unicode cache. Use this to force regeneration of
     * grid glyph unicodes. Note: This is typically not needed as the cache
     * automatically resets on server restart.
     */
    public static void clearGridGlyphCache() {
        GRID_GLYPH_UNICODE_CACHE.clear();
    }

    private final JavaPlugin plugin;
    private final YamlConfiguration defaultMechanics;
    private final YamlConfiguration defaultSettings;
    private final String defaultSettingsYaml;
    private final YamlConfiguration defaultFont;
    private final YamlConfiguration defaultSound;
    private final YamlConfiguration defaultPaintings;
    private final YamlConfiguration defaultLanguage;
    private final YamlConfiguration defaultHud;
    private YamlConfiguration mechanics;
    private YamlConfiguration settings;
    private YamlConfiguration font;
    private YamlConfiguration sound;
    private YamlConfiguration paintings;
    private YamlConfiguration language;
    private YamlConfiguration hud;
    private File itemsFolder;
    private File glyphsFolder;
    private File schematicsFolder;

    public ConfigsManager(JavaPlugin plugin) {
        this.plugin = plugin;
        defaultMechanics = extractDefault("mechanics.yml");
        defaultSettingsYaml = extractDefaultYaml("settings.yml");
        defaultSettings = OraxenYaml.loadConfiguration(new StringReader(defaultSettingsYaml));
        defaultFont = extractDefault("font.yml");
        defaultSound = extractDefault("sounds.yml");
        defaultPaintings = extractDefault("paintings.yml");
        defaultLanguage = extractDefault("languages/english.yml");
        defaultHud = extractDefault("hud.yml");
    }

    public YamlConfiguration getMechanics() {
        return mechanics != null ? mechanics : defaultMechanics;
    }

    public YamlConfiguration getSettings() {
        return settings != null ? settings : defaultSettings;
    }

    public File getSettingsFile() {
        return new File(plugin.getDataFolder(), "settings.yml");
    }

    public YamlConfiguration getLanguage() {
        return language != null ? language : defaultLanguage;
    }

    public YamlConfiguration getFont() {
        return font != null ? font : defaultFont;
    }

    public YamlConfiguration getHud() {
        return hud != null ? hud : defaultHud;
    }

    public YamlConfiguration getSound() {
        return sound != null ? sound : defaultSound;
    }

    public YamlConfiguration getPaintings() {
        return paintings != null ? paintings : defaultPaintings;
    }

    public File getSchematicsFolder() {
        return schematicsFolder;
    }

    private YamlConfiguration extractDefault(String source) {
        return OraxenYaml.loadConfiguration(new StringReader(extractDefaultYaml(source)));
    }

    private String extractDefaultYaml(String source) {
        try (InputStream inputStream = plugin.getResource(source)) {
            if (inputStream == null) {
                Logs.logError("Failed to extract default file: " + source);
                return "";
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Logs.logError("Failed to extract default file: " + source);
            Logs.debug(e);
            return "";
        }
    }

    public void validatesConfig() {
        ResourcesManager tempManager = new ResourcesManager(OraxenPlugin.get());
        migrateRemovedTextEffectsConfig();
        mechanics = validate(tempManager, "mechanics.yml", defaultMechanics);
        migrateLegacyBlockMechanics();
        settings = validate(tempManager, "settings.yml", defaultSettings);
        Settings.invalidateCache();
        font = validate(tempManager, "font.yml", defaultFont);
        hud = validate(tempManager, "hud.yml", defaultHud);
        migrateLegacySoundFile();
        sound = validate(tempManager, "sounds.yml", defaultSound);
        migrateSoundConfigIfNeeded();
        paintings = validate(tempManager, "paintings.yml", defaultPaintings);
        File languagesFolder = new File(plugin.getDataFolder(), "languages");
        languagesFolder.mkdir();
        migrateLegacyDiscordInvite(languagesFolder);
        String languageFile = "languages/" + settings.getString(Settings.PLUGIN_LANGUAGE.getPath()) + ".yml";
        if (!new File(plugin.getDataFolder(), languageFile).exists()
                && plugin.getClass().getClassLoader().getResource(languageFile) == null) {
            Logs.logWarning("Language file " + languageFile + " does not exist, using languages/english.yml instead.");
            languageFile = "languages/english.yml";
        }
        language = validate(tempManager, languageFile, defaultLanguage);

        // check itemsFolder
        itemsFolder = new File(plugin.getDataFolder(), "items");
        if (!itemsFolder.exists()) {
            itemsFolder.mkdirs();
            if (Settings.GENERATE_DEFAULT_CONFIGS.toBool())
                tempManager.extractConfigsInFolder("items", "yml");
        }

        // check glyphsFolder
        glyphsFolder = new File(plugin.getDataFolder(), "glyphs");
        if (!glyphsFolder.exists()) {
            glyphsFolder.mkdirs();
            if (Settings.GENERATE_DEFAULT_CONFIGS.toBool())
                tempManager.extractConfigsInFolder("glyphs", "yml");
            else
                tempManager.extractConfiguration("glyphs/interface.yml");
        }

        // check schematicsFolder
        schematicsFolder = new File(plugin.getDataFolder(), "schematics");
        if (!schematicsFolder.exists()) {
            schematicsFolder.mkdirs();
            if (Settings.GENERATE_DEFAULT_CONFIGS.toBool())
                tempManager.extractConfigsInFolder("schematics", "schem");
        }

    }

    /**
     * Replaces the outdated Discord invite in existing language files. Config validation only
     * fills in missing keys, so servers that generated their language files before the invite
     * changed kept pointing users at the dead link. Runs on every start but only rewrites files
     * that still contain the old invite, making it a one-time migration per file.
     */
    private void migrateLegacyDiscordInvite(File languagesFolder) {
        File[] languageFiles = languagesFolder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (languageFiles == null) return;
        for (File languageFile : languageFiles) {
            try {
                String content = java.nio.file.Files.readString(languageFile.toPath());
                if (!content.contains(LEGACY_DISCORD_INVITE)) continue;
                java.nio.file.Files.writeString(languageFile.toPath(),
                        content.replace(LEGACY_DISCORD_INVITE, CURRENT_DISCORD_INVITE));
                Logs.logSuccess("Updated outdated Discord invite in languages/" + languageFile.getName());
            } catch (IOException e) {
                Logs.logError("Failed to update Discord invite in languages/" + languageFile.getName());
                Logs.debug(e);
            }
        }
    }

    private void migrateRemovedTextEffectsConfig() {
        File textEffectsFile = new File(plugin.getDataFolder(), "text_effects.yml");
        MigrationBackups.moveToMigrated(plugin.getDataFolder(), textEffectsFile);
    }

    private void migrateLegacyBlockMechanics() {
        File mechanicsFile = new File(plugin.getDataFolder(), "mechanics.yml");
        if (!LegacyBlockMechanicMigration.migrate(mechanics))
            return;

        try {
            MigrationBackups.moveToMigrated(plugin.getDataFolder(), mechanicsFile);
            mechanics.save(mechanicsFile);
            Logs.logSuccess("Migrated legacy block mechanics to the unified block mechanic");
        } catch (IOException e) {
            Logs.logError("Failed to save migrated mechanics.yml");
            Logs.debug(e);
        }
    }

    private void migrateLegacySoundFile() {
        File soundsFile = new File(plugin.getDataFolder(), "sounds.yml");
        File legacySoundFile = new File(plugin.getDataFolder(), "sound.yml");
        if (!legacySoundFile.exists())
            return;

        YamlConfiguration legacyConfiguration = OraxenYaml.loadConfiguration(legacySoundFile);
        SoundConfigMigration.migrateToNewFormat(legacyConfiguration);

        boolean soundsFileAlreadyExists = soundsFile.exists();
        YamlConfiguration soundsConfiguration = soundsFileAlreadyExists
                ? OraxenYaml.loadConfiguration(soundsFile)
                : legacyConfiguration;
        boolean changed = !soundsFileAlreadyExists
                || SoundConfigMigration.mergeSounds(soundsConfiguration, legacyConfiguration);

        try {
            if (changed || !soundsFileAlreadyExists)
                soundsConfiguration.save(soundsFile);
            Logs.logSuccess(soundsFileAlreadyExists
                    ? "Merged sound.yml into sounds.yml"
                    : "Migrated sound.yml to sounds.yml");
            MigrationBackups.moveToMigrated(plugin.getDataFolder(), legacySoundFile);
        } catch (IOException e) {
            Logs.logError("Failed to migrate sound.yml to sounds.yml");
            Logs.debug(e);
        }
    }

    private void migrateSoundConfigIfNeeded() {
        File soundsFile = new File(plugin.getDataFolder(), "sounds.yml");
        if (sound == null || !SoundConfigMigration.migrateToNewFormat(sound))
            return;

        try {
            sound.save(soundsFile);
            Logs.logSuccess("Migrated sounds.yml to the new sound list format");
        } catch (IOException e) {
            Logs.logError("Failed to save migrated sounds.yml");
            Logs.debug(e);
        }
    }

    private YamlConfiguration validate(ResourcesManager resourcesManager, String configName,
            YamlConfiguration defaultConfiguration) {
        File configurationFile = resourcesManager.extractConfiguration(configName);
        return validateLoadedFile(configurationFile, configName, defaultConfiguration, Logs::logError);
    }

    YamlConfiguration validateLoadedFile(File configurationFile, String configName,
            YamlConfiguration defaultConfiguration, Consumer<String> errorLogger) {
        YamlConfiguration configuration = tryLoadYaml(configurationFile, errorLogger);
        if (configuration == null) {
            errorLogger.accept("Preserving invalid YAML file " + configurationFile.getName()
                    + " on disk; using bundled defaults in memory until the syntax error is fixed.");
            return copyFallbackConfiguration(configName, defaultConfiguration);
        }

        boolean updated = configName.equals("settings.yml") && SettingsUpdater.migrateBeforeDefaults(configuration);
        boolean miningConfigMigrated = configName.equals("mechanics.yml")
                && MiningConfigMigration.migrateFactory(configuration);
        updated |= miningConfigMigrated;
        updated |= updateDefaultKeys(configName, configuration, defaultConfiguration);
        updated |= removeObsoleteKeys(configuration);

        if (updated)
            try {
                if (miningConfigMigrated)
                    MigrationBackups.moveToMigrated(plugin.getDataFolder(), configurationFile);
                configuration.save(configurationFile);
            } catch (IOException e) {
                errorLogger.accept("Failed to save updated configuration file: " + configurationFile.getName());
                Logs.debug(e);
            }
        return configuration;
    }

    static @Nullable YamlConfiguration tryLoadYaml(File file, Consumer<String> errorLogger) {
        YamlConfiguration config = new YamlConfiguration();
        config.options().parseComments(true);
        try {
            config.load(file);
            return config;
        } catch (InvalidConfigurationException e) {
            errorLogger.accept("Error loading YAML configuration file " + file.getName() + ": " + e.getMessage());
            return null;
        } catch (IOException e) {
            errorLogger.accept("Failed to read YAML configuration file " + file.getName() + ": " + e.getMessage());
            return null;
        }
    }

    static YamlConfiguration copyFallbackConfiguration(String configName, YamlConfiguration defaultConfiguration) {
        YamlConfiguration copy = new YamlConfiguration();
        copy.options().parseComments(true);
        try {
            copy.loadFromString(defaultConfiguration.saveToString());
        } catch (InvalidConfigurationException ignored) {
            // Default configuration was already serialized by YamlConfiguration.
        }
        if (configName.equals("settings.yml")) {
            // Prevent first-run IntroductionGuide persistence from overwriting an invalid settings.yml on disk.
            copy.set(Settings.INTRODUCTION_CONSOLE_SENT.getPath(), true);
        }
        return copy;
    }

    private boolean updateDefaultKeys(String configName, YamlConfiguration configuration,
            YamlConfiguration defaultConfiguration) {
        boolean updated = false;
        for (String key : defaultConfiguration.getKeys(true)) {
            if (!skippedYamlKeys.stream().filter(key::startsWith).toList().isEmpty())
                continue;
            Object currentValue = configuration.get(key);
            if (currentValue == null) {
                updated = true;
                Message.UPDATING_CONFIG.log(AdventureUtils.tagResolver("option", key));
                if (configName.equals("settings.yml"))
                    YamlCommentCopier.setWithComments(configuration, defaultConfiguration, key, defaultSettingsYaml);
                else
                    configuration.set(key, defaultConfiguration.get(key));
                continue;
            }
            updated |= migrateLanguagePlaceholders(configName, configuration, defaultConfiguration, key, currentValue);
        }
        return updated;
    }

    // Migrate language values that lost a required placeholder in older installs.
    private boolean migrateLanguagePlaceholders(String configName, YamlConfiguration configuration,
            YamlConfiguration defaultConfiguration, String key, Object currentValue) {
        if (!configName.startsWith("languages/")
                || !(currentValue instanceof String currentString)
                || !(defaultConfiguration.get(key) instanceof String defaultString))
            return false;
        for (String placeholder : REQUIRED_LANG_PLACEHOLDERS.getOrDefault(key, List.of())) {
            if (defaultString.contains(placeholder) && !currentString.contains(placeholder)) {
                Message.UPDATING_CONFIG.log(AdventureUtils.tagResolver("option", key));
                configuration.set(key, defaultString);
                return true;
            }
        }
        return false;
    }

    private boolean removeObsoleteKeys(YamlConfiguration configuration) {
        boolean updated = false;
        for (String key : removedYamlKeys)
            if (configuration.contains(key)) {
                updated = true;
                Message.REMOVING_CONFIG.log(AdventureUtils.tagResolver("option", key));
                configuration.set(key, null);
            }
        return updated;
    }

    // Skip optional keys and subkeys
    private final List<String> skippedYamlKeys = List.of(
            "inventory.layout",
            "utils.armor-equip-event-bypass");

    private final List<String> removedYamlKeys = List.of(
            "armorpotioneffects",
            "ConfigsTools.error_item.injectID");

    // Keys in user language files that must be re-migrated if they're missing a
    // placeholder that the bundled default provides. Without this, servers
    // upgrading would keep the old reload string and the placeholder would render as nothing.
    private static final Map<String, List<String>> REQUIRED_LANG_PLACEHOLDERS = Map.of(
            "general.reload", List.of("<reloaded>")
    );

    // The expired Discord invite that shipped in the introduction guide of older language files
    // and its current replacement. Used by migrateLegacyDiscordInvite.
    private static final String LEGACY_DISCORD_INVITE = "discord.gg/9EehAG54aU";
    private static final String CURRENT_DISCORD_INVITE = "discord.gg/N7AJFJTgBS";

    /**
     * Holds parsing state for glyph configuration processing.
     */
    private static class GlyphParseContext {
        final Map<String, Character> charPerGlyph = new HashMap<>();
        final Set<Integer> usedCodepoints = new HashSet<>();
        final List<String> invalidAscentGlyphs = new ArrayList<>();
    }

    /**
     * Result of parsing all glyph configuration files.
     * Contains regular glyphs, reference glyphs, and animated glyphs.
     */
    public record GlyphParseOutput(
            List<Glyph> glyphs,
            List<ReferenceGlyph> referenceGlyphs,
            List<AnimatedGlyph> animatedGlyphs) {
        public GlyphParseOutput() {
            this(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        }
    }

    /**
     * Parses all glyph configs including regular, reference, and animated glyphs.
     *
     * @return GlyphParseOutput containing all parsed glyphs
     */
    public GlyphParseOutput parseAllGlyphConfigs() {
        checkShiftsYmlDeprecation();

        // Reset animated glyph codepoint counter BEFORE parsing any glyphs.
        // This ensures codepoints start fresh on each reload, preventing
        // counter overflow from accumulating across reloads.
        AnimatedGlyph.resetCodepointCounter();

        List<File> glyphFiles = getGlyphFiles();
        GlyphParseOutput output = new GlyphParseOutput();
        GlyphParseContext ctx = new GlyphParseContext();

        collectExistingCodepoints(glyphFiles, ctx);
        parseAllGlyphFiles(glyphFiles, output, ctx);
        logInvalidGlyphAscents(ctx);

        return output;
    }

    /**
     * Checks if shifts.yml exists and logs deprecation warning.
     */
    private void checkShiftsYmlDeprecation() {
        File shiftsFile = new File(glyphsFolder, "shifts.yml");
        if (shiftsFile.exists()) {
            Logs.logWarning(
                    "shifts.yml is deprecated. Shift functionality is now built-in using the space font provider.");
            Logs.logWarning("The <shift:N> tag will continue to work. You may safely delete shifts.yml.");
        }
    }

    /**
     * Parses all glyph types from files.
     */
    private void parseAllGlyphFiles(List<File> glyphFiles, GlyphParseOutput output, GlyphParseContext ctx) {
        for (File file : glyphFiles) {
            // Skip shifts.yml as it's now deprecated
            if (file.getName().equals("shifts.yml")) {
                continue;
            }

            YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
            GlyphFileParseResult result = parseAllGlyphsFromFile(file, configuration, output, ctx);
            saveConfigIfChanged(file, configuration, result.fileChanged, result.forceSave);
        }
    }

    /**
     * Parses all glyph types from a single file.
     */
    private GlyphFileParseResult parseAllGlyphsFromFile(File file, YamlConfiguration configuration, GlyphParseOutput output,
            GlyphParseContext ctx) {
        boolean fileChanged = false;
        boolean forceSave = false;

        for (String key : configuration.getKeys(false)) {
            ConfigurationSection glyphSection = configuration.getConfigurationSection(key);
            if (glyphSection == null)
                continue;

            // Check for reference glyph
            if (ReferenceGlyph.isReferenceGlyph(glyphSection)) {
                try {
                    ReferenceGlyph refGlyph = new ReferenceGlyph(key, glyphSection);
                    output.referenceGlyphs.add(refGlyph);
                } catch (IllegalArgumentException e) {
                    Logs.logError("Failed to parse reference glyph '" + key + "': " + e.getMessage());
                }
                continue;
            }

            // Check for animated glyph
            if (AnimatedGlyph.isAnimatedGlyph(glyphSection)) {
                try {
                    AnimatedGlyph animGlyph = new AnimatedGlyph(key, glyphSection);
                    collectInvalidGlyphAscent(animGlyph.getName(), animGlyph.getAscent(), animGlyph.getHeight(), file, ctx);
                    output.animatedGlyphs.add(animGlyph);
                } catch (IllegalArgumentException e) {
                    Logs.logError("Failed to parse animated glyph '" + key + "': " + e.getMessage());
                }
                continue;
            }

            // Regular glyph
            GlyphParseResult result = createGlyph(key, glyphSection, ctx);
            collectInvalidGlyphAscent(result.glyph, file, ctx);
            result.glyph.verifyGlyph(output.glyphs);
            output.glyphs.add(result.glyph);

            if (result.fileChanged)
                fileChanged = true;
            if (result.forceSave)
                forceSave = true;
        }

        return new GlyphFileParseResult(fileChanged, forceSave);
    }

    public Collection<Glyph> parseGlyphConfigs() {
        List<File> glyphFiles = getGlyphFiles();
        List<Glyph> output = new ArrayList<>();
        GlyphParseContext ctx = new GlyphParseContext();

        collectExistingCodepoints(glyphFiles, ctx);
        parseGlyphFiles(glyphFiles, output, ctx);
        logInvalidGlyphAscents(ctx);

        return output;
    }

    private void collectInvalidGlyphAscent(Glyph glyph, File file, GlyphParseContext ctx) {
        if (glyph.isBitMap()) {
            collectInvalidGlyphAscent(glyph.getName(), glyph.getAscent(), glyph.getHeight(),
                    "font.yml (bitmaps." + glyph.getBitmapId() + ")", ctx);
        } else {
            collectInvalidGlyphAscent(glyph.getName(), glyph.getAscent(), glyph.getHeight(), file, ctx);
        }
    }

    private void collectInvalidGlyphAscent(String name, int ascent, int height, File file, GlyphParseContext ctx) {
        String path = "glyphs/" + glyphsFolder.toPath().relativize(file.toPath()).toString().replace('\\', '/');
        collectInvalidGlyphAscent(name, ascent, height, path, ctx);
    }

    private void collectInvalidGlyphAscent(String name, int ascent, int height, String path, GlyphParseContext ctx) {
        if (ascent <= height)
            return;

        MiniMessage miniMessage = MiniMessage.miniMessage();
        ctx.invalidAscentGlyphs.add("- <#529ced>" + miniMessage.escapeTags(name)
                + "</#529ced> in <#529ced>" + miniMessage.escapeTags(path) + "</#529ced>");
    }

    private void logInvalidGlyphAscents(GlyphParseContext ctx) {
        if (ctx.invalidAscentGlyphs.isEmpty())
            return;

        Logs.logError("One or more glyphs have an ascent greater than their height, which breaks rendering for all glyphs.");
        Logs.logWarning("To fix this, adjust the following glyphs so that their ascent is less than or equal to their height.");
        for (String glyph : ctx.invalidAscentGlyphs) {
            Logs.logWarning(glyph);
        }
    }

    /**
     * First pass: collects all existing codepoints from glyph files.
     */
    private void collectExistingCodepoints(List<File> glyphFiles, GlyphParseContext ctx) {
        for (File file : glyphFiles) {
            YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
            for (String key : configuration.getKeys(false)) {
                ConfigurationSection glyphSection = configuration.getConfigurationSection(key);
                if (glyphSection == null)
                    continue;
                collectCodepointsFromSection(key, glyphSection, ctx);
            }
        }
    }

    /**
     * Collects codepoints from a single glyph section.
     * Also handles legacy 'code' field migration during collection.
     */
    private void collectCodepointsFromSection(String key, ConfigurationSection section, GlyphParseContext ctx) {
        List<String> unicodeRows = getDefinedUnicodeRows(section);
        if (unicodeRows != null) {
            for (String row : unicodeRows) {
                for (char c : row.toCharArray()) {
                    ctx.usedCodepoints.add((int) c);
                }
            }
            if (!unicodeRows.isEmpty() && !unicodeRows.get(0).isEmpty()) {
                ctx.charPerGlyph.put(key, unicodeRows.get(0).charAt(0));
            }
            return;
        }

        // Check for legacy 'code' field first (integer codepoint)
        // This ensures correct character is used before glyph creation
        if (section.contains("code") && section.isInt("code")) {
            char character = (char) section.getInt("code");
            ctx.charPerGlyph.put(key, character);
            ctx.usedCodepoints.add((int) character);
            return;
        }

        String characterString = section.getString("char", "");
        if (!characterString.isBlank()) {
            char character = characterString.charAt(0);
            ctx.charPerGlyph.put(key, character);
            ctx.usedCodepoints.add((int) character);
        }
    }

    /**
     * Second pass: creates glyphs from all glyph files.
     */
    private void parseGlyphFiles(List<File> glyphFiles, List<Glyph> output, GlyphParseContext ctx) {
        for (File file : glyphFiles) {
            YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
            GlyphFileParseResult result = parseGlyphsFromFile(file, configuration, output, ctx);
            saveConfigIfChanged(file, configuration, result.fileChanged, result.forceSave);
        }
    }

    /**
     * Parses all glyphs from a single configuration file.
     *
     * @return file modification and save policy state
     */
    private GlyphFileParseResult parseGlyphsFromFile(File file, YamlConfiguration configuration, List<Glyph> output,
            GlyphParseContext ctx) {
        boolean fileChanged = false;
        boolean forceSave = false;

        for (String key : configuration.getKeys(false)) {
            ConfigurationSection glyphSection = configuration.getConfigurationSection(key);
            if (glyphSection == null)
                continue;

            GlyphParseResult result = createGlyph(key, glyphSection, ctx);
            collectInvalidGlyphAscent(result.glyph, file, ctx);
            result.glyph.verifyGlyph(output);
            output.add(result.glyph);

            if (result.fileChanged)
                fileChanged = true;
            if (result.forceSave)
                forceSave = true;
        }

        return new GlyphFileParseResult(fileChanged, forceSave);
    }

    /**
     * Result of creating a single glyph.
     */
    private record GlyphFileParseResult(boolean fileChanged, boolean forceSave) {
    }

    private record GlyphParseResult(Glyph glyph, boolean fileChanged, boolean forceSave) {
    }

    /**
     * Creates a glyph from a configuration section.
     */
    private GlyphParseResult createGlyph(String key, ConfigurationSection section, GlyphParseContext ctx) {
        GlyphGrid grid = GlyphGrid.fromGlyphConfig(section);
        List<String> configuredUnicodes = getDefinedUnicodeRows(section);

        if (configuredUnicodes != null) {
            return createConfiguredGlyph(key, section, configuredUnicodes);
        } else if (grid.isMultiCell()) {
            return createGridGlyph(key, section, grid, ctx);
        } else {
            return createSingleCharGlyph(key, section, ctx);
        }
    }

    private GlyphParseResult createConfiguredGlyph(String key, ConfigurationSection section,
            List<String> unicodeRows) {
        boolean fileChanged = migrateLegacyUnicodeKeys(section, unicodeRows);
        GlyphGrid effectiveGrid = GlyphGrid.fromUnicodeRows(unicodeRows);

        Glyph glyph = new Glyph(key, section, unicodeRows, effectiveGrid);
        glyph.setFileChanged(fileChanged);
        return new GlyphParseResult(glyph, fileChanged, fileChanged);
    }

    private GlyphParseResult createGridGlyph(String key, ConfigurationSection section, GlyphGrid grid,
            GlyphParseContext ctx) {
        List<String> unicodeRows;
        boolean fileChanged = false;

        // Check if we have cached unicodes from a previous load (for
        // DISABLE_AUTOMATIC_GLYPH_CODE support)
        List<String> cachedRows = GRID_GLYPH_UNICODE_CACHE.get(key);
        if (cachedRows != null && isValidForGrid(cachedRows, grid)) {
            // Reuse cached unicodes to preserve character assignments across reloads
            unicodeRows = cachedRows;
            // Mark these codepoints as used to prevent conflicts with other glyphs
            for (String row : unicodeRows) {
                for (char c : row.toCharArray()) {
                    ctx.usedCodepoints.add((int) c);
                }
            }
        } else {
            // Generate new unicodes
            unicodeRows = generateGridUnicodes(grid, ctx.usedCodepoints);

            if (Settings.DISABLE_AUTOMATIC_GLYPH_CODE.toBool()) {
                // Cache for future reloads within this server session
                GRID_GLYPH_UNICODE_CACHE.put(key, unicodeRows);
                Logs.logWarning("Grid glyph '" + key + "' has no 'char' list defined but " +
                        Settings.DISABLE_AUTOMATIC_GLYPH_CODE.getPath() + " is enabled.");
                Logs.logWarning(
                        "Characters will be preserved within this server session, but will change on server restart.");
                Logs.logWarning("To ensure consistent characters across restarts, either disable " +
                        Settings.DISABLE_AUTOMATIC_GLYPH_CODE.getPath() +
                        " or manually add a 'char' list to this glyph's configuration.", true);
            } else {
                setConfiguredUnicodeRows(section, unicodeRows);
                fileChanged = true;
            }
        }

        Glyph glyph = new Glyph(key, section, unicodeRows, grid);
        glyph.setFileChanged(fileChanged);
        return new GlyphParseResult(glyph, fileChanged, false);
    }

    /**
     * Validates that cached unicode rows match the expected grid dimensions.
     * If the grid size changed in config, cached unicodes are invalid.
     *
     * @param rows The cached unicode rows
     * @param grid The current grid configuration
     * @return true if the cached rows match the grid dimensions
     */
    private boolean isValidForGrid(List<String> rows, GlyphGrid grid) {
        if (rows.size() != grid.rows())
            return false;
        for (String row : rows) {
            if (row.length() != grid.columns())
                return false;
        }
        return true;
    }

    private GlyphParseResult createSingleCharGlyph(String key, ConfigurationSection section, GlyphParseContext ctx) {
        boolean hadLegacyCode = section.contains("code");
        char character = ctx.charPerGlyph.getOrDefault(key, Character.MIN_VALUE);
        if (character == Character.MIN_VALUE) {
            character = findNextCodepoint(ctx.usedCodepoints, 42000);
            ctx.charPerGlyph.put(key, character);
            ctx.usedCodepoints.add((int) character);
        }
        Glyph glyph = new Glyph(key, section, character);
        return new GlyphParseResult(glyph, glyph.isFileChanged(), hadLegacyCode);
    }

    private void saveConfigIfChanged(File file, YamlConfiguration configuration, boolean fileChanged, boolean forceSave) {
        if (fileChanged && (forceSave || !Settings.DISABLE_AUTOMATIC_GLYPH_CODE.toBool())) {
            try {
                configuration.save(file);
            } catch (IOException e) {
                Logs.logWarning("Failed to save updated glyph file: " + file.getName());
                Logs.debug(e);
            }
        }
    }

    /**
     * Generates unicode characters for a grid-based glyph.
     *
     * @param grid           The grid configuration
     * @param usedCodepoints Set of already used codepoints (will be modified)
     * @return List of strings, one per row, each containing columns characters
     */
    private List<String> generateGridUnicodes(GlyphGrid grid, Set<Integer> usedCodepoints) {
        List<String> rows = new ArrayList<>();

        for (int row = 0; row < grid.rows(); row++) {
            StringBuilder rowBuilder = new StringBuilder();
            for (int col = 0; col < grid.columns(); col++) {
                char nextChar = findNextCodepoint(usedCodepoints, 42000);
                usedCodepoints.add((int) nextChar);
                rowBuilder.append(nextChar);
            }
            rows.add(rowBuilder.toString());
        }

        return rows;
    }

    @Nullable
    private List<String> getDefinedUnicodeRows(ConfigurationSection section) {
        List<String> unicodeRows = null;

        if (section.isList("char")) {
            unicodeRows = sanitizeUnicodeRows(section.getStringList("char"));
        } else if (section.isString("char")) {
            String unicode = section.getString("char", "");
            if (!unicode.isBlank()) {
                unicodeRows = List.of(unicode);
            }
        }

        if (unicodeRows != null && !unicodeRows.isEmpty()) {
            return unicodeRows;
        }

        if (section.isList("chars")) {
            unicodeRows = sanitizeUnicodeRows(section.getStringList("chars"));
        } else if (section.isString("chars")) {
            String unicode = section.getString("chars", "");
            if (!unicode.isBlank()) {
                unicodeRows = List.of(unicode);
            }
        }

        return unicodeRows == null || unicodeRows.isEmpty() ? null : unicodeRows;
    }

    private List<String> sanitizeUnicodeRows(List<String> unicodeRows) {
        return unicodeRows.stream()
                .filter(Objects::nonNull)
                .filter(row -> !row.isBlank())
                .toList();
    }

    private boolean migrateLegacyUnicodeKeys(ConfigurationSection section, List<String> unicodeRows) {
        boolean fileChanged = false;

        if (!section.contains("char")) {
            setConfiguredUnicodeRows(section, unicodeRows);
            fileChanged = true;
        }

        if (section.contains("chars")) {
            section.set("chars", null);
            fileChanged = true;
        }

        return fileChanged;
    }

    private void setConfiguredUnicodeRows(ConfigurationSection section, List<String> unicodeRows) {
        if (unicodeRows.isEmpty()) return;
        boolean multiBitmap = unicodeRows.size() > 1 || unicodeRows.stream().anyMatch(row -> row.length() > 1);
        section.set("char", multiBitmap ? unicodeRows : unicodeRows.get(0));
    }

    /**
     * Finds the next unused codepoint starting from a minimum value.
     *
     * @param usedCodepoints Set of already used codepoints
     * @param min            Minimum codepoint value to start searching from
     * @return The next available character
     */
    private char findNextCodepoint(Set<Integer> usedCodepoints, int min) {
        while (usedCodepoints.contains(min))
            min++;
        return (char) min;
    }

    // ItemLoader also reads item files, whose existing key spelling must stay compatible.
    static ConfigurationSection fallbackItemConfig(ConfigurationSection fallback) {
        YamlConfiguration copy = new YamlConfiguration();
        ConfigurationSection item = copy.createSection(fallback.getName());
        for (var entry : fallback.getValues(true).entrySet()) {
            if (entry.getValue() instanceof ConfigurationSection) item.createSection(entry.getKey());
            else item.set(entry.getKey(), entry.getValue());
        }
        for (var entry : Map.of("exclude-from-inventory", "excludeFromInventory",
                "inject-id", "injectId").entrySet()) {
            if (fallback.contains(entry.getKey())) {
                item.set(entry.getValue(), fallback.get(entry.getKey()));
                item.set(entry.getKey(), null);
            }
        }
        return item;
    }

    static void persistFallbackItemConfig(ConfigurationSection fallback, ConfigurationSection item) {
        for (String key : new ArrayList<>(fallback.getKeys(false))) fallback.set(key, null);
        for (var entry : item.getValues(true).entrySet()) {
            if (entry.getValue() instanceof ConfigurationSection) {
                fallback.createSection(entry.getKey());
                continue;
            }
            String key = switch (entry.getKey()) {
                case "excludeFromInventory" -> "exclude-from-inventory";
                case "injectId" -> "inject-id";
                default -> entry.getKey();
            };
            fallback.set(key, entry.getValue());
        }
    }

    public Map<File, Map<String, ItemBuilder>> parseItemConfig() {
        Map<File, Map<String, ItemBuilder>> parseMap = new LinkedHashMap<>();
        ConfigurationSection fallback = Settings.ERROR_ITEM.toConfigSection();
        ConfigurationSection itemConfig = fallbackItemConfig(fallback);
        ItemLoader errorLoader = new ItemLoader(itemConfig);
        ItemValidator.Result errorResult = errorLoader.load();
        if (errorResult.configUpdated() && tryLoadYaml(getSettingsFile(), Logs::logError) != null) {
            persistFallbackItemConfig(fallback, itemConfig);
            Settings.invalidateCache();
            try {
                getSettings().save(getSettingsFile());
            } catch (IOException e) {
                Logs.debug(e);
            }
        }
        ItemBuilder errorItem = errorResult.item();
        for (File file : getItemFiles())
            parseMap.put(file, parseItemConfig(file, errorItem));
        return parseMap;
    }

    public void assignAllUsedModelDatas() {
        migrateFurnitureConfigs();
        Map<Material, Map<Integer, String>> assignedModelDatas = new HashMap<>();
        for (File file : getItemFiles())
            assignUsedModelData(file, assignedModelDatas);
    }

    private void migrateFurnitureConfigs() {
        Map<File, YamlConfiguration> configurations = new LinkedHashMap<>();
        List<ConfigurationSection> items = new ArrayList<>();
        for (File file : getItemFiles()) {
            if (file == null || !file.exists()) continue;
            YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
            configurations.put(file, configuration);
            for (String key : configuration.getKeys(false)) {
                ConfigurationSection item = configuration.getConfigurationSection(key);
                if (item != null) items.add(item);
            }
        }
        Set<ConfigurationSection> updated = FurnitureConfigMigration.migrateBarriers(items);
        for (Map.Entry<File, YamlConfiguration> entry : configurations.entrySet())
            if (updated.stream().anyMatch(item -> item.getRoot() == entry.getValue()))
                saveUpdatedItemConfig(entry.getKey(), entry.getValue(), true);
    }

    private void assignUsedModelData(File file, Map<Material, Map<Integer, String>> assignedModelDatas) {
        if (!file.exists()) return;
        YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
        boolean fileChanged = false;
        boolean migrationBackupRequired = false;
        for (String key : configuration.getKeys(false)) {
            ConfigurationSection itemSection = configuration.getConfigurationSection(key);
            if (itemSection == null) continue;
            ItemMigrator migrator = new ItemMigrator(itemSection);
            fileChanged |= migrator.configUpdated();
            migrationBackupRequired |= migrator.blockConfigMigrated();
            VariationRegistry.preReserveFromItemSection(itemSection);
            fileChanged |= assignItemModelData(file, key, itemSection, assignedModelDatas);
        }
        if (!fileChanged) return;
        try {
            if (migrationBackupRequired)
                MigrationBackups.moveToMigrated(plugin.getDataFolder(), file);
            configuration.save(file);
        } catch (IOException e) {
            Logs.logWarning("Failed to save updated item file: " + file.getName());
            Logs.debug(e);
        }
    }

    private boolean assignItemModelData(File file, String key, ConfigurationSection itemSection,
            Map<Material, Map<Integer, String>> assignedModelDatas) {
        ConfigurationSection packSection = itemSection.getConfigurationSection("pack");
        Material material = OraxenYaml.getMaterial(itemSection.getString("material", ""));
        if (packSection == null || material == null) return false;
        int modelData = packSection.getInt("custom_model_data", -1);
        String model = getItemModelFromConfigurationSection(packSection);
        if (modelData == -1) return false;
        Map<Integer, String> materialModels = assignedModelDatas.get(material);
        if (materialModels != null && materialModels.containsKey(modelData)) {
            if (materialModels.get(modelData).equals(model)) return false;
            return handleConflictingModelData(file, key, packSection, material, modelData);
        }
        assignedModelDatas.computeIfAbsent(material, k -> new HashMap<>()).put(modelData, model);
        ModelData.DATAS.computeIfAbsent(material, k -> new HashMap<>()).put(key, modelData);
        return false;
    }

    private boolean handleConflictingModelData(File file, String key, ConfigurationSection packSection,
            Material material, int modelData) {
        Logs.logError("CustomModelData " + modelData
                + " is already assigned to another item with this material but different model");
        if (file.getAbsolutePath().equals(DuplicationHandler.getDuplicateItemFile(material).getAbsolutePath())
                && Settings.RETAIN_CUSTOM_MODEL_DATA.toBool()) {
            Logs.logWarning("Due to " + Settings.RETAIN_CUSTOM_MODEL_DATA.getPath() + " being enabled,");
            Logs.logWarning("the model data will not removed from " + file.getName() + ": " + key + ".");
            Logs.logWarning("There will still be a conflict which you need to solve yourself.");
            Logs.logWarning(
                    "Either reset the CustomModelData of this item, or change the CustomModelData of the conflicting item.",
                    true);
            return false;
        }
        Logs.logWarning("Removing custom model data from " + file.getName() + ": " + key, true);
        packSection.set("custom_model_data", null);
        return true;
    }

    public void parseAllItemTemplates() {
        List<ConfigurationSection> templates = new ArrayList<>();
        for (File file : getItemFiles()) {
            if (file == null || !file.exists())
                continue;
            YamlConfiguration configuration = OraxenYaml.loadConfiguration(file);
            boolean configUpdated = false;
            boolean blockConfigMigrated = false;
            for (String key : configuration.getKeys(false)) {
                ConfigurationSection itemSection = configuration.getConfigurationSection(key);
                if (itemSection == null || !itemSection.isBoolean("template")) continue;

                ItemMigrator migrator = new ItemMigrator(itemSection);
                ConfigurationSection mechanicsSection = itemSection.getConfigurationSection("mechanics");
                if (mechanicsSection != null) {
                    migrator.migrateLegacyBlockMechanics(mechanicsSection);
                }
                configUpdated |= migrator.configUpdated();
                blockConfigMigrated |= migrator.blockConfigMigrated();
                templates.add(itemSection);
            }
            if (configUpdated) saveUpdatedItemConfig(file, configuration, blockConfigMigrated);
        }
        ItemTemplate.replaceAll(templates);
    }

    private String getItemModelFromConfigurationSection(ConfigurationSection packSection) {
        String model = packSection.getString("model", "");
        if (model.isEmpty() && packSection.getBoolean("generate_model", false)) {
            model = packSection.getParent().getName();
        }
        return model;
    }

    public Map<String, ItemBuilder> parseItemConfig(File itemFile, ItemBuilder errorItem) {
        YamlConfiguration config = OraxenYaml.loadConfiguration(itemFile);
        Map<String, ItemLoader> parseMap = parseItemLoaders(config);
        ParsedItemConfig parsedItemConfig = buildParsedItems(parseMap, errorItem);

        if (parsedItemConfig.configUpdated())
            saveUpdatedItemConfig(itemFile, config, parsedItemConfig.blockConfigMigrated());

        return parsedItemConfig.items();
    }

    private Map<String, ItemLoader> parseItemLoaders(YamlConfiguration config) {
        Map<String, ItemLoader> parseMap = new LinkedHashMap<>();
        for (String itemKey : config.getKeys(false)) {
            ConfigurationSection itemSection = config.getConfigurationSection(itemKey);
            if (itemSection == null || ItemTemplate.isTemplate(itemKey))
                continue;
            parseMap.put(itemKey, new ItemLoader(itemSection));
        }
        return parseMap;
    }

    private ParsedItemConfig buildParsedItems(Map<String, ItemLoader> parseMap, ItemBuilder errorItem) {
        // because we must have parse all the items before building them to be able to
        // use available models
        Map<String, ItemBuilder> map = new LinkedHashMap<>();
        boolean configUpdated = false;
        boolean blockConfigMigrated = false;

        for (Map.Entry<String, ItemLoader> entry : parseMap.entrySet()) {
            ItemValidator.Result result = loadItem(entry.getKey(), entry.getValue(), errorItem);
            map.put(entry.getKey(), result.item());
            configUpdated |= result.configUpdated();
            blockConfigMigrated |= result.blockConfigMigrated();
        }

        return new ParsedItemConfig(map, configUpdated, blockConfigMigrated);
    }

    private ItemValidator.Result loadItem(String itemKey, ItemLoader itemLoader, ItemBuilder errorItem) {
        try {
            return itemLoader.load();
        } catch (Exception e) {
            Logs.logError("ERROR BUILDING ITEM \"" + itemKey + "\"");
            if (Settings.DEBUG.toBool()) {
                Logs.debug(e);
            } else {
                Logs.logWarning(e.getMessage());
            }
            return new ItemValidator.Result(errorItem, false, false);
        }
    }

    private void saveUpdatedItemConfig(File itemFile, YamlConfiguration config, boolean blockConfigMigrated) {
        if (blockConfigMigrated)
            MigrationBackups.moveToMigrated(plugin.getDataFolder(), itemFile);

        String content = config.saveToString();

        try {
            FileUtils.writeStringToFile(itemFile, content, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Logs.debug(e);
            try {
                config.save(itemFile);
            } catch (Exception e1) {
                Logs.logError("Failed to save the item configuration using the fallback serializer.");
                Logs.debug(e1);
            }
        }
    }

    private record ParsedItemConfig(Map<String, ItemBuilder> items, boolean configUpdated, boolean blockConfigMigrated) {
    }

    private List<File> getItemFiles() {
        if (itemsFolder == null || !itemsFolder.exists())
            return new ArrayList<>();
        return FileUtils.listFiles(itemsFolder, new String[] { "yml" }, true).stream().filter(OraxenYaml::isValidYaml)
                .sorted().toList();
    }

    private List<File> getGlyphFiles() {
        if (glyphsFolder == null || !glyphsFolder.exists())
            return new ArrayList<>();
        return FileUtils.listFiles(glyphsFolder, new String[] { "yml" }, true).stream().filter(OraxenYaml::isValidYaml)
                .sorted().toList();
    }
}
