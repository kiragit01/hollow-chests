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
    @Nullable private Glass glass;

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
     * A box of glass: one whose floor's texture is mostly see-through (Iron Chests' crystal chest). Its inside is backed
     * with its own texture, made over: what is see-through there filled with glass of its color, near solid at the
     * faces' sides, clearer toward their middles; its frame and glints as they are. {@code rects}: by face (down,
     * up, north, south, west, east), where it is in that texture (u0, u1, v0, v1).
     */
    private record Glass(@Nullable net.minecraft.resources.ResourceLocation texture, float[][] rects) {}

    private static final Glass NOT_GLASS = new Glass(null, new float[0][]);
    private static int made;

    /**
     * The box's glass, or NOT_GLASS. Its texture is the one its kind names (as it prints itself: no other way into it):
     * a sprite of an atlas (the game's chests' atlas, Iron Chests' are there), or a texture of its own; read from the resources.
     */
    private static Glass glass(Box box) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("texture\\[Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)\\]").matcher(box.type.toString());
        net.minecraft.resources.ResourceLocation at = m.find() ? net.minecraft.resources.ResourceLocation.tryParse(m.group(1)) : null;
        if (at == null) return NOT_GLASS;
        float[][] rects = new float[6][];
        for (int k = 0; k < 6; k++) {
            HollowChest.Face f = box.faces[k];
            float cu = f.bu() + f.du() - f.au(), cv = f.bv() + f.dv() - f.av();
            rects[k] = new float[]{Math.min(Math.min(f.au(), cu), Math.min(f.bu(), f.du())), Math.max(Math.max(f.au(), cu), Math.max(f.bu(), f.du())),
                    Math.min(Math.min(f.av(), cv), Math.min(f.bv(), f.dv())), Math.max(Math.max(f.av(), cv), Math.max(f.bv(), f.dv()))};
        }
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        try {
            net.minecraft.resources.ResourceLocation file = at;
            if (at.getPath().startsWith("textures/atlas/")) {
                // the atlas's sprites: its one map (by type: its name is not the same in every game); the sprite the floor is of
                file = null;
                net.minecraft.client.renderer.texture.TextureAtlas atlas = mc.getModelManager().getAtlas(at);
                float[] floor = rects[0];
                for (java.lang.reflect.Field field : net.minecraft.client.renderer.texture.TextureAtlas.class.getDeclaredFields()) {
                    if (!java.util.Map.class.isAssignableFrom(field.getType()) || java.lang.reflect.Modifier.isStatic(field.getModifiers()) || file != null) continue;
                    field.setAccessible(true);
                    for (Object o : ((java.util.Map<?, ?>) field.get(atlas)).values()) {
                        if (!(o instanceof net.minecraft.client.renderer.texture.TextureAtlasSprite sprite) || floor[0] < sprite.getU0() - 1e-4f
                                || floor[1] > sprite.getU1() + 1e-4f || floor[2] < sprite.getV0() - 1e-4f || floor[3] > sprite.getV1() + 1e-4f) continue;
                        net.minecraft.resources.ResourceLocation name = sprite.contents().name();
                        file = net.minecraft.resources.ResourceLocation.tryParse(name.getNamespace() + ":textures/" + name.getPath() + ".png");
                        float du = sprite.getU1() - sprite.getU0(), dv = sprite.getV1() - sprite.getV0();
                        for (float[] r : rects) {
                            r[0] = (r[0] - sprite.getU0()) / du;
                            r[1] = (r[1] - sprite.getU0()) / du;
                            r[2] = (r[2] - sprite.getV0()) / dv;
                            r[3] = (r[3] - sprite.getV0()) / dv;
                        }
                        break;
                    }
                }
                if (file == null) return NOT_GLASS;
            }
            var resource = mc.getResourceManager().getResource(file);
            if (resource.isEmpty()) return NOT_GLASS;
            com.mojang.blaze3d.platform.NativeImage image;
            try (java.io.InputStream in = resource.get().open()) {
                image = com.mojang.blaze3d.platform.NativeImage.read(in);
            }
            int color = color(image, rects[0]);
            if (color < 0) {
                image.close();
                return NOT_GLASS;
            }
            for (int k = 0; k < 6; k++) if (k != 1) fill(image, rects[k], k == 0 ? lighter(color >> 16 & 0xff) << 16 | lighter(color >> 8 & 0xff) << 8 | lighter(color & 0xff) : color, k == 0 ? 235 : 200, k == 0 ? 70 : 45);
            net.minecraft.resources.ResourceLocation made = Stacks.id("glass_" + ModChestRenderer.made++);
            mc.getTextureManager().register(made, new net.minecraft.client.renderer.texture.DynamicTexture(image));
            return new Glass(made, rects);
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException e) {
            return NOT_GLASS;
        }
    }

    /** The opaque pixels' average color (RGB) of the image's part {@code r}, when it is mostly see-through; else -1. */
    private static int color(com.mojang.blaze3d.platform.NativeImage image, float[] r) {
        long red = 0, green = 0, blue = 0, solid = 0, all = 0;
        for (int y = (int) (r[2] * image.getHeight()); y < Math.min(image.getHeight(), Math.ceil(r[3] * image.getHeight())); y++) {
            for (int x = (int) (r[0] * image.getWidth()); x < Math.min(image.getWidth(), Math.ceil(r[1] * image.getWidth())); x++) {
                int abgr = image.getPixelRGBA(x, y);
                all++;
                if ((abgr >>> 24) < 128) continue;
                solid++;
                red += abgr & 0xff;
                green += abgr >> 8 & 0xff;
                blue += abgr >> 16 & 0xff;
            }
        }
        if (all == 0 || solid == 0 || solid > all * 0.7) return -1;
        return (int) (red / solid) << 16 | (int) (green / solid) << 8 | (int) (blue / solid);
    }

    /** What is see-through in the image's part {@code r} filled with glass of the color: {@code edge} opaque at its sides, {@code middle} in its middle. */
    private static void fill(com.mojang.blaze3d.platform.NativeImage image, float[] r, int rgb, int edge, int middle) {
        int x0 = (int) (r[0] * image.getWidth()), x1 = Math.min(image.getWidth(), (int) Math.ceil(r[1] * image.getWidth())),
                y0 = (int) (r[2] * image.getHeight()), y1 = Math.min(image.getHeight(), (int) Math.ceil(r[3] * image.getHeight()));
        float half = Math.max(1, Math.min(x1 - x0, y1 - y0) / 2f);
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((image.getPixelRGBA(x, y) >>> 24) >= 128) continue;
                float in = Math.min(Math.min(x - x0 + 0.5f, x1 - x - 0.5f), Math.min(y - y0 + 0.5f, y1 - y - 0.5f)) / half; // 0 at the sides, 1 in the middle
                int a = (int) (edge + (middle - edge) * Math.min(1, in * 1.4f));
                // ABGR
                image.setPixelRGBA(x, y, a << 24 | (rgb & 0xff) << 16 | (rgb >> 8 & 0xff) << 8 | rgb >> 16 & 0xff);
            }
        }
    }

    /** Behind a glass box's floor and inner walls, its made-over texture, as much as {@code shown}. Pixels of the box, as it faces +z. */
    private static void backing(Box box, Glass glass, float wall, float floorY, float shown, PoseStack.Pose pose, MultiBufferSource buffers, int overlay, int light) {
        if (shown <= 0.01f || glass.texture == null) return;
        float x0 = box.lo[0] + wall, x1 = box.hi[0] - wall, z0 = box.lo[2] + wall, z1 = box.hi[2] - wall, y0 = floorY - 0.02f, y1 = box.hi[1], e = 0.02f;
        var vc = buffers.getBuffer(RenderType.entityTranslucent(glass.texture));
        int a = (int) (255 * shown);
        pane(vc, pose, glass.rects[0], new float[][]{{x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}}, a, overlay, light, 0, 1, 0);
        pane(vc, pose, glass.rects[2], new float[][]{{x0, y1, z0 - e}, {x0, y0, z0 - e}, {x1, y0, z0 - e}, {x1, y1, z0 - e}}, a, overlay, light, 0, 0, 1);
        pane(vc, pose, glass.rects[3], new float[][]{{x0, y1, z1 + e}, {x0, y0, z1 + e}, {x1, y0, z1 + e}, {x1, y1, z1 + e}}, a, overlay, light, 0, 0, -1);
        pane(vc, pose, glass.rects[4], new float[][]{{x0 - e, y1, z0}, {x0 - e, y0, z0}, {x0 - e, y0, z1}, {x0 - e, y1, z1}}, a, overlay, light, 1, 0, 0);
        pane(vc, pose, glass.rects[5], new float[][]{{x1 + e, y1, z0}, {x1 + e, y0, z0}, {x1 + e, y0, z1}, {x1 + e, y1, z1}}, a, overlay, light, -1, 0, 0);
    }

    /** A quad with the texture's part {@code r} over it: its corners at (u0, v0), (u0, v1), (u1, v1), (u1, v0). */
    private static void pane(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack.Pose pose, float[] r, float[][] corners, int a, int overlay, int light,
                             float nx, float ny, float nz) {
        float[][] uv = {{r[0], r[2]}, {r[0], r[3]}, {r[1], r[3]}, {r[1], r[2]}};
        for (int i = 0; i < 4; i++) {
            Mc.vertex(vc, pose, corners[i][0] / 16, corners[i][1] / 16, corners[i][2] / 16, 255, 255, 255, a, uv[i][0], uv[i][1], overlay, light, nx, ny, nz);
        }
    }

    /** Whether the chest is of glass (see {@link Glass}): its floor lies lower then, its items show through. */
    boolean glass() {
        if (glass == null) {
            Box box = boxes.values().stream().findFirst().orElse(null);
            if (box == null) return false;
            glass = glass(box);
        }
        return glass.texture != null;
    }

    /** The floor's: the glass's own color is that of its edges, darker than the glass shows. */
    private static int lighter(int c) {
        return Math.min(255, c * 7 / 10 + 60);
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

    /**
     * Whether the quad is of something the mod draws inside its chest itself, of another kind than the chest is drawn
     * with (Iron Chests' crystal chest: its items): left out, the items lie there in the world.
     */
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

    /**
     * The box's faces in the texture the chest is drawn with now: the same place in another sprite of its atlas (Lootr's
     * chest is gold till one has opened it, plain after). Found by where the bottom face's corner is in that texture now.
     */
    private static HollowChest.Face[] facesNow(Box box, Direction facing, List<Tape.Quad> quads) {
        HollowChest.Face f = box.faces[0];
        double turn = Math.toRadians(facing.toYRot());
        for (Tape.Quad quad : quads) {
            if (quad.type() != box.type) continue;
            float[] corner = null;
            boolean bottom = true;
            for (Tape.Corner c : quad.corners()) {
                Vector3f p = new Vector3f(c.at[0] - 0.5f, c.at[1], c.at[2] - 0.5f).rotateY((float) turn).mul(16).add(8, 0, 8);
                bottom &= Math.abs(p.y - box.lo[1]) < 1e-3f;
                if (p.distance(f.a()) < 1e-3f) corner = c.at;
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
            Direction facing = chest.getBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                    ? chest.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
            // a glass one shut looks as open: its inside backed, the items as one last left them, not its mod's own show of them
            // (nothing remembered: that show)
            Box box = glass() ? boxOf(chest, facing) : null;
            if (box == null || !ChestView.drawRemembered(chest.getLevel(), pos, ps, buffers)) {
                original.render(chest, partialTick, ps, buffers, light, overlay);
                return;
            }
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
        Tape tape = record(chest, partialTick, light, overlay);
        for (Tape.Quad quad : tape.quads) {
            if (box == null || !ofBox(quad, view.facing, box) && !shownInside(quad, view.facing, box)) quad.draw(ps.last(), buffers);
        }
        if (box != null) {
            ps.pushPose();
            ps.translate(0.5F, 0.5F, 0.5F);
            ps.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
            ps.translate(-0.5F, -0.5F, -0.5F);
            HollowChest.render(facesNow(box, view.facing, tape.quads), box.lo[0], box.lo[1], box.lo[2], box.hi[0], box.hi[1], box.hi[2], view.storage.walls, (float) (view.floor * 16), true,
                    ps.last(), buffers.getBuffer(box.type), overlay, view, at -> view.at(pos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16));
            if (glass()) backing(box, glass, view.storage.walls, (float) (view.floor * 16), 1, ps.last(), buffers, overlay,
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
