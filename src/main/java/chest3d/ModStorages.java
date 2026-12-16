package chest3d;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Chests and barrels of other mods that are the game's own kind of block with a block entity and a renderer of the mod's. */
final class ModStorages {
    private ModStorages() {}

    /**
     * Whether the storage at {@code pos} is drawn open in the world: by our renderer, the game's own chests; or by one
     * now put in its mod's renderer's place (until the resources are loaded anew). False: nothing would draw what is in it.
     */
    static <T extends BlockEntity> boolean shown(Level level, BlockPos pos, Direction facing) {
        @SuppressWarnings("unchecked")
        T storage = (T) level.getBlockEntity(pos);
        if (storage == null) return false;
        BlockEntityRenderDispatcher all = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        BlockEntityRenderer<T> renderer = all.getRenderer(storage);
        if (renderer instanceof ChestViewRenderer || renderer instanceof BarrelViewRenderer || renderer instanceof ShulkerViewRenderer) return true;
        BlockState state = storage.getBlockState();
        try {
            if (state.getBlock() instanceof BarrelBlock) {
                if (!BarrelViewRenderer.draws(state)) return false;
                put(all, storage.getType(), new BarrelViewRenderer<>(renderer));
                return true;
            }
            if (!(state.getBlock() instanceof AbstractChestBlock<?> || lidded(level, pos)) || renderer == null) return false;
            ModChestRenderer<T> hollow = renderer instanceof ModChestRenderer<T> already ? already : new ModChestRenderer<>(renderer);
            if (!hollow.hasBox(storage, facing)) return false;
            if (hollow != renderer) put(all, storage.getType(), hollow);
            return true;
        } catch (RuntimeException e) { // another mod's renderer, asked to draw out of turn
            Chest3D.LOGGER.warn("{} is not shown open in the world", state, e);
            return false;
        }
    }

    /** Another mod's chest that is no chest block of the game's kind: a block facing a side, with a lid and a container (Iron Chests'). */
    static boolean lidded(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !(state.getBlock() instanceof AbstractChestBlock<?>) && state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                && level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.LidBlockEntity && level.getBlockEntity(pos) instanceof net.minecraft.world.Container;
    }

    /** Whether the chest at {@code pos} is drawn by our own renderer, a game's chest: its lid is drawn as the hand lifts it (ChestView#lid). */
    static boolean ours(Level level, BlockPos pos) {
        BlockEntity storage = level.getBlockEntity(pos);
        return storage != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(storage) instanceof ChestViewRenderer<?>;
    }

    /** Whether the chest at {@code pos} is another mod's of glass (ModChestRenderer). */
    static boolean glass(Level level, BlockPos pos) {
        BlockEntity storage = level.getBlockEntity(pos);
        return storage != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(storage) instanceof ModChestRenderer<?> chest && chest.glass();
    }

    private static void put(BlockEntityRenderDispatcher all, BlockEntityType<?> type, BlockEntityRenderer<?> renderer) {
        Map<BlockEntityType<?>, BlockEntityRenderer<?>> renderers = new HashMap<>(all.renderers);
        renderers.put(type, renderer);
        all.renderers = renderers;
    }
}
