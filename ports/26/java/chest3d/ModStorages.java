package chest3d;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Chests and barrels of other mods. */
final class ModStorages {
    private ModStorages() {}

    /**
     * Whether the storage at {@code pos} is drawn open in the world: by our renderer.
     * shortcut: in Minecraft 26 other mods' chests get the plain screen; take down what their renderers submit, as
     * the other versions' Tape does, when there are such mods for it.
     */
    static boolean shown(Level level, BlockPos pos, Direction facing) {
        BlockEntity storage = level.getBlockEntity(pos);
        BlockEntityRenderer<?, ?> renderer = storage == null ? null : Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(storage);
        return renderer instanceof ChestViewRenderer || renderer instanceof BarrelViewRenderer || renderer instanceof ShulkerViewRenderer;
    }

    /** Another mod's chest of its own kind of block: not shown here (see shown). */
    static boolean lidded(Level level, BlockPos pos) {
        return false;
    }

    /** Another mod's chest of glass: none here (see shown). */
    static boolean glass(Level level, BlockPos pos) {
        return false;
    }
}
