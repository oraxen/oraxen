package io.th0rgal.oraxen.pack.generation;

import io.th0rgal.oraxen.utils.MinecraftVersion;
import io.th0rgal.oraxen.utils.ResourcePackFormatUtil;

/**
 * Target information for text shader generation.
 *
 * @param packFormat Resource pack format
 * @param minecraftVersion Server Minecraft version
 */
public record TextShaderTarget(int packFormat, MinecraftVersion minecraftVersion) {

    /** Pack format for 1.21.4 (format range 46-62 includes 1.21.5) */
    public static final int PACK_FORMAT_1_21_4 = 46;
    /** Pack format for 1.21.6 (format range 63-83; 1.21.6-1.21.11 share the same shader format with texelFetch) */
    public static final int PACK_FORMAT_1_21_6 = 63;
    /** Pack format for 26.1.x (first version with sample_lightmap replacing texelFetch) */
    public static final int PACK_FORMAT_26 = 84;
    /** Pack format for 26.2+ (text shaders renamed to core/text and variants use defines) */
    public static final int PACK_FORMAT_26_2 = 88;
    /** Pack format for 26.3+ (ShaderC, explicit locations and order-independent transparency) */
    public static final int PACK_FORMAT_26_3 = 97;
    /** Pack format for 26.4+ (text pipelines define AFFECTED_BY_FOG_AND_LIGHT instead of IS_GUI/IS_SEE_THROUGH) */
    public static final int PACK_FORMAT_26_4 = 104;

    public static TextShaderTarget current() {
        return new TextShaderTarget(ResourcePackFormatUtil.getCurrentResourcePackFormat(),
                MinecraftVersion.getCurrentVersion());
    }

    /**
     * Creates a target for a specific Minecraft version.
     * Used for generating overlay shaders for different client versions.
     */
    public static TextShaderTarget forVersion(String version) {
        MinecraftVersion mcVersion = new MinecraftVersion(version);
        int packFormat = ResourcePackFormatUtil.getPackFormatForVersion(mcVersion);
        return new TextShaderTarget(packFormat, mcVersion);
    }

    public boolean isAtLeast(String version) {
        MinecraftVersion threshold = new MinecraftVersion(version);
        // Ignore the development stage so pre-releases/release candidates match their release threshold
        MinecraftVersion release = new MinecraftVersion(
                minecraftVersion.getMajor(), minecraftVersion.getMinor(), minecraftVersion.getBuild());
        if (release.isAtLeast(threshold)) return true;
        // Handle runtimes reporting "1.26.x" instead of "26.x":
        // normalize by comparing without the legacy "1." prefix.
        if (threshold.getMajor() >= 26 && release.getMajor() == 1 && release.getMinor() >= 26) {
            MinecraftVersion normalized = new MinecraftVersion(release.getMinor(), release.getBuild(), 0);
            return normalized.isAtLeast(threshold);
        }
        return false;
    }

    boolean usesUnifiedTextShader() {
        return packFormat >= PACK_FORMAT_26_2;
    }

    boolean usesShaderC() {
        return packFormat >= PACK_FORMAT_26_3;
    }

    boolean usesFogAndLightDefine() {
        return packFormat >= PACK_FORMAT_26_4;
    }

    public String displayName() {
        return minecraftVersion.getVersion() + " (pack_format=" + packFormat + ")";
    }
}
