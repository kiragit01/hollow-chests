package chest3d;

import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The game's screen of a menu, its methods of Minecraft 1.20.1 as those of 1.21.1. */
abstract class VanillaScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    VanillaScreen(AbstractContainerMenu menu, Inventory inventory, Component title, int height) {
        super(menu, inventory, title);
        imageHeight = height;
    }

    // ---- a stack dragged over slots with the button held, dealt out among them

    /** Over how many slots a drag in progress deals the carried stack out; 0: none is in progress. */
    protected int dealing() {
        return isQuickCrafting ? quickCraftSlots.size() : 0;
    }

    /** How many slots the last drag has taken in, in progress or not. */
    protected int taken() {
        return quickCraftSlots.size();
    }

    protected boolean dealtTo(Slot slot) {
        return isQuickCrafting && quickCraftSlots.contains(slot);
    }

    /** What each slot gets. */
    protected int share(ItemStack carried) {
        return AbstractContainerMenu.getQuickCraftPlaceCount(quickCraftSlots, quickCraftingType, carried);
    }

    /** What stays in the hand. */
    protected int remainder() {
        return quickCraftingRemainder;
    }

    // ---- clicks

    /** The menu's slot under the mouse, as the game's screen was last told of it. */
    @Nullable
    protected Slot pointedSlot() {
        return hoveredSlot;
    }

    /** Every click on the menu goes through here. */
    protected void clicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type) {
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    @Override
    protected final void slotClicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type) {
        clicked(slot, slotId, mouseButton, type);
    }

    // ---- drawing

    /** What the screen draws in place of the game's background and slots. */
    protected abstract void drawPanel(GuiGraphics graphics, float partialTick, int mouseX, int mouseY);

    @Override
    protected final void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        drawPanel(graphics, partialTick, mouseX, mouseY);
    }

    /** Over all else that is drawn. */
    protected void drawCarried(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 232);
        graphics.renderItem(stack, x, y);
        graphics.renderItemDecorations(font, stack, x, y);
        graphics.pose().popPose();
    }

    protected void drawTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {}

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollY);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scroll) {
        return mouseScrolled(mouseX, mouseY, 0, scroll);
    }
}
