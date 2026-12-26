package io.th0rgal.oraxen.configs;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GlyphTemplatesTest {
    @Test
    void inheritsOnlyLayoutAndKeepsGeneratedCharactersWhenSaving() throws Exception {
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString("""
                admin:
                  template: ranks
                  texture: ranks/admin.png
                  ascent: 6
                ranks:
                  height: 8
                  ascent: 7
                  font: oraxen:ranks
                  char: A
                  chat:
                    permission: ranks.use
                """);
        GlyphTemplates templates = new GlyphTemplates();
        file.getKeys(false).forEach(key -> templates.index(key, file.getConfigurationSection(key)));
        assertTrue(templates.isTemplateOnly("ranks", file.getConfigurationSection("ranks")));

        var admin = file.getConfigurationSection("admin");
        templates.apply("admin", admin);
        assertEquals(8, admin.getInt("height"));
        assertEquals(6, admin.getInt("ascent"));
        assertEquals("oraxen:ranks", admin.getString("font"));
        assertFalse(admin.contains("char"));
        assertFalse(admin.contains("chat"));

        admin.set("char", "B");
        templates.removeInheritedValues();
        assertEquals("B", admin.getString("char"));
        assertEquals(6, admin.getInt("ascent"));
        assertFalse(admin.contains("height"));
        assertFalse(admin.contains("font"));
    }
}
