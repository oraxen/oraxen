package io.th0rgal.oraxen.commands;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.commands.arguments.ArgumentSuggestions;
import io.th0rgal.oraxen.commands.arguments.DoubleArgument;
import io.th0rgal.oraxen.commands.arguments.IntegerArgument;
import io.th0rgal.oraxen.commands.arguments.StringArgument;
import io.th0rgal.oraxen.commands.arguments.TextArgument;
import io.th0rgal.oraxen.configs.Message;
import io.th0rgal.oraxen.configs.MessageStyle;
import io.th0rgal.oraxen.recipes.CustomRecipe;
import io.th0rgal.oraxen.recipes.builders.*;
import io.th0rgal.oraxen.recipes.listeners.RecipesEventsManager;
import io.th0rgal.oraxen.utils.AdventureUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

public class RecipesCommand {
    OraxenCommand getRecipesCommand() {
        return new OraxenCommand("recipes")
                .withPermission("oraxen.command.recipes")
                .withSubcommand(getShowCommand())
                .withSubcommand(getBuilderCommand())
                .withSubcommand(getSaveCommand());
    }

    private OraxenCommand getShowCommand() {
        return new OraxenCommand("show")
                .withPermission("oraxen.command.recipes.show")
                .withArguments(new TextArgument("type").replaceSuggestions(ArgumentSuggestions.strings(info ->
                        ArrayUtils.addAll(new String[]{"all"},
                                RecipesEventsManager.get().getPermittedRecipesName(info.sender()))))
                )
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        List<CustomRecipe> recipes = RecipesEventsManager.get().getPermittedRecipes(player);
                        final String param = (String) args.get("type");
                        if (!"all".equals(param))
                            recipes = recipes.stream().filter(customRecipe ->
                                    customRecipe.getName().equals(param)).toList();
                        if (recipes.isEmpty()) {
                            Message.RECIPE_NO_RECIPE.send(sender);
                            return;
                        }
                        OraxenPlugin.get().getInvManager().getRecipesShowcase(0, recipes).open(player);
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getBuilderCommand() {
        return new OraxenCommand("builder")
                .withPermission("oraxen.command.recipes.builder")
                .withSubcommand(getShapedBuilderCommand())
                .withSubcommand(getShapelessBuilderCommand())
                .withSubcommand(getFurnaceBuilderCommand())
                .withSubcommand(getBlastingBuilderCommand())
                .withSubcommand(getCampfireBuilderCommand())
                .withSubcommand(getSmokingBuilderCommand())
                .withSubcommand(getStonecuttingBuilderCommand())
                .withSubcommand(getSmithingBuilderCommand())
                .withSubcommand(getAnvilBuilderCommand())
                .withSubcommand(getGrindstoneBuilderCommand())
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        final RecipeBuilder recipe = RecipeBuilder.get(player.getUniqueId());
                        if (recipe != null)
                            recipe.open();
                        else
                            Message.RECIPE_NO_BUILDER.send(sender);
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private <T extends RecipeBuilder> void openBuilder(Player player, Class<T> builderType,
                                                       Function<Player, T> factory, Consumer<T> configure) {
        RecipeBuilder existing = RecipeBuilder.get(player.getUniqueId());
        if (builderType.isInstance(existing)) {
            T builder = builderType.cast(existing);
            configure.accept(builder);
            builder.open();
            return;
        }
        T builder = factory.apply(player);
        configure.accept(builder);
    }

    private <T extends CookingBuilder> OraxenCommand getCookingBuilderCommand(String name, Class<T> builderType,
                                                                              Function<Player, T> factory) {
        return new OraxenCommand(name)
                .withPermission("oraxen.command.recipes.builder")
                .withArguments(new IntegerArgument("cookingtime"))
                .withArguments(new DoubleArgument("experience"))
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        int cookingTime = (Integer) args.get("cookingtime");
                        double experience = (Double) args.get("experience");
                        openBuilder(player, builderType, factory, builder -> {
                            builder.setCookingTime(cookingTime);
                            builder.setExperience(experience);
                        });
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getShapedBuilderCommand() {
        return new OraxenCommand("shaped")
                .withPermission("oraxen.command.recipes.builder")
                .executes((sender, args) -> {
                    if (sender instanceof Player player)
                        openBuilder(player, ShapedBuilder.class, ShapedBuilder::new, builder -> {});
                    else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getShapelessBuilderCommand() {
        return new OraxenCommand("shapeless")
                .withPermission("oraxen.command.recipes.builder")
                .executes((sender, args) -> {
                    if (sender instanceof Player player)
                        openBuilder(player, ShapelessBuilder.class, ShapelessBuilder::new, builder -> {});
                    else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getFurnaceBuilderCommand() {
        return getCookingBuilderCommand("furnace", FurnaceBuilder.class, FurnaceBuilder::new);
    }

    private OraxenCommand getBlastingBuilderCommand() {
        return getCookingBuilderCommand("blasting", BlastingBuilder.class, BlastingBuilder::new);
    }

    private OraxenCommand getCampfireBuilderCommand() {
        return getCookingBuilderCommand("campfire", CampfireBuilder.class, CampfireBuilder::new);
    }

    private OraxenCommand getSmokingBuilderCommand() {
        return getCookingBuilderCommand("smoking", SmokingBuilder.class, SmokingBuilder::new);
    }

    private OraxenCommand getStonecuttingBuilderCommand() {
        return new OraxenCommand("stonecutting")
                .withPermission("oraxen.command.recipes.builder")
                .executes((sender, args) -> {
                    if (sender instanceof Player player)
                        openBuilder(player, StonecuttingBuilder.class, StonecuttingBuilder::new, builder -> {});
                    else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getSmithingBuilderCommand() {
        return new OraxenCommand("smithing")
                .withPermission("oraxen.command.recipes.builder")
                .executes((sender, args) -> {
                    if (sender instanceof Player player)
                        openBuilder(player, SmithingBuilder.class, SmithingBuilder::new, builder -> {});
                    else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getAnvilBuilderCommand() {
        return new OraxenCommand("anvil")
                .withPermission("oraxen.command.recipes.builder")
                .withOptionalArguments(new IntegerArgument("experience_cost"))
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        openBuilder(player, AnvilBuilder.class, AnvilBuilder::new, anvil -> {
                            if (args.get("experience_cost") instanceof Integer experienceCost)
                                anvil.setExperienceCost(experienceCost);
                        });
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getGrindstoneBuilderCommand() {
        return new OraxenCommand("grindstone")
                .withPermission("oraxen.command.recipes.builder")
                .withOptionalArguments(new IntegerArgument("experience"))
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        openBuilder(player, GrindstoneBuilder.class, GrindstoneBuilder::new, grindstone -> {
                            if (args.get("experience") instanceof Integer experience)
                                grindstone.setExperience(experience);
                        });
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }

    private OraxenCommand getSaveCommand() {
        return new OraxenCommand("save")
                .withPermission("oraxen.command.recipes.builder")
                .withArguments(new TextArgument("name"))
                .withOptionalArguments(new StringArgument("permission"))
                .executes((sender, args) -> {
                    if (sender instanceof Player player) {
                        final RecipeBuilder recipe = RecipeBuilder.get(player.getUniqueId());
                        if (recipe == null) {
                            Message.RECIPE_NO_BUILDER.send(sender);
                            return;
                        }
                        final String name = (String) args.args()[0];
                        final String permission = (String) args.getOptional("permission").orElse("");
                        final List<String> missing = recipe.getMissingIngredients();
                        if (!missing.isEmpty()) {
                            AdventureUtils.sendMessage(sender, MessageStyle.ERROR.prefixed(
                                    "Cannot save recipe \"<name>\", missing: <missing>",
                                    MessageStyle.value("name", name), MessageStyle.value("missing", String.join(", ", missing))));
                            return;
                        }
                        if (!recipe.saveRecipe(name, permission)) {
                            AdventureUtils.sendMessage(sender, MessageStyle.ERROR.prefixed(
                                    "Failed to save recipe \"<name>\". Check the server logs and try again.",
                                    MessageStyle.value("name", name)));
                            return;
                        }
                        Message.RECIPE_SAVE.send(sender, AdventureUtils.tagResolver("name", name));
                    } else
                        Message.NOT_PLAYER.send(sender);
                });
    }
}
