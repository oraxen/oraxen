package io.th0rgal.oraxen.utils.logs;

import io.th0rgal.oraxen.configs.MessageStyle;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.AdventureUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;

import java.util.Set;
import java.util.logging.Level;

public class Logs {

    // Older diagnostics use named colors to highlight file paths and identifiers.
    private static final TagResolver HIGHLIGHTS = TagResolver.resolver(Set.of("blue", "gold", "red"),
            (args, context) -> Tag.styling(MessageStyle.ACCENT.color));

    private Logs() {
    }

    public static void logInfo(String message) {
        if (!message.isEmpty())
            logInfo(message, false);
    }

    public static void logInfo(String message, boolean newline) {
        log(MessageStyle.INFO, message, newline);
    }

    public static void logSuccess(String message) {
        logSuccess(message, false);
    }

    public static void logSuccess(String message, boolean newline) {
        log(MessageStyle.SUCCESS, message, newline);
    }

    public static void logError(String message) {
        logError(message, false);
    }

    public static void logError(String message, boolean newline) {
        log(MessageStyle.ERROR, message, newline);
    }

    public static void logWarning(String message) {
        logWarning(message, false);
    }

    public static void logWarning(String message, boolean newline) {
        log(MessageStyle.WARNING, message, newline);
    }

    private static void log(MessageStyle style, String message, boolean newline) {
        Component line = style.prefixed(message, HIGHLIGHTS);
        AdventureUtils.sendMessage(Bukkit.getConsoleSender(), newline ? line.append(Component.newline()) : line);
    }

    public static void newline() {
        AdventureUtils.sendMessage(Bukkit.getConsoleSender(), Component.empty());
    }

    public static void debug(Object object) {
        debug(object, "");
    }

    public static void debug(Object object, String prefix) {
        if (Settings.DEBUG.toBool()) {
            Component details = AdventureUtils.LEGACY_SERIALIZER.deserialize(prefix + object);
            Bukkit.broadcast(debugMessage(details), "bukkit.broadcast.user");
        }
    }

    public static <T> T debugVal(T object) {
        return debugVal(object, "");
    }

    public static <T> T debugVal(T object, String prefix) {
        debug(object, prefix);
        return object;
    }

    public static void debug(Component component) {
        if (Settings.DEBUG.toBool()) {
            Component msg = component != null ? component : Component.text("null");
            AdventureUtils.sendMessage(Bukkit.getConsoleSender(), debugMessage(msg));
        }
    }

    private static Component debugMessage(Component details) {
        return AdventureUtils.MINI_MESSAGE.deserialize("<prefix>").append(details.colorIfAbsent(MessageStyle.INFO.color));
    }

    /**
     * Logs an exception stack trace when debug mode is enabled.
     * 
     * @param throwable the exception to log
     */
    public static void debug(Throwable throwable) {
        if (Settings.DEBUG.toBool() && throwable != null) {
            Bukkit.getLogger().log(Level.WARNING, throwable.getMessage(), throwable);
        }
    }

}
