package io.th0rgal.oraxen.mechanics.provided.gameplay.furniture;

import io.th0rgal.oraxen.utils.VectorUtils;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
/**
 * Extra properties for ARMOR_STAND based furniture.
 *
 * Note: ArmorStands do not support arbitrary per-entity scaling like Display entities.
 * The optional scale is used both as a small-stand hint and for generated model display.head transforms.
 */
public class ArmorStandProperties {
    private final Vector translation;
    private final Vector scale;

    public ArmorStandProperties() {
        this.translation = null;
        this.scale = null;
    }

    public ArmorStandProperties(@Nullable ConfigurationSection configSection) {
        if (configSection == null) {
            this.translation = null;
            this.scale = null;
            return;
        }
        String translationKey = configSection.contains("translation") ? "translation" : "offset";
        this.translation = VectorUtils.readConfigVector(configSection, translationKey, false);
        this.scale = VectorUtils.readConfigVector(configSection, "scale", true);
    }

    public boolean hasTranslation() {
        return translation != null;
    }

    @Nullable
    public Vector getTranslation() {
        return translation;
    }

    public boolean hasScale() {
        return scale != null;
    }

    @Nullable
    public Vector getScale() {
        return scale;
    }

    public float getScaleY() {
        return scale != null ? (float) scale.getY() : 1.0f;
    }

    /**
     * Best-effort mapping of a continuous scale hint to ArmorStand's discrete size.
     */
    public boolean hintSmallFromScale() {
        return hasScale() && getScaleY() < 0.75f;
    }
}
