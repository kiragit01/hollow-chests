package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A chest of another mod's: drawn by that mod's own renderer, lid, lock and all, but for the bottom part's box, which is
 * drawn hollow while the chest is open in the world. That box is found among what the renderer draws, so it is of no
 * matter how it gets there; a chest that has none in a chest's place is not shown in the world ({@link ModStorages}).
 */
final class ModChestRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    /** A chest's bottom part: its six faces in pixels, the front to +z, its corners, what it is drawn with. */
    private record Box(RenderType type, HollowChest.Face[] faces, float[] lo, float[] hi) {}

    private final BlockEntityRenderer<T> original;

    ModChestRenderer(BlockEntityRenderer<T> original) {
        this.original = original;
    }

    boolean hasBox(T chest, Direction facing) {
        return box(record(chest, 0, 0, 0), facing, new ArrayList<>()) != null;
    }

    private Tape record(T chest, float partialTick, int light, int overlay) {
        Tape tape = new Tape();
        original.render(chest, partialTick, new PoseStack(), tape, light, overlay);
        return tape;
    }

    /** The box, or null: there is none. {@code rest}: gets the quads that are not of it. */
    @Nullable
    private static Box box(Tape tape, Direction facing, List<Tape.Quad> rest) {
        double turn = Math.toRadians(facing.toYRot());
        List<float[][]> low = new ArrayList<>();
        List<Tape.Quad> lowQuads = new ArrayList<>();
        for (Tape.Quad quad : tape.quads) {
            float[][] corners = new float[4][];
            boolean isLow = true;
            for (int i = 0; i < 4; i++) {
                float[] at = quad.corners()[i].at;
                // as the block is turned to its facing, back
                Vector3f p = new Vector3f(at[0] - 0.5f, at[1], at[2] - 0.5f).rotateY((float) turn).mul(16).add(8, 0, 8);
                corners[i] = new float[]{p.x, p.y, p.z, at[3], at[4]};
                isLow &= p.y > -0.1 && p.y < 10.1;
            }
            // the undersides of the shut lid and of the lock
            if (isLow && corners[0][1] > 0.1 && corners[0][1] < 9.9 && corners[0][1] == corners[1][1] && corners[0][1] == corners[2][1]) isLow = false;
            if (isLow && (lowQuads.isEmpty() || lowQuads.get(0).type() == quad.type())) {
                low.add(corners);
                lowQuads.add(quad);
            } else {
                rest.add(quad);
            }
        }
        if (low.isEmpty()) return null;
        float[] lo = {99, 99, 99}, hi = {-99, -99, -99};
        for (float[][] quad : low) for (float[] c : quad) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        // in a chest's place: the items are to lie in it
        if (lo[0] < -0.1 || lo[0] > 1.1 || hi[0] < 14.9 || hi[0] > 16.1 || lo[1] > 0.1 || hi[1] < 9 || Math.abs(lo[2] - 1) > 0.6 || Math.abs(hi[2] - 15) > 0.6) return null;
        HollowChest.Face[] faces = HollowChest.faces(low);
        for (HollowChest.Face face : faces) if (face == null) return null;
        for (int i = 0; i < low.size(); i++) if (!onSide(low.get(i), lo, hi)) rest.add(lowQuads.get(i));
        return new Box(lowQuads.get(0).type(), faces, lo, hi);
    }

    private static boolean onSide(float[][] quad, float[] lo, float[] hi) {
        for (int k = 0; k < 3; k++) {
            boolean low = true, high = true;
            for (float[] c : quad) {
                low &= Math.abs(c[k] - lo[k]) < 1e-3f;
                high &= Math.abs(c[k] - hi[k]) < 1e-3f;
            }
            if (low || high) return true;
        }
        return false;
    }

    @Override
    public void render(T chest, float partialTick, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = chest.getBlockPos();
        ChestView view = ChestView.at(pos);
        if (view == null) {
            original.render(chest, partialTick, ps, buffers, light, overlay);
            return;
        }
        List<Tape.Quad> rest = new ArrayList<>();
        Box box = box(record(chest, partialTick, light, overlay), view.facing, rest);
        for (Tape.Quad quad : rest) quad.draw(ps.last(), buffers);
        if (box != null) {
            ps.pushPose();
            ps.translate(0.5F, 0.5F, 0.5F);
            ps.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
            ps.translate(-0.5F, -0.5F, -0.5F);
            HollowChest.render(box.faces, box.lo[0], box.lo[1], box.lo[2], box.hi[0], box.hi[1], box.hi[2], view.storage.walls, view.storage.floorPx, true,
                    ps.last(), buffers.getBuffer(box.type), overlay, view, at -> view.at(pos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16));
            ps.popPose();
        }
        view.renderContents(pos, ps, buffers);
    }

    @Override
    public boolean shouldRenderOffScreen(T chest) {
        return original.shouldRenderOffScreen(chest);
    }

    @Override
    public int getViewDistance() {
        return original.getViewDistance();
    }

    @Override
    public boolean shouldRender(T chest, Vec3 camera) {
        return original.shouldRender(chest, camera);
    }

    /** NeoForge asks for it (and would take the block alone): with room for an open lid. */
    public AABB getRenderBoundingBox(T chest) {
        return new AABB(chest.getBlockPos()).inflate(1);
    }
}
