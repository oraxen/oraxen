package io.th0rgal.oraxen.nms;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.pack.dispatch.PackDispatchListener;
import io.th0rgal.oraxen.utils.MinecraftVersion;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.NotNull;

public class NMSHandlers {

    private static volatile NMSHandler handler;
    private static String version;
    private static boolean packDispatchListenerRegistered;

    @NotNull
    public static NMSHandler getHandler() {
        NMSHandler current = handler;
        if (current != null)
            return current;
        synchronized (NMSHandlers.class) {
            if (handler == null) {
                setup();
                if (handler instanceof NMSHandler.EmptyNMSHandler && Settings.DEBUG.toBool()) {
                    Logs.logError("No NMS handler is available for server version <blue>" + Bukkit.getVersion() + "</blue>.");
                    Logs.logError("The supported versions are <blue>" + VersionUtil.supportedVersions() + "</blue>.");
                    Logs.logError("Paper API detection returned <blue>" + VersionUtil.isPaperServer() + "</blue>.");
                    Logs.logError("NMS features will be disabled or limited.");
                }
            }
            return handler;
        }
    }

    public static String getVersion() {
        return version;
    }

    public static synchronized void setup() {
        if (handler != null)
            return;

        version = Bukkit.getMinecraftVersion();
        if (!VersionUtil.supportsNmsHandler()) {
            Logs.logWarning("Oraxen's NMS handler is unsupported on <blue>" + version + "</blue>; requires Paper 1.21.2+.");
            Logs.logWarning("NMS features will be disabled or limited.");
            handler = new NMSHandler.EmptyNMSHandler();
            return;
        }

        try {
            String handlerClass = handlerClassForVersion(new MinecraftVersion(version));
            handler = (NMSHandler) Class.forName(handlerClass)
                    .getConstructor().newInstance();
            if (Settings.DEBUG.toBool()) {
                Logs.logSuccess("Version <blue>" + version + "</blue> has been detected.");
                Logs.logInfo("Oraxen will use <blue>" + handlerClass + "</blue>.");
            }
            // Configuration/reconfiguration events are unavailable before Paper 1.21.7.
            if (VersionUtil.atOrAbove("1.21.7")) {
                Bukkit.getPluginManager().registerEvents(new PackDispatchListener(), OraxenPlugin.get());
                packDispatchListenerRegistered = true;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            Logs.logWarning("Failed to load the guarded NMS handler. NMS features will be disabled.");
            Logs.debug(e);
            handler = new NMSHandler.EmptyNMSHandler();
        }
    }

    static String handlerClassForVersion(MinecraftVersion minecraftVersion) {
        // Normalize the legacy spelling used by some 26.x runtimes.
        if (minecraftVersion.getMajor() == 1 && minecraftVersion.getMinor() >= 26) {
            minecraftVersion = new MinecraftVersion(minecraftVersion.getMinor(), minecraftVersion.getBuild(), 0);
        }
        return minecraftVersion.getMajor() >= 26
                ? "io.th0rgal.oraxen.nms.handler.java25.NMSHandler"
                : "io.th0rgal.oraxen.nms.handler.java21.NMSHandler";
    }

    public static synchronized void shutdown() {
        if (handler != null) {
            handler.shutdown();
        }
        handler = null;
        version = null;
        packDispatchListenerRegistered = false;
    }

    public static boolean hasPackDispatchListener() {
        return packDispatchListenerRegistered;
    }

    public static boolean isTripwireUpdatesDisabled() {
        return handler != null && handler.tripwireUpdatesDisabled();
    }

    public static boolean isNoteblockUpdatesDisabled() {
        return handler != null && handler.noteblockUpdatesDisabled();
    }

    public static boolean isChorusPlantUpdatesDisabled() {
        return handler != null && handler.chorusPlantUpdatesDisabled();
    }
}
