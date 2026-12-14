package chest3d;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** The game's screen of a menu, with the methods of Minecraft 1.21.1, which {@link ChestViewScreen} is written for: the ports' own turn theirs into those. */
abstract class VanillaScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    VanillaScreen(AbstractContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }
}
