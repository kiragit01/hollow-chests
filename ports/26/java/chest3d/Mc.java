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
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** What the game's versions have differently on the client, for Minecraft 26. */
final class Mc {
    private Mc() {}

    static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, int a, float u, float v, int overlay, int light,
                       float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
    }

    static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    /** What a look from here to there meets. */
    static ClipContext sight(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty());
    }

    static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
    }

    static void write(CompoundTag tag, Path file) throws IOException {
        NbtIo.writeCompressed(tag, file);
    }

    // ---- the mouse and the keys

    static boolean matches(KeyMapping mapping, int key, int scanCode) {
        return mapping.matches(new KeyEvent(key, scanCode, 0, false));
    }

    /** The key, if it is one, is not held down. */
    static boolean released(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.KEYBOARD && !InputConstants.isKeyDown(key.getValue());
    }

    /** Hides the mouse: the game has it whole. Its ways come by {@link Hooks#turned} then. */
    static void hideMouse() {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.grabMouse(mc.getWindow(), mc.mouseHandler.xpos, mc.mouseHandler.ypos);
    }

    /** Shows it again, at this place of the window. */
    static void showMouse(double x, double y) {
        InputConstants.releaseMouse(Minecraft.getInstance().getWindow(), x, y);
    }

    // ---- models

    /** The faces of a model part's box, in its pixels; each corner: x, y, z, u, v. */
    static List<float[][]> quads(ModelPart.Cube cube) {
        List<float[][]> quads = new ArrayList<>();
        for (ModelPart.Polygon p : cube.polygons) {
            float[][] quad = new float[4][];
            for (int i = 0; i < 4; i++) {
                ModelPart.Vertex v = p.vertices()[i];
                quad[i] = new float[]{v.x(), v.y(), v.z(), v.u(), v.v()};
            }
            quads.add(quad);
        }
        return quads;
    }

    /** The outer faces of a block's model, in blocks; each corner: x, y, z, u, v. */
    // shortcut: without the block's model data here (Lootr's barrel shows as not yet opened); hand it on when a mod needs it in 26.
    static List<float[][]> quads(BlockState state, @Nullable BlockPos pos) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(42), parts);
        List<float[][]> quads = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            for (Direction side : Direction.values()) {
                for (BakedQuad q : part.getQuads(side)) {
                    float[][] quad = new float[4][];
                    for (int i = 0; i < 4; i++) {
                        long uv = q.packedUV(i);
                        quad[i] = new float[]{q.position(i).x(), q.position(i).y(), q.position(i).z(), Float.intBitsToFloat((int) uv), Float.intBitsToFloat((int) (uv >> 32))};
                    }
                    quads.add(quad);
                }
            }
        }
        return quads;
    }

    /** Whether the level draws a chest or a shulker box so, as a block: the game's own have no faces in their models, a mod may give them some. */
    static boolean baked(BlockState state) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(42), parts);
        for (BlockStateModelPart part : parts) {
            if (!part.getQuads(null).isEmpty()) return true;
            for (Direction side : Direction.values()) if (!part.getQuads(side).isEmpty()) return true;
        }
        return false;
    }

    /** The picture a block's faces are in. */
    static Identifier atlas(BlockState state) {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).particleMaterial().sprite().atlasLocation();
    }

    private static ItemStackRenderState resolve(ItemStack s, int seed) {
        Minecraft mc = Minecraft.getInstance();
        ItemStackRenderState state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, s, ItemDisplayContext.FIXED, mc.level, null, seed);
        return state;
    }

    static ItemModel model(ItemStack s) {
        ItemStackRenderState state = resolve(s, 0);
        List<ItemModel.Face> faces = new ArrayList<>();
        boolean byCode = false;
        for (int l = 0; l < state.activeLayerCount; l++) {
            ItemStackRenderState.LayerRenderState layer = state.layers[l];
            byCode |= layer.specialRenderer != null;
            // the layer's own place in the first one's frame: all of them are measured in that
            Matrix4f own = layer.localTransform;
            for (BakedQuad q : layer.quads.all()) {
                Vector3f[] corners = new Vector3f[4];
                for (int i = 0; i < 4; i++) corners[i] = own.transformPosition(new Vector3f(q.position(i)));
                faces.add(new ItemModel.Face(q.direction(), state.usesBlockLight(), corners, q.materialInfo().sprite().contents()));
            }
        }
        if (byCode) faces.clear(); // drawn by code: what faces there are besides are not all of it
        if (byCode) {
            // its code says how far it reaches: the box around that (in the model's frame), as faces
            Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
            for (int l = 0; l < state.activeLayerCount; l++) {
                for (var p : state.layers[l].extents.get()) {
                    Vector3f at = state.layers[l].localTransform.transformPosition(new Vector3f(p));
                    lo.min(at);
                    hi.max(at);
                }
            }
            if (lo.x <= hi.x) {
                faces.add(new ItemModel.Face(Direction.DOWN, true, new Vector3f[]{lo, new Vector3f(hi.x, lo.y, lo.z), new Vector3f(hi.x, lo.y, hi.z), new Vector3f(lo.x, lo.y, hi.z)}, null));
                faces.add(new ItemModel.Face(Direction.UP, true, new Vector3f[]{hi, new Vector3f(lo.x, hi.y, hi.z), new Vector3f(lo.x, hi.y, lo.z), new Vector3f(hi.x, hi.y, lo.z)}, null));
            }
        }
        return new ItemModel(state.usesBlockLight(), byCode, ps -> {
            if (state.activeLayerCount > 0) state.layers[0].itemTransform.apply(false, ps.last());
        }, faces);
    }

    @Nullable private static EquipmentLayerRenderer equipmentRenderer;

    static EquipmentAssetManager equipment() {
        return Minecraft.getInstance().getEntityRenderDispatcher().equipmentAssets;
    }

    static EquipmentLayerRenderer equipmentRenderer() {
        if (equipmentRenderer == null) equipmentRenderer = new EquipmentLayerRenderer(equipment(), Minecraft.getInstance().getPalettedTextureManager());
        return equipmentRenderer;
    }

    // ---- drawing in the world

    interface Geometry {
        void draw(PoseStack.Pose pose, VertexConsumer vc);
    }

    static void draw(PoseStack ps, SubmitNodeCollector buffers, RenderType type, Geometry what) {
        buffers.submitCustomGeometry(ps, type, what::draw);
    }

    /** The game sorts what is drawn by itself: what is seen through comes after the rest. */
    static void flush(SubmitNodeCollector buffers) {}

    /** Has the level draw the block at {@code pos} anew, in this frame. */
    static void redraw(BlockPos pos) {
        Minecraft.getInstance().levelExtractor.blockChanged(pos, Block.UPDATE_IMMEDIATE);
    }

    /** Turns what is drawn to the camera: x to the right, y up, z to it. */
    static Quaternionf facingCamera() {
        return Minecraft.getInstance().gameRenderer.mainCamera().rotation();
    }

    static int lightAt(Level level, BlockPos pos) {
        return LightCoordsUtil.getLightCoords(level, pos);
    }

    /** As in an item frame. */
    static void drawItem(PoseStack ps, SubmitNodeCollector buffers, int light, ItemStack s, int seed) {
        resolve(s, seed).submit(ps, buffers, light, OverlayTexture.NO_OVERLAY, 0);
    }

    /** White, bright, its middle at the origin. */
    static void drawText(PoseStack ps, SubmitNodeCollector buffers, String text) {
        Font font = Minecraft.getInstance().font;
        buffers.submitText(ps, -font.width(text) / 2f, 0, Component.literal(text).getVisualOrderText(), true, Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, 0xFFFFFFFF, 0, 0);
    }

    /** The player's own arm, as its model has it. */
    static void drawArm(PoseStack ps, SubmitNodeCollector buffers, int light, boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof AvatarRenderer<?> renderer)) return;
        Identifier skin = mc.player.getSkin().body().texturePath();
        if (right) renderer.submitRightHand(ps, buffers, light, skin, mc.player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
        else renderer.submitLeftHand(ps, buffers, light, skin, mc.player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
    }

    /** A box about the origin as yellow lines, by half its sides. */
    static void drawBox(PoseStack ps, SubmitNodeCollector buffers, double x, double y, double z) {
        buffers.submitShapeOutline(ps, net.minecraft.world.phys.shapes.Shapes.create(-x, -y, -z, x, y, z), RenderTypes.lines(), 0xFFFFFF00, 2, true);
    }
    /** The sound of something hitting {@code state}'s block, at {@code at}: as loud and high as given, times the block's own. */
    static void hit(net.minecraft.client.multiplayer.ClientLevel level, BlockState state, net.minecraft.world.phys.Vec3 at, float volume, float pitch) {
        var sounds = state.getSounds(level);
        sounds.hitSound().ifPresent(h -> level.playLocalSound(at.x, at.y, at.z, h.value(), net.minecraft.sounds.SoundSource.BLOCKS, volume * sounds.volume(),
                pitch * sounds.pitch(), false));
    }
}
