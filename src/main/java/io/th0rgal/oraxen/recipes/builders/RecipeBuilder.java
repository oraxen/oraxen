package io.th0rgal.oraxen.recipes.builders;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.api.OraxenItems;
import io.th0rgal.oraxen.utils.OraxenYaml;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import io.th0rgal.oraxen.utils.logs.Logs;

public abstract class RecipeBuilder {

    // Mutated from commands and inventory events of different players, which on
    // Folia run concurrently on different region threads.
    private static final Map<UUID, RecipeBuilder> MAP = new ConcurrentHashMap<>();

    private Inventory inventory;
    private File configFile;
    private YamlConfiguration config;
    private final String inventoryTitle;
    private final Player player;
    private final String builderName;

    protected RecipeBuilder(Player player, String builderName) {
        this.player = player;
        this.builderName = builderName;
        this.inventoryTitle = switch (builderName) {
            case "shaped", "shapeless" -> "Recipe builder";
            default -> Character.toUpperCase(builderName.charAt(0)) + builderName.substring(1) + " builder";
        };
        UUID playerId = player.getUniqueId();
        RecipeBuilder existingBuilder = MAP.get(playerId);
        inventory = existingBuilder != null && existingBuilder.builderName.equals(builderName)
                ? existingBuilder.inventory
                : createInventory(player, Component.text(inventoryTitle));
        MAP.put(playerId, this);
        player.openInventory(inventory);
    }

    abstract Inventory createInventory(Player player, Component inventoryTitle);

    void close() {
        MAP.remove(player.getUniqueId());
    }

    public abstract boolean saveRecipe(String name);

    public abstract boolean saveRecipe(String name, String permission);

    /**
     * @return the names of required slots that are still empty; the recipe can only be saved when this is empty
     */
    public List<String> getMissingIngredients() {
        return List.of();
    }

    protected Inventory getInventory() {
        return this.inventory;
    }

    protected void setSerializedItem(ConfigurationSection section, @NotNull ItemStack itemStack) {

        // if our itemstack is made using oraxen and is not modified
        if (OraxenItems.exists(itemStack))
            section.set("oraxen-item", OraxenItems.getIdByItem(itemStack));
        // if our itemstack is an unmodified vanilla item outside of amount
        else if (itemStack.isSimilar(new ItemStack(itemStack.getType())))
            section.set("minecraft-type", itemStack.getType().name());
        else section.set("minecraft-item", itemStack);

        if (itemStack.getAmount() > 1) section.set("amount", itemStack.getAmount());
    }

    public YamlConfiguration getConfig() {
        if (configFile == null) {
            configFile = OraxenPlugin.get().getResourceManager()
                    .extractConfiguration("recipes/" + builderName + ".yml");
            config = OraxenYaml.loadConfiguration(configFile);
        }
        return config;
    }

    public boolean saveConfig() {
        if (config == null || configFile == null) return false;
        try {
            config.save(configFile);
            return true;
        } catch (IOException e) {
            Logs.logError("Failed to save the recipe configuration.");
            Logs.debug(e);
            config = null;
            configFile = null;
            return false;
        }
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
        MAP.put(player.getUniqueId(), this);
    }

    public String getInventoryTitle() {
        return inventoryTitle;
    }

    public boolean matchesInventory(Inventory inventory) {
        return this.inventory == inventory;
    }

    public Player getPlayer() {
        return player;
    }

    public void open() {
        player.openInventory(inventory);
    }

    public static RecipeBuilder get(UUID playerUUID) {
        return MAP.get(playerUUID);
    }

    public static void remove(UUID playerUUID) {
        MAP.remove(playerUUID);
    }

    public static void clearAll() {
        MAP.clear();
    }
}
