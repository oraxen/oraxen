package io.th0rgal.oraxen.recipes.loaders;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.CampfireRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

public class CampfireLoader extends CookingLoader<CampfireRecipe> {

    public CampfireLoader(ConfigurationSection section) {
        super(section, 600);
    }

    @Override
    protected CampfireRecipe createRecipe(NamespacedKey key, ItemStack result, RecipeChoice input, float experience, int cookingTime) {
        return new CampfireRecipe(key, result, input, experience, cookingTime);
    }
}
