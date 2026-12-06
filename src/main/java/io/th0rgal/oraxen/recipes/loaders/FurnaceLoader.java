package io.th0rgal.oraxen.recipes.loaders;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

public class FurnaceLoader extends CookingLoader<FurnaceRecipe> {

    public FurnaceLoader(ConfigurationSection section) {
        super(section, 200);
    }

    @Override
    protected FurnaceRecipe createRecipe(NamespacedKey key, ItemStack result, RecipeChoice input, float experience, int cookingTime) {
        return new FurnaceRecipe(key, result, input, experience, cookingTime);
    }
}
