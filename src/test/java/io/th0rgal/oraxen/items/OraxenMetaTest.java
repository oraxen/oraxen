package io.th0rgal.oraxen.items;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OraxenMetaTest {

    @Test
    void singleTextureIsReadAsOneLayer() {
        assertEquals(List.of("icons/ruby"), layers("icons/ruby.png"));
    }

    @Test
    void repeatedLayersKeepTheirOrder() {
        assertEquals(List.of("icons/base", "icons/glint", "icons/base"),
                layers(List.of("icons/base", "icons/glint.png", "icons/base")));
    }

    private static List<String> layers(Object textures) {
        ConfigurationSection pack = new YamlConfiguration().createSection("ruby.Pack");
        pack.set("textures", textures);
        return OraxenMeta.readLayers(pack);
    }
}
