package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.introduction.IntroductionGuide;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;

public final class SettingsFiles {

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

    public static void removeInventoryCategories(YamlConfiguration settings, File file, Set<String> categories)
            throws IOException {
        if (categories.isEmpty()) return;

        // Edit the original layout on disk without persisting unrelated migrations or defaults.
        YamlConfiguration disk = read(file);
        boolean changed = false;
        for (String layout : List.of("inventory.layout", "inventory-menu.layout", "oraxen_inventory.menu_layout", "gui_inventory")) {
            for (String category : categories) {
                String path = layout + "." + category;
                if (!disk.contains(path)) continue;
                disk.set(path, null);
                changed = true;
            }
        }
        if (changed) save(disk, file);
        for (String category : categories) settings.set("inventory.layout." + category, null);
        Settings.invalidateCache();
    }

    static void migrateIntroductionMarker(YamlConfiguration settings, File folder) throws IOException {
        if (!settings.getBoolean("general.auto-update.settings", true)) return;
        String sent = "general.introduction.console-sent";
        if (settings.getBoolean(sent)) IntroductionGuide.sentMarker(folder).createNewFile();
        settings.set(sent, null);
    }
}
