package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Chests and barrels of other mods that are the game's own kind of block with a block entity and a renderer of the mod's. */
final class ModStorages {
    private ModStorages() {}

    /**
     * Whether the storage at {@code pos} is drawn open in the world: by our renderer, the game's own chests; or by one
     * now put in its mod's renderer's place (until the resources are loaded anew). False: nothing would draw what is in it.
     */
    static <T extends BlockEntity> boolean shown(Level level, BlockPos pos, Direction facing) {
        @SuppressWarnings("unchecked")
        T storage = (T) at(level, pos);
        if (storage == null) return false;
        BlockEntityRenderDispatcher all = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        BlockEntityRenderer<T> renderer = renderer(storage);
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
        BlockEntity storage = at(level, pos);
        return storage != null && renderer(storage) instanceof ChestViewRenderer<?>;
    }

    /** Whether the chest at {@code pos} is another mod's of glass (ModChestRenderer). */
    static boolean glass(Level level, BlockPos pos) {
        BlockEntity storage = level.getBlockEntity(pos);
        return storage != null && renderer(storage) instanceof ModChestRenderer<?> chest && chest.glass();
    }

    /** The storage at {@code pos}; for a game's chest that has none here, one for the moment: FastChest Revived takes them off the client. */
    @Nullable
    private static BlockEntity at(Level level, BlockPos pos) {
        BlockEntity storage = level.getBlockEntity(pos);
        BlockState state = level.getBlockState(pos);
        if (storage != null || !(state.getBlock() instanceof AbstractChestBlock<?> chest)) return storage;
        storage = chest.newBlockEntity(pos, state);
        if (storage != null) storage.setLevel(level);
        return storage;
    }

    /** Its renderer, from the game's own list: FastChest has {@code getRenderer} say there is none. */
    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> BlockEntityRenderer<T> renderer(T storage) {
        return (BlockEntityRenderer<T>) Minecraft.getInstance().getBlockEntityRenderDispatcher().renderers.get(storage.getType());
    }

    /**
     * Draws the storages shown open that a mod has the level draw as blocks ({@link ChestView#baked}): the game does not
     * ask their renderers. {@code ps}: at the camera, as for the block entities, right after or before which this is called.
     */
    static void drawBaked(PoseStack ps, MultiBufferSource buffers, Vec3 camera) {
        ChestView.drawingBaked = true;
        for (BlockPos pos : ChestView.baked(true)) {
            BlockEntity storage = at(Minecraft.getInstance().level, pos);
            if (storage == null) continue;
            ps.pushPose();
            ps.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            draw(storage, ps, buffers);
            ps.popPose();
        }
        ChestView.drawingBaked = false;
    }

    private static <T extends BlockEntity> void draw(T storage, PoseStack ps, MultiBufferSource buffers) {
        BlockEntityRenderer<T> renderer = renderer(storage);
        if (renderer == null) return;
        // shortcut: another mod's chest has its lid from its own renderer, and that mod's block may have one more in the same place; hide one if they are seen to flicker.
        if (!(renderer instanceof ModChestRenderer)) shutLid(storage);
        renderer.render(storage, Mc.partialTick(), ps, buffers, Mc.lightAt(storage.getLevel(), storage.getBlockPos()), OverlayTexture.NO_OVERLAY);
    }

    /** How often it found the game's lid of one up; for the demo. */
    static int lidsUp;

    /**
     * Before the client's tick: the server says at once and then every few ticks that somebody has it open, and the lid such a mod
     * draws would come up. Not even for a tick: Enhanced Block Entities loses count of a lid that is up and down again before the level is drawn anew.
     */
    static void keepShut() {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        for (BlockPos pos : ChestView.baked(false)) {
            BlockEntity storage = level.getBlockEntity(pos);
            if (storage == null || (Object) renderer(storage) instanceof ModChestRenderer || storage instanceof ShulkerBoxBlockEntity box && box.isClosed()) continue;
            storage.triggerEvent(1, 0); // "nobody has it open"
        }
    }

    /** The game's lid down, and at once: such a mod draws that one too (Enhanced Block Entities), and the hand has ours. */
    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void shutLid(T storage) {
        Level level = storage.getLevel();
        BlockState state = storage.getBlockState();
        BlockEntityTicker<T> ticker = state.getTicker(level, (BlockEntityType<T>) storage.getType());
        for (int i = 0; i < 12 && ticker != null && (storage instanceof LidBlockEntity lid ? lid.getOpenNess(0) + lid.getOpenNess(1)
                : storage instanceof ShulkerBoxBlockEntity box ? box.getProgress(0) + box.getProgress(1) : 0) > 0; i++) {
            if (i == 0) lidsUp++;
            storage.triggerEvent(1, 0);
            ticker.tick(level, storage.getBlockPos(), state, storage);
        }
    }

    private static void put(BlockEntityRenderDispatcher all, BlockEntityType<?> type, BlockEntityRenderer<?> renderer) {
        Map<BlockEntityType<?>, BlockEntityRenderer<?>> renderers = new HashMap<>(all.renderers);
        renderers.put(type, renderer);
        all.renderers = renderers;
    }
}
