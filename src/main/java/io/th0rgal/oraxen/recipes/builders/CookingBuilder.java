package io.th0rgal.oraxen.recipes.builders;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;


public class CookingBuilder extends RecipeBuilder {

    private int cookingTime;
    private double experience;

    public CookingBuilder(Player player, String builderName) {
        super(player, builderName);
    }

    @Override
    Inventory createInventory(Player player, Component inventoryTitle) {
        return Bukkit.createInventory(player, InventoryType.FURNACE, inventoryTitle);
    }

    @Override
    public boolean saveRecipe(String name) {
        return saveRecipe(name, null);
    }

    @Override
    public boolean saveRecipe(String name, String permission) {

        ItemStack[] content = getInventory().getContents();
        ConfigurationSection newCraftSection = getConfig().createSection(name);
        setSerializedItem(newCraftSection.createSection("result"), content[2]);
        setSerializedItem(newCraftSection.createSection("input"), content[0]);
        newCraftSection.set("cooking-time", cookingTime);
        newCraftSection.set("experience", experience);

        if (permission != null && !permission.isEmpty())
            newCraftSection.set("permission", permission);

        if (!saveConfig()) return false;
        close();
        return true;
    }

    public void setCookingTime(int cookingTime) {
        this.cookingTime = cookingTime;
    }

    public void setExperience(double experience) {
        this.experience = experience;
    }

}
