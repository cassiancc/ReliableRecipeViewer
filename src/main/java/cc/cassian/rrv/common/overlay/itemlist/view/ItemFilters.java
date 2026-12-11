package cc.cassian.rrv.common.overlay.itemlist.view;

import cc.cassian.rrv.client.builtin.BuiltInReliableRecipeViewerClientIntegration;
import cc.cassian.rrv.client.util.RRVClientUtil;
import cc.cassian.rrv.common.RRVPlatform;
import cc.cassian.rrv.common.ReliableRecipeViewer;
import cc.cassian.rrv.common.config.Configs;
import cc.cassian.rrv.common.config.options.IndexSource;
import cc.cassian.rrv.common.gui.ClientConfigScreen;
import cc.cassian.rrv.common.integration.ModCompat;
import cc.cassian.rrv.common.integration.jei.JeiCompatibilityUtil;
import cc.cassian.rrv.common.integration.polymer.PolymerHelpers;
import cc.cassian.rrv.client.recipe.ClientRecipeCache;
import cc.cassian.rrv.client.recipe.ClientRecipeManager;
import cc.cassian.rrv.client.recipe.ResourceRecipeManager;
import cc.cassian.rrv.common.recipe.ItemViewRecipes;
import cc.cassian.rrv.common.recipe.stackgroup.StackGroupManager;
import cc.cassian.rrv.common.recipe.util.RrvUtil;
import com.google.common.collect.HashMultimap;
import com.google.gson.*;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.DynamicOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;

public class ItemFilters {

    public static final HashMultimap<Item, String> ALIASES = HashMultimap.create();
    /// A list of [ItemStack]s that can be shown in the item view. Cleared when the player disconnects from a world, reloads resource packs, or changes the index source. Rebuilt by calling [ItemFilters#fullStackList()].
    private static volatile @Nullable List<ItemStack> cachedStacks;
    /// A list of [ItemStack]s from the Unique Recipe Output index soruce.
    private static volatile @Nullable List<ItemStack> cachedRecipeOutputs;
    private static volatile long cacheGeneration;

    private record IndexInput(List<ItemStack> creative, Map<Item, List<ItemStack>> registry,
                              @Nullable List<ItemStack> recipeOutputs, boolean buildRecipeOutputs,
                              List<BiPredicate<ItemStack, ItemStack>> checks,
                              Map<Identifier, Resource> resources, DynamicOps<JsonElement> ops,
                              boolean polymer, long generation) {}

    private record IndexResult(List<ItemStack> stacks, @Nullable List<ItemStack> recipeOutputs) {}
    private record PreparedIndex(IndexResult result, List<String> outputNames) {}

    @ApiStatus.Internal
    public static Runnable RESET_OVERLAY = () -> {};

    /// Standard filtering for single-word searches.
    public static List<ItemStack> filter(String newQuery) {
        String query = RrvUtil.lowercaseSubstring(newQuery);
        for (PrefixedFilter value : PrefixedFilter.values()) {
            if (newQuery.startsWith(value.prefix())) {
                return value.filter().apply(query);
            }
        }
        return ItemFilters.defaultFilter(newQuery);
    }

    /// Advanced filtering for multi-word searches.
    public static boolean advancedFilter(List<ItemStack> availableItems, String newQuery) {
        boolean filtered = false;
        String query = RrvUtil.lowercaseSubstring(newQuery);
        for (PrefixedFilter value : PrefixedFilter.values()) {
            if (newQuery.startsWith(value.prefix())) {
                availableItems.removeIf(stack-> !value.advancedFilter().apply(stack, query));
                filtered = true;
            }
        }
        return filtered;
    }

    /// Filters just by the items display name and tooltip
    /// @param query The query
    /// @return A list of matching item stacks
    public static List<ItemStack> defaultFilter(String query) {
        if (query.isEmpty()) return fullStackList();
        List<ItemStack> firstPrio = new ArrayList<>(); // exact matches
        List<ItemStack> secondPrio = new ArrayList<>(); // partial matches, aliases, tooltips
        List<ItemStack> thirdPrio = new ArrayList<>(); // single word matches, partial tooltip matches

        for (ItemStack stack : fullStackList()) {

            String itemName = stack.getDisplayName().getString().toLowerCase(Locale.ROOT);
            Set<String> aliases = ALIASES.get(stack.getItem());

            String lowerCaseQuery = query.toLowerCase(Locale.ROOT);
            if (itemName.startsWith(lowerCaseQuery))
                firstPrio.add(stack);
            else if (itemName.contains(lowerCaseQuery))
                secondPrio.add(stack);
            else if (lowerCaseQuery.contains(" ") && Arrays.stream(lowerCaseQuery.split(" ")).allMatch(itemName::contains)) {
                thirdPrio.add(stack);
            }
            else if (!aliases.isEmpty()) {
                aliases.forEach(alias -> {
                    if (alias.toLowerCase(Locale.ROOT).contains(lowerCaseQuery)) {
                        if (!secondPrio.contains(stack))
                            secondPrio.add(stack);
                    }
                });
            }
            else if (Configs.CLIENT_SETTINGS.isSearchTooltips()) {
                int compCheck = ItemFilters.getTooltipMatch(stack, query);
                if (compCheck == 1)
                    secondPrio.add(stack);
                if (compCheck == 2)
                    thirdPrio.add(stack);
            }
        }

        List<ItemStack> results = new ArrayList<>();
        results.addAll(firstPrio);
        results.addAll(secondPrio);
        results.addAll(thirdPrio);
        return results;
    }

    /// Filters by mod namespace
    /// @param query The query
    /// @return A list of matching item stacks
    public static List<ItemStack> modNamespace(String query) {

        List<ItemStack> firstPrio = new ArrayList<>();
        List<ItemStack> secondPrio = new ArrayList<>();

        for (ItemStack stack : fullStackList()) {

            String modNamespace = RRVPlatform.INSTANCE.getModNamespaceForItem(stack);
            if (modNamespace == null)
                continue;

            modNamespace = modNamespace.toLowerCase(Locale.ROOT);

            if (modNamespace.startsWith(query))
                add(firstPrio, stack);
            else if (modNamespace.contains(query))
                add(secondPrio, stack);

        }

		List<ItemStack> results = new ArrayList<>(firstPrio);
        secondPrio.stream().filter(o -> !results.contains(o)).forEach(results::add);

        return results;
    }

    private static void add(List<ItemStack> results, ItemStack stack) {
        if (!results.contains(stack)) {
            results.add(stack);
        }
    }

    /// Filters by mod name
    /// @param stack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the mod name
    public static boolean modNamespace(ItemStack stack, String query) {
        String modNamespace = RRVPlatform.INSTANCE.getModNamespaceForItem(stack);
        if (modNamespace == null)
            return false;

        modNamespace = modNamespace.toLowerCase(Locale.ROOT);

        return modNamespace.startsWith(query) || modNamespace.contains(query);
    }

    /// Filters by Identifier (item id)
    /// @param query The query
    /// @return A list of matching item stacks
    public static List<ItemStack> id(String query) {
        List<ItemStack> firstPrio = new ArrayList<>();
        List<ItemStack> secondPrio = new ArrayList<>();

        for (ItemStack stack : fullStackList()) {

            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);

            if (itemId.startsWith(query))
                add(firstPrio, stack);
            else if (itemId.contains(query))
                add(secondPrio, stack);
        }

        List<ItemStack> results = new ArrayList<>(firstPrio);
        secondPrio.stream().filter(o -> !results.contains(o)).forEach(results::add);
        return results;
    }

    /// Filters by [Identifier] (item id)
    /// @param stack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the item id
    public static boolean id(ItemStack stack, String query) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT).contains(query);
    }

    /// Filters by [CreativeModeTab] (creative tab)
    /// @param query The query
    /// @return A list of item stacks from all creative groups with matching names.
    public static List<ItemStack> creativeTab(String query) {
        ArrayList<ItemStack> stacks = new ArrayList<>();
        for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
            if (tab.getType() != CreativeModeTab.Type.SEARCH && tab.getDisplayName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                stacks.addAll(tab.getDisplayItems());
            }
        }
        return stacks;
    }

    /// Filters by [CreativeModeTab] (creative tab)
    /// @param stack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the item id
    public static boolean creativeTab(ItemStack stack, String query) {
        for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
            if (tab.getType() != CreativeModeTab.Type.SEARCH && tab.getDisplayName().getString().toLowerCase(Locale.ROOT).contains(query) && tab.contains(stack)) {
                return true;
            }
        }
        return false;
    }

    /// Filters by an item's tags
    /// @param query The query
    /// @return A list of matching item stacks
    public static List<ItemStack> tag(String query) {
        List<ItemStack> results = new ArrayList<>();

        for (ItemStack itemStack : fullStackList()) {
            //~ if >26 'getTags' -> 'tags'
            if (itemStack.tags().anyMatch(tag->tag.location().toString().toLowerCase(Locale.ROOT).contains(query))) {
                results.add(itemStack);
            }
        }

        return results;
    }

    /// Filters by an item's tags
    /// @param itemStack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the items tags
    public static boolean tag(ItemStack itemStack, String query) {
        AtomicBoolean result = new AtomicBoolean(false);

        //~ if >26 'getTags' -> 'tags'
        if (itemStack.tags().anyMatch(tag->tag.location().toString().toLowerCase(Locale.ROOT).contains(query))) {
            result.set(true);
        }

        return result.get();
    }


    /// Filters by data component
    /// @param query The query
    /// @return A list of matching item stacks
    public static List<ItemStack> component(String query) {
        List<ItemStack> firstPrio = new ArrayList<>();
        List<ItemStack> secondPrio = new ArrayList<>();
        List<ItemStack> thirdPrio = new ArrayList<>();

        for (ItemStack stack : fullStackList()) {

            for (TypedDataComponent<?> component : stack.getComponents()) {
                String componentId = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component.type()).getPath().toString().toLowerCase(Locale.ROOT);

                if (componentId.equals(query))
                    add(firstPrio, stack);
                else if (componentId.startsWith(query))
                    add(secondPrio, stack);
                else if (componentId.contains(query))
                    add(thirdPrio, stack);
            }
        }

        List<ItemStack> results = new ArrayList<>(firstPrio);
        secondPrio.stream().filter(o -> !results.contains(o)).forEach(results::add);
        thirdPrio.stream().filter(o -> !results.contains(o)).forEach(results::add);
        return results;
    }

    /// Filters by an item's tags
    /// @param itemStack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the items tags
    public static boolean component(ItemStack itemStack, String query) {
        AtomicBoolean result = new AtomicBoolean(false);

        if (itemStack.getComponents().stream().anyMatch(tag->BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(tag.type()).toString().toLowerCase(Locale.ROOT).contains(query))) {
            result.set(true);
        }

        return result.get();
    }

    /// Filters by [String] (color)
    /// @param query The query
    /// @return A list of matching color
    public static List<ItemStack> color(String query) {
        if (!ModCompat.JEI) return List.of();
        List<ItemStack> firstPrio = new ArrayList<>();
        List<ItemStack> secondPrio = new ArrayList<>();

        for (ItemStack stack : fullStackList()) {

            String itemId = JeiCompatibilityUtil.getColorName(stack).toLowerCase(Locale.ROOT);

            if (itemId.startsWith(query))
                add(firstPrio, stack);
            else if (itemId.contains(query))
                add(secondPrio, stack);
        }

        List<ItemStack> results = new ArrayList<>(firstPrio);
        secondPrio.stream().filter(o -> !results.contains(o)).forEach(results::add);
        return results;
    }

    /// Filters by [String] (color)
    /// @param stack The item stack
    /// @param query The query
    /// @return Whether the item stack matches the color
    public static boolean color(ItemStack stack, String query) {
        if (!ModCompat.JEI) return true;
        return JeiCompatibilityUtil.getColorName(stack).toLowerCase(Locale.ROOT).contains(query);
    }

    /// Returns the matching level of the item stack's tooltip with the query
    ///
    /// @param stack The item stack
    /// @param query The query
    /// @return 0 means no match; 1 means first priority; 2 means second priority
    ///
    /// Used for correct listing of item stacks by match accuracy
    static int getTooltipMatch(ItemStack stack, String query) {

        List<Component> lore = RRVClientUtil.getTooltipFromItem(stack);

        return getListMatch(lore, query);
    }

    static int getListMatch(List<Component> list, String query) {
        for (Component line : list) {
            Integer x = getMatch(query, line);
            if (x != null) return x;
        }

        return 0;
    }

    private static @Nullable Integer getMatch(String query, Component line) {
        if (line.getContents() instanceof TranslatableContents translatableContents) {
            var key = RrvUtil.get(translatableContents.getKey()).toLowerCase(Locale.ROOT);
            if (key.startsWith(query))
                return 1;

            if (key.contains(query))
                return 2;

            for (Object arg : translatableContents.getArgs()) {
                if (arg instanceof Component component) {
                    return getMatch(query, component);
                }
            }
        } else if (line.getContents() instanceof PlainTextContents.LiteralContents(String text)) {
            if (text.startsWith(query))
                return 1;
            if (text.contains(query))
                return 2;
        }
        return null;
    }

    /// @return An unmodifiable snapshot of all items that can be displayed in the ViewOverlay.
    ///
    /// **Also includes all stack-sensitives**
    public static List<ItemStack> fullStackList() {
        if (needsCache()) {
            ReliableRecipeViewer.LOGGER.debug("RRV: Rebuilding cached index!");
            IndexInput input = captureIndexInput();
            IndexResult result = buildIndex(input);
            result = mergeRecipeOutputs(input, prepareIndex(input, result));
            if (input.polymer())
                PolymerHelpers.polymerFilter(result.stacks());
            Map<Item, Collection<String>> aliases = new IdentityHashMap<>();
            ResourceRecipeManager.replaceIndex(result.stacks(), input.resources(), input.ops(),
                    (item, values) -> aliases.computeIfAbsent(item, ignored -> new HashSet<>()).addAll(values));
            synchronized (ItemFilters.class) {
                if (input.generation() == cacheGeneration) {
                    aliases.forEach(cc.cassian.rrv.api.recipe.ItemView::addAliases);
                    if (result.recipeOutputs() != null)
                        cachedRecipeOutputs = result.recipeOutputs();
                    cachedStacks = List.copyOf(result.stacks());
                }
            }
        }
        List<ItemStack> result = cachedStacks;
        if (result == null)
            throw new IllegalStateException("Item index invalidated while being built");
        return result;
    }

    /// Builds the index without blocking the client on deduplication or resource-pack parsing.
    /// Creative tab updates, Polymer callbacks, and cache publication stay on the client thread.
    static CompletableFuture<Boolean> buildIndexAsync() {
        final IndexInput input;
        try {
            input = captureIndexInput();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
        return CompletableFuture.supplyAsync(() -> buildIndex(input), Util.backgroundExecutor())
                .thenApplyAsync(result -> input.generation() == cacheGeneration ? prepareIndex(input, result) : null,
                        Minecraft.getInstance())
                .thenApplyAsync(prepared -> prepared == null ? null : mergeRecipeOutputs(input, prepared),
                        Util.backgroundExecutor())
                .thenApplyAsync(result -> {
                    if (result == null || input.generation() != cacheGeneration)
                        return null;
                    if (input.polymer())
                        PolymerHelpers.polymerFilter(result.stacks());
                    return result;
                }, Minecraft.getInstance())
                .thenApplyAsync(result -> {
                    if (result == null)
                        return null;
                    Map<Item, Collection<String>> aliases = new IdentityHashMap<>();
                    ResourceRecipeManager.replaceIndex(result.stacks(), input.resources(), input.ops(),
                            (item, values) -> aliases.computeIfAbsent(item, ignored -> new HashSet<>()).addAll(values));
                    return Map.entry(result, aliases);
                }, Util.backgroundExecutor())
                .thenApplyAsync(result -> {
                    synchronized (ItemFilters.class) {
                        if (result == null || input.generation() != cacheGeneration)
                            return false;
                        result.getValue().forEach(cc.cassian.rrv.api.recipe.ItemView::addAliases);
                        if (result.getKey().recipeOutputs() != null)
                            cachedRecipeOutputs = result.getKey().recipeOutputs();
                        cachedStacks = List.copyOf(result.getKey().stacks());
                    }
                    return true;
                }, Minecraft.getInstance());
    }

    private static IndexInput captureIndexInput() {
        List<ItemStack> creative = new ArrayList<>();
        if (Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.CREATIVE)) {
            Player player = RRVClientUtil.player();
            if (player != null && !player.hasInfiniteMaterials()) {
                CreativeModeTabs.tryRebuildTabContents(player.level().enabledFeatures(),
                        RRVClientUtil.showOperatorItems(player), player.registryAccess());
            }
            for (ItemStack stack : CreativeModeTabs.searchTab().getSearchTabDisplayItems()) {
                ItemStack copy = stack.copy();
                //? fabric {
                creative.add(RRVClientUtil.applyPolymerCheck(copy));
                //?} else {
                /*creative.add(copy);
                *///?}
            }
        }

        long generation = cacheGeneration;
        Map<Item, List<ItemStack>> registry = new LinkedHashMap<>();
        if (Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.REGISTRY)) {
            BuiltInRegistries.ITEM.forEach(item -> registry.put(item,
                    ClientRecipeCache.INSTANCE.streamStackSensitives(item).map(ItemStack::copy).toList()));
        }

        boolean useRecipeOutputs = Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.UNIQUE_RECIPE_OUTPUT);
        boolean buildRecipeOutputs = useRecipeOutputs && cachedRecipeOutputs == null;
        List<ItemStack> outputs = useRecipeOutputs ? cachedRecipeOutputs : null;
        if (buildRecipeOutputs) {
            outputs = new ArrayList<>();
            List<ItemStack> capturedOutputs = outputs;
            ClientRecipeCache.INSTANCE.getRecipes().stream().sorted(RRVClientUtil::compare).forEach(recipe ->
                    recipe.getResults().forEach(content -> content.getValidContents().forEach(stack -> capturedOutputs.add(stack.copy()))));
        }

        List<BiPredicate<ItemStack, ItemStack>> checks = new ArrayList<>(ItemViewRecipes.CHECKS);
        checks.remove(BuiltInReliableRecipeViewerClientIntegration.TRIM_CHECK);
        Map<Identifier, Resource> resources = Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.RESOURCE_PACKS)
                ? ResourceRecipeManager.indexResources() : Map.of();
        return new IndexInput(creative, registry, outputs, buildRecipeOutputs, checks, resources,
                ClientRecipeManager.INSTANCE.createSerializationContext(JsonOps.INSTANCE), ModCompat.POLYMER, generation);
    }

    private static IndexResult buildIndex(IndexInput input) {
        List<ItemStack> results = new ArrayList<>(input.creative());
        Map<Item, List<ItemStack>> stacksByItem = new IdentityHashMap<>();
        results.forEach(stack -> stacksByItem.computeIfAbsent(stack.getItem(), ignored -> new ArrayList<>()).add(stack));
        input.registry().forEach((item, sensitive) -> {
            ItemStack stack = new ItemStack(item);
            List<ItemStack> existing = stacksByItem.computeIfAbsent(item, ignored -> new ArrayList<>());
            if (existing.stream().noneMatch(other -> ItemStack.isSameItemSameComponents(other, stack))) {
                results.add(stack);
                existing.add(stack);
            }
            List<ItemStack> additions = sensitive.stream().filter(candidate ->
                    stacksByItem.getOrDefault(candidate.getItem(), List.of()).stream()
                            .noneMatch(other -> ItemStack.isSameItemSameComponents(candidate, other))).toList();
            results.addAll(additions);
            additions.forEach(candidate -> stacksByItem.computeIfAbsent(candidate.getItem(), ignored -> new ArrayList<>()).add(candidate));
        });

        List<ItemStack> outputs = input.recipeOutputs();
        if (input.buildRecipeOutputs()) {
            List<ItemStack> unique = new ArrayList<>();
            List<ItemStack> capturedOutputs = Objects.requireNonNull(outputs);
            for (ItemStack stack : capturedOutputs) {
                if (unique.stream().noneMatch(other -> matchesIndexChecks(stack, other, input.checks())))
                    unique.add(stack);
            }
            outputs = unique;
        }
        return new IndexResult(results, outputs);
    }

    private static PreparedIndex prepareIndex(IndexInput input, IndexResult result) {
        List<String> names = input.buildRecipeOutputs()
                ? Objects.requireNonNull(result.recipeOutputs()).stream().map(stack -> stack.getDisplayName().getString()).toList()
                : List.of();
        return new PreparedIndex(result, names);
    }

    private static IndexResult mergeRecipeOutputs(IndexInput input, PreparedIndex prepared) {
        List<ItemStack> results = prepared.result().stacks();
        List<ItemStack> outputs = prepared.result().recipeOutputs();
        if (input.buildRecipeOutputs()) {
            record NamedStack(ItemStack stack, String name) {}
            List<NamedStack> named = new ArrayList<>();
            for (int i = 0; i < Objects.requireNonNull(outputs).size(); i++)
                named.add(new NamedStack(outputs.get(i), prepared.outputNames().get(i)));
            named.sort(Comparator.comparing(NamedStack::name));
            outputs = named.stream().map(NamedStack::stack).toList();
        }
        if (outputs != null) {
            for (ItemStack stack : outputs) {
                if (results.stream().noneMatch(other -> matchesIndexChecks(stack, other, input.checks())))
                    results.add(stack);
            }
        }
        return new IndexResult(results, outputs);
    }

    private static boolean matchesIndexChecks(ItemStack stack, ItemStack other, List<BiPredicate<ItemStack, ItemStack>> checks) {
        for (BiPredicate<ItemStack, ItemStack> check : checks) {
            if (!check.test(stack, other))
                return false;
        }
        return true;
    }

    ///  Exports the contents of the index in a format compatible with resource packs.
    ///
    /// @return Text mentioning the result of the export.
    public static Component exportFullStackList() {
        try (var output = Files.newOutputStream(RRVPlatform.INSTANCE.getDataDirectory().resolve("rrv_index.json")); var writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            JsonObject index = new JsonObject();
            JsonArray encodedStacks = new JsonArray();
            JsonObject encodedAliases = new JsonObject();
            for (ItemStack itemStack : fullStackList()) {
                if (!itemStack.isEmpty()) {
                    JsonObject result = ItemStack.CODEC.encodeStart(ClientRecipeManager.INSTANCE.createSerializationContext(JsonOps.INSTANCE), itemStack).getOrThrow().getAsJsonObject();
                    // dump aliases
                    Set<String> aliasSet = ItemFilters.ALIASES.get(itemStack.getItem());
                    if (!aliasSet.isEmpty()) {
                        JsonArray aliases = new JsonArray();
                        aliasSet.stream().map(JsonPrimitive::new).forEach(aliases::add);
                        encodedAliases.add(result.get("id").getAsString(), aliases);
                    }
                    // add to encodedStacks
                    result.remove("count");
                    if (result.has("components")) {
                        encodedStacks.add(result);
                    } else {
                        encodedStacks.add(result.get("id"));
                    }
                }
            }
            index.addProperty("replace", true);
            index.add("values", encodedStacks);
            index.add("aliases", encodedAliases);
            ReliableRecipeViewer.GSON.toJson(index, writer);
            //~ if >26.2 'Util.getPlatform()'->'Blaze3D'
            Util.getPlatform().openPath(RRVPlatform.INSTANCE.getDataDirectory());
            return ClientConfigScreen.clientSetting("export_item_view.success");
        } catch (Exception e) {
            ReliableRecipeViewer.LOGGER.error("Unable to export full stack list!", e);
            return ClientConfigScreen.clientSetting("export_item_view.failed");
        }
    }

    /// Clear the cached stacks and force a rebuild.
    public static void clearCaches() {
        clearCaches(false);
    }

    /// Clear the cached stacks and force a rebuild.
	public static void clearCaches(boolean clearCachedRecipeOutputs) {
        ReliableRecipeViewer.LOGGER.debug("RRV: Clearing cached index!");
        synchronized (ItemFilters.class) {
            cachedStacks = null;
            cacheGeneration++;
            if (clearCachedRecipeOutputs) {
                cachedRecipeOutputs = null;
            }
        }
        Minecraft.getInstance().execute(RESET_OVERLAY);
        StackGroupManager.clearCaches();
	}

    /// Clear the cached stacks and force a rebuild.
    public static void clearCachedRecipeOutputs() {
        boolean invalidate = Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.UNIQUE_RECIPE_OUTPUT);
        synchronized (ItemFilters.class) {
            cachedRecipeOutputs = null;
            if (invalidate) {
                cachedStacks = null;
                cacheGeneration++;
            }
        }
        if (invalidate) Minecraft.getInstance().execute(RESET_OVERLAY);
    }

    /// Whether the cache needs to be rebuilt.
	public static boolean needsCache() {
		return cachedStacks == null || (cachedRecipeOutputs == null && Configs.CLIENT_SETTINGS.getIndexSource(IndexSource.UNIQUE_RECIPE_OUTPUT));
	}

    static long cacheGeneration() {
        return cacheGeneration;
    }
}
