package io.th0rgal.oraxen.pack.dispatch;

import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.pack.generation.PackVersion;
import io.th0rgal.oraxen.pack.generation.PackVersionManager;
import io.th0rgal.oraxen.utils.MinecraftRelease;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.function.Supplier;

/**
 * Sends version-appropriate resource packs to players based on their client version.
 */
public class MultiVersionPackSender extends PackSender {

    private final PackVersionManager versionManager;

    public MultiVersionPackSender(PackVersionManager versionManager) {
        this.versionManager = versionManager;
    }

    @Override
    @Nullable
    protected SendablePack selectPack(Supplier<Integer> protocolSupplier, String target) {
        Integer protocolVersion = protocolSupplier.get();
        PackVersion preferred = protocolVersion != null ? versionManager.findBestVersionForProtocol(protocolVersion) : null;
        if (preferred == null) {
            if (protocolVersion != null) {
                Logs.logWarning("No compatible pack found for " + target + " (protocol: " + protocolVersion + "), using server version");
            } else if (Settings.DEBUG.toBool()) {
                Logs.logInfo("Sending server pack to " + target + " (version detection unavailable)");
            }
            preferred = versionManager.getServerPackVersion();
        }

        PackVersion packVersion = resolveSendableVersion(preferred, protocolVersion);
        if (packVersion == null) {
            Logs.logError("Cannot send pack: no pack version available for " + target);
            return null;
        }
        if (Settings.DEBUG.toBool() && protocolVersion != null) {
            Logs.logInfo("Sending " + packVersion.getMinecraftVersion() + " pack to " + target + " (protocol: " + protocolVersion + ")");
        }

        return SendablePack.of(packVersion.getPackUUID(), packVersion.getPackURL(), packVersion.getPackSHA1(), target);
    }

    private PackVersion resolveSendableVersion(PackVersion preferred, Integer protocolVersion) {
        int packFormat = protocolVersion != null ? MinecraftRelease.getResourcePackFormatForProtocol(protocolVersion) : -1;

        if (hasUploadData(preferred)) {
            return preferred;
        }

        PackVersion serverVersion = versionManager.getServerPackVersion();
        if (hasUploadData(serverVersion) && (protocolVersion == null || serverVersion.supportsFormat(packFormat))) {
            return serverVersion;
        }

        if (protocolVersion != null) {
            return versionManager.getAllVersions().stream()
                    .filter(this::hasUploadData)
                    .filter(candidate -> candidate.supportsFormat(packFormat))
                    .max(Comparator.naturalOrder())
                    .orElse(null);
        }

        return versionManager.getAllVersions().stream()
                .filter(this::hasUploadData)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    private boolean hasUploadData(PackVersion packVersion) {
        return packVersion != null
                && packVersion.getPackURL() != null
                && packVersion.getPackSHA1() != null
                && packVersion.getPackUUID() != null;
    }
}
