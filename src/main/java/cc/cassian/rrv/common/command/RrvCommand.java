package cc.cassian.rrv.common.command;

import cc.cassian.rrv.common.config.ServerConfigs;
import cc.cassian.rrv.common.network.RrvNetworkManager;
import cc.cassian.rrv.common.network.payload.sharing.ClientboundShareRecipePayload;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import cc.cassian.rrv.common.recipe.ServerRecipeManager;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
//? if >=26.4 {
/*import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.commands.CommandPermissionLevels;
*///?} else {
import java.util.function.Predicate;
import cc.cassian.rrv.common.recipe.util.RrvUtil;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
//?}
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.util.Set;
import java.util.concurrent.CompletableFuture;


import static net.minecraft.commands.Commands.argument;

public class RrvCommand {

    //? if >=26.4 {
    /*public static final PermissionProviderCheck<CommandSourceStack> HAS_PERMISSION = Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);
    *///?} else {
    public static final Predicate<CommandSourceStack> HAS_PERMISSION = RrvUtil::hasPermission;
    //?}


    /// Reloads all recipes and sends them to all clients
    ///
    /// **Note**: This does include deleting the cache and loading all recipes again, but it does not
    /// include a server reload (so recipes that depend on the vanilla recipe manager might be unaffected until
    /// the server is fully reloaded)
    private static int reloadRecipes(CommandContext<CommandSourceStack> context) {
        ServerRecipeManager.INSTANCE.reloadRecipes();
        ServerRecipeManager.INSTANCE.broadcastAllRecipes();
        context.getSource().sendSuccess(() -> Component.translatable("commands.rrv.reloadedRecipes"), true);
        return 1;
    }

    /// Sends the current list of all "item-variants" (stack-sensitives) to all clients
    ///
    /// **Note**: Does not actively update the list of stack-sensitives since this is done by the server recipe manager
    /// on a server reload (via ReloadCallback)
    private static int reloadStackSensitives(CommandContext<CommandSourceStack> context){
        ServerRecipeManager.INSTANCE.broadcastStackSensitives();
        context.getSource().sendSuccess(() -> Component.translatable("commands.rrv.reloadedStackSensitives"), true);
        return 1;
    }

    public static void register(CommandDispatcher<CommandSourceStack> commandDispatcher) {
        commandDispatcher.register(
                Commands.literal("rrv")
                        .then(RrvCommand.shareRecipe())
        );
        commandDispatcher.register(
                Commands.literal("rrv_admin")
                        .requires(HAS_PERMISSION)
                        .then(RrvCommand.shareRecipeConfig())
                        //? fabric {
                        .then(RrvCommand.syncRecipeSerializer())
                        //?} else {
                        /*.then(RrvCommand.syncRecipeType())
                        *///?}
//                        .then(Commands.literal("reloadRecipes").executes(RrvCommand::reloadRecipes)) removed as there's not much use post RRV 8
                        .then(Commands.literal("reload_stack_sensitives").executes(RrvCommand::reloadStackSensitives))
        );
    }

    private static ArgumentBuilder<CommandSourceStack, ?> shareRecipe() {
        //~ if >=26.4 'StringArgumentType.string'->'StringArgument.string'
        return Commands.literal("share_recipe").then(argument("id", StringArgumentType.string())
                .executes(context -> {
                    if (!ServerConfigs.SERVER_SETTINGS.isRecipeSharing()) {
                        context.getSource().sendFailure(Component.translatableWithFallback("rrv.sharing.denied","Recipe sharing is not enabled on this server"));
                        return -1;
                    }
                    //~ if >=26.4 'StringArgumentType.getString'->'StringArgument.getString'
                    final String text = StringArgumentType.getString(context, "id");
                    final Identifier id = Identifier.tryParse(text);
                    if (id == null) return -1;
                    ServerRecipeManager.INSTANCE.getServer().getPlayerList().getPlayers().forEach(player -> {
                        if (RrvNetworkManager.canSend(player, ClientboundShareRecipePayload.TYPE)) {
                            Entity source = context.getSource().getEntity();
                            var uuid = source != null ? source.getUUID().toString() : "";
                            RrvNetworkManager.INSTANCE.sendPacket(player, new ClientboundShareRecipePayload(id, uuid, context.getSource().getDisplayName()));
                        }
                    });
                    return 1;
        }));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> shareRecipeConfig() {
        //~ if >=26.4 'BoolArgumentType.'->'BooleanArgument.'
        return Commands.literal("recipe_sharing").then(argument("enabled", BoolArgumentType.bool())
                .executes(context -> {
                    //~ if >=26.4 'BoolArgumentType.'->'BooleanArgument.'
                    final boolean enabled = BoolArgumentType.getBool(context, "enabled");
                    ServerConfigs.SERVER_SETTINGS.setRecipeSharing(enabled);
                    context.getSource().sendSuccess(()-> Component.literal("Recipe sharing has been %s on this server".formatted(enabled ? "enabled" : "disabled")), true);
                    return 1;
                }));
    }

    //? fabric {
    private static ArgumentBuilder<CommandSourceStack, ?> syncRecipeSerializer() {
        return Commands.literal("sync_recipe_serializer").then(argument("serializer", IdentifierArgument.id())
                .suggests(RECIPE_SERIALIZERS)
                .executes(context -> {
                    final Identifier enabled = IdentifierArgument.getId(context, "serializer");

                    if (ServerConfigs.SERVER_SETTINGS.getSynchronizedRecipeSerializers().contains(enabled)) {
                        context.getSource().sendSuccess(()-> Component.literal("Recipe serializer %s is already synchronized on this server.".formatted(enabled)), true);
                    } else if (BuiltInRegistries.RECIPE_SERIALIZER.get(enabled).isPresent()) {
                        ServerConfigs.SERVER_SETTINGS.addRecipeSerializer(enabled);
                        context.getSource().sendSuccess(()-> Component.literal("Recipe serializer %s is now synchronized on this server.".formatted(enabled)), true);
                    } else {
                        context.getSource().sendFailure(Component.literal("Recipe serializer %s is not present on this server.".formatted(enabled)));
                    }
                    return 1;
                }));
    }


    //? if >=26.4 {
    /*public static final SuggestionProvider<CommandSourceStack> RECIPE_SERIALIZERS = SuggestionProviders.serverOnly(
            (server, ctx, builder) -> SuggestionContext.suggest(
                    BuiltInRegistries.RECIPE_SERIALIZER.keySet().stream().map(Identifier::toString), builder
            )
    );
    *///?} else {
    public static final SuggestionProvider<CommandSourceStack> RECIPE_SERIALIZERS = new RecipeSerializerSuggestionProvider();
    public static class RecipeSerializerSuggestionProvider implements SuggestionProvider<CommandSourceStack> {
        @Override
        public CompletableFuture<Suggestions> getSuggestions(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {

            Set<Identifier> recipeSerializers = BuiltInRegistries.RECIPE_SERIALIZER.keySet();

            for (Identifier serializer : recipeSerializers) {
                builder.suggest(serializer.toString());
            }

            // Lock the suggestions after we've modified them.
            return builder.buildFuture();
        }
    }
    //?}

    //?} else {
    /*private static ArgumentBuilder<CommandSourceStack, ?> syncRecipeType() {
        return Commands.literal("sync_recipe_type").then(argument("type", IdentifierArgument.id())
                .suggests(RECIPE_TYPES)
                .executes(context -> {
                    final Identifier enabled = IdentifierArgument.getId(context, "type");

                    if (ServerConfigs.SERVER_SETTINGS.getSynchronizedRecipeTypes().contains(enabled)) {
                        context.getSource().sendSuccess(()-> Component.literal("Recipe type %s is already synchronized on this server.".formatted(enabled)), true);
                    } else if (BuiltInRegistries.RECIPE_SERIALIZER.get(enabled).isPresent()) {
                        ServerConfigs.SERVER_SETTINGS.addRecipeType(enabled);
                        context.getSource().sendSuccess(()-> Component.literal("Recipe type %s is now synchronized on this server.".formatted(enabled)), true);
                    } else {
                        context.getSource().sendFailure(Component.literal("Recipe type %s is not present on this server.".formatted(enabled)));
                    }
                    return 1;
                }));
    }

    //? if >=26.4 {
    /^public static final SuggestionProvider<CommandSourceStack> RECIPE_TYPES = SuggestionProviders.serverOnly(
            (server, ctx, builder) -> SuggestionContext.suggest(
                    BuiltInRegistries.RECIPE_TYPE.keySet().stream().map(Identifier::toString), builder
            )
    );
    ^///?} else {
    public static final SuggestionProvider<CommandSourceStack> RECIPE_TYPES = new RecipeTypeSuggestionProvider();

    public static class RecipeTypeSuggestionProvider implements SuggestionProvider<CommandSourceStack> {
        @Override
        public CompletableFuture<Suggestions> getSuggestions(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {

            Set<Identifier> recipeSerializers = BuiltInRegistries.RECIPE_TYPE.keySet();

            for (Identifier type : recipeSerializers) {
                builder.suggest(type.toString());
            }

            // Lock the suggestions after we've modified them.
            return builder.buildFuture();
        }
    }
    //?}


    *///?}

}
