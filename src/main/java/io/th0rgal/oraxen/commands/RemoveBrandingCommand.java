package io.th0rgal.oraxen.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Message;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.command.CommandSender;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public class RemoveBrandingCommand {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    OraxenCommand getRemoveBrandingCommand() {
        OraxenCommand confirmed = new OraxenCommand("confirm")
                .withPermission("oraxen.command.remove-branding")
                .executes((sender, args) -> {
                    removeBranding(sender);
                });
        return new OraxenCommand("remove-branding")
                .withPermission("oraxen.command.remove-branding")
                .withSubcommand(confirmed)
                .executes((sender, args) -> {
                    Message.REMOVE_BRANDING_CONFIRM.send(sender);
                });
    }

    private void removeBranding(CommandSender sender) {
        Settings.GENERATE_DEFAULT_ASSETS.setValue(false);
        Settings.RECEIVE_LOADED_SOUND.setValue(false);

        Path langFolder = OraxenPlugin.get().getDataFolder().toPath().resolve("pack/lang");
        int updatedFiles;
        try {
            updatedFiles = updateExistingLangFiles(langFolder);
        } catch (IOException e) {
            Logs.logError("Failed to remove Oraxen branding from pack language files");
            if (Settings.DEBUG.toBool())
                Logs.debug(e);
            Message.REMOVE_BRANDING_FAILED.send(sender);
            return;
        }

        Message.REMOVE_BRANDING_SUCCESS.send(sender, AdventureUtils.tagResolver("files", String.valueOf(updatedFiles)));
    }

    int updateExistingLangFiles(Path langFolder) throws IOException {
        Files.createDirectories(langFolder);
        try (Stream<Path> files = Files.list(langFolder)) {
            List<Path> languageFiles = files
                    .filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".json"))
                    .toList();
            if (languageFiles.isEmpty()) {
                Files.writeString(langFolder.resolve("global.json"), "{}" + System.lineSeparator(), StandardCharsets.UTF_8);
                return 1;
            }
            return languageFiles.stream().mapToInt(path -> {
                        try {
                            return updateLangFile(path);
                        } catch (IOException e) {
                            Logs.logWarning("Failed to update branding entries in <blue>" + path.getFileName() + "</blue>");
                            if (Settings.DEBUG.toBool())
                                Logs.debug(e);
                            return 0;
                        }
                    })
                    .sum();
        }
    }

    // Vanilla MC populates these keys from the bundled per-locale language file when the
    // resource pack doesn't override them, so the cleanest "remove branding" is to drop the
    // Oraxen-injected overrides entirely rather than replace them with English literals.
    private static final String[] BRANDED_KEYS = {
            "menu.game",
            "menu.disconnect",
            "menu.returnToGame",
            "resourcePack.server.name"
    };

    private int updateLangFile(Path path) throws IOException {
        JsonObject lang = readLangFile(path);
        boolean updated = false;
        for (String key : BRANDED_KEYS) {
            if (lang.has(key)) {
                lang.remove(key);
                updated = true;
            }
        }

        if (!updated)
            return 0;

        Files.writeString(path, GSON.toJson(lang) + System.lineSeparator(), StandardCharsets.UTF_8);
        return 1;
    }

    private JsonObject readLangFile(Path path) throws IOException {
        if (!Files.exists(path))
            return new JsonObject();

        String content = Files.readString(path, StandardCharsets.UTF_8);
        if (content.isBlank())
            return new JsonObject();

        try {
            JsonElement element = JsonParser.parseString(content);
            if (element.isJsonObject())
                return element.getAsJsonObject();
        } catch (JsonSyntaxException ignored) {
        }

        Logs.logWarning("Skipping invalid JSON while removing branding from <blue>" + path.getFileName() + "</blue>");
        return new JsonObject();
    }
}
