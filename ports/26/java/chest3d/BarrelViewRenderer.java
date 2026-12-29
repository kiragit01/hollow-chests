package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The barrel open in the world, drawn hollow with its contents. A barrel is a block model, part of the level's
 * drawing: while it is open its model draws nothing ({@link ChestView#hides}), and this draws it instead, without the
 * side it is open at: its lid's when it lies on its side, else the upper one. The lid swings open on a hinge there, as a
 * trapdoor (see ChestView#swing).
 * Other barrels are not touched.
 */
final class BarrelViewRenderer implements BlockEntityRenderer<BarrelBlockEntity, BlockEntityRenderState> {
    BarrelViewRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public BlockEntityRenderState createRenderState() {
        return new BlockEntityRenderState();
    }

    @Override
    public void submit(BlockEntityRenderState drawn, PoseStack ps, SubmitNodeCollector buffers, CameraRenderState camera) {
        BlockPos pos = drawn.blockPos;
        ChestView view = ChestView.at(pos);
        BlockState placed = Minecraft.getInstance().level.getBlockState(pos);
        if (view == null || view.storage != ChestView.Storage.BARREL) {
            HollowChest.Face[] whole = ChestView.justShut(pos) ? HollowChest.faces(placed, new Quaternionf()) : null;
            if (whole != null) Mc.draw(ps, buffers, RenderTypes.entityCutout(Mc.atlas(placed)), (pose, vc) -> HollowChest.whole(whole, pose, vc,
                    OverlayTexture.NO_OVERLAY, ChestView.lightAround(Minecraft.getInstance().level, pos)));
            return;
        }
        // Opened at another side than its lid's, it has that one shut.
        BlockState state = view.open() == placed.getValue(BarrelBlock.FACING) ? placed : placed.trySetValue(BarrelBlock.OPEN, false);
        // The hollow box is open at its top: one open at its front is that box lying on its back.
        Quaternionf turn = view.open().getRotation();
        HollowChest.Face[] faces = HollowChest.faces(state, new Quaternionf(turn).conjugate());
        // shortcut: a resource pack's barrel that is not a plain cube is not drawn while open, only its contents; draw its own quads then.
        if (faces != null) {
            ps.pushPose();
            ps.rotateAround(turn, 0.5f, 0.5f, 0.5f);
            Mc.draw(ps, buffers, RenderTypes.entityCutout(Mc.atlas(state)), (pose, vc) -> HollowChest.render(faces, 0, 0, 0, 16, 16, 16, view.storage.walls,
                    (float) (view.floor * 16), true, pose, vc, OverlayTexture.NO_OVERLAY, view, at -> {
                        Vector3f in = turn.transform(new Vector3f(at).sub(8, 8, 8)).add(8, 8, 8);
                        return new Vec3(pos.getX() + in.x / 16, pos.getY() + in.y / 16, pos.getZ() + in.z / 16);
                    }));
            ps.popPose();
            // The lid, from the shut barrel's model (the open one's top is a hole): swung open on its hinge as the other hand has it (ChestView).
            HollowChest.Face[] lid = HollowChest.faces(state.trySetValue(BarrelBlock.OPEN, false), new Quaternionf());
            if (lid != null && view.lifts) { // the setting off: no lid, the barrel open as the game has it
                float open = view == ChestView.current ? view.lid() : view.blend();
                Vector3f hinge = view.hinge();
                AABB shut = view.lidBox();
                ps.pushPose();
                ps.rotateAround(view.swing(open), hinge.x, hinge.y, hinge.z);
                Mc.draw(ps, buffers, RenderTypes.entityCutout(Mc.atlas(state)), (pose, vc) -> HollowChest.slab(lid, (float) shut.minX * 16, (float) shut.minY * 16,
                        (float) shut.minZ * 16, (float) shut.maxX * 16, (float) shut.maxY * 16, (float) shut.maxZ * 16, pose, vc, OverlayTexture.NO_OVERLAY, view,
                        at -> view.swung(pos, new Vector3f(at).div(16), open)));
                ps.popPose();
            }
        }
        view.renderContents(pos, ps, buffers);
    }
}
