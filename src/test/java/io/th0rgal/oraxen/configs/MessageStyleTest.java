package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.utils.MessageCopy;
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
    void migratesLegacyGeneratedTranslations() {
        YamlConfiguration english = language("english");
        YamlConfiguration installed = language("english");
        installed.set("logs.invalid_material", "<prefix><#e73f34>Invalid material: <minecraft_type></#e73f34>");
        installed.set("logs.invalid_blocklocker_protection_type", "<prefix><#e73f34>Invalid protection type for BlockLocker mechanic in item <item></#e73f34>");
        installed.set("general.bad_recipe", "<prefix><#fa4943>The recipe \"<recipe>\" is invalid, please ensure all its ingredients exist in your config");
        installed.set("command.recipe.save", "<prefix><#55ffa4>Recipe '<name>' saved successfully!");
        installed.set("logs.logfile_mclog_error", "<prefix><#f9f178>Failed to upload logfile to mclo.gs, attempting to using pastebin</#f9f178>");
        installed.set("general.item_not_found", "<prefix><#fa4943>Item \"<item>\" not found");
        installed.set("command.hud.toggle_on", "<prefix><#55ffa4>Toggled '<hud_id>' on!");
        installed.set("general.pack_not_uploaded", "<prefix><#fa4943>Resourcepack not uploaded");
        installed.set("logs.logfile_dumped", "<prefix><#55ffa4>Logfile has been dumped to: <uri></#55ffa4>");

        Message.styleDefaults(installed, english, english);

        assertEquals("<prefix><#fa4943>\"<#43c9fa><minecraft_type></#43c9fa>\" is an invalid material.</#fa4943>",
                installed.getString("logs.invalid_material"));
        assertEquals("<prefix><#fa4943>Invalid protection type for BlockLocker mechanic in item <#43c9fa><item></#43c9fa>.</#fa4943>",
                installed.getString("logs.invalid_blocklocker_protection_type"));
        assertEquals("<prefix><#fa4943>The recipe <#43c9fa><recipe></#43c9fa> is invalid. Ensure that all of its ingredients exist in your config.",
                installed.getString("general.bad_recipe"));
        assertEquals("<prefix><#55ffa4>Recipe <#43c9fa><name></#43c9fa> saved successfully.",
                installed.getString("command.recipe.save"));
        assertEquals("<prefix><#facc43>Failed to upload logfile to mclo.gs, attempting to use pastebin.</#facc43>",
                installed.getString("logs.logfile_mclog_error"));
        assertEquals("<prefix><#fa4943>The item <#43c9fa><item></#43c9fa> was not found.",
                installed.getString("general.item_not_found"));
        assertEquals("<prefix><#55ffa4>The HUD <#43c9fa><hud_id></#43c9fa> was toggled on.",
                installed.getString("command.hud.toggle_on"));
        assertEquals("<prefix><#fa4943>The resource pack was not uploaded.",
                installed.getString("general.pack_not_uploaded"));
        assertEquals("<prefix><#55ffa4>Logfile has been dumped to <#43c9fa><uri></#43c9fa>.</#55ffa4>",
                installed.getString("logs.logfile_dumped"));

        YamlConfiguration german = language("german");
        YamlConfiguration installedGerman = language("german");
        installedGerman.set("logs.invalid_material", "<prefix><#e73f34>Ungültiges Material: <minecraft_type></#e73f34>");
        Message.styleDefaults(installedGerman, german, english);
        assertEquals("<prefix><#fa4943>\"<#43c9fa><minecraft_type></#43c9fa>\" ist ein ungültiges Material.</#fa4943>",
                installedGerman.getString("logs.invalid_material"));
    }

    @Test
    void enforcesSentenceCopyConventions() {
        assertEquals("Cannot save recipe <#43c9fa><name></#43c9fa>, missing <#43c9fa><missing></#43c9fa>.",
                MessageCopy.enforce("Cannot save recipe \"<name>\", missing <missing>!"));
        assertEquals("<blue>stone</blue> is missing.",
                MessageCopy.enforce("'<blue>stone</blue>' is missing"));
        assertEquals("This server's files are ready.",
                MessageCopy.enforce("This server's files are ready"));
        assertEquals("The sound key <blue>test</blue>.",
                MessageCopy.enforce("The sound key <blue>test</blue>"));
        assertEquals("Open <click:open_url:'https://x'><hover:show_text:'<#43c9fa>Open'><#43c9fa>x</#43c9fa></hover></click> now.",
                MessageCopy.enforce("Open <click:open_url:'https://x'><hover:show_text:'<accent>Open'><accent>x</accent></hover></click> now"));
    }

    private static YamlConfiguration language(String name) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                MessageStyleTest.class.getResourceAsStream("/languages/" + name + ".yml"), StandardCharsets.UTF_8));
    }
}
