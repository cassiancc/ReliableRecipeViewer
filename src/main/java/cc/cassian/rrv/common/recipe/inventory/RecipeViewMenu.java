package cc.cassian.rrv.common.recipe.inventory;

import cc.cassian.rrv.api.ActionType;
import cc.cassian.rrv.api.recipe.ItemView;
import cc.cassian.rrv.api.recipe.ReliableClientRecipe;
import cc.cassian.rrv.api.recipe.ReliableClientRecipeType;
import cc.cassian.rrv.api.recipe.SlotPlacementDefinition;
import cc.cassian.rrv.client.ClientNetworkManager;
import cc.cassian.rrv.client.util.RRVClientUtil;
import cc.cassian.rrv.common.ReliableRecipeViewer;
import cc.cassian.rrv.common.builtin.BuiltInReliableRecipeViewerIntegration;
import cc.cassian.rrv.common.config.Configs;
import cc.cassian.rrv.common.integration.ModCompat;
import cc.cassian.rrv.common.integration.jei.recipe.JeiClientRecipe;
import cc.cassian.rrv.common.integration.jei.recipe.JeiClientRecipeType;
import cc.cassian.rrv.common.integration.polymer.recipe.PolydexClientRecipe;
import cc.cassian.rrv.common.integration.polymer.recipe.PolydexClientRecipeType;
import cc.cassian.rrv.common.network.payload.transfer.ServerboundTransferPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

import static cc.cassian.rrv.common.config.options.WrapScrolling.shouldWrapScroll;

public class RecipeViewMenu {

    //For screen and space calculation
    protected static final int BUFFER_ZONE = 16;
    protected static final int TOP_SPACE = 24;
    protected static final int BOTTOM_SPACE = 24;

    private final Player player;
    private final List<ViewContainer> viewContainers = new ArrayList<>();

    private List<? extends ReliableClientRecipe> recipes;
    private ReliableClientRecipeType clientRecipeType;

    /// Maximum amount of recipes possible to display on a single page.
    private int maxPossiblePerPage;
    private int maxPageIndex;
    private int currentPage;

    private final List<ReliableClientRecipe> currentDisplay;
    private final List<SlotPlacementDefinition> currentDisplayContext;

    private final LinkedHashMap<ReliableClientRecipeType, List<ReliableClientRecipe>> sortedByType;
    private final List<ReliableClientRecipeType> viewTypeOrder;
    private int currentTypeIndex;

    private int menuWidth, menuHeight;
    private final ItemStack origin;
    private final ActionType originType;
    private final HashMap<Integer, HashMap<Integer, AdditionalStackModifier>> additionalStackModifiers;
    private final HashMap<Integer, HashMap<Integer, OptionalSlotRenderer>> optionalSlotRenderers;

    private RecipeViewScreen viewScreen;
    private final Screen parentScreen;
    private final ArrayList<RecipeViewMenu> viewHistory;

    private int currentCraftReference;
    private final List<RecipeTransferData> transferData;

    public final NonNullList<Slot> slots = NonNullList.create();
    private final Map<Integer, NonNullList<Slot>> slotsByRecipe = new HashMap<>();

    public RecipeViewMenu(Screen parentScreen, int containerId, Inventory inventory, List<? extends ReliableClientRecipe> recipes, ItemStack origin, ActionType originType, ArrayList<RecipeViewMenu> viewHistory) {
        this(parentScreen,containerId, inventory,recipes, origin, originType, viewHistory, ReliableClientRecipeType.NONE);
    }

    public RecipeViewMenu(Screen parentScreen, int containerId, Inventory inventory, List<? extends ReliableClientRecipe> recipes, ItemStack origin, ActionType originType, ArrayList<RecipeViewMenu> viewHistory, ReliableClientRecipeType clientRecipeType) {
        this.viewHistory = viewHistory;

        this.parentScreen = parentScreen;
        this.transferData = new ArrayList<>();

        this.currentCraftReference = 0;

        this.origin = origin;
        this.originType = originType;
        this.additionalStackModifiers = new HashMap<>();
        this.optionalSlotRenderers = new HashMap<>();

        this.sortedByType = new LinkedHashMap<>();
        HashMap<ReliableClientRecipeType, HashMap<Integer, List<ReliableClientRecipe>>> prioOrder = new HashMap<>();

        recipes.forEach(recipe -> {
            List<ReliableClientRecipe> list = prioOrder.getOrDefault(recipe.getType(), new HashMap<>()).getOrDefault(recipe.getPriority(), new ArrayList<>());
            list.add(recipe);
            HashMap<Integer, List<ReliableClientRecipe>> map = prioOrder.getOrDefault(recipe.getType(), new HashMap<>());
            map.put(recipe.getPriority(), list);
            prioOrder.put(recipe.getType(), map);
        });

        prioOrder.forEach((viewType, map) -> {
            List<ReliableClientRecipe> list = new ArrayList<>();
            map.values().forEach(list::addAll);
            this.sortedByType.put(viewType, list);
        });

        //Sorting recipe types
        this.viewTypeOrder = new ArrayList<>();
        List<ReliableClientRecipeType> unsortedTypes = this.sortedByType.keySet().stream().filter(Configs.CATEGORIES::enabled).toList();
        HashMap<Identifier, ReliableClientRecipeType> byId = new HashMap<>();
        unsortedTypes.forEach(recipeType -> {
            byId.put(recipeType.getId(), recipeType);
        });

        List<Identifier> ids = new ArrayList<>(byId.keySet());
        ids.sort(Configs.CATEGORIES::compareAndCheckPriority);

        ids.forEach(id -> this.viewTypeOrder.add(byId.get(id)));

        // manually placed a clicked recipe type first
        if (!clientRecipeType.equals(ReliableClientRecipeType.NONE)) {
            this.viewTypeOrder.remove(clientRecipeType);
            this.viewTypeOrder.addFirst(clientRecipeType);
        }

        this.currentTypeIndex = 0;

        this.currentPage = 0;
        this.currentDisplay = new ArrayList<>();
        this.currentDisplayContext = new ArrayList<>();

        if (ModCompat.POLYDEX) {
            this.sortedByType.put(PolydexClientRecipeType.INSTANCE, List.of(new PolydexClientRecipe(originType, origin)));
            this.viewTypeOrder.add(PolydexClientRecipeType.INSTANCE);
        }

        if (ModCompat.JEI) {
            this.sortedByType.put(JeiClientRecipeType.INSTANCE, List.of(new JeiClientRecipe(originType, origin)));
            this.viewTypeOrder.add(JeiClientRecipeType.INSTANCE);
        }

        if (recipes.isEmpty())
            ReliableRecipeViewer.LOGGER.error("Attempting to open Menu with 0 recipes");

        player = inventory.player;
        this.updateByViewType();

        if (!this.sortedByType.isEmpty())
            return;

        this.clientRecipeType = ReliableClientRecipeType.NONE;

    }


    public int getCurrentCraftReference() {
        return this.currentCraftReference;
    }

    public Screen getParentScreen() {
        return this.parentScreen;
    }

    public ArrayList<RecipeViewMenu> getViewHistory() {
        return this.viewHistory;
    }

    public boolean goBack() {
        if (this.viewScreen != null) {
            RecipeViewMenu menu = this.viewScreen.menu;
            if (this.viewHistory.indexOf(menu) > 0) {
                setScreen(Minecraft.getInstance().player, this.viewHistory.get(this.viewHistory.indexOf(menu) - 1));
                return true;
            }
        }

        return false;
    }

    public boolean goForward() {
        if (this.viewScreen != null) {
            RecipeViewMenu menu = this.viewScreen.menu;
            if (this.viewHistory.size() - 1 > this.viewHistory.indexOf(menu)) {
                setScreen(Minecraft.getInstance().player, this.viewHistory.get(this.viewHistory.indexOf(menu) + 1));
                return true;
            }
        }

        return false;
    }

    /// Update this menu's associated screen.
    public void setViewScreen(RecipeViewScreen viewScreen) {
        this.viewScreen = viewScreen;
        this.viewHistory.add(viewScreen.menu);
    }

    /// Create a new [RecipeViewScreen] or update it to use the provided menu.
    public static void setScreen(LocalPlayer clientPlayer, RecipeViewMenu recipeViewMenu) {
        if (RRVClientUtil.currentScreen() instanceof RecipeViewScreen recipeViewScreen) {
            recipeViewScreen.setMenu(recipeViewMenu);
            recipeViewMenu.setViewScreen(recipeViewScreen);
        } else {
            RRVClientUtil.setScreen(new RecipeViewScreen(recipeViewMenu, clientPlayer.getInventory(), Component.empty()));
        }
    }

    public ItemStack getOrigin() {
        return this.origin;
    }

    public AdditionalStackModifier getAdditionalStackModifier(Slot slot) {
        return this.additionalStackModifiers.get(viewContainers.indexOf((ViewContainer) slot.container)).getOrDefault(slot.getContainerSlot(), AdditionalStackModifier.NONE);
    }

    public boolean isOptionalSlot(int index, int slot) {
        if (this.optionalSlotRenderers.containsKey(index)) {
            return this.optionalSlotRenderers.get(index).containsKey(slot);
        } else {
            return false;
        }
    }

    public boolean isOptionalSlot(Slot slot) {
        return isOptionalSlot(viewContainers.indexOf((ViewContainer) slot.container), slot.getContainerSlot());
    }

    public OptionalSlotRenderer getOptionalSlotRenderer(Slot slot) {
        return this.optionalSlotRenderers.get(viewContainers.indexOf((ViewContainer) slot.container)).getOrDefault(slot.getContainerSlot(), OptionalSlotRenderer.DEFAULT);
    }

    public int getMaxPossiblePerPage() {
        return this.maxPossiblePerPage;
    }

    public int getCurrentPage() {
        return this.currentPage;
    }

    public int getMaxPageIndex() {
        return this.maxPageIndex;
    }

    public void nextReference() {
        this.currentCraftReference = Math.min(this.currentCraftReference + 1, ItemView.getWorkstations(clientRecipeType).size() - this.getDisplayableCraftReferences());
        this.updateReferences();
    }

    public void prevReference() {
        this.currentCraftReference = Math.max(this.currentCraftReference - 1, 0);
        this.updateReferences();
    }

    /// Switch to the previous page of recipes of this type.
    public void prevRecipe(Button button) {
        if (hasPrevRecipe()) {
            this.currentPage = Math.max(this.currentPage - 1, 0);
        } else if (shouldWrapScroll(button)) {
            this.currentPage = maxPageIndex;
        }

        this.updateByPage();
    }

    /// Switch to the next page of recipes of this type.
    public void nextRecipe(Button button) {

        int prevPage = this.currentPage;

        if (hasNextRecipe()) {
            this.currentPage = Math.min(this.currentPage + 1, this.maxPageIndex);
        } else if (shouldWrapScroll(button)) {
            this.currentPage = 0;
        }

        if (prevPage != this.currentPage)
            this.updateByPage();

    }

    public void setClientRecipeType(int typeId) {
        int prevIndex = this.currentTypeIndex;
        this.currentTypeIndex = typeId;

        if (prevIndex != this.currentTypeIndex)
            this.updateByViewType();
    }

    public boolean hasNextRecipe() {
        return this.currentPage < this.maxPageIndex;
    }

    public boolean hasPrevRecipe() {
        return this.currentPage > 0;
    }

    public List<ReliableClientRecipeType> getViewTypeOrder() {
        return this.viewTypeOrder;
    }

    public int getCurrentTypeIndex() {
        return this.currentTypeIndex;
    }

    /// Return a list of recipes that are currently visible.
    public List<ReliableClientRecipe> getCurrentDisplay() {
        return this.currentDisplay;
    }

    /// Calculate and return a list of recipes that can be shown on the page.
    private List<ReliableClientRecipe> getRecipeDisplay() {
        List<ReliableClientRecipe> recipesOnPage = new ArrayList<>();
        for (int i = this.currentPage * this.maxPossiblePerPage; i < Math.min(this.getRecipes().size(), (this.currentPage + 1) * this.maxPossiblePerPage); i++) {
            recipesOnPage.add(this.getRecipes().get(i));
        }

        return recipesOnPage;
    }

    public void updateByPage() {
        this.additionalStackModifiers.clear();
        this.optionalSlotRenderers.clear();

        this.viewContainers.clear();
        this.currentDisplayContext.clear();
        this.slots.clear();
        this.slotsByRecipe.clear();

        this.currentDisplay.forEach(ReliableClientRecipe::fadeRecipe);
        this.currentDisplay.clear();

        this.currentDisplay.addAll(this.getRecipeDisplay());
        this.currentDisplay.forEach(ReliableClientRecipe::initRecipe);

        this.currentCraftReference = 0;

        for (int recipeIndex = 0; recipeIndex < this.currentDisplay.size(); recipeIndex++) {

            ReliableClientRecipe recipe = this.currentDisplay.get(recipeIndex);
            ViewContainer container = new ViewContainer(0);
            this.viewContainers.add(container);
            this.slotsByRecipe.put(recipeIndex, NonNullList.create());
            recipe.getIngredients().forEach(slotContent -> slotContent.bindOrigin(this.origin, this.originType));
            recipe.getResults().forEach(slotContent -> slotContent.bindOrigin(this.origin, this.originType));

            recipe.getIngredients().forEach(slotContent -> slotContent.setType(ActionType.INPUT));
            recipe.getResults().forEach(slotContent -> {
                slotContent.setType(ActionType.RESULT);
                slotContent.bindResult(recipe.entryId()); //FIXME this should only be applied to the stacks on the screen, not the actual recipe's stacks
            });

            SlotPlacementDefinition slotDefinition = new SlotPlacementDefinition(this.viewContainers.get(recipeIndex));
            recipe.addSlots(slotDefinition);
            container.setSize(slotDefinition.getSlotCount());
            currentDisplayContext.add(slotDefinition);
            for (SlotPlacement placement : slotDefinition.getItemSlots()) {
                var properties = placement.properties();
                var slot = placement.function().apply(new RecipeSlot.Properties(properties.container(), properties.slotId(), properties.x() + this.guiOffsetLeft(), properties.y() + this.guiOffsetTop(recipeIndex), properties.highlightWithoutContents()));
                this.addSlot(recipeIndex, slot);
            }

			for (int slotId = 0; slotId < slotDefinition.getSlotCount(); slotId++) {
                ItemStack stackByIndex = slotDefinition.contentBySlot(slotId).getByIndex(slotDefinition.contentBySlot(slotId).index());
                this.viewContainers.get(recipeIndex).setItem(slotId, stackByIndex);
                this.additionalStackModifiers.putIfAbsent(recipeIndex, new HashMap<>());
                this.optionalSlotRenderers.putIfAbsent(recipeIndex, new HashMap<>());

                if (slotDefinition.getAdditionalTooltips().containsKey(slotId))
                    this.additionalStackModifiers.get(recipeIndex).put(slotId, slotDefinition.getAdditionalTooltips().get(slotId));

                if (slotDefinition.getOptionalSlotRenderers().containsKey(slotId))
                    this.optionalSlotRenderers.get(recipeIndex).put(slotId, slotDefinition.getOptionalSlotRenderers().get(slotId));

            }


        }

        this.transferData.clear();
        for (int i = 0; i < this.getCurrentDisplay().size(); i++) {
            this.transferData.add(this.checkMatchingContent(i));
        }

        if (this.viewScreen != null)
            this.viewScreen.checkGui();

        this.updateDependencies();


//        if (Configs.CLIENT_SETTINGS.getWorkstationDisplay().equals(WorkstationDisplay.IN_SIDEBAR)) {
//            for (int i = 0; i < this.getDisplayableCraftReferences(); i++) {
//                this.addSlot(new RecipeSlot(this.viewContainer, this.clientRecipeType.getSlotCount() * this.getCurrentDisplay().size() + i, -25 + 4, 4 + 4 + i * 24 + i, false));
//            }
//        }

        this.updateReferences();
    }


    public int getDisplayableCraftReferences() {
        List<ItemStackTemplate> craftReferences = ItemView.getWorkstations(this.getClientRecipeType());
        return Math.min(craftReferences.size(), (this.getHeight() - 4) / 25);
    }

    private void updateReferences() {
//        if (Configs.CLIENT_SETTINGS.getWorkstationDisplay().equals(WorkstationDisplay.IN_SIDEBAR)) {
//            List<ItemStackTemplate> craftReferences = ItemView.getWorkstations(clientRecipeType);
//            for (int i = this.currentCraftReference; i < Math.min(ItemView.getWorkstations(clientRecipeType).size(), this.currentCraftReference + this.getDisplayableCraftReferences()); i++) {
//                this.getSlot(this.clientRecipeType.getSlotCount() * this.getCurrentDisplay().size() + (i - this.currentCraftReference)).set(craftReferences.get(i).create());
//            }
//        }
    }

    public void quickCraft(ReliableClientRecipe currentRecipe, int index) {
        if (!currentRecipe.supportsItemTransfer())
            return;

        RRVClientUtil.setScreen(this.getParentScreen());
        LocalPlayer player = Minecraft.getInstance().player;

        Screen currentScreen = RRVClientUtil.currentScreen();
        if (player != null && RRVClientUtil.matchesAnyTransferClass(currentRecipe, currentScreen)) {

            AbstractContainerScreen<?> containerScreen = (AbstractContainerScreen<?>) currentScreen;

            if (!currentRecipe.canTransferToScreen(containerScreen))
                return;

            ReliableClientRecipe.RecipeTransferMap map = new ReliableClientRecipe.RecipeTransferMap();
            currentRecipe.mapRecipeItems(map, containerScreen);


            RecipeTransferData transferData = this.getTransferData().get(index);

            HashMap<Integer, HashMap<Integer, ItemStack>> usedPlayerSlots = Minecraft.getInstance().hasShiftDown() ? transferData.getStackedData().getUsedPlayerSlots() : transferData.getUsedPlayerSlots();
            //TODO make component required in recipes
            ClientNetworkManager.sendPacketToServer(new ServerboundTransferPayload(map.getTransferMap(), usedPlayerSlots));

        }
    }

    public List<RecipeTransferData> getTransferData() {
        return this.transferData;
    }

    private RecipeTransferData checkMatchingContent(int displayId) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null)
            return RecipeTransferData.EMPTY;

        ReliableClientRecipe currentLooking = this.getCurrentDisplay().get(displayId);


        SlotPlacementDefinition context = this.currentDisplayContext.get(displayId);

        LocalPlayer player = minecraft.player;

        NonNullList<ItemStack> stackSupply = NonNullList.withSize(player.getInventory().getContainerSize(), ItemStack.EMPTY);
        for (int slot = 0; slot < stackSupply.size(); slot++) {
            stackSupply.set(slot, player.getInventory().getItem(slot).copy());
        }


        RecipeTransferData.Builder dataBuilder = new RecipeTransferData.Builder();
        context.getContents().keySet().stream().filter(slot -> context.getContents().get(slot).getType() != ActionType.RESULT).forEach(dataBuilder::noticeSlot);

        HashMap<Integer, List<ItemStack>> validAndAvailableContent = new HashMap<>();

        //Filter relevant items to check and exclude air + results
        for (int slot : context.getContents().keySet()) {

            SlotContent content = context.getContents().get(slot);

            if (content.getType() == ActionType.RESULT)
                continue;

            if (content.isEmpty()) {
                dataBuilder.findContent(slot, new HashMap<>());
                continue;
            }

            List<ItemStack> availableItems = new ArrayList<>();
            content.getValidContents().forEach(stack -> {
                StackValidator stackValidator = context.getStackValidators().getOrDefault(slot, null);

                if (stackSupply.stream().anyMatch(stack1 -> stack1.is(stack.getItem())) && (stackValidator == null || stackValidator.validate(stack)))
                    availableItems.add(stack);
            });

            validAndAvailableContent.put(slot, availableItems);
        }

        List<Integer> slots = new ArrayList<>();
        context.getContents().forEach((slot, slotContent) -> {
            if (slotContent.getType() != ActionType.RESULT)
                slots.add(slot);
        });


        HashMap<Integer, HashMap<Integer, ItemStack>> bestMatch = new HashMap<>();
        this.check(slots, 0, validAndAvailableContent, new HashMap<>(), bestMatch, stackSupply);
        bestMatch.forEach(dataBuilder::findContent);

        RecipeTransferData transferData = dataBuilder.build();

        if (transferData.isSuccess() && !transferData.getUsedPlayerSlots().isEmpty()) {

            HashMap<Integer, ItemStack> requiredStacks = new HashMap<>();
            for (int recipeSlot : transferData.getUsedPlayerSlots().keySet()) {

                HashMap<Integer, ItemStack> usedSlots = transferData.getUsedPlayerSlots().get(recipeSlot);

                ItemStack required = usedSlots.values().stream().findFirst().orElse(ItemStack.EMPTY).copy();

                int amount = 0;
                for (ItemStack stack : usedSlots.values()) {
                    amount += stack.getCount();
                }

                if (!required.isEmpty())
                    requiredStacks.put(recipeSlot, required.copyWithCount(amount));
            }

            boolean checking = true;
            HashMap<Integer, HashMap<Integer, ItemStack>> stackable = new HashMap<>();

            int runs = 0;

            while (checking) {

                for (int recipeSlot : requiredStacks.keySet()) {

                    if ((runs + 1) * requiredStacks.get(recipeSlot).getCount() > requiredStacks.get(recipeSlot).getMaxStackSize() - requiredStacks.get(recipeSlot).getCount()) {
                        checking = false;
                        break;
                    }
                }

                if (!checking)
                    break;

                HashMap<Integer, HashMap<Integer, ItemStack>> currentStackable = new HashMap<>();

                for (int recipeSlot : requiredStacks.keySet()) {

                    ItemStack requiredStack = requiredStacks.get(recipeSlot);

                    HashMap<Integer, ItemStack> found = this.invCheckAndFind(stackSupply, requiredStack, true);
                    if (found.isEmpty()) {
                        checking = false;
                        break;
                    }

                    currentStackable.put(recipeSlot, found);
                }

                if (checking) {
                    //Add to complete map
                    currentStackable.forEach((recipeSlot, usedPlayerSlots) -> {

                        HashMap<Integer, ItemStack> presentStackable = stackable.getOrDefault(recipeSlot, new HashMap<>());

                        usedPlayerSlots.forEach((playerSlot, stack) -> {
                            if (presentStackable.containsKey(playerSlot))
                                presentStackable.put(playerSlot, stack.copyWithCount(presentStackable.get(playerSlot).getCount() + stack.getCount()));
                            else
                                presentStackable.put(playerSlot, stack);
                        });

                        stackable.put(recipeSlot, presentStackable);
                    });

                    runs++;
                }
            }


            HashMap<Integer, HashMap<Integer, ItemStack>> stackedMatch = new HashMap<>();
            bestMatch.forEach((recipeSlot, usedPlayerSlots) -> {

                HashMap<Integer, ItemStack> playerSlots = new HashMap<>();

                usedPlayerSlots.forEach((playerSlot, stack) -> {
                    playerSlots.put(playerSlot, stack.copy());
                });
                stackedMatch.put(recipeSlot, playerSlots);

            });

            stackable.forEach((recipeSlot, usedPlayerSlots) -> {

                usedPlayerSlots.forEach((playerSlot, stack) -> {

                    if (stackedMatch.get(recipeSlot).containsKey(playerSlot))
                        stackedMatch.get(recipeSlot).put(playerSlot, stack.copyWithCount(stackedMatch.get(recipeSlot).get(playerSlot).getCount() + stack.getCount()));
                    else
                        stackedMatch.get(recipeSlot).put(playerSlot, stack);

                });

            });

            RecipeTransferData.Builder stackedBuilder = dataBuilder.duplicate();

            stackedMatch.forEach(stackedBuilder::findContent);
            transferData.setStackedData(stackedBuilder.build());
        }

        return transferData;
    }


    private void check(List<Integer> slots, int currentSlotIndex, HashMap<Integer, List<ItemStack>> validAndAvailableContent, HashMap<Integer, HashMap<Integer, ItemStack>> usedPlayerSlots, HashMap<Integer, HashMap<Integer, ItemStack>> bestMatch, NonNullList<ItemStack> stackSupply) {

        if (currentSlotIndex >= slots.size() || bestMatch.size() == slots.size())
            return;

        List<ItemStack> validStacks = validAndAvailableContent.getOrDefault(slots.get(currentSlotIndex), new ArrayList<>());

        for (ItemStack requiredStack : validStacks) {

            HashMap<Integer, ItemStack> found = this.invCheckAndFind(stackSupply, requiredStack, false);

            if (!found.isEmpty()) {
                usedPlayerSlots.put(slots.get(currentSlotIndex), found);
                if (usedPlayerSlots.size() > bestMatch.size())
                    bestMatch.putAll(usedPlayerSlots);

                this.check(slots, currentSlotIndex + 1, validAndAvailableContent, usedPlayerSlots, bestMatch, stackSupply);
            }
        }
        this.check(slots, currentSlotIndex + 1, validAndAvailableContent, usedPlayerSlots, bestMatch, stackSupply);

    }

    private HashMap<Integer, ItemStack> invCheckAndFind(NonNullList<ItemStack> stackSupply, ItemStack requiredStack, boolean checkComponents) {

        HashMap<Integer, ItemStack> usedPlayerSlots = new HashMap<>();
        int requiredAmount = requiredStack.getCount();

        ItemStack firstFound = ItemStack.EMPTY;

        for (int playerSlot = 0; playerSlot < stackSupply.size(); playerSlot++) {

            if (requiredAmount <= 0)
                break;

            ItemStack playerStack = stackSupply.get(playerSlot);
            ItemStack foundStack = playerStack.copy();

            if (!(checkComponents ? ItemStack.isSameItemSameComponents(playerStack, requiredStack) : ItemStack.isSameItem(playerStack, requiredStack)))
                continue;

            if (firstFound.isEmpty())
                firstFound = foundStack.copy();

            if (!ItemStack.isSameItemSameComponents(foundStack, firstFound))
                continue;

            int prevReq = requiredAmount;
            requiredAmount -= Math.min(requiredAmount, playerStack.getCount());

            playerStack.setCount(playerStack.getCount() - (prevReq - requiredAmount));
            if (playerStack.getCount() <= 0)
                stackSupply.set(playerSlot, ItemStack.EMPTY);

            foundStack.setCount(prevReq - requiredAmount);

            OptionalInt menuSlotId = player.containerMenu.findSlot(player.getInventory(), playerSlot);

            if (menuSlotId.isPresent())
                usedPlayerSlots.put(menuSlotId.getAsInt(), foundStack);
            else {
                //Just for safety, we do not want to lose any player items
                this.returnToCache(usedPlayerSlots, stackSupply);
                return new HashMap<>();
            }

        }

        if (requiredAmount == 0)
            return usedPlayerSlots;
        else {
            this.returnToCache(usedPlayerSlots, stackSupply);

            return new HashMap<>();
        }
    }

    private void returnToCache(HashMap<Integer, ItemStack> usedPlayerSlots, NonNullList<ItemStack> stackSupply) {
        usedPlayerSlots.forEach((playerSlot, stack) -> {
            if (stackSupply.size() > playerSlot) {
                if (stackSupply.get(playerSlot).isEmpty())
                    stackSupply.set(playerSlot, stack);
                else
                    stackSupply.get(playerSlot).setCount(stackSupply.get(playerSlot).getCount() + stack.getCount());
            }
        });
    }

    private void resetContentPointers() {
        this.recipes.forEach(iRrvRecipe -> {
            iRrvRecipe.getIngredients().forEach(SlotContent::resetPointer);
            iRrvRecipe.getResults().forEach(SlotContent::resetPointer);
        });
    }

    protected void updateByViewType() {

        this.currentPage = 0;
        this.recipes = this.sortedByType.getOrDefault(this.viewTypeOrder.get(this.currentTypeIndex), new ArrayList<>());
        this.resetContentPointers();

        Optional<? extends ReliableClientRecipe> optional = recipes.stream().findFirst();

        if (optional.isPresent()) {
            this.clientRecipeType = optional.get().getType();
            this.maxPossiblePerPage = this.calculateRecipesPerPage();

            if (maxPossiblePerPage != 0) {
                int i = this.getRecipes().size() / this.maxPossiblePerPage;
                if (this.getRecipes().size() % this.maxPossiblePerPage != 0)
                    i++;

                this.maxPageIndex = i - 1;
            }


            this.setMenuSizes();
            this.viewContainers.clear();
            this.updateByPage();

        }
    }

    private void setMenuSizes() {
        this.menuHeight = TOP_SPACE + this.getRecipeDisplay().size() * this.getClientRecipeType().getDisplayHeight() + (this.getRecipeDisplay().size() * RecipeViewMenu.BUFFER_ZONE) + (BOTTOM_SPACE - BUFFER_ZONE);

        this.menuWidth = 176;
    }

    public int getHeight() {
        return this.menuHeight;
    }

    public int getWidth() {
        return this.menuWidth;
    }

    /// Returns how far the client recipe type's specific texture is away from the left border
    public int guiOffsetLeft() {
        return (this.menuWidth - this.getClientRecipeType().getDisplayWidth()) / 2;
    }

    /// Returns how far the client recipe type's specific texture is away from the top border
    public int guiOffsetTop(int displayIndex) {
        return TOP_SPACE + (displayIndex * (this.getClientRecipeType().getDisplayHeight() + BUFFER_ZONE));
    }

    protected void tickContents() {

        for (int i = 0; i < this.currentDisplay.size(); i++) {

            SlotPlacementDefinition slotFillContext = currentDisplayContext.get(i);

            for (int j = 0; j < slotFillContext.getSlotCount(); j++) {

                //Exclude DependencySlots
                if (!slotFillContext.getContentDependencies().containsKey(j))
                    this.viewContainers.get(i).setItem(j, slotFillContext.contentBySlot(j).next());
            }

        }

        this.updateDependencies();
    }

    protected void updateDependencies() {
        for (int i = 0; i < this.currentDisplay.size(); i++) {

            SlotPlacementDefinition slotFillContext = currentDisplayContext.get(i);

            for (int j = 0; j < slotFillContext.getSlotCount(); j++) {

                if (slotFillContext.getContentDependencies().containsKey(j))
                    this.viewContainers.get(i).setItem(j, slotFillContext.contentBySlot(j).getByIndex(Math.min(slotFillContext.getContentDependencies().get(j).get(), slotFillContext.contentBySlot(j).size() - 1)));
            }
        }
    }

    public List<? extends ReliableClientRecipe> getRecipes() {
        return this.recipes;
    }

    public ReliableClientRecipeType getClientRecipeType() {
        return this.clientRecipeType;
    }

    private int calculateRecipesPerPage() {
        if (this.getRecipes().isEmpty())
            return 0;

        int recipeHeight = this.getClientRecipeType().getDisplayHeight();

        int maxPossibleHeight = getMaxPossibleHeight();
        int technicallyFitting = Math.min(this.getRecipes().size(), maxPossibleHeight / recipeHeight);
        int imageheightRequired = (technicallyFitting * recipeHeight) + (technicallyFitting * BUFFER_ZONE + TOP_SPACE + BOTTOM_SPACE);

        while (imageheightRequired > maxPossibleHeight) {
            technicallyFitting -= 1;

            imageheightRequired = (technicallyFitting * recipeHeight) + (technicallyFitting * BUFFER_ZONE + TOP_SPACE + BOTTOM_SPACE);
        }

        if (technicallyFitting == 0)
            return 1;

        return technicallyFitting;
    }

    private static int getMaxPossibleHeight() {
        return (int) (Minecraft.getInstance().getWindow().getGuiScaledHeight() * 0.87346);
    }

    public void updateTransferCache() {
        this.transferData.clear();
        for (int i = 0; i < this.getCurrentDisplay().size(); i++) {
            this.transferData.add(this.checkMatchingContent(i));
        }

        this.viewScreen.checkGui();
    }

    /// Set the currently focused workstation/craft reference.
	void setCurrentCraftReference(int newWorkstation) {
		if (newWorkstation > getCraftReferences().size()-1) {
            this.currentCraftReference = 0;
        } else {
            this.currentCraftReference = newWorkstation;
        }
	}

    /// Returns a list of workstations or craft references for a given set of recipes.
    /// Currently only used in footer view due to issues with the sidebar view.
    List<ItemStack> getCraftReferences() {
        return ItemView.getWorkstations(getClientRecipeType()).stream().map(ItemStackTemplate::create).filter(e->{
			for (ReliableClientRecipe reliableClientRecipe : getCurrentDisplay()) {
                if (getClientRecipeType().getCraftReferenceCondition().matches(e, reliableClientRecipe))
                    return true;
            }
            return false;
        }).toList();
    }

    protected Slot addSlot(int displayIndex, final Slot slot) {
        slot.index = this.slots.size();
        NonNullList<Slot> slots1 = this.slotsByRecipe.getOrDefault(displayIndex, NonNullList.create());
        slots1.add(slot);
        this.slotsByRecipe.put(displayIndex, slots1);
        this.slots.add(slot);
        return slot;
    }

    public List<Slot> getSlots() {
		return slots;
    }

    public Map<Integer, NonNullList<Slot>> getSlotsByRecipe() {
        return slotsByRecipe;
    }

    public NonNullList<ItemStack> getItems() {
        NonNullList<ItemStack> itemStacks = NonNullList.create();

        for(Slot slot : this.getSlots()) {
            itemStacks.add(slot.getItem());
        }

        return itemStacks;
    }

    public Slot getSlot(int displayIndex, final int index) {
        return this.slotsByRecipe.get(displayIndex).get(index);
    }


    //? if <26.4 {
    @Deprecated(since = "9.0.0", forRemoval = true)
    public static class SlotDefinition {

        public final HashMap<Integer, SlotPlacement> itemSlots;
		private final ViewContainer viewContainer;
        private boolean highlightWithoutContents = true;

		public SlotDefinition(ViewContainer viewContainer) {
			this.viewContainer = viewContainer;
			this.itemSlots = new HashMap<>();
        }

        public void addItemSlot(int slotId, int x, int y) {
            this.itemSlots.put(slotId, new SlotPlacement(new RecipeSlot.Properties(viewContainer, slotId, x, y, highlightWithoutContents), RecipeSlot::new));
        }

        public void addItemSlot(int slotId, int x, int y, Function<RecipeSlot.Properties, RecipeSlot> recipeSlot) {
            this.itemSlots.put(slotId, new SlotPlacement(new RecipeSlot.Properties(viewContainer,slotId, x, y, highlightWithoutContents), recipeSlot));
        }

        public void setHighlightWithoutContents(boolean highlightWithoutContents) {
            this.highlightWithoutContents = highlightWithoutContents;
		}

        private List<SlotPlacement> getItemSlots() {
            return this.itemSlots.values().stream().toList();
        }

    }

    @Deprecated(since = "9.0.0", forRemoval = true)
    public static class SlotFillContext {

        private final HashMap<Integer, SlotContent> contents;
        private final HashMap<Integer, Supplier<Integer>> contentDependencies;
        private final HashMap<Integer, AdditionalStackModifier> additionalTooltips;
        private final HashMap<Integer, StackValidator> stackValidators;

        protected final HashMap<Integer, OptionalSlotRenderer> optionalSlotRenderers;

        public SlotFillContext() {
            this.contents = new HashMap<>();
            this.contentDependencies = new HashMap<>();

            this.additionalTooltips = new HashMap<>();
            this.stackValidators = new HashMap<>();

            this.optionalSlotRenderers = new HashMap<>();
        }

        public void bindSlot(int slotId, SlotContent slotContent) {
            this.contents.put(slotId, slotContent);
        }

        public void bindDependentSlot(int slotId, Supplier<Integer> dependentIndex, SlotContent slotContent) {
            this.contents.put(slotId, slotContent);
            this.contentDependencies.put(slotId, dependentIndex);
        }

        /**
         * Optional slots are only rendered if they contain an ItemStack.
         *
         * @param slotId               The slot id
         * @param slotContent          The slot content
         * @param optionalSlotRenderer The renderer used for this slot
         */
        public void bindOptionalSlot(int slotId, SlotContent slotContent, OptionalSlotRenderer optionalSlotRenderer) {
            this.contents.put(slotId, slotContent);
            this.optionalSlotRenderers.put(slotId, optionalSlotRenderer);
        }

        public HashMap<Integer, Supplier<Integer>> contentDependencies() {
            return this.contentDependencies;
        }

        public void addAdditionalStackModifier(int slotId, AdditionalStackModifier tooltipProvider) {
            this.additionalTooltips.put(slotId, tooltipProvider);
        }

        public void addStackValidator(int slotId, StackValidator stackValidator) {
            this.stackValidators.put(slotId, stackValidator);
        }

        protected HashMap<Integer, SlotContent> getContents() {
            return this.contents;
        }

        public HashMap<Integer, OptionalSlotRenderer> getOptionalSlotRenderers() {
            return this.optionalSlotRenderers;
        }

        public SlotContent contentBySlot(int slotId) {
            return this.contents.getOrDefault(slotId, SlotContent.of(List.of()));
        }

        public HashMap<Integer, AdditionalStackModifier> getAdditionalTooltips() {
            return this.additionalTooltips;
        }


        private HashMap<Integer, StackValidator> getStackValidators() {
            return this.stackValidators;
        }
    }
    //?}


    /**
     * Used to render an optional slot
     */
    public interface OptionalSlotRenderer {

        RecipeViewMenu.OptionalSlotRenderer DEFAULT = (guiGraphics, mouseX, mouseY, partialTicks) -> {
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, BuiltInReliableRecipeViewerIntegration.DEFAULT_SLOT_TEXTURE, 0, 0, 0, 0, 18, 18, 18, 18);
        };

        /**
         * Render method for rendering an optional slot
         *
         * @param guiGraphics  {@link GuiGraphicsExtractor} used for rendering
         * @param mouseX       current mouse position on x-direction (relative to the client recipe)
         * @param mouseY       current mouse position on y-direction (relative to the client recipe)
         * @param partialTicks partialTicks
         */
        void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTicks);

    }

    public interface AdditionalStackModifier {

        AdditionalStackModifier NONE = (stack, tooltip) -> {
        };

        void addTooltip(ItemStack stack, List<Component> tooltip);

    }

    public interface StackValidator {

        boolean validate(ItemStack stack);

    }

    public record DisplayInfo(int guiLeft, int guiTop, int displayWidth, int displayHeight) {
        public int guiRight() {
            return guiLeft() + displayWidth;
        }
        public int guiBottom() {
            return guiTop() + displayHeight;
        }

        public boolean recipeSharingEnabled() {
            return Configs.CLIENT_SETTINGS.isRecipeSharing();
        }
    }
}
