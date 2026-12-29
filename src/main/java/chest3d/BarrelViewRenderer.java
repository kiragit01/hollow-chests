package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The barrel open in the world, drawn hollow with its contents. A barrel is a block model, part of the level's
 * drawing: while it is open its model draws nothing ({@link ChestView#hides}), and this draws it instead, without the side it is
 * open at: its lid's when it lies on its side, else the upper one. The lid swings open on a hinge there, as a trapdoor
 * (see ChestView#swing).
 * Other barrels are not touched.
 */
final class BarrelViewRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    /** The renderer another mod's barrel has besides its model; null: none, as the game's own. */
    @Nullable private final BlockEntityRenderer<T> original;

    BarrelViewRenderer(BlockEntityRendererProvider.Context context) {
        this((BlockEntityRenderer<T>) null);
    }

    BarrelViewRenderer(@Nullable BlockEntityRenderer<T> original) {
        this.original = original;
    }

    /** Whether the barrel's model is a plain cube, to be drawn hollow. */
    static boolean draws(BlockState state) {
        return HollowChest.faces(state, new Quaternionf()) != null;
    }

    @Override
    public void render(T barrel, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = barrel.getBlockPos();
        ChestView view = ChestView.at(pos);
        if (view == null || view.storage != ChestView.Storage.BARREL) {
            if (original != null) original.render(barrel, partialTick, poseStack, buffers, light, overlay);
            HollowChest.Face[] whole = ChestView.justShut(pos) ? HollowChest.faces(barrel.getBlockState(), pos, new Quaternionf()) : null;
            if (whole != null) HollowChest.whole(whole, poseStack.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)),
                    overlay, ChestView.lightAround(barrel.getLevel(), pos));
            return;
        }
        BlockState placed = barrel.getBlockState();
        // Opened at another side than its lid's, it has that one shut.
        BlockState state = view.open() == placed.getValue(BarrelBlock.FACING) ? placed : placed.trySetValue(BarrelBlock.OPEN, false);
        // The hollow box is open at its top: one open at its front is that box lying on its back.
        Quaternionf turn = view.open().getRotation();
        HollowChest.Face[] faces = HollowChest.faces(state, pos, new Quaternionf(turn).conjugate());
        // shortcut: a resource pack's barrel that is not a plain cube is not drawn while open, only its contents; draw its own quads then.
        if (faces != null) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
            poseStack.pushPose();
            poseStack.rotateAround(turn, 0.5f, 0.5f, 0.5f);
            HollowChest.render(faces, 0, 0, 0, 16, 16, 16, view.storage.walls, (float) (view.floor * 16), true, poseStack.last(),
                    vc, overlay, view, at -> {
                        Vector3f in = turn.transform(new Vector3f(at).sub(8, 8, 8)).add(8, 8, 8);
                        return new Vec3(pos.getX() + in.x / 16, pos.getY() + in.y / 16, pos.getZ() + in.z / 16);
                    });
            poseStack.popPose();
            // The lid, from the shut barrel's model (the open one's top is a hole): swung open on its hinge as the other hand has it (ChestView).
            // shortcut: another player's barrel opens its lid with their view and shuts it at once as that ends (450 ms after they shut it); follow Onlooker's shut time if that shows.
            HollowChest.Face[] lid = HollowChest.faces(state.trySetValue(BarrelBlock.OPEN, false), pos, new Quaternionf());
            if (lid != null && view.lifts) { // the setting off: no lid, the barrel open as the game has it
                float open = view == ChestView.current ? view.lid() : view.blend();
                Vector3f hinge = view.hinge();
                AABB shut = view.lidBox();
                poseStack.pushPose();
                poseStack.rotateAround(view.swing(open), hinge.x, hinge.y, hinge.z);
                HollowChest.slab(lid, (float) shut.minX * 16, (float) shut.minY * 16, (float) shut.minZ * 16, (float) shut.maxX * 16, (float) shut.maxY * 16,
                        (float) shut.maxZ * 16, poseStack.last(), vc, overlay, view, at -> view.swung(pos, new Vector3f(at).div(16), open));
                poseStack.popPose();
            }
        }
        view.renderContents(pos, poseStack, buffers);
    }
}
