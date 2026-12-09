package io.th0rgal.oraxen.utils;

import java.util.function.ToIntFunction;

/**
 * Resolves the {@code pack_format} values for Minecraft versions from {@link MinecraftRelease}.
 */
public final class ResourcePackFormatUtil {

    private ResourcePackFormatUtil() {
    }

    /**
     * The newest Minecraft version this mapping knows about.
     *
     * @return The first version of the newest {@link MinecraftRelease}.
     */
    public static MinecraftVersion getLatestKnownVersion() {
        return MinecraftRelease.latest().getFirstVersion();
    }

    public static int getCurrentResourcePackFormat() {
        return getPackFormatForVersion(MinecraftVersion.getCurrentVersion());
    }

    public static int getCurrentDataPackFormat() {
        return getDataPackFormatForVersion(MinecraftVersion.getCurrentVersion());
    }

    /**
     * Gets the resource pack format for a Minecraft version.
     * Versions older than every known release use the oldest known format.
     *
     * @param version Minecraft version to get pack format for
     * @return Pack format number
     */
    public static int getPackFormatForVersion(MinecraftVersion version) {
        return getFormatForVersion(version, MinecraftRelease::getResourcePackFormat);
    }

    public static int getDataPackFormatForVersion(MinecraftVersion version) {
        return getFormatForVersion(version, MinecraftRelease::getDataPackFormat);
    }

    private static int getFormatForVersion(MinecraftVersion version, ToIntFunction<MinecraftRelease> format) {
        MinecraftRelease release = MinecraftRelease.fromVersion(version);
        int releaseFormat = release != null ? format.applyAsInt(release) : 0;
        if (releaseFormat > 0) return releaseFormat;

        return MinecraftRelease.all().stream()
                .mapToInt(format)
                .filter(value -> value > 0)
                .reduce((newer, older) -> older)
                .orElseThrow();
    }
}
