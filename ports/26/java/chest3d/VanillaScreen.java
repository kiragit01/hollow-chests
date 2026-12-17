package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The game's screen of a menu, its methods of Minecraft 26 as those of 1.21.1: the mouse's place in each call, buttons
 * counted from 0 (left, right, middle), drawn by one method. The slots are the game's own widgets, which draw nothing.
 */
abstract class VanillaScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    private static final long DOUBLE_MS = 250;

    private final List<SlotWidget> slots = new ArrayList<>();
    /** Where the game's screen takes the mouse to be, whatever the real one does. */
    private double atX = Double.NEGATIVE_INFINITY, atY = atX;
    private int modifiers, lastButton = -1;
    private long lastClick;
    private boolean twice;

    VanillaScreen(AbstractContainerMenu menu, Inventory inventory, Component title, int height) {
        super(menu, inventory, title, DEFAULT_IMAGE_WIDTH, height);
    }

    // ---- the slots

    @Override
    protected void updateSlotWidgets() {
        slots.clear();
        for (Slot slot : menu.slots) slots.add(new Unseen(slot));
        setSlotWidgets(List.copyOf(slots));
    }

    private final class Unseen extends SlotWidget {
        Unseen(Slot slot) {
            super(slot, VanillaScreen.this.minecraft, imageWidth, leftPos, topPos, SlotWidget.defaultTooltip(VanillaScreen.this.minecraft));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {}

        @Override
        protected void extractTooltipForNextRenderPass(GuiGraphicsExtractor graphics) {}
    }

    @Override
    @Nullable
    protected SlotWidget getHoveredSlot() {
        for (SlotWidget w : slots) {
            if (w.slot().isActive() && atX >= w.getX() && atX < w.getX() + w.getWidth() && atY >= w.getY() && atY < w.getY() + w.getHeight()) return w;
        }
        return null;
    }

    /** The menu's slot under the mouse, as the game's screen was last told of it. */
    @Nullable
    protected Slot pointedSlot() {
        SlotWidget w = getHoveredSlot();
        return w == null ? null : w.slot();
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
        if (isQuickCrafting) for (SlotWidget w : quickCraftSlots) if (w.slot() == slot) return true;
        return false;
    }

    /** What each slot gets. */
    protected int share(ItemStack carried) {
        return AbstractContainerMenu.getQuickCraftPlaceCount(quickCraftSlots.size(), quickCraftingType, carried);
    }

    /** What stays in the hand. */
    protected int remainder() {
        return quickCraftingRemainder;
    }

    // ---- clicks

    /** Every click on the menu goes through here. {@code slot}: null for one past the menu. */
    protected void clicked(@Nullable Slot slot, int slotId, int mouseButton, ContainerInput type) {
        SlotWidget widget = null;
        for (SlotWidget w : slots) if (w.slot() == slot) widget = w;
        super.slotClicked(widget, slotId, mouseButton, type);
    }

    @Override
    protected final void slotClicked(@Nullable SlotWidget slot, int slotId, int mouseButton, ContainerInput type) {
        clicked(slot == null ? null : slot.slot(), slotId, mouseButton, type);
    }

    private static int fromGame(int button) {
        return button == InputConstants.MOUSE_BUTTON_LEFT ? 0 : button == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : button == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : button;
    }

    private MouseButtonEvent event(double x, double y, int button) {
        atX = x;
        atY = y;
        int own = button == 0 ? InputConstants.MOUSE_BUTTON_LEFT : button == 1 ? InputConstants.MOUSE_BUTTON_RIGHT : button == 2 ? InputConstants.MOUSE_BUTTON_MIDDLE : button;
        return new MouseButtonEvent(x, y, new MouseButtonInfo(own, modifiers));
    }

    public boolean mouseClicked(double x, double y, int button) {
        long now = Util.getMillis();
        twice = button == lastButton && now - lastClick < DOUBLE_MS;
        lastButton = button;
        lastClick = now;
        return super.mouseClicked(event(x, y, button), twice);
    }

    public boolean mouseReleased(double x, double y, int button) {
        if (twice) lastClick = 0; // the next click begins anew, and is no double one with this
        return super.mouseReleased(event(x, y, button));
    }

    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        return super.mouseDragged(event(x, y, button), dragX, dragY);
    }

    @Override
    public final boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        modifiers = e.modifiers();
        return mouseClicked(e.x(), e.y(), fromGame(e.button()));
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent e) {
        modifiers = e.modifiers();
        return mouseReleased(e.x(), e.y(), fromGame(e.button()));
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent e, double dragX, double dragY) {
        modifiers = e.modifiers();
        return mouseDragged(e.x(), e.y(), fromGame(e.button()), dragX, dragY);
    }

    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(new KeyEvent(key, scanCode, modifiers, false));
    }

    public boolean keyReleased(int key, int scanCode, int modifiers) {
        return super.keyReleased(new KeyEvent(key, scanCode, modifiers, false));
    }

    @Override
    public final boolean keyPressed(KeyEvent e) {
        return keyPressed(e.key(), e.keycode(), e.modifiers());
    }

    @Override
    public final boolean keyReleased(KeyEvent e) {
        return keyReleased(e.key(), e.keycode(), e.modifiers());
    }

    public boolean charTyped(char c, int modifiers) {
        return super.charTyped(new net.minecraft.client.input.CharacterEvent(c));
    }

    @Override
    public final boolean charTyped(net.minecraft.client.input.CharacterEvent e) {
        return charTyped((char) e.codepoint(), 0);
    }

    // ---- drawing

    /** What the screen draws in place of the game's background and slots. */
    protected abstract void drawPanel(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY);

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics) {
        render(graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks());
    }

    /** The whole screen; here, the part the game has in it. */
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // made where the menu is by default; it has been put elsewhere since
        if (slots.get(0).getX() != leftPos + menu.slots.get(0).x - 1) updateSlotWidgets();
        atX = mouseX;
        atY = mouseY;
        drawPanel(graphics, partialTick, mouseX, mouseY);
        extractSlots(graphics); // draws none of them, but drops from a drag what cannot take of it
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {} // no blur or dimming: the world is the GUI

    /** Over all else that is drawn. */
    protected void drawCarried(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        graphics.nextStratum();
        graphics.item(stack, x, y);
        graphics.itemDecorations(font, stack, x, y);
    }

    protected void drawTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Slot slot = pointedSlot();
        if (slot != null && slot.hasItem() && menu.getCarried().isEmpty()) graphics.setTooltipForNextFrame(font, slot.getItem(), mouseX, mouseY);
    }
}
