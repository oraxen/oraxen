package io.th0rgal.oraxen.recipes.loaders;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

public class BlastingLoader extends CookingLoader<BlastingRecipe> {

    public BlastingLoader(ConfigurationSection section) {
        super(section, 100);
    }

    @Override
    protected BlastingRecipe createRecipe(NamespacedKey key, ItemStack result, RecipeChoice input, float experience, int cookingTime) {
        return new BlastingRecipe(key, result, input, experience, cookingTime);
    }
}
