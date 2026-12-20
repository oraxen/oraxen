package io.th0rgal.oraxen.utils.customarmor;

import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;

public enum CustomArmorType {
    NONE, TRIMS, COMPONENT;

    public static CustomArmorType getSetting() {
        return fromString(Settings.CUSTOM_ARMOR_TYPE.toString());
    }

    public static CustomArmorType fromString(String type) {
        if ("AUTO".equalsIgnoreCase(type)) return getBestForCurrentVersion();
        try {
            return CustomArmorType.valueOf(type.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Logs.logError("The custom armor type <blue>" + type + "</blue> is invalid. Oraxen will use AUTO.");
            return getBestForCurrentVersion();
        }
    }

    /**
     * Determines the most suitable CustomArmorType for the running server version.
     *
     * Components: 1.21.2+
     * Trims:      1.20 - 1.21.1
     * None:       when custom armor is not supported
     */
    private static CustomArmorType getBestForCurrentVersion() {
        if (VersionUtil.atOrAbove("1.21.2")) {
            return COMPONENT;
        } else {
            return TRIMS;
        }
    }
}
