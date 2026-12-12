package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.introduction.IntroductionGuide;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

final class SettingsFiles {

    private SettingsFiles() {
    }

    // An unreadable destination must never be treated as an empty config during a migration.
    static YamlConfiguration read(File file) throws IOException {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
        } catch (InvalidConfigurationException exception) {
            throw new IOException("Invalid YAML in " + file, exception);
        }
        return config;
    }

    static void save(YamlConfiguration config, File file) throws IOException {
        var target = file.exists() ? file.toPath().toRealPath() : file.toPath();
        var temp = Files.createTempFile(target.getParent(), file.getName(), ".tmp");
        try {
            Files.writeString(temp, config.saveToString());
            if (Files.exists(target) && Files.getFileStore(target).supportsFileAttributeView("posix"))
                Files.setPosixFilePermissions(temp, Files.getPosixFilePermissions(target));
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static YamlConfiguration splitInventory(YamlConfiguration settings, File folder, YamlConfiguration defaults)
            throws IOException {
        boolean write = settings.getBoolean("general.auto-update.settings", true);
        String sent = "general.introduction.console-sent";
        if (write) {
            if (settings.getBoolean(sent)) IntroductionGuide.sentMarker(folder).createNewFile();
            settings.set(sent, null);
        }

        File file = new File(folder, "inventory.yml");
        ConfigurationSection previous = settings.getConfigurationSection("inventory");
        YamlConfiguration menu = file.exists() ? read(file) : new YamlConfiguration();
        String before = menu.saveToString();
        if (previous != null) {
            // The old default filled five rows. Derive it from the row count on future edits.
            if (previous.getInt("slots") == 45 && previous.getInt("rows", 6) == 6)
                previous.set("slots", null);
            // An explicitly empty layout also overrides the legacy layout.
            ConfigurationSection layout = menu.getConfigurationSection("inventory.layout");
            copyMissing(menu, settings, layout == null || !layout.getKeys(false).isEmpty());
        }
        SettingsMigration.refreshBundledComments(menu, defaults);
        copyMissing(menu, defaults, !file.exists() && previous == null);

        // Commit the destination first. A retry after a failed settings save preserves the new file.
        if (write && !before.equals(menu.saveToString())) save(menu, file);
        settings.set("inventory", null);
        return menu;
    }

    private static void copyMissing(YamlConfiguration target, YamlConfiguration source, boolean includeLayout) {
        for (String path : source.getKeys(true)) {
            if (!path.equals("inventory") && !path.startsWith("inventory.")) continue;
            if (!includeLayout && path.startsWith("inventory.layout")) continue;
            if (target.contains(path, true)) continue;
            if (source.isConfigurationSection(path)) target.createSection(path);
            else target.set(path, source.get(path));
            target.setComments(path, source.getComments(path));
            target.setInlineComments(path, source.getInlineComments(path));
        }
    }
}
