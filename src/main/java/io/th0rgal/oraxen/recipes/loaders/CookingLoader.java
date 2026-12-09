package io.th0rgal.oraxen.recipes.loaders;

import io.th0rgal.oraxen.recipes.RecipeProcessing;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.recipe.CookingBookCategory;

import java.util.Locale;

public abstract class CookingLoader<T extends CookingRecipe<T>> extends RecipeLoader {

    private final int defaultCookingTime;

    protected CookingLoader(ConfigurationSection section, int defaultCookingTime) {
        super(section);
        this.defaultCookingTime = defaultCookingTime;
    }

    protected abstract T createRecipe(NamespacedKey key, ItemStack result, RecipeChoice input, float experience, int cookingTime);

    @Override
    public void registerRecipe() {
        int time = getSection().getInt("cooking-time", getSection().getInt("cookingTime", defaultCookingTime));
        double experience = getSection().getDouble("experience", 0);
        if (time <= 0 || !Double.isFinite(experience) || experience < 0)
            throw new IllegalArgumentException("Recipe '" + getRecipeName() + "' has invalid cooking settings");
        CookingBookCategory category = getCategory();
        T recipe = createRecipe(getUniqueKey(), getValidResult(), getRequiredChoice("input"), (float) experience, time);
        recipe.setGroup(getGroup());
        if (category != null) recipe.setCategory(category);
        RecipeProcessing.register(recipe, recipe.getInputChoice());
        loadRecipe(recipe);
    }

    private CookingBookCategory getCategory() {
        String category = getSection().getString("category");
        if (category == null) return null;
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "food" -> CookingBookCategory.FOOD;
            case "blocks" -> CookingBookCategory.BLOCKS;
            case "misc" -> CookingBookCategory.MISC;
            default -> throw new IllegalArgumentException("Recipe '" + getRecipeName()
                    + "' has an invalid category '" + category + "', expected food, blocks, or misc");
        };
    }
}
