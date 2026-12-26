package io.th0rgal.oraxen.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public class OraxenYaml extends YamlConfiguration {

    private static final Map<ConfigurationSection, Map<String, String>> KEY_CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    public static JsonElement toJson(Object value) {
        if (value instanceof ConfigurationSection section) value = section.getValues(false);
        return switch (value) {
            case Map<?, ?> map -> {
                JsonObject json = new JsonObject();
                map.forEach((key, child) -> json.add(String.valueOf(key), toJson(child)));
                yield json;
            }
            case List<?> list -> {
                JsonArray json = new JsonArray(list.size());
                list.forEach(child -> json.add(toJson(child)));
                yield json;
            }
            case Number number -> new JsonPrimitive(number);
            case Boolean bool -> new JsonPrimitive(bool);
            case String text -> new JsonPrimitive(text);
            case null -> JsonNull.INSTANCE;
            default -> throw new IllegalArgumentException("Unsupported YAML value " + value.getClass().getSimpleName());
        };
    }

    @Nullable
    public static ConfigurationSection getConfigurationSection(@Nullable ConfigurationSection section,
            @NotNull String path) {
        if (section == null)
            return null;

        ConfigurationSection exact = section.getConfigurationSection(path);
        if (exact != null)
            return exact;

        Object value = getIgnoreCase(section, path);
        return value instanceof ConfigurationSection configurationSection ? configurationSection : null;
    }

    public static boolean isConfigurationSection(@Nullable ConfigurationSection section, @NotNull String path) {
        return getConfigurationSection(section, path) != null;
    }

    public static boolean contains(@Nullable ConfigurationSection section, @NotNull String path) {
        return getIgnoreCase(section, path) != null;
    }

    public static boolean getBoolean(@Nullable ConfigurationSection section, @NotNull String path) {
        return getBoolean(section, path, false);
    }

    public static boolean getBoolean(@Nullable ConfigurationSection section, @NotNull String path,
            boolean defaultValue) {
        Object value = getIgnoreCase(section, path);
        if (value instanceof Boolean bool)
            return bool;
        if (value instanceof String string) {
            if (string.equalsIgnoreCase("true"))
                return true;
            if (string.equalsIgnoreCase("false"))
                return false;
        }
        return defaultValue;
    }

    public static int getInt(@Nullable ConfigurationSection section, @NotNull String path) {
        return getInt(section, path, 0);
    }

    public static int getInt(@Nullable ConfigurationSection section, @NotNull String path, int defaultValue) {
        Object value = getIgnoreCase(section, path);
        if (value instanceof Number number)
            return number.intValue();
        if (value instanceof String string) {
            try {
                return Integer.parseInt(string);
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    @Nullable
    public static String getString(@Nullable ConfigurationSection section, @NotNull String path) {
        Object value = getIgnoreCase(section, path);
        return value != null ? String.valueOf(value) : null;
    }

    @Nullable
    public static Object getIgnoreCase(@Nullable ConfigurationSection section, @NotNull String path) {
        if (section == null)
            return null;

        if (path.isBlank())
            return null;

        String[] parts = path.split("\\.", -1);
        if (parts.length == 0)
            return null;

        for (String part : parts) {
            if (part.isEmpty())
                return null;
        }

        Object exact = section.get(path);
        if (exact != null)
            return exact;

        ConfigurationSection current = section;
        for (int i = 0; i < parts.length; i++) {
            String actualKey = getActualKey(current, parts[i]);
            if (actualKey == null)
                return null;

            if (i == parts.length - 1)
                return current.get(actualKey);

            current = current.getConfigurationSection(actualKey);
            if (current == null)
                return null;
        }

        return null;
    }

    /**
     * Resolves the actual case-sensitive key currently present in a section.
     * Direct mutations through ConfigurationSection#set/createSection must call
     * {@link #invalidateKeyCache(ConfigurationSection)} before relying on this lookup again.
     */
    @Nullable
    public static String getActualKey(@Nullable ConfigurationSection section, @NotNull String key) {
        if (section == null)
            return null;
        if (section.contains(key))
            return key;

        String cacheKey = key.toLowerCase(Locale.ROOT);
        Map<String, String> keyCache = KEY_CACHE.computeIfAbsent(section, OraxenYaml::buildKeyCache);
        String actualKey = keyCache.get(cacheKey);
        if (actualKey != null)
            return actualKey;

        for (String existingKey : section.getKeys(false)) {
            if (!existingKey.equalsIgnoreCase(key))
                continue;
            keyCache.putIfAbsent(cacheKey, existingKey);
            return existingKey;
        }
        return null;
    }

    @NotNull
    private static Map<String, String> buildKeyCache(@NotNull ConfigurationSection section) {
        Map<String, String> keyCache = new ConcurrentHashMap<>();
        for (String existingKey : section.getKeys(false))
            keyCache.putIfAbsent(existingKey.toLowerCase(Locale.ROOT), existingKey);
        return keyCache;
    }

    /**
     * Invalidates cached case-insensitive key lookups for a section after direct mutations.
     * Call this when using ConfigurationSection#set/createSection outside copyConfigurationSection.
     */
    public static void invalidateKeyCache(@Nullable ConfigurationSection section) {
        if (section != null)
            KEY_CACHE.remove(section);
    }

    @Nullable
    public static Material getMaterial(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank())
            return null;

        return Material.getMaterial(materialName.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isValidYaml(File file) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
            return true;
        } catch (InvalidConfigurationException e) {
            Logs.logError("The YAML configuration file <blue>" + file.getPath() + "</blue> could not be loaded.");
            Logs.logError("Ensure that your config is formatted correctly.");
            Logs.logWarning(e.getMessage());
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    @NotNull
    public static YamlConfiguration loadConfiguration(@NotNull File file) throws RuntimeException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().parseComments(true);
        try {
            config.load(file);
        } catch (InvalidConfigurationException e) {
            // Handle the exception here (e.g., log the error)
            Logs.logError("The YAML configuration file <blue>" + file.getName() + "</blue> could not be loaded.");
            Logs.logError("Ensure that your config is formatted correctly.");
            Logs.logWarning(e.getMessage());
            // You can choose to do nothing and keep the existing data in the file
            // or provide default values and continue.
        } catch (IOException e) {
            Logs.logError("Failed to read YAML configuration from a file.");
            Logs.debug(e);
        }
        return config;
    }

    @NotNull
    public static YamlConfiguration loadConfiguration(@NotNull Reader reader) throws RuntimeException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().parseComments(true);
        try {
            config.load(reader);
        } catch (InvalidConfigurationException e) {
            Logs.logError("The YAML configuration from the reader could not be loaded.");
            Logs.logError("Ensure that your config is formatted correctly.");
            Logs.logWarning(e.getMessage());
        } catch (IOException e) {
            Logs.logError("Failed to read YAML configuration from a reader.");
            Logs.debug(e);
        }
        return config;
    }

    @Override
    public void load(@NotNull File file) {
        options().parseComments(true);
        try {
            super.load(file);
        } catch (Exception e) {
            // Handle the exception here (e.g., log the error)
            Logs.logError("The YAML configuration file <blue>" + file.getName() + "</blue> could not be loaded.");
            if (Settings.DEBUG.toBool()) Logs.logWarning(e.getMessage());
            // You can choose to do nothing and keep the existing data in the file
            // or provide default values and continue.
        }
    }

    public static void saveConfig(@NotNull File file, @NotNull ConfigurationSection section) {
        try {
            YamlConfiguration config = loadConfiguration(file);
            config.set(section.getCurrentPath(), section);
            config.save(file);
        } catch (Exception e) {
            // Handle the exception here (e.g., log the error)
            Logs.logError("The YAML configuration file <blue>" + file.getName() + "</blue> could not be saved.");
            if (Settings.DEBUG.toBool()) Logs.logWarning(e.getMessage());
            // You can choose to do nothing and keep the existing data in the file
            // or provide default values and continue.
        }
    }

    public static void copyConfigurationSection(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            String targetKey = getActualKey(target, key);
            boolean createsKey = targetKey == null;
            if (createsKey)
                targetKey = key;
            Object sourceValue = source.get(key), targetValue = target.get(targetKey);

            if (sourceValue instanceof ConfigurationSection sourceSection) {
                ConfigurationSection targetSection;
                if (targetValue instanceof ConfigurationSection existingSection) {
                    targetSection = existingSection;
                } else {
                    targetSection = target.createSection(targetKey);
                    invalidateKeyCache(target);
                }
                copyConfigurationSection(sourceSection, targetSection);
            } else {
                target.set(targetKey, sourceValue);
                if (createsKey)
                    invalidateKeyCache(target);
            }
        }
    }

}
