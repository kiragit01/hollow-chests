package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A storage's box drawn hollow (a chest's bottom part, a barrel, a shulker box's base): the outer faces of the box the
 * game draws, without the top; walls, a floor and the rim on top of the walls. Every face takes its texture from the
 * whole box's own faces (resource packs and double chest halves included): inner walls from the outer side they back,
 * the floor from the underside, the rim from the top face's border. On a double chest's seam side there is no wall:
 * the two halves are one box.
 * Coordinates are pixels, sixteenths of a block.
 */
final class HollowChest {
    /** A face of the whole box: three of its corners (one and the two next to it) with their texture coordinates. */
    record Face(Vector3f a, Vector3f b, Vector3f d, float au, float av, float bu, float bv, float du, float dv) {
        /** This side face with the lower half of its texture over all of it. */
        Face lowerHalf() {
            float top = Math.max(a.y, Math.max(b.y, d.y)) - 1e-3f, bottom = Math.min(a.y, Math.min(b.y, d.y)) + 1e-3f;
            float mid = ((a.y > top ? av : b.y > top ? bv : dv) + (a.y < bottom ? av : b.y < bottom ? bv : dv)) / 2;
            return new Face(a, b, d, au, a.y > top ? mid : av, bu, b.y > top ? mid : bv, du, d.y > top ? mid : dv);
        }
    }

    private HollowChest() {}

    /**
     * The faces of a model part's box. {@code entity}: the part is of a model drawn as entities' are, upside down about
     * the block's middle with its foot 24 px down (a shulker's), not in the block's own pixels (a chest's).
     */
    static Face[] faces(ModelPart.Cube cube, boolean entity) {
        List<float[][]> quads = new ArrayList<>();
        for (ModelPart.Polygon p : cube.polygons) {
            float[][] quad = new float[4][];
            for (int i = 0; i < 4; i++) {
                Vector3f at = p.vertices[i].pos;
                quad[i] = entity ? new float[]{8 + at.x, -at.y, 8 - at.z, p.vertices[i].u, p.vertices[i].v}
                        : new float[]{at.x, at.y, at.z, p.vertices[i].u, p.vertices[i].v};
            }
            quads.add(quad);
        }
        return faces(quads);
    }

    /**
     * The faces of a block that is a whole cube, from its model; null if it is not that. {@code turn} is applied to
     * the block about its middle first: so a block lying on its side is given standing up, and drawn turned back.
     */
    @Nullable
    static Face[] faces(BakedModel model, BlockState state, Quaternionf turn) {
        List<float[][]> quads = new ArrayList<>();
        RandomSource random = RandomSource.create(42);
        for (Direction side : Direction.values()) {
            for (BakedQuad q : model.getQuads(state, side, random, ModelData.EMPTY, null)) {
                int[] v = q.getVertices();
                int stride = v.length / 4; // position, color, texture, ...
                float[][] quad = new float[4][];
                for (int i = 0; i < 4; i++) {
                    int at = i * stride;
                    Vector3f p = turn.transform(new Vector3f(Float.intBitsToFloat(v[at]), Float.intBitsToFloat(v[at + 1]), Float.intBitsToFloat(v[at + 2]))
                            .mul(16).sub(8, 8, 8)).add(8, 8, 8);
                    quad[i] = new float[]{p.x, p.y, p.z, Float.intBitsToFloat(v[at + 4]), Float.intBitsToFloat(v[at + 5])};
                }
                quads.add(quad);
            }
        }
        Face[] faces = quads.isEmpty() ? null : faces(quads);
        if (faces != null) for (Face f : faces) if (f == null) return null;
        return faces;
    }

    /** The six faces by their side of the box: down, up, north (-z), south, west (-x), east. Each corner: x, y, z, u, v. */
    private static Face[] faces(List<float[][]> quads) {
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (float[][] q : quads) {
            for (float[] c : q) {
                for (int k = 0; k < 3; k++) {
                    lo[k] = Math.min(lo[k], c[k]);
                    hi[k] = Math.max(hi[k], c[k]);
                }
            }
        }
        Face[] faces = new Face[6];
        for (float[][] q : quads) {
            for (int k = 0; k < 3; k++) {
                float at = q[0][k];
                if (Math.abs(q[1][k] - at) > 1e-3f || Math.abs(q[2][k] - at) > 1e-3f || Math.abs(q[3][k] - at) > 1e-3f) continue;
                boolean low = Math.abs(at - lo[k]) < 1e-3f;
                if (!low && Math.abs(at - hi[k]) > 1e-3f) continue; // inside the box
                faces[(k == 1 ? 0 : k == 2 ? 2 : 4) + (low ? 0 : 1)] = new Face(new Vector3f(q[0][0], q[0][1], q[0][2]), new Vector3f(q[1][0], q[1][1], q[1][2]),
                        new Vector3f(q[3][0], q[3][1], q[3][2]), q[0][3], q[0][4], q[1][3], q[1][4], q[3][3], q[3][4]);
            }
        }
        return faces;
    }

    /**
     * Draws the box {@code x0..x1, y0..y1, z0..z1} hollow, with walls {@code wall} thick and the inside's floor at
     * {@code floorY}; {@code floor} false leaves the floor out (the caller draws its own).
     * {@code world}: where a point of the box is in the world, for its light.
     */
    static void render(Face[] f, float x0, float y0, float z0, float x1, float y1, float z1, float wall, float floorY, boolean floor,
                       PoseStack.Pose pose, VertexConsumer vc, int overlay, ChestView view, Function<Vector3f, Vec3> world) {
        Face down = f[0], up = f[1], north = f[2], south = f[3], west = f[4], east = f[5];
        boolean seamW = x0 <= 0 && x1 < 16, seamE = x1 >= 16 && x0 > 0; // a double chest's half reaches the block's edge on one side
        float ix0 = seamW ? x0 : x0 + wall, ix1 = seamE ? x1 : x1 - wall, iz0 = z0 + wall, iz1 = z1 - wall, fy = floorY;
        Quad q = new Quad(vc, pose, overlay, view, world);

        // outside, as the whole box but without the top (it is open) and the seam faces (inside a double chest)
        q.face(down, false, 0, -1, 0, new float[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}});
        q.face(north, false, 0, 0, -1, new float[][]{{x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {x1, y0, z0}});
        q.face(south, false, 0, 0, 1, new float[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}});
        if (!seamW) q.face(west, false, -1, 0, 0, new float[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}});
        if (!seamE) q.face(east, false, 1, 0, 0, new float[][]{{x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {x1, y0, z1}});

        // inside: floor and walls, lit as the inside of a box
        if (floor) q.face(down, true, 0, 1, 0, new float[][]{{ix0, fy, iz0}, {ix0, fy, iz1}, {ix1, fy, iz1}, {ix1, fy, iz0}});
        q.face(north, true, 0, 0, 1, new float[][]{{ix0, fy, iz0}, {ix1, fy, iz0}, {ix1, y1, iz0}, {ix0, y1, iz0}});
        q.face(south, true, 0, 0, -1, new float[][]{{ix0, fy, iz1}, {ix0, y1, iz1}, {ix1, y1, iz1}, {ix1, fy, iz1}});
        if (!seamW) q.face(west, true, 1, 0, 0, new float[][]{{ix0, fy, iz0}, {ix0, y1, iz0}, {ix0, y1, iz1}, {ix0, fy, iz1}});
        if (!seamE) q.face(east, true, -1, 0, 0, new float[][]{{ix1, fy, iz0}, {ix1, fy, iz1}, {ix1, y1, iz1}, {ix1, y1, iz0}});

        // rim: the top of the walls
        q.face(up, false, 0, 1, 0, new float[][]{{x0, y1, z0}, {x0, y1, iz0}, {x1, y1, iz0}, {x1, y1, z0}});
        q.face(up, false, 0, 1, 0, new float[][]{{x0, y1, iz1}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, iz1}});
        if (!seamW) q.face(up, false, 0, 1, 0, new float[][]{{x0, y1, iz0}, {x0, y1, iz1}, {ix0, y1, iz1}, {ix0, y1, iz0}});
        if (!seamE) q.face(up, false, 0, 1, 0, new float[][]{{ix1, y1, iz0}, {ix1, y1, iz1}, {x1, y1, iz1}, {x1, y1, iz0}});
    }

    private record Quad(VertexConsumer vc, PoseStack.Pose pose, int overlay, ChestView view, Function<Vector3f, Vec3> world) {
        /** A quad with {@code tex}'s texture where it lies over that face (in the face's plane, or parallel to it). */
        void face(Face tex, boolean inside, float nx, float ny, float nz, float[][] corners) {
            Vector3f e1 = new Vector3f(tex.b).sub(tex.a), e2 = new Vector3f(tex.d).sub(tex.a);
            for (float[] c : corners) {
                Vector3f at = new Vector3f(c[0], c[1], c[2]), r = new Vector3f(at).sub(tex.a);
                float s = r.dot(e1) / e1.lengthSquared(), t = r.dot(e2) / e2.lengthSquared();
                vc.addVertex(pose, c[0] / 16, c[1] / 16, c[2] / 16)
                        .setColor(255, 255, 255, 255)
                        .setUv(tex.au + s * (tex.bu - tex.au) + t * (tex.du - tex.au), tex.av + s * (tex.bv - tex.av) + t * (tex.dv - tex.av))
                        .setOverlay(overlay)
                        .setLight(view.lightAt(world.apply(at), inside))
                        .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
