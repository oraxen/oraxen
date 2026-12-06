package io.th0rgal.oraxen.recipes.loaders;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

public class SmokingLoader extends CookingLoader<SmokingRecipe> {

    public SmokingLoader(ConfigurationSection section) {
        super(section, 100);
    }

    @Override
    protected SmokingRecipe createRecipe(NamespacedKey key, ItemStack result, RecipeChoice input, float experience, int cookingTime) {
        return new SmokingRecipe(key, result, input, experience, cookingTime);
    }
}
