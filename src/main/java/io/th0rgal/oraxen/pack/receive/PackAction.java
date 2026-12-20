package io.th0rgal.oraxen.pack.receive;

import io.th0rgal.oraxen.configs.MessageStyle;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.commands.CommandsParser;
import io.th0rgal.oraxen.utils.logs.Logs;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Locale;

public class PackAction {

    public enum MessageType {
        KICK, CHAT, ACTION_BAR, TITLE
    }

    private final int delay;

    private String soundType;
    private float soundVolume;
    private float soundPitch;

    private MessageType messageType;
    private Component messageContent;

    private final CommandsParser commandsParser;

    public PackAction(ConfigurationSection configurationSection, TagResolver tagResolver) {

        delay = configurationSection.getInt("delay", 0);

        if (configurationSection.isConfigurationSection("sound")) {
            ConfigurationSection soundSection = configurationSection.getConfigurationSection("sound");
            assert soundSection != null;
            soundType = !soundSection.getBoolean("enabled", true) ? null : soundSection.getString("type");
            soundVolume = (float) soundSection.getDouble("volume");
            soundPitch = (float) soundSection.getDouble("pitch");
        }

        if (configurationSection.isConfigurationSection("message")) {
            ConfigurationSection messageSection = configurationSection.getConfigurationSection("message");
            assert messageSection != null;
            if (messageSection.getBoolean("enabled", false)) {
                messageType = parseMessageType(messageSection);
                messageContent = parseMessage(messageSection, messageType, tagResolver);
            }
        }

        commandsParser = new CommandsParser(configurationSection.getConfigurationSection("commands"), tagResolver);
    }

    private static Component parseMessage(ConfigurationSection section, MessageType type, TagResolver resolver) {
        String content = section.getString("content", "");
        String path = section.getCurrentPath() + ".content";
        String defaultContent = defaultContent(path);
        if (defaultContent == null || !migrateDefaultContent(content).equals(defaultContent))
            return AdventureUtils.MINI_MESSAGE.deserialize(content, resolver);

        // Keep the click and hover events on the retry link, including the hover text's own color.
        String template = defaultContent.replace("<red><bold>", "<accent><bold>")
                .replace("<red>", "<error>").replace("</red>", "</error>")
                .replace("<green>", "<accent>");
        return MessageStyle.parse(type == MessageType.CHAT ? "<prefix>" + template : template, resolver);
    }

    private static String defaultContent(String path) {
        if (path.contains(".loaded.")) return "<#55ffa4><bold>The resource pack was loaded.";
        if (path.contains(".accepted.")) return "<#55ffa4><bold>The resource pack was accepted.";
        if (path.contains(".denied."))
            return "<red>You refused the resource pack, but it is required to see the new items. Please </red><click:run_command:'/oraxen pack send'><hover:show_text:'<green>Display more information'><green><bold>CLICK HERE</bold></hover></click> <red>or type <bold>/oraxen pack send</bold>.";
        if (path.contains(".failed-download."))
            return "<red>The resource pack download failed, but it is required to see the new items. Please </red><click:run_command:'/oraxen pack send'><hover:show_text:'<red>Loading the resource pack in game can cause lag'><red><bold>CLICK HERE</bold></hover></click> <red>to retry or type <bold>/oraxen pack send</bold>.";
        return null;
    }

    private static String migrateDefaultContent(String content) {
        content = content.replace("ResourcePack", "resource pack")
                .replace("resource pack loaded", "The resource pack was loaded.")
                .replace("resource pack accepted", "The resource pack was accepted.")
                .replace("You refused the resource pack, but you need it in order to see the new items. Please ",
                        "You refused the resource pack, but it is required to see the new items. Please ")
                .replace("You failed to download the resource pack, but you need it in order to see the new items. Please ",
                        "The resource pack download failed, but it is required to see the new items. Please ");
        return content.endsWith("</bold>") ? content + "." : content;
    }

    private static MessageType parseMessageType(ConfigurationSection messageSection) {
        String type = messageSection.getString("type");
        if (type != null) {
            try {
                return MessageType.valueOf(type.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
        }
        Logs.logWarning("Invalid message type '<blue>" + type + "</blue>' at <blue>" + messageSection.getCurrentPath() + "</blue>.type. Falling back to CHAT.");
        return MessageType.CHAT;
    }

    public int getDelay() {
        return delay;
    }

    public boolean hasSound() {
        return soundType != null;
    }

    public void playSound(Player player, Location location) {
        AdventureUtils.playSound(player, location, soundType, Sound.Source.MASTER, soundVolume, soundPitch);
    }

    public boolean hasMessage() {
        return messageContent != null;
    }

    public MessageType getMessageType() {
        return messageType;
    }

    public Component getMessageContent() {
        return messageContent;
    }

    public CommandsParser getCommandsParser() {
        return commandsParser;
    }
}
