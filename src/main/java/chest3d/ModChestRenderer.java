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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
    /**
     * The box by the chest's facing, found with the lid shut: the moving lid, open, could be taken for part of it, and
     * the box come out wrong or not at all (frames without it).
     */
    private final java.util.Map<String, Box> boxes = new java.util.HashMap<>();
    /** The box's glass color (RGB), when its floor is mostly see-through (Iron Chests' crystal chest); -1 none; null: not looked at yet. */
    @Nullable private Integer glass;
    private static final net.minecraft.resources.ResourceLocation WHITE = Stacks.id("textures/white.png");

    ModChestRenderer(BlockEntityRenderer<T> original) {
        this.original = original;
    }

    boolean hasBox(T chest, Direction facing) {
        return boxOf(chest, facing) != null;
    }

    /** The box of a chest facing so; by its half too: a double chest's two have boxes of their own. */
    @Nullable
    private Box boxOf(T chest, Direction facing) {
        BlockState state = chest.getBlockState();
        String key = facing + (state.hasProperty(BlockStateProperties.CHEST_TYPE) ? " " + state.getValue(BlockStateProperties.CHEST_TYPE) : "");
        Box box = boxes.get(key);
        if (box == null && (box = box(record(chest, 0, 0, 0), facing, new ArrayList<>())) != null) boxes.put(key, box);
        return box;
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

    /**
     * Whether the quad is of something the mod draws inside its chest itself, of another kind than the chest is drawn
     * with (Iron Chests' crystal chest: its items): left out, the items lie there in the world.
     */
    /**
     * The color of a box of glass: one whose floor's texture is mostly see-through; its opaque pixels' average. -1: not glass.
     * The texture is the one its kind names (as it prints itself: no other way into it): a sprite of an atlas (the
     * game's chests' atlas, Iron Chests' are there), or a texture of its own read from the resources.
     */
    private static int glass(Box box) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("texture\\[Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)\\]").matcher(box.type.toString());
        net.minecraft.resources.ResourceLocation at = m.find() ? net.minecraft.resources.ResourceLocation.tryParse(m.group(1)) : null;
        if (at == null) return -1;
        HollowChest.Face f = box.faces[0];
        float u0 = Math.min(f.au(), Math.min(f.bu(), f.du())), u1 = Math.max(f.au(), Math.max(f.bu(), f.du())),
                v0 = Math.min(f.av(), Math.min(f.bv(), f.dv())), v1 = Math.max(f.av(), Math.max(f.bv(), f.dv()));
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        try {
            if (at.getPath().startsWith("textures/atlas/")) {
                // the atlas's sprites: its one map (by type: its name is not the same in every game), read as images of their own
                net.minecraft.client.renderer.texture.TextureAtlas atlas = mc.getModelManager().getAtlas(at);
                for (java.lang.reflect.Field field : net.minecraft.client.renderer.texture.TextureAtlas.class.getDeclaredFields()) {
                    if (!java.util.Map.class.isAssignableFrom(field.getType()) || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    for (Object o : ((java.util.Map<?, ?>) field.get(atlas)).values()) {
                        if (!(o instanceof net.minecraft.client.renderer.texture.TextureAtlasSprite sprite)
                                || u0 < sprite.getU0() - 1e-4f || u1 > sprite.getU1() + 1e-4f || v0 < sprite.getV0() - 1e-4f || v1 > sprite.getV1() + 1e-4f) continue;
                        net.minecraft.resources.ResourceLocation name = sprite.contents().name();
                        var resource = mc.getResourceManager().getResource(net.minecraft.resources.ResourceLocation.tryParse(name.getNamespace() + ":textures/" + name.getPath() + ".png"));
                        if (resource.isEmpty()) return -1;
                        float du = sprite.getU1() - sprite.getU0(), dv = sprite.getV1() - sprite.getV0();
                        try (java.io.InputStream in = resource.get().open(); com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                            return glass(image, (u0 - sprite.getU0()) / du, (u1 - sprite.getU0()) / du, (v0 - sprite.getV0()) / dv, (v1 - sprite.getV0()) / dv);
                        }
                    }
                }
                return -1;
            }
            var resource = mc.getResourceManager().getResource(at);
            if (resource.isEmpty()) return -1;
            try (java.io.InputStream in = resource.get().open(); com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                return glass(image, u0, u1, v0, v1);
            }
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** The glass color of the image's part {@code u0..u1, v0..v1} (from 0 to 1 over it), as above. */
    private static int glass(com.mojang.blaze3d.platform.NativeImage image, float u0, float u1, float v0, float v1) {
        long r = 0, g = 0, b = 0, solid = 0, all = 0;
        for (int y = (int) (v0 * image.getHeight()); y < Math.min(image.getHeight(), Math.ceil(v1 * image.getHeight())); y++) {
            for (int x = (int) (u0 * image.getWidth()); x < Math.min(image.getWidth(), Math.ceil(u1 * image.getWidth())); x++) {
                int abgr = image.getPixelRGBA(x, y);
                all++;
                if ((abgr >>> 24) < 128) continue;
                solid++;
                r += abgr & 0xff;
                g += abgr >> 8 & 0xff;
                b += abgr >> 16 & 0xff;
            }
        }
        if (all == 0 || solid == 0 || solid > all * 0.7) return -1;
        return (int) (r / solid) << 16 | (int) (g / solid) << 8 | (int) (b / solid);
    }

    /**
     * How a glass box (Iron Chests' crystal chest) looks, to choose from (the demo shows each). shortcut: one stays once chosen.
     * 1: a solid floor and tinted walls behind its glass, while it is open, fading as it shuts.
     * 2: a frosted floor, lower, clear toward its middle, fading as it shuts.
     * 3: as 2, and shut it stays so, its items lying there as one last left them (the mod's own show of them left out).
     */
    static int glassStyle = Integer.getInteger("chest3d.glass", 3);

    /** Behind a glass box's floor (and with style 1 its inner walls), in its color, as much as {@code shown}. Pixels of the box, as it faces +z. */
    private static void backing(Box box, int rgb, float wall, float floorY, float shown, PoseStack.Pose pose, MultiBufferSource buffers, int overlay, int light) {
        if (shown <= 0.01f) return;
        int r = rgb >> 16 & 0xff, g = rgb >> 8 & 0xff, b = rgb & 0xff;
        float x0 = box.lo[0] + wall, x1 = box.hi[0] - wall, z0 = box.lo[2] + wall, z1 = box.hi[2] - wall, y0 = floorY - 0.02f, y1 = box.hi[1], e = 0.02f;
        var glass = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        int cells = 8;
        float half = Math.min(x1 - x0, z1 - z0) / 2;
        for (int i = 0; i < cells; i++) {
            for (int j = 0; j < cells; j++) {
                for (int[] d : new int[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                    float x = x0 + (x1 - x0) * (i + d[0]) / cells, z = z0 + (z1 - z0) * (j + d[1]) / cells;
                    float edge = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z)) / half; // 0 at the walls, 1 in the middle
                    int alpha = glassStyle == 1 ? 255 : (int) (240 - 170 * Math.min(1, edge * 1.6f));
                    Mc.vertex(glass, pose, x / 16, y0 / 16, z / 16, lighter(r), lighter(g), lighter(b), (int) (alpha * shown), 0.5f, 0.5f, overlay, light, 0, 1, 0);
                }
            }
        }
        if (glassStyle != 1) return;
        int a = (int) (110 * shown);
        quad(glass, pose, new float[][]{{x0, y0, z0 - e}, {x1, y0, z0 - e}, {x1, y1, z0 - e}, {x0, y1, z0 - e}}, r, g, b, a, overlay, light, 0, 0, 1);
        quad(glass, pose, new float[][]{{x0, y0, z1 + e}, {x0, y1, z1 + e}, {x1, y1, z1 + e}, {x1, y0, z1 + e}}, r, g, b, a, overlay, light, 0, 0, -1);
        quad(glass, pose, new float[][]{{x0 - e, y0, z0}, {x0 - e, y1, z0}, {x0 - e, y1, z1}, {x0 - e, y0, z1}}, r, g, b, a, overlay, light, 1, 0, 0);
        quad(glass, pose, new float[][]{{x1 + e, y0, z0}, {x1 + e, y0, z1}, {x1 + e, y1, z1}, {x1 + e, y1, z0}}, r, g, b, a, overlay, light, -1, 0, 0);
    }

    /** Whether the chest is of glass (see {@link #glass}): its floor lies lower then, with styles 2 and 3. */
    boolean glass() {
        if (glass == null) {
            Box box = boxes.values().stream().findFirst().orElse(null);
            if (box == null) return false;
            glass = glass(box);
        }
        return glass >= 0;
    }

    /** The floor's: the glass's own color is that of its edges, darker than the glass shows. */
    private static int lighter(int c) {
        return Math.min(255, c * 7 / 10 + 60);
    }

    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack.Pose pose, float[][] corners, int r, int g, int b, int a, int overlay, int light,
                             float nx, float ny, float nz) {
        for (float[] c : corners) Mc.vertex(vc, pose, c[0] / 16, c[1] / 16, c[2] / 16, r, g, b, a, 0.5f, 0.5f, overlay, light, nx, ny, nz);
    }

    /** Whether the quad is one of the box's own faces: in its kind, on its sides (not the lid, wherever that is). */
    private static boolean ofBox(Tape.Quad quad, Direction facing, Box box) {
        if (quad.type() != box.type) return false;
        float[][] corners = new float[4][];
        double turn = Math.toRadians(facing.toYRot());
        for (int i = 0; i < 4; i++) {
            float[] at = quad.corners()[i].at;
            Vector3f p = new Vector3f(at[0] - 0.5f, at[1], at[2] - 0.5f).rotateY((float) turn).mul(16).add(8, 0, 8);
            for (int k = 0; k < 3; k++) if (p.get(k) < box.lo[k] - 1e-3f || p.get(k) > box.hi[k] + 1e-3f) return false;
            corners[i] = new float[]{p.x, p.y, p.z};
        }
        return onSide(corners, box.lo, box.hi);
    }

    private static boolean shownInside(Tape.Quad quad, Direction facing, Box box) {
        if (quad.type() == box.type) return false;
        double turn = Math.toRadians(facing.toYRot());
        for (Tape.Corner corner : quad.corners()) {
            float[] at = corner.at;
            Vector3f p = new Vector3f(at[0] - 0.5f, at[1], at[2] - 0.5f).rotateY((float) turn).mul(16).add(8, 0, 8);
            if (p.x < box.lo[0] - 0.1 || p.x > box.hi[0] + 0.1 || p.z < box.lo[2] - 0.1 || p.z > box.hi[2] + 0.1 || p.y < box.lo[1] - 0.1 || p.y > box.hi[1] + 6) return false;
        }
        return true;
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
        float open = chest instanceof net.minecraft.world.level.block.entity.LidBlockEntity lid ? lid.getOpenNess(partialTick) : 1;
        if (view == null) {
            Direction facing = chest.getBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                    ? chest.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
            Box box = glassStyle == 3 && glass() ? boxOf(chest, facing) : null;
            if (box == null || !ChestView.drawRemembered(chest.getLevel(), pos, ps, buffers)) {
                if (box != null) { // nothing of ours to show in it: its mod's own show, with the floor as it is open
                    original.render(chest, partialTick, ps, buffers, light, overlay);
                    return;
                }
                original.render(chest, partialTick, ps, buffers, light, overlay);
                return;
            }
            // shut, as open: the glass floor, and the items as they were left (drawn above), not the mod's own show of them
            for (Tape.Quad quad : record(chest, partialTick, light, overlay).quads) if (!shownInside(quad, facing, box)) quad.draw(ps.last(), buffers);
            ps.pushPose();
            ps.translate(0.5F, 0.5F, 0.5F);
            ps.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
            ps.translate(-0.5F, -0.5F, -0.5F);
            backing(box, glass, 1, 1, 1, ps.last(), buffers, overlay, light);
            ps.popPose();
            return;
        }
        Box box = boxOf(chest, view.facing);
        for (Tape.Quad quad : record(chest, partialTick, light, overlay).quads) {
            if (box == null || !ofBox(quad, view.facing, box) && !shownInside(quad, view.facing, box)) quad.draw(ps.last(), buffers);
        }
        if (box != null) {
            ps.pushPose();
            ps.translate(0.5F, 0.5F, 0.5F);
            ps.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
            ps.translate(-0.5F, -0.5F, -0.5F);
            HollowChest.render(box.faces, box.lo[0], box.lo[1], box.lo[2], box.hi[0], box.hi[1], box.hi[2], view.storage.walls, (float) (view.floor * 16), true,
                    ps.last(), buffers.getBuffer(box.type), overlay, view, at -> view.at(pos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16));
            if (glass()) backing(box, glass, view.storage.walls, (float) (view.floor * 16), glassStyle == 3 ? 1 : open, ps.last(), buffers, overlay,
                    view.lightAt(view.at(pos, 0, 0, 0.3), true));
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
