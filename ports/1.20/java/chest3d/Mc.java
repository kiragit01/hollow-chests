package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** What the game's versions have differently on the client, for Minecraft 1.20.1. */
final class Mc {
    private Mc() {}

    static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, int a, float u, float v, int overlay, int light,
                       float nx, float ny, float nz) {
        // all at once: one by one, the game's own wrapper for a sprite's texture coordinates forgets them
        Vector3f at = pose.pose().transformPosition(x, y, z, new Vector3f()), normal = pose.normal().transform(nx, ny, nz, new Vector3f());
        vc.vertex(at.x, at.y, at.z, r / 255f, g / 255f, b / 255f, a / 255f, u, v, overlay, light, normal.x, normal.y, normal.z);
    }

    /** A vertex of the End portal's picture: a place and nothing else. */
    static void portalVertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z) {
        vc.vertex(pose.pose(), x, y, z).endVertex();
    }

    /** Turns what faces +z to the camera. */
    static Quaternionf facingCamera() {
        return new Quaternionf(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation()).rotateY((float) Math.PI);
    }

    static float partialTick() {
        return Minecraft.getInstance().getFrameTime();
    }

    /** What a look from here to there meets. */
    static ClipContext sight(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, Minecraft.getInstance().getCameraEntity());
    }

    static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file.toFile());
    }

    static void write(CompoundTag tag, Path file) throws IOException {
        NbtIo.writeCompressed(tag, file.toFile());
    }

    static boolean isArmor(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.ARMOR;
    }

    /** The worn model's layers: the material with its dye, trim, glint. */
    static void drawWorn(HumanoidModel<LivingEntity> model, ArmorItem armor, ItemStack s, EquipmentSlot slot, PoseStack ps, MultiBufferSource buffers, int light) {
        boolean inner = slot == EquipmentSlot.LEGS;
        if (armor instanceof DyeableLeatherItem dyed) {
            int color = dyed.getColor(s);
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, null), (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, "overlay"), 1, 1, 1);
        } else {
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, null), 1, 1, 1);
        }
        ArmorTrim.getTrim(Minecraft.getInstance().level.registryAccess(), s).ifPresent(trim -> {
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                    .getSprite(inner ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial()));
            model.renderToBuffer(ps, sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet())), light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        });
        if (s.hasFoil()) model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
    }

    private static void layer(HumanoidModel<LivingEntity> model, PoseStack ps, MultiBufferSource buffers, int light, ResourceLocation texture, float r, float g, float b) {
        model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY, r, g, b, 1);
    }

    // ---- the mouse and the keys

    static boolean matches(KeyMapping mapping, int key, int scanCode) {
        return mapping.matches(key, scanCode);
    }

    /** The key, if it is one, is not held down. */
    static boolean released(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.KEYSYM && !InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key.getValue());
    }

    /** Hides the mouse: the game has it whole. */
    static void hideMouse() {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.grabOrReleaseMouse(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR_DISABLED, mc.mouseHandler.xpos(), mc.mouseHandler.ypos());
    }

    /** Shows it again, at this place of the window. */
    static void showMouse(double x, double y) {
        InputConstants.grabOrReleaseMouse(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_CURSOR_NORMAL, x, y);
    }

    // ---- models

    /** The faces of a model part's box, in its pixels; each corner: x, y, z, u, v. */
    static List<float[][]> quads(ModelPart.Cube cube) {
        List<float[][]> quads = new ArrayList<>();
        for (ModelPart.Polygon p : cube.polygons) {
            float[][] quad = new float[4][];
            for (int i = 0; i < 4; i++) quad[i] = new float[]{p.vertices[i].pos.x, p.vertices[i].pos.y, p.vertices[i].pos.z, p.vertices[i].u, p.vertices[i].v};
            quads.add(quad);
        }
        return quads;
    }

    /** The outer faces of a block's model, in blocks; each corner: x, y, z, u, v. */
    static List<float[][]> quads(BlockState state, @javax.annotation.Nullable BlockPos pos) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        RandomSource random = RandomSource.create(42);
        List<float[][]> quads = new ArrayList<>();
        for (Direction side : Direction.values()) {
            for (BakedQuad q : Platform.quads(model, state, side, random, pos)) {
                int[] v = q.getVertices();
                int stride = v.length / 4; // position, color, texture, ...
                float[][] quad = new float[4][5];
                for (int i = 0; i < 20; i++) quad[i / 5][i % 5] = Float.intBitsToFloat(v[i / 5 * stride + (i % 5 < 3 ? i % 5 : i % 5 + 1)]);
                quads.add(quad);
            }
        }
        return quads;
    }

    /** Whether the level draws a chest or a shulker box so, as a block: by itself the game never does, a mod may make it. */
    static boolean baked(BlockState state) {
        return state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL;
    }

    static ItemModel model(ItemStack s) {
        // the model a lying item is drawn with: a trident's and a spyglass's sprite, not what is held in the hand
        BakedModel model = Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(s);
        RandomSource random = RandomSource.create(42);
        List<ItemModel.Face> faces = new ArrayList<>();
        for (Direction side : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            for (BakedQuad q : model.getQuads(null, side, random)) {
                int[] v = q.getVertices();
                Vector3f[] corners = new Vector3f[4];
                for (int i = 0; i < 4; i++) {
                    int at = i * v.length / 4;
                    corners[i] = new Vector3f(Float.intBitsToFloat(v[at]), Float.intBitsToFloat(v[at + 1]), Float.intBitsToFloat(v[at + 2]));
                }
                faces.add(new ItemModel.Face(q.getDirection(), side != null, corners, q.getSprite().contents()));
            }
        }
        return new ItemModel(model.isGui3d(), model.isCustomRenderer(), ps -> {
            model.getTransforms().getTransform(ItemDisplayContext.FIXED).apply(false, ps);
            ps.translate(-0.5f, -0.5f, -0.5f);
        }, faces);
    }

    // ---- drawing in the world

    interface Geometry {
        void draw(PoseStack.Pose pose, VertexConsumer vc);
    }

    static void draw(PoseStack ps, MultiBufferSource buffers, RenderType type, Geometry what) {
        what.draw(ps.last(), buffers.getBuffer(type));
    }

    /** What was drawn so far is drawn now, and not at the frame's end. */
    static void flush(MultiBufferSource buffers) {
        if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch();
    }

    /** Has the level draw the block at {@code pos} anew, in this frame. */
    static void redraw(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockState state = mc.level.getBlockState(pos);
        mc.levelRenderer.blockChanged(mc.level, pos, state, state, Block.UPDATE_IMMEDIATE);
    }

    static int lightAt(Level level, BlockPos pos) {
        return LevelRenderer.getLightColor(level, pos);
    }

    /** As in an item frame. */
    static void drawItem(PoseStack ps, MultiBufferSource buffers, int light, ItemStack s, int seed) {
        Minecraft mc = Minecraft.getInstance();
        mc.getItemRenderer().renderStatic(s, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, ps, buffers, mc.level, seed);
    }

    /** White, bright, its middle at the origin. */
    static void drawText(PoseStack ps, MultiBufferSource buffers, String text) {
        Font font = Minecraft.getInstance().font;
        font.drawInBatch(text, -font.width(text) / 2f, 0, 0xFFFFFFFF, true, ps.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    /** The player's own arm, as its model has it. */
    static void drawArm(PoseStack ps, MultiBufferSource buffers, int light, boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof PlayerRenderer renderer)) return;
        if (right) renderer.renderRightHand(ps, buffers, light, mc.player);
        else renderer.renderLeftHand(ps, buffers, light, mc.player);
    }

    /** A box about the origin as yellow lines, by half its sides. */
    static void drawBox(PoseStack ps, MultiBufferSource buffers, double x, double y, double z) {
        LevelRenderer.renderLineBox(ps, buffers.getBuffer(RenderType.lines()), -x, -y, -z, x, y, z, 1, 1, 0, 1);
    }
    /** The sound of something hitting {@code state}'s block, at {@code at}: as loud and high as given, times the block's own. */
    static void hit(net.minecraft.client.multiplayer.ClientLevel level, BlockState state, net.minecraft.world.phys.Vec3 at, float volume, float pitch) {
        net.minecraft.world.level.block.SoundType type = state.getSoundType();
        level.playLocalSound(at.x, at.y, at.z, type.getHitSound(), net.minecraft.sounds.SoundSource.BLOCKS, volume * type.getVolume(), pitch * type.getPitch(), false);
    }
}
