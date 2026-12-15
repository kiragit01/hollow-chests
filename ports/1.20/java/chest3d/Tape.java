package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** What a renderer draws, taken down and not drawn: its quads. For Minecraft 1.20.1. */
final class Tape implements MultiBufferSource {
    /** A corner: x, y, z, u, v, the normal's x, y, z; its color, overlay and light. */
    static final class Corner {
        final float[] at = new float[8];
        int color = -1, overlay, light;
    }

    record Quad(RenderType type, Corner[] corners) {
        void draw(PoseStack.Pose pose, MultiBufferSource buffers) {
            VertexConsumer vc = buffers.getBuffer(type);
            for (Corner c : corners) {
                Mc.vertex(vc, pose, c.at[0], c.at[1], c.at[2], c.color >> 16 & 255, c.color >> 8 & 255, c.color & 255, c.color >>> 24, c.at[3], c.at[4], c.overlay, c.light,
                        c.at[5], c.at[6], c.at[7]);
            }
        }
    }

    final List<Quad> quads = new ArrayList<>();

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return new Writer(type);
    }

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
        public VertexConsumer vertex(double x, double y, double z) {
            if (n == 4) {
                corners = new Corner[4];
                n = 0;
            }
            Corner c = corners[n++] = new Corner();
            c.at[0] = (float) x;
            c.at[1] = (float) y;
            c.at[2] = (float) z;
            if (n == 4 && type.mode() == com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS) quads.add(new Quad(type, corners));
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            last().color = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            last().at[3] = u;
            last().at[4] = v;
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            last().overlay = u | v << 16;
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            last().light = u | v << 16;
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            last().at[5] = x;
            last().at[6] = y;
            last().at[7] = z;
            return this;
        }

        @Override
        public void endVertex() {}

        @Override
        public void defaultColor(int r, int g, int b, int a) {}

        @Override
        public void unsetDefaultColor() {}
    }
}
