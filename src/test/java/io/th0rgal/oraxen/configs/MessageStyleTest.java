package io.th0rgal.oraxen.configs;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageStyleTest {
    @Test
    void stylesGeneratedTranslationsAndEnglishFallbacksWithoutRecoloringOverrides() {
        YamlConfiguration english = language("english");
        YamlConfiguration german = language("german");
        YamlConfiguration installed = language("german");
        String custom = "<prefix><#e73f34>Custom <minecraft_type></#e73f34>";
        installed.set("logs.invalid_material", custom);
        installed.set("command.debug.toggle", "");
        installed.set("command.remove_branding.confirm", english.getString("command.remove_branding.confirm"));

        Message.styleDefaults(installed, german, english);

        assertEquals("<prefix><#529ced>Du verwendest Oraxen Version <#43c9fa><version><#529ced>.",
                installed.getString("command.version"));
        assertEquals(english.getString("command.remove_branding.confirm").replace("#fa9343", "#facc43"),
                installed.getString("command.remove_branding.confirm"));
        assertEquals(custom, installed.getString("logs.invalid_material"));
        assertEquals("", installed.getString("command.debug.toggle"));
    }

    @Test
    void migratesLegacyPunctuationInGeneratedTranslations() {
        YamlConfiguration english = language("english");
        YamlConfiguration installed = language("english");
        installed.set("logs.invalid_material", "<prefix><#e73f34>Invalid material: <minecraft_type></#e73f34>");
        installed.set("logs.logfile_mclog_error", "<prefix><#f9f178>Failed to upload logfile to mclo.gs, attempting to using pastebin</#f9f178>");

        Message.styleDefaults(installed, english, english);

        assertEquals("<prefix><#fa4943>\"<#43c9fa><minecraft_type></#43c9fa>\" is an invalid material.</#fa4943>",
                installed.getString("logs.invalid_material"));
        assertEquals("<prefix><#facc43>Failed to upload logfile to mclo.gs, attempting to use pastebin.</#facc43>",
                installed.getString("logs.logfile_mclog_error"));

        YamlConfiguration german = language("german");
        YamlConfiguration installedGerman = language("german");
        installedGerman.set("logs.invalid_material", "<prefix><#e73f34>Ungültiges Material: <minecraft_type></#e73f34>");
        Message.styleDefaults(installedGerman, german, english);
        assertEquals("<prefix><#fa4943>\"<#43c9fa><minecraft_type></#43c9fa>\" ist ein ungültiges Material.</#fa4943>",
                installedGerman.getString("logs.invalid_material"));
    }

    private static YamlConfiguration language(String name) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                MessageStyleTest.class.getResourceAsStream("/languages/" + name + ".yml"), StandardCharsets.UTF_8));
    }
}
