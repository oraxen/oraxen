package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.MessageCopy;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import static io.th0rgal.oraxen.configs.MessageStyle.*;

public enum Message {

    // general
    PREFIX("general.prefix"),
    NO_PERMISSION("general.no_permission"),
    WORK_IN_PROGRESS("general.work_in_progress"),
    NOT_PLAYER("general.not_player"),
    COOLDOWN("general.cooldown"),
    RELOAD("general.reload"),
    RECIPE_RELOAD_REQUIRES_RESTART("general.recipe_reload_requires_restart"),
    REGISTRY_RELOAD_REQUIRES_RESTART("general.registry_reload_requires_restart"),
    PACK_UPLOADING("general.pack_uploading"),
    PACK_NOT_UPLOADED("general.pack_not_uploaded"),
    PACK_UPLOADED("general.pack_uploaded"),
    PACK_REGENERATED("general.pack_regenerated"),
    UPDATING_CONFIG("general.updating_config"),
    REMOVING_CONFIG("general.removing_config"),
    CONFIGS_VALIDATION_FAILED("general.configs_validation_failed"),
    REPAIRED_ITEMS("general.repaired_items"),
    CANNOT_BE_REPAIRED("general.cannot_be_repaired"),
    CANNOT_BE_REPAIRED_INVALID("general.cannot_be_repaired_invalid"),
    UPDATED_ITEMS("general.updated_items"),
    ZIP_BROWSE_ERROR("general.zip_browse_error"),
    BAD_RECIPE("general.bad_recipe"),
    ITEM_NOT_FOUND("general.item_not_found"),
    PLUGIN_HOOKS("general.plugin_hooks"),
    PLUGIN_UNHOOKS("general.plugin_unhooks"),
    NOT_ENOUGH_EXP("general.not_enough_exp"),
    NOT_ENOUGH_SPACE("general.not_enough_space"),
    EXIT_MENU("general.exit_menu"),
    NO_EMOJIS("general.no_emojis"),
    INTRODUCTION_GUIDE("general.introduction_guide"),

    // logs
    PLUGIN_LOADED("logs.loaded"),
    PLUGIN_UNLOADED("logs.unloaded"),
    NO_ARMOR_ITEM("logs.no_armor_item"),
    DUPLICATE_ARMOR_COLOR("logs.duplicate_armor_color"),
    DATAPACK_GENERATED("logs.datapack_generated"),
    INVALID_MATERIAL("logs.invalid_material"),
    IO_ERROR_ADD_PACK_FILE("logs.io_error_add_pack_file"),
    MISSING_LOGS("logs.missing_logs"),
    LOGFILE_DUMPED("logs.logfile_dumped"),
    LOGFILE_MCLOG_ERROR("logs.logfile_mclog_error"),
    LOGFILE_PASTEBIN_ERROR("logs.logfile_pastebin_error"),
    UPDATING_USER_ITEMS("logs.updating_user_items"),
    UPDATING_PLACED_FURNITURES("logs.updating_placed_furnitures"),
    INVALID_BLOCKLOCKER_PROTECTION_TYPE("logs.invalid_blocklocker_protection_type"),
    MMOITEMS_NOT_INSTALLED("logs.mmoitems.not_installed"),
    MMOITEMS_LOADING_ITEM_FAILED("logs.mmoitems.loading_item_failed"),
    MMOITEMS_MISSING_TEMPLATE("logs.mmoitems.missing_template"),
    MMOITEMS_MISSING_ITEM("logs.mmoitems.missing_item"),
    MMOITEMS_MISSING_PLUGIN("logs.mmoitems.missing_plugin"),
    MYTHICCRUCIBLE_LOADING_ITEM_FAILED("logs.mythiccrucible.loading_item_failed"),
    MYTHICCRUCIBLE_MISSING_PLUGIN("logs.mythiccrucible.missing_plugin"),

    // command
    DEBUG_TOGGLE("command.debug.toggle"),
    VERSION("command.version"),
    REMOVE_BRANDING_SUCCESS("command.remove_branding.success"),
    REMOVE_BRANDING_FAILED("command.remove_branding.failed"),
    REMOVE_BRANDING_CONFIRM("command.remove_branding.confirm"),
    REMOVE_DEFAULTS_SUCCESS("command.remove_defaults.success"),
    REMOVE_DEFAULTS_FAILED("command.remove_defaults.failed"),
    REMOVE_DEFAULTS_CONFIRM("command.remove_defaults.confirm"),

    RECIPE_NO_BUILDER("command.recipe.no_builder"),
    RECIPE_NO_FURNACE("command.recipe.no_furnace"),
    RECIPE_NO_NAME("command.recipe.no_name"),
    RECIPE_NO_RECIPE("command.recipe.no_recipes"),
    RECIPE_NO_ITEM("command.recipe.no_item"),
    RECIPE_SAVE("command.recipe.save"),

    GIVE_PLAYER("command.give.player"),
    GIVE_PLAYERS("command.give.players"),
    GIVE_INVALID_AMOUNT("command.give.invalid_amount"),
    TOTEM_ANIMATION_SUCCESS("command.totem_animation.success"),

    DYE_SUCCESS("command.dye.success"),
    DYE_WRONG_COLOR("command.dye.wrong_color"),
    DYE_FAILED("command.dye.failed"),

    HUD_NO_HUD("command.hud.no_hud"),
    HUD_TOGGLE_ON("command.hud.toggle_on"),
    HUD_TOGGLE_OFF("command.hud.toggle_off"),

    GESTURE_CONSOLE("command.gesture.console"),
    GESTURE_NO_GESTURE("command.gesture.no_gesture"),
    GESTURE_OTHERS_DENIED("command.gesture.others_denied"),

    // mechanics
    MECHANICS_NOT_ENOUGH_EXP("mechanics.not_enough_exp"),
    MECHANICS_BACKPACK_STACKED("mechanics.backpack_stacked"),
    MECHANICS_JUKEBOX_NOW_PLAYING("mechanics.jukebox_now_playing");

    private final String path;

    Message(final String path) {
        this.path = path;
    }

    public String getPath() {
        return path;
    }

    // Keep the shipped YAML as the baseline for detecting generated files on upgrade.
    // Only style exact defaults in memory, after validation and before resolving placeholders.
    static void styleDefaults(ConfigurationSection messages, ConfigurationSection bundled, ConfigurationSection english) {
        for (Message message : values()) {
            String key = message.path;
            String template = messages.getString(key);
            String baseline = bundled.getString(key, english.getString(key));
            if (template != null && baseline != null && message.matchesBundledDefault(template, baseline))
                messages.set(key, message.styled(template));
        }
    }

    private boolean matchesBundledDefault(String template, String baseline) {
        return copyMigrated(template).equals(copyMigrated(baseline));
    }

    private boolean usesSentenceStyle() {
        return this != PREFIX && this != EXIT_MENU && this != INTRODUCTION_GUIDE;
    }

    private String copyMigrated(String template) {
        String text = switch (this) {
            case INVALID_MATERIAL -> migrateInvalidMaterial(template);
            case INVALID_BLOCKLOCKER_PROTECTION_TYPE -> migrateInvalidProtectionType(template);
            case BAD_RECIPE -> migrateAccentValue(template, "<recipe>");
            case RECIPE_SAVE -> migrateAccentValue(template, "<name>");
            case LOGFILE_MCLOG_ERROR -> migrateLogfileError(template);
            case INTRODUCTION_GUIDE -> migrateIntroduction(template);
            default -> template;
        };
        return usesSentenceStyle() ? migrateMessageCopy(text) : text;
    }

    private static String migrateMessageCopy(String text) {
        text = MessageCopy.enforce(text);
        return migrateEnglishCopy(text.replace("resource pack not uploaded", "The resource pack was not uploaded")
                .replace("resource pack uploaded to", "The resource pack was uploaded to")
                .replace("resource pack successfully regenerated", "The resource pack was regenerated successfully"));
    }

    private static String migrateIntroduction(String text) {
        return text.replace("...</bold>", ".</bold>")
                .replace("Let's get you started.", "Get started with these resources.");
    }

    private static String migrateEnglishCopy(String text) {
        String[][] replacements = {
                {"You're lacking the permission <b><#43c9fa><permission></#43c9fa></b> to do this", "You do not have the <#43c9fa><permission></#43c9fa> permission"},
                {"This feature is work in progress", "This feature is still in progress"},
                {"Please wait Another <#43c9fa><time></#43c9fa> seconds", "Please wait another <#43c9fa><time></#43c9fa> seconds"},
                {"Automatic upload of the resource pack is enabled, uploading", "The resource pack is being uploaded automatically"},
                {"Configuration option <#43c9fa><option></#43c9fa> not found, adding it", "The configuration option <#43c9fa><option></#43c9fa> was not found and will be added"},
                {"Configuration option <#43c9fa><option></#43c9fa> has been marked for removal, removing it", "The configuration option <#43c9fa><option></#43c9fa> has been marked for removal and will be removed"},
                {"Configurations validation failed, plugin automatically disabled", "Configuration validation failed, so the plugin was disabled automatically"},
                {"An error occured browsing the zip", "An error occurred while browsing the zip file"},
                {"The recipe <#43c9fa><recipe></#43c9fa> is invalid, please ensure all its ingredients exist in your config", "The recipe <#43c9fa><recipe></#43c9fa> is invalid. Ensure that all of its ingredients exist in your config"},
                {"Item <#43c9fa><item></#43c9fa> not found", "The item <#43c9fa><item></#43c9fa> was not found"},
                {"Plugin <#43c9fa><plugin></#43c9fa> detected, enabling hooks", "The plugin <#43c9fa><plugin></#43c9fa> was detected and its hooks were enabled"},
                {"Unhooking plugin <#43c9fa><plugin></#43c9fa>", "Hooks for the plugin <#43c9fa><plugin></#43c9fa> were disabled"},
                {"No item matching <#43c9fa><name></#43c9fa> found. Unable to use <#43c9fa><armor_layer_file></#43c9fa>", "No item matching <#43c9fa><name></#43c9fa> was found, so <#43c9fa><armor_layer_file></#43c9fa> cannot be used"},
                {"Updating all items in player-inventories", "All items in player inventories are being updated"},
                {"Updating all placed furniture", "All placed furniture is being updated"},
                {"Failed to use backup solution with pastebin", "The Pastebin backup could not be used"},
                {"Toggled <#43c9fa><hud_id></#43c9fa> on", "The HUD <#43c9fa><hud_id></#43c9fa> was toggled on"},
                {"Toggled <#43c9fa><hud_id></#43c9fa> off", "The HUD <#43c9fa><hud_id></#43c9fa> was toggled off"},
                {"You cannot change this item's color", "The color of this item cannot be changed"},
                {"Cannot open stacked backpack", "Stacked backpacks cannot be opened"},
                {"Now Playing <#43c9fa><disc></#43c9fa>", "Now playing <#43c9fa><disc></#43c9fa>"}
        };
        for (String[] replacement : replacements)
            text = text.replace(replacement[0], replacement[1]);
        return text;
    }

    private static String replaceInvalidMaterial(String text, String label, String sentence) {
        String[] suffixes = {
                " <minecraft_type>.", " : <minecraft_type>.", ": <minecraft_type>.", "：<minecraft_type>.",
                " <minecraft_type>", " : <minecraft_type>", ": <minecraft_type>", "：<minecraft_type>"
        };
        for (String suffix : suffixes)
            text = text.replace(label + suffix, sentence);
        return text;
    }

    private static String migrateInvalidMaterial(String text) {
        String value = "\"" + ACCENT.tag + "<minecraft_type></#43c9fa>\"";
        text = replaceInvalidMaterial(text, "Invalid material", value + " is an invalid material.");
        text = replaceInvalidMaterial(text, "Neplatný materiál", value + " je neplatný materiál.");
        text = replaceInvalidMaterial(text, "Matériau invalide", value + " est un matériau invalide.");
        text = replaceInvalidMaterial(text, "Ungültiges Material", value + " ist ein ungültiges Material.");
        text = replaceInvalidMaterial(text, "無効な材質", value + "は無効な材質です.");
        text = replaceInvalidMaterial(text, "잘못된 재질", value + "는 잘못된 재질입니다.");
        text = replaceInvalidMaterial(text, "Material inválido", value + " é um material inválido.");
        text = replaceInvalidMaterial(text, "Недопустимый материал", value + " является недопустимым материалом.");
        text = replaceInvalidMaterial(text, "无效的材质", value + "是无效的材质.");
        return replaceInvalidMaterial(text, "無效的材質", value + "是無效的材質.");
    }

    private static String migrateAccentValue(String text, String placeholder) {
        String value = ACCENT.tag + placeholder + "</#43c9fa>";
        if (text.contains(value)) return text;
        text = text.replace("\"" + placeholder + "\"", placeholder)
                .replace("'" + placeholder + "'", placeholder);
        return text.replace(placeholder, value);
    }

    private static String migrateInvalidProtectionType(String text) {
        String value = ACCENT.tag + "<item></#43c9fa>";
        if (!text.contains(value))
            text = text.replace("<item>", value);
        for (String end : new String[]{"</#e73f34>", "</#fa4943>"}) {
            if (!text.endsWith(end) || text.endsWith("." + end) || text.endsWith("。" + end)) continue;
            return text.substring(0, text.length() - end.length()) + "." + end;
        }
        return text;
    }

    private static String fixLogfileGrammar(String text) {
        return text.replace("attempting to using pastebin", "attempting to use pastebin");
    }

    private static String migrateLogfileError(String text) {
        text = fixLogfileGrammar(text);
        String end = "</#f9f178>";
        if (!text.endsWith(end) || text.endsWith("." + end) || text.endsWith("。" + end)) return text;
        return text.substring(0, text.length() - end.length()) + "." + end;
    }

    private String styled(String template) {
        String copy = copyMigrated(template);
        String text = switch (this) {
            case INTRODUCTION_GUIDE -> copy.replace("<gold>", ACCENT.tag).replace(SUCCESS.tag, INFO.tag);
            case VERSION -> copy.replace(SUCCESS.tag, INFO.tag);
            case HUD_TOGGLE_OFF -> copy.replace(ERROR.tag, SUCCESS.tag);
            // Some translations omit the value colors or spell the count placeholder as a color.
            case GIVE_PLAYER, GIVE_PLAYERS -> copy.replace("<#count>", "<count>" + SUCCESS.tag)
                    .replaceAll("(?:<#43c9fa>|<#43fa8c>)?<(player|count|amount)>", ACCENT.tag + "<$1>");
            default -> copy;
        };
        return text.replace("#e73f34", ERROR.hex)
                .replace("#f9f178", WARNING.hex)
                .replace("<#fa9343>", WARNING.tag)
                .replace("<#D5D6D8>", INFO.tag)
                .replace("<dark_purple>", INFO.tag)
                .replace("<gradient:#FA7CBB:#F14658>", ERROR.tag)
                .replace("<#6f737d>", "<gray>")
                .replace("<#43fa8c>", ACCENT.tag)
                .replace("<#fa4362>", ACCENT.tag);
    }

    @Override
    public String toString() {
        return OraxenPlugin.get().getConfigsManager().getLanguage().getString(path);
    }

    public void send(final CommandSender sender, final TagResolver... placeholders) {
        if (sender == null)
            return;
        String lang = toString();
        if (lang == null || lang.isEmpty())
            return;
        AdventureUtils.sendMessage(sender,
                AdventureUtils.MINI_MESSAGE.deserialize(lang, TagResolver.resolver(placeholders)));
    }

    @NotNull
    public final Component toComponent() {
        return AdventureUtils.MINI_MESSAGE.deserialize(toString());
    }

    @NotNull
    public String toSerializedString() {
        return AdventureUtils.LEGACY_SERIALIZER.serialize(toComponent());
    }

    public void log(final TagResolver... placeholders) {
        send(Bukkit.getConsoleSender(), placeholders);
    }

}
