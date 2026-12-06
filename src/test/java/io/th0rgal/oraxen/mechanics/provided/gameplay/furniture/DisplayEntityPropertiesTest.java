package io.th0rgal.oraxen.mechanics.provided.gameplay.furniture;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class DisplayEntityPropertiesTest {

    @Test
    void keepsDecimalAndExplicitZeroValuesSeparateFromUnsetOnes() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("view_range", 0.5);
        config.set("shadow_strength", 0);
        DisplayEntityProperties properties = new DisplayEntityProperties(config, "chair");

        assertEquals(0.5f, properties.getViewRange());
        assertEquals(0f, properties.getShadowStrength());
        assertFalse(properties.hasShadowRadius());
    }
}
