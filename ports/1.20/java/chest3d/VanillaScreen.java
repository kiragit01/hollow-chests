package chest3d;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** The game's screen of a menu, its methods of Minecraft 1.20.1 as those of 1.21.1. */
abstract class VanillaScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    VanillaScreen(AbstractContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollY);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scroll) {
        return mouseScrolled(mouseX, mouseY, 0, scroll);
    }

    /** Not called here: {@link #render} draws the screen's own background by itself. */
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
}
