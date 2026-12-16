package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A chest of another mod's: drawn by that mod's own renderer, lid, lock and all, but for the bottom part's box, which is
 * drawn hollow while the chest is open in the world. That box is found among what the renderer submits ({@link Tape}),
 * so it is of no matter how it gets there; a chest that has none in a chest's place is not shown in the world
 * ({@link ModStorages}). For Minecraft 26; the other versions' also back a chest of glass, there is none here yet.
 */
final class ModChestRenderer<T extends BlockEntity, S extends BlockEntityRenderState> implements BlockEntityRenderer<T, ModChestRenderer.State<S>> {
    /** A chest's bottom part: its six faces in pixels, the front to +z, its corners, what it is drawn with. */
    private record Box(RenderType type, HollowChest.Face[] faces, float[] lo, float[] hi) {}

    /** The mod's own state, and what is needed of the chest to draw it open. */
    static final class State<S> extends BlockEntityRenderState {
        final S own;
        Direction facing = Direction.NORTH;
        @Nullable Box box;

        State(S own) {
            this.own = own;
        }
    }

    private final BlockEntityRenderer<T, S> original;
    /** The box by the chest's facing and half, found with the lid shut: the lid, open, could be taken for part of it. */
    private final Map<String, Box> boxes = new HashMap<>();

    ModChestRenderer(BlockEntityRenderer<T, S> original) {
        this.original = original;
    }

    boolean hasBox(T chest, Direction facing) {
        return boxOf(chest, facing) != null;
    }

    private @Nullable Box boxOf(T chest, Direction facing) {
        BlockState state = chest.getBlockState();
        String key = facing + (state.hasProperty(BlockStateProperties.CHEST_TYPE) ? " " + state.getValue(BlockStateProperties.CHEST_TYPE) : "");
        Box box = boxes.get(key);
        if (box == null) {
            S own = original.createRenderState();
            original.extractRenderState(chest, own, 0, Vec3.ZERO, null);
            if ((box = box(record(own, new CameraRenderState()), facing, new ArrayList<>())) != null) boxes.put(key, box);
        }
        return box;
    }

    private Tape record(S own, CameraRenderState camera) {
        Tape tape = new Tape();
        original.submit(own, new PoseStack(), tape, camera);
        return tape;
    }

    /** A quad's corners as the block is turned to its facing, back: in pixels, the front to +z; u, v. */
    private static float[][] turned(Tape.Quad quad, Direction facing) {
        double turn = Math.toRadians(facing.toYRot());
        float[][] corners = new float[4][];
        for (int i = 0; i < 4; i++) {
            float[] at = quad.corners()[i].at;
            Vector3f p = new Vector3f(at[0] - 0.5f, at[1], at[2] - 0.5f).rotateY((float) turn).mul(16).add(8, 0, 8);
            corners[i] = new float[]{p.x, p.y, p.z, at[3], at[4]};
        }
        return corners;
    }

    /** The box, or null: there is none. {@code rest}: gets the quads that are not of it. */
    private static @Nullable Box box(Tape tape, Direction facing, List<Tape.Quad> rest) {
        List<float[][]> low = new ArrayList<>();
        List<Tape.Quad> lowQuads = new ArrayList<>();
        for (Tape.Quad quad : tape.quads) {
            float[][] corners = turned(quad, facing);
            boolean isLow = true;
            for (float[] c : corners) isLow &= c[1] > -0.1 && c[1] < 10.1;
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
        return new Box(lowQuads.get(0).type(), faces, lo, hi);
    }

    /** Whether the quad is one of the box's own faces: in its kind, on its sides (not the lid, wherever that is). */
    private static boolean ofBox(Tape.Quad quad, Direction facing, Box box) {
        if (quad.type() != box.type) return false;
        float[][] corners = turned(quad, facing);
        for (float[] c : corners) for (int k = 0; k < 3; k++) if (c[k] < box.lo[k] - 1e-3f || c[k] > box.hi[k] + 1e-3f) return false;
        for (int k = 0; k < 3; k++) {
            boolean low = true, high = true;
            for (float[] c : corners) {
                low &= Math.abs(c[k] - box.lo[k]) < 1e-3f;
                high &= Math.abs(c[k] - box.hi[k]) < 1e-3f;
            }
            if (low || high) return true;
        }
        return false;
    }

    /**
     * The box's faces in the texture the chest is drawn with now: the same place in another sprite of its atlas (Lootr's
     * chest is gold till one has opened it, plain after). Found by where the bottom face's corner is in that texture now.
     */
    private static HollowChest.Face[] facesNow(Box box, Direction facing, List<Tape.Quad> quads) {
        HollowChest.Face f = box.faces[0];
        for (Tape.Quad quad : quads) {
            if (quad.type() != box.type) continue;
            float[][] corners = turned(quad, facing);
            float[] corner = null;
            boolean bottom = true;
            for (float[] c : corners) {
                bottom &= Math.abs(c[1] - box.lo[1]) < 1e-3f;
                if (new Vector3f(c[0], c[1], c[2]).distance(f.a()) < 1e-3f) corner = c;
            }
            if (!bottom || corner == null) continue;
            float du = corner[3] - f.au(), dv = corner[4] - f.av();
            if (Math.abs(du) < 1e-6f && Math.abs(dv) < 1e-6f) return box.faces;
            HollowChest.Face[] moved = new HollowChest.Face[6];
            for (int k = 0; k < 6; k++) {
                HollowChest.Face g = box.faces[k];
                moved[k] = new HollowChest.Face(g.a(), g.b(), g.d(), g.au() + du, g.av() + dv, g.bu() + du, g.bv() + dv, g.du() + du, g.dv() + dv);
            }
            return moved;
        }
        return box.faces;
    }

    @Override
    public State<S> createRenderState() {
        return new State<>(original.createRenderState());
    }

    @Override
    public void extractRenderState(T chest, State<S> state, float partialTicks, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderState.extractBase(chest, state, breaking);
        original.extractRenderState(chest, state.own, partialTicks, camera, breaking);
        ChestView view = ChestView.at(chest.getBlockPos());
        state.facing = view != null ? view.facing : Direction.NORTH;
        state.box = view != null ? boxOf(chest, view.facing) : null;
    }

    @Override
    public void submit(State<S> state, PoseStack ps, SubmitNodeCollector buffers, CameraRenderState camera) {
        ChestView view = ChestView.at(state.blockPos);
        Box box = state.box;
        if (view == null || box == null) {
            original.submit(state.own, ps, buffers, camera);
            return;
        }
        List<Tape.Quad> rest = new ArrayList<>(), all = record(state.own, camera).quads;
        for (Tape.Quad quad : all) if (!ofBox(quad, state.facing, box)) rest.add(quad);
        HollowChest.Face[] faces = facesNow(box, state.facing, all);
        Tape.draw(rest, ps, buffers);
        ps.pushPose();
        ps.translate(0.5F, 0.5F, 0.5F);
        ps.rotate(Axis.YP.rotationDegrees(-state.facing.toYRot()));
        ps.translate(-0.5F, -0.5F, -0.5F);
        Mc.draw(ps, buffers, box.type, (pose, vc) -> HollowChest.render(faces, box.lo[0], box.lo[1], box.lo[2], box.hi[0], box.hi[1], box.hi[2], view.storage.walls,
                (float) (view.floor * 16), true, pose, vc, OverlayTexture.NO_OVERLAY, view, at -> view.at(state.blockPos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16)));
        ps.popPose();
        view.renderContents(state.blockPos, ps, buffers);
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return original.shouldRenderOffScreen();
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
