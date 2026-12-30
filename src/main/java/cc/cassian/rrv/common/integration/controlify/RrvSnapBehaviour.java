package cc.cassian.rrv.common.integration.controlify;

import cc.cassian.rrv.common.overlay.AbstractRrvOverlay;
import cc.cassian.rrv.common.overlay.ItemSlot;
import cc.cassian.rrv.common.overlay.OverlayManager;
import cc.cassian.rrv.common.recipe.inventory.RecipeViewScreen;
import dev.isxander.controlify.api.screenop.ScreenBehaviour;
import dev.isxander.controlify.api.screenop.ScreenContext;
import dev.isxander.controlify.api.screenop.SnapPoint;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

public class RrvSnapBehaviour implements ScreenBehaviour {

    private static final int SLOT_SIZE = 16;
    private static final int SLOT_VISUAL_PADDING = 1;

    private final ScreenContext<? extends Screen> context;

    public RrvSnapBehaviour(ScreenContext<? extends Screen> context) {
        this.context = context;
    }

    @Override
    public void collectSnapPoints(Consumer<SnapPoint> output, Runnable next) {
        Screen screen = this.context.screen();
        RrvSnapCollector collector = new RrvSnapCollector();

        this.collectOverlaySlots(screen, collector);
        if (screen instanceof RecipeViewScreen recipeViewScreen) {
            this.collectRecipeSlots(recipeViewScreen, collector);
            this.collectWorkstationSlots(recipeViewScreen, collector);
        }

        collector.emit(output);
        next.run();
    }

    private void collectOverlaySlots(Screen screen, RrvSnapCollector collector) {
        AbstractRrvOverlay.InventoryPositionInfo info = OverlayManager.INSTANCE.currentInfo();
        if (info == null || info.screen() != screen)
            return;

        for (AbstractRrvOverlay overlay : OverlayManager.presentOverlays()) {
            if (overlay == null || !overlay.isEnabled() || !overlay.isEnoughSpaceToRender() || overlay.currentlyIndexing())
                continue;

            for (ItemSlot slot : overlay.itemSlots()) {
                if (overlay.isSlotVisible(slot)) {
                    collector.addItemSlot(slot);
                }
            }
        }
    }

    private void collectRecipeSlots(RecipeViewScreen screen, RrvSnapCollector collector) {
        int leftPos = screen.getLeftPos();
        int topPos = screen.getTopPos();
        int width = SLOT_SIZE + SLOT_VISUAL_PADDING * 2;
        int height = SLOT_SIZE + SLOT_VISUAL_PADDING * 2;

        for (Slot slot : screen.getMenu().getSlots()) {
            if (slot == null || !slot.isActive() || !slot.hasItem())
                continue;

            int x = leftPos + slot.x - SLOT_VISUAL_PADDING;
            int y = topPos + slot.y - SLOT_VISUAL_PADDING;
            if (!isWithinScreen(x, y, width, height, screen.width, screen.height))
                continue;

            collector.addBounds(x, y, width, height);
        }
    }

    private void collectWorkstationSlots(RecipeViewScreen screen, RrvSnapCollector collector) {
        for (ItemSlot slot : screen.getWorkstationSlots()) {
            if (slot == null)
                continue;

            ItemStack stack = slot.getStack();
            if (stack == null || stack.isEmpty())
                continue;

            if (!isWithinScreen(slot.getX(), slot.getY(), ItemSlot.ITEM_ENTRY_SIZE, ItemSlot.ITEM_ENTRY_SIZE, screen.width, screen.height))
                continue;

            collector.addItemSlot(slot);
        }
    }

    private static boolean isWithinScreen(int x, int y, int width, int height, int screenWidth, int screenHeight) {
        return width > 0 && height > 0
                && x >= 0 && y >= 0
                && x <= screenWidth - width
                && y <= screenHeight - height;
    }
}
