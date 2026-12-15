package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;

/**
 * What a renderer submits, taken down and not drawn: the quads of its models and its own geometry. For Minecraft 26.
 * The rest (items, text, shadows) is left out: drawn again from here, a chest has none of its mod's show of what is in it.
 */
final class Tape implements SubmitNodeCollector {
    /** A corner: x, y, z, u, v, the normal's x, y, z; its color, overlay and light. */
    static final class Corner {
        final float[] at = new float[8];
        int color = -1, overlay, light;
    }

    record Quad(RenderType type, Corner[] corners) {}

    final List<Quad> quads = new ArrayList<>();

    /** The quads of one kind, drawn. Their corners are where the renderer was given an untouched PoseStack. */
    static void draw(List<Quad> quads, PoseStack ps, SubmitNodeCollector buffers) {
        List<RenderType> types = new ArrayList<>();
        for (Quad q : quads) if (!types.contains(q.type())) types.add(q.type());
        for (RenderType type : types) {
            Mc.draw(ps, buffers, type, (pose, vc) -> {
                for (Quad q : quads) {
                    if (q.type() != type) continue;
                    for (Corner c : q.corners()) {
                        Mc.vertex(vc, pose, c.at[0], c.at[1], c.at[2], c.color >> 16 & 255, c.color >> 8 & 255, c.color & 255, c.color >>> 24, c.at[3], c.at[4], c.overlay,
                                c.light, c.at[5], c.at[6], c.at[7]);
                    }
                }
            });
        }
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return this;
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack ps, RenderType type, int light, int overlay, int tint, UvMapping uv, int outline) {
        VertexConsumer vc = new Writer(type);
        model.setupAnim(state);
        model.renderToBuffer(ps, uv != null ? uv.wrap(vc) : vc, light, overlay, tint);
    }

    @Override
    public void submitCustomGeometry(PoseStack ps, RenderType type, CustomGeometryRenderer renderer) {
        renderer.render(ps.last(), new Writer(type));
    }

    @Override public void submitShadow(PoseStack ps, float radius, List<EntityRenderState.ShadowPiece> pieces) {}
    @Override public void submitNameTag(PoseStack ps, Vec3 at, int offset, Component name, boolean seeThrough, int light, CameraRenderState camera) {}
    @Override public void submitText(PoseStack ps, float x, float y, FormattedCharSequence s, boolean shadow, Font.DisplayMode mode, int light, int color, int bg, int outline) {}
    @Override public void submitTextBackground(PoseStack ps, float x0, float y0, float x1, float y1, int color, Font.DisplayMode mode, int light) {}
    @Override public void submitFlame(PoseStack ps, EntityRenderState state, Quaternionf rotation) {}
    @Override public void submitLeash(PoseStack ps, EntityRenderState.LeashState leash) {}
    @Override public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack ps, RenderType type, int light, int overlay, int tint,
                                                     ModelFeatureRenderer.CrumblingOverlay crumbling) {}
    @Override public void submitMovingBlock(PoseStack ps, MovingBlockRenderState state, int outline) {}
    @Override public void submitBlockModel(PoseStack ps, RenderType type, List<BlockStateModelPart> parts, int[] tints, int light, int overlay, int outline) {}
    @Override public void submitBreakingBlockModel(PoseStack ps, List<BlockStateModelPart> parts, int progress, boolean translucent) {}
    @Override public void submitShapeOutline(PoseStack ps, VoxelShape shape, RenderType type, int color, float width, boolean afterTerrain) {}
    @Override public void submitItem(PoseStack ps, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, ItemQuads quads,
                                     ItemStackRenderState.FoilType foil) {}
    @Override public void submitQuadParticleGroup(QuadParticleRenderState particles) {}
    @Override public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean onTop) {}

    private final class Writer implements VertexConsumer {
        private final RenderType type;
        private Corner[] corners = new Corner[4];
        private int n;

        Writer(RenderType type) {
            this.type = type;
        }

        private Corner last() {
            return corners[n - 1];
        }

        /** Begins a corner. A quad is on the tape from its fourth one on, which is filled in after that. */
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (n == 4) {
                corners = new Corner[4];
                n = 0;
            }
            Corner c = corners[n++] = new Corner();
            c.at[0] = x;
            c.at[1] = y;
            c.at[2] = z;
            if (n == 4) quads.add(new Quad(type, corners));
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            last().color = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            last().color = argb;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            last().at[3] = u;
            last().at[4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            last().overlay = u | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            last().light = u | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            last().at[5] = x;
            last().at[6] = y;
            last().at[7] = z;
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
