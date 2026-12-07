package io.th0rgal.oraxen.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Known Minecraft releases with their network protocol and pack formats.
 *
 * <p>This is the only place that maps Minecraft versions to protocols and pack formats.
 * Add each new release at the top. Versions that share a protocol form one release.</p>
 *
 * <p>Protocol reference: https://minecraft.wiki/w/Protocol_version<br>
 * Pack format reference: https://minecraft.wiki/w/Pack_format</p>
 */
public final class MinecraftRelease {

    private static final List<MinecraftRelease> RELEASES = List.of(
            // 26.4 is still in release candidates (protocol 0x40000160); its release protocol follows 26.3.
            release(778, 104, 129, "26.4"),
            release(777, 97, 121, "26.3"),
            release(776, 88, 107, "26.2"),
            release(775, 84, 101, "26.1", "26.1.1", "26.1.2"),
            release(774, 75, 94, "1.21.11"),
            release(773, 69, 88, "1.21.9", "1.21.10"),
            release(772, 64, 81, "1.21.7", "1.21.8"),
            release(771, 63, 80, "1.21.6"),
            release(770, 55, 71, "1.21.5"),
            release(769, 46, 61, "1.21.4"),
            release(768, 42, 57, "1.21.2", "1.21.3"),
            release(767, 34, 48, "1.21", "1.21.1"),
            release(766, 32, 41, "1.20.5", "1.20.6"),
            release(765, 22, 26, "1.20.3", "1.20.4"),
            release(764, 18, 18, "1.20.2"),
            release(763, 15, 15, "1.20", "1.20.1"),
            release(762, 13, 12, "1.19.4"),
            release(761, 12, 10, "1.19.3"),
            release(760, 9, 10, "1.19.1", "1.19.2"),
            release(759, 9, 10, "1.19"),
            release(758, 8, 9, "1.18.2"),
            release(757, 8, 8, "1.18", "1.18.1"),
            release(756, 7, 7, "1.17.1"),
            release(755, 7, 7, "1.17"),
            release(754, 6, 6, "1.16.4", "1.16.5"),
            release(753, 6, 6, "1.16.3"),
            release(751, 6, 6, "1.16.2"),
            release(736, 5, 5, "1.16.1"),
            release(735, 5, 5, "1.16"),
            release(578, 5, 5, "1.15.2"),
            release(575, 5, 5, "1.15.1"),
            release(573, 5, 5, "1.15"),
            release(498, 4, 4, "1.14.4"),
            release(490, 4, 4, "1.14.3"),
            release(485, 4, 4, "1.14.2"),
            release(480, 4, 4, "1.14.1"),
            release(477, 4, 4, "1.14"),
            release(404, 4, 4, "1.13.2"),
            release(401, 4, 4, "1.13.1"),
            release(393, 4, 4, "1.13"),
            release(340, 3, 0, "1.12.2"),
            release(338, 3, 0, "1.12.1"),
            release(335, 3, 0, "1.12"),
            release(316, 3, 0, "1.11.1", "1.11.2"),
            release(315, 3, 0, "1.11"),
            release(210, 2, 0, "1.10", "1.10.1", "1.10.2"),
            release(110, 2, 0, "1.9.3", "1.9.4"),
            release(109, 2, 0, "1.9.2"),
            release(108, 2, 0, "1.9.1"),
            release(107, 2, 0, "1.9"),
            release(47, 1, 0, "1.8", "1.8.1", "1.8.2", "1.8.3", "1.8.4", "1.8.5", "1.8.6", "1.8.7", "1.8.8", "1.8.9"),
            release(5, 1, 0, "1.7.6", "1.7.7", "1.7.8", "1.7.9", "1.7.10"),
            release(4, 1, 0, "1.7.2", "1.7.3", "1.7.4", "1.7.5")
    );

    private static final int SNAPSHOT_PROTOCOL_BIT = 0x40000000;

    private final int protocol;
    private final int resourcePackFormat;
    private final int dataPackFormat;
    private final List<String> versions;
    private final MinecraftVersion firstVersion;

    private MinecraftRelease(int protocol, int resourcePackFormat, int dataPackFormat, List<String> versions) {
        this.protocol = protocol;
        this.resourcePackFormat = resourcePackFormat;
        this.dataPackFormat = dataPackFormat;
        this.versions = versions;
        this.firstVersion = new MinecraftVersion(versions.get(0));
    }

    private static MinecraftRelease release(int protocol, int resourcePackFormat, int dataPackFormat, String... versions) {
        return new MinecraftRelease(protocol, resourcePackFormat, dataPackFormat, List.of(versions));
    }

    /**
     * @return Every known release, newest first.
     */
    public static @NotNull List<MinecraftRelease> all() {
        return RELEASES;
    }

    public static @NotNull MinecraftRelease latest() {
        return RELEASES.get(0);
    }

    /**
     * Finds the release for a protocol. Protocols newer than the latest release resolve to the latest release.
     *
     * @return The newest release whose protocol is at most {@code protocol}, or null if none is.
     */
    /**
     * Snapshots, pre-releases and release candidates set bit 30 of their protocol.
     */
    public static boolean isSnapshotProtocol(int protocol) {
        return protocol > 0 && (protocol & SNAPSHOT_PROTOCOL_BIT) != 0;
    }

    public static @Nullable MinecraftRelease fromProtocol(int protocol) {
        for (MinecraftRelease release : RELEASES) {
            if (release.protocol <= protocol) return release;
        }
        return null;
    }

    /**
     * Finds the release for a Minecraft version. Pre-releases and release candidates use their release,
     * {@code 1.26.x} aliases use {@code 26.x}, and versions newer than the latest release resolve to it.
     *
     * @return The newest release at or below {@code version}, or null if the version is older than all releases.
     */
    public static @Nullable MinecraftRelease fromVersion(@NotNull MinecraftVersion version) {
        MinecraftVersion target = canonicalRelease(version);
        for (int i = 0; i < RELEASES.size(); i++) {
            MinecraftRelease release = RELEASES.get(i);
            if (target.isAtLeast(release.firstVersion)) return release;
            // The first release of a year-based major such as 26 also covers versions like "26" or "26.0".
            boolean firstOfMajor = i + 1 == RELEASES.size()
                    || RELEASES.get(i + 1).firstVersion.getMajor() != release.firstVersion.getMajor();
            if (firstOfMajor && release.firstVersion.getMajor() > 1
                    && target.getMajor() == release.firstVersion.getMajor()) {
                return release;
            }
        }
        return null;
    }

    /**
     * @return The resource pack format of the protocol's release, or -1 if the protocol is unknown.
     */
    public static int getResourcePackFormatForProtocol(int protocol) {
        MinecraftRelease release = fromProtocol(protocol);
        return release != null ? release.resourcePackFormat : -1;
    }

    /**
     * Gets a readable version for a protocol, such as {@code 1.21.10}.
     * Protocols newer than the latest release get a {@code +} suffix.
     */
    public static @NotNull String getVersionStringForProtocol(int protocol) {
        MinecraftRelease release = fromProtocol(protocol);
        if (release == null) return "Unknown (" + protocol + ")";
        return protocol > release.protocol ? release.getLatestVersion() + "+" : release.getLatestVersion();
    }

    private static MinecraftVersion canonicalRelease(MinecraftVersion version) {
        if (version.getMajor() == 1 && version.getMinor() >= 26) {
            return new MinecraftVersion(version.getMinor(), version.getBuild(), 0);
        }
        return new MinecraftVersion(version.getMajor(), version.getMinor(), version.getBuild());
    }

    public int getProtocol() {
        return protocol;
    }

    public int getResourcePackFormat() {
        return resourcePackFormat;
    }

    /**
     * @return The data pack format, or 0 for releases before data packs existed.
     */
    public int getDataPackFormat() {
        return dataPackFormat;
    }

    /**
     * @return The versions sharing this release's protocol, oldest first.
     */
    public @NotNull List<String> getVersions() {
        return versions;
    }

    public @NotNull MinecraftVersion getFirstVersion() {
        return firstVersion;
    }

    public @NotNull String getLatestVersion() {
        return versions.get(versions.size() - 1);
    }

    @Override
    public String toString() {
        return getLatestVersion() + " (protocol " + protocol + ")";
    }
}
