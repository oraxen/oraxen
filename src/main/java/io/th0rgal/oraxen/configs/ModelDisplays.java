package io.th0rgal.oraxen.configs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class ModelDisplays {
    private static final JsonObject DEFAULTS = loadDefaults();

    private ModelDisplays() {
    }

    private static JsonObject loadDefaults() {
        try (var stream = Objects.requireNonNull(ModelDisplays.class.getResourceAsStream("/model-displays.json"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    public static JsonObject get(Settings setting) {
        String override = setting.toString();
        if (override != null) return JsonParser.parseString(override).getAsJsonObject();
        return DEFAULTS.getAsJsonObject(setting.getPath().substring(setting.getPath().lastIndexOf('.') + 1)).deepCopy();
    }

    static boolean isDefault(String name, String value) {
        try {
            return DEFAULTS.get(name).equals(JsonParser.parseString(value));
        } catch (com.google.gson.JsonParseException exception) {
            return false;
        }
    }
}
