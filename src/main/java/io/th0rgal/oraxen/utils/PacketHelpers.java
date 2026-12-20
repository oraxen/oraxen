package io.th0rgal.oraxen.utils;

import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.jetbrains.annotations.Nullable;

public class PacketHelpers {

    public static final String BACKSLASH_REMOVAL_REGEX = "\\\\(?!u)(?!n)(?!\")";

    public static String readJson(String text) {
        return AdventureUtils.parseMiniMessageThroughLegacy(AdventureUtils.GSON_SERIALIZER.deserialize(text));
    }

    public static String toJson(String text) {
        return AdventureUtils.GSON_SERIALIZER.serialize(AdventureUtils.MINI_MESSAGE.deserialize(text));
    }

    public static String translateJson(String json) {
        if (json == null) return null;
        try {
            return AdventureUtils.GSON_SERIALIZER.serialize(translateTitle(AdventureUtils.GSON_SERIALIZER.deserialize(json)));
        } catch (RuntimeException exception) {
            if (Settings.DEBUG.toBool()) {
                Logs.logWarning("PacketHelpers.translateJson failed, returning original payload because <blue>" + exception.getMessage() + "</blue>");
            }
            return json;
        }
    }

    public static Component translateTitle(Component component) {
        if (component instanceof TextComponent text && text.children().isEmpty()) {
            String content = text.content();
            if (content.indexOf('\\') >= 0 && !hasLegacyCodes(content)) {
                if (content.indexOf('<') < 0) return text;
                // Only parse raw MiniMessage when there is no existing style to carry over.
                if (!text.hasStyling()) return AdventureUtils.MINI_MESSAGE.deserialize(content);
            }
        }
        return AdventureUtils.MINI_MESSAGE.deserialize(
            AdventureUtils.removeBackslashes(AdventureUtils.parseMiniMessageThroughLegacy(component))
        );
    }

    /**
     * Translates protocol identifier text into a rich display component when it contains
     * formattable content. Returns null when the input has no display formatting, allowing
     * callers to preserve the protocol's fallback-to-identifier behavior.
     */
    @Nullable
    public static Component translatePlainText(String text) {
        Component original = Component.text(text);
        Component translated = translateTitle(original);
        return translated.equals(original) ? null : translated;
    }

    private static boolean hasLegacyCodes(String content) {
        String legacy = content.replace('&', '\u00a7');
        return !AdventureUtils.PLAIN_TEXT.serialize(AdventureUtils.LEGACY_SERIALIZER.deserialize(legacy)).equals(legacy);
    }
}
