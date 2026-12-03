package cc.cassian.rrv.api.recipe;

import cc.cassian.rrv.api.overlay.ButtonData;
import cc.cassian.rrv.common.recipe.inventory.RecipeViewMenu;
import cc.cassian.rrv.common.recipe.inventory.RecipeViewScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.apache.commons.lang3.NotImplementedException;
import org.jspecify.annotations.Nullable;

import java.util.List;

/// Clientside representation of a recipe type.
public interface ReliableClientRecipeType {

    static ReliableClientRecipeType simple(Identifier id, int width, int height, @Nullable Identifier texture, ItemStackTemplate icon) {
        return new ReliableClientRecipeType() {
            @Override
            public Component getDisplayName() {
                return Component.translatable(id.toLanguageKey("rrv.type"));
            }

            @Override
            public int getDisplayWidth() {
                return width;
            }

            @Override
            public int getDisplayHeight() {
                return height;
            }

            @Override
            public @Nullable Identifier getGuiTexture() {
                return texture;
            }

            @Override
            public Identifier getId() {
                return id;
            }

            @Override
            public ItemStack getIcon() {
                return icon.create();
            }
        };
    }

    ReliableClientRecipeType NONE = simple(null, 0, 0, null, new ItemStackTemplate(Items.BARRIER));

    /// @return The name that is displayed as the recipe type in the view screen
    Component getDisplayName();

    /// @return The display width of the recipe type's gui texture
    int getDisplayWidth();

    /// @return The display height of the recipe type's gui texture
    int getDisplayHeight();

    /// @return The path to the recipe type's gui texture
    @Nullable Identifier getGuiTexture();

    /// @return The default priority of this recipe type (The higher the priority, the later a recipe type is displayed in the view)
    default int getPriority() {
        return 0;
    }

    /// @return Whether this recipe type is enabled in the view by default
    default boolean enabled() {
        return true;
    }

    //? if <26.4 {

	/// @return The number of slots **one** recipe requires for display.
	/// RRV 8.11.x calculated this automatically from [ReliableClientRecipe#placeSlots(RecipeViewMenu.SlotDefinition)], and this method was replaced entirely by [ReliableClientRecipe#addSlots] since v9.0..
    @Deprecated(since = "9.0.0", forRemoval = true)
	default int getSlotCount() {
       return 0;
	}

	/// Place the slots of the recipe's type in the gui. Handled in [ReliableClientRecipe#addSlots] since v9.0.
	///
	/// @param slotDefinition An empty SlotDefinition
	@Deprecated(since = "9.0.0", forRemoval = true)
	default void placeSlots(RecipeViewMenu.SlotDefinition slotDefinition) {
		throw new NotImplementedException("ReliableClientRecipe#addSlots was not implemented!");
	}
    //?}

	/// @return A unique id of the recipe's type
    Identifier getId();


    /// @return An icon for the recipe's type, displayed in the type selection above the recipe view.
    /// If [#renderIcon] is overridden, this will be ignored.
    ItemStack getIcon();


    /// Replaces the rendering of [#getIcon()] with custom rendering.
    /// @param screen       The current viewScreen
    /// @param x            The x-position to render at.
    /// @param y            The y-position to render at.
    /// @param guiGraphics  The guiGraphics supplied by Minecraft
    /// @param mouseX       The current x-position of the mouse
    /// @param mouseY       The current y-position of the mouse
    /// @param partialTicks partialTicks
    default void renderIcon(RecipeViewScreen screen, int x, int y, GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTicks) {
        guiGraphics.fakeItem(this.getIcon(), x, y);
    }

    /// Workstations, or crafting references, are used to redirect the player to a list of this type's recipes that are associated with the reference item.
    ///
    /// New workstations can be added to existing recipe types via [ItemView#addWorkstation].
    ///
    /// @return A list of craft references
    default List<ItemStack> getCraftReferences() {
        return List.of();
    }

    /// Where to place the Recipe Transfer button, if at all.
    /// Note that this button will only be visible if all prior requirements are fulfilled.
    default ButtonData placeRecipeTransferButton(RecipeViewMenu.DisplayInfo info) {
        return new ButtonData(info.guiLeft() + getDisplayWidth() + 4, info.guiTop() + getDisplayHeight() / 2 - 20, true);
    }

    /// Where to place the Recipe Sharing button, if at all.
    /// Note that this button will only be visible if the config option is enabled.
    default ButtonData placeRecipeShareButton(RecipeViewMenu.DisplayInfo info) {
        return new ButtonData(info.guiLeft() + getDisplayWidth() + 4, info.guiTop() + getDisplayHeight() / 2 - 6, true);
    }

    /// @return A condition managing the recipes a craft-reference can redirect to
    ///
    /// **Example**: Villager workstations only redirect if the trading recipe matches to the profession of the villager applied by the working block
    default ReferenceCondition getCraftReferenceCondition() {
        return (stack, clientRecipe) -> true;
    }




    interface ReferenceCondition {

        /**
         *
         * @param craftReference The craft-reference
         * @param clientRecipe The recipe that is checked
         * @return Whether the craft-reference can redirect to the client recipe
         */
        boolean matches(ItemStack craftReference, ReliableClientRecipe clientRecipe);

    }
}
