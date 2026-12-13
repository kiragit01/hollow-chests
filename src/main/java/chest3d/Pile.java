package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The chest's items as bodies lying in it, one per filled slot. Which slot an item is in stays the menu's business: a
 * body only follows it (appears when the slot fills, goes when it empties). With physics the bodies lie where they
 * fall: each a box the shape of its item ({@link Look}), side by side or one on another, pushed by the carried item;
 * without, each slides to its slot's cell.
 * A thrown item flies as {@link #flying} while the menu still has it carried, and is put into a slot where it lands.
 * Items a click moves without the hand are shown on their way as {@link #flights}.
 */
final class Pile {
    /** How near a wall a point of the floor can be for the smallest item to lie there. */
    static final double RADIUS = 0.05;
    /**
     * Drawn sizes, times the item size setting and their kind's own (see {@link Look#of}): a lying sprite's side, a
     * tool's or weapon's, a block's (twice its cube: block models are drawn half size).
     */
    private static final float SPRITE = 0.11f, GEAR = 0.16f, BLOCK = 0.16f;
    /** A worn armor model's size (16 of its pixels): about what it is on a player next to a sword; boots, small as they are, larger. */
    private static final float ARMOR = 0.22f, BOOTS = 0.26f, SHIELD = 0.3f;
    /** A tool lies turned about its handle (the sprite's diagonal, as the item model lays it) by this, onto its edge. */
    private static final Quaternionf GEAR_TILT = new Quaternionf().rotationAxis((float) Math.toRadians(16), -0.7071f, 0.7071f, 0);
    private static final float DIAGONAL = (float) Math.sqrt(0.5);
    private static final double GRAVITY = 14;
    /** How far under another's top a body's bottom may be and still lie on it. */
    private static final double ON = 0.004;
    private static final long EXPECT_MS = 1500, REMEMBER_MS = 1000;
    static final long FLIGHT_MS = 220;

    enum Shape { SPRITE, GEAR, BLOCK, ARMOR }

    /**
     * How an item lies in the chest and the room it takes, a box: a sprite flat, a tool or weapon larger and on its
     * edge, a block as a small block (a stack of them as a tower), armor as the model that is worn, on its back.
     * {@code size}: the scale it is drawn with. {@code hx}, {@code hz}: half the box's sides, along the body's own
     * axes. {@code half}: half the height of one piece; a body's position is the middle of its lowest piece.
     * {@code turn} (degrees about y), {@code shift}: how the drawing is turned, then moved, to be in that box.
     * {@code armor}: the armor's slot.
     */
    record Look(Shape shape, float size, double hx, double hz, double half, float turn, Vec3 shift, @Nullable EquipmentSlot armor) {
        /** The boxes of items drawn by their models, by item, at the scales they were measured for. */
        // shortcut: kept for the session, a resource reload that reshapes a model keeps the old box; clear on reload if that shows.
        private static final Map<Item, Look> MEASURED = new HashMap<>();
        private static float[] measuredScales = new float[0];

        static Look of(ItemStack s) {
            // Without physics every item lies in its slot's cell: larger than 1 they would lie in each other.
            float item = Chest3DConfig.ITEM_SCALE.get().floatValue();
            if (!Chest3DConfig.PHYSICS.get()) item = Math.min(item, 1);
            // by kind: plain items, tools and weapons, armor and shields, blocks
            float[] scales = {item, item * Chest3DConfig.TOOL_SCALE.get().floatValue(), item * Chest3DConfig.ARMOR_SCALE.get().floatValue(),
                    item * Chest3DConfig.BLOCK_SCALE.get().floatValue()};
            if (s.getItem() instanceof ArmorItem armor && ChestView.wornModel(s, armor.getEquipmentSlot()) != null) {
                // the piece in model pixels, as it lies on its back: half its width, its height, its depth
                return switch (armor.getEquipmentSlot()) {
                    case HEAD -> armor(EquipmentSlot.HEAD, ARMOR * scales[2], 5, 5, 5);
                    case CHEST -> armor(EquipmentSlot.CHEST, ARMOR * scales[2], 9, 7, 3);
                    case LEGS -> armor(EquipmentSlot.LEGS, ARMOR * scales[2], 4.5, 8.5, 2.5);
                    default -> armor(EquipmentSlot.FEET, BOOTS * scales[2], 5, 4, 3);
                };
            }
            if (!java.util.Arrays.equals(scales, measuredScales)) {
                MEASURED.clear();
                measuredScales = scales;
            }
            Look look = MEASURED.get(s.getItem());
            if (look == null) MEASURED.put(s.getItem(), look = measure(s, scales));
            return look;
        }

        private static Look armor(EquipmentSlot slot, float size, double x, double z, double y) {
            return new Look(Shape.ARMOR, size, x * size / 16, z * size / 16, y * size / 16, 0, Vec3.ZERO, slot);
        }

        /** How one piece is laid down, before the item model's own transform: a sprite on its back, a tool onto its edge. */
        static void lay(PoseStack ps, Shape shape, float size) {
            if (shape != Shape.BLOCK) {
                ps.mulPose(Axis.XP.rotationDegrees(90));
                if (shape == Shape.GEAR) ps.mulPose(GEAR_TILT);
            }
            ps.scale(size, size, size);
        }

        /** The box of an item drawn by its model: around the model's points, where the drawing puts them. */
        private static Look measure(ItemStack s, float[] scales) {
            Minecraft mc = Minecraft.getInstance();
            // the model a lying item is drawn with: a trident's and a spyglass's sprite, not what is held in the hand
            BakedModel model = mc.getItemRenderer().getItemModelShaper().getItemModel(s);
            // a shield's model stands upright: laid down like a sprite, and as large as a shield is
            boolean shield = s.getItem() instanceof ShieldItem && model.isCustomRenderer(), flat = shield || !model.isGui3d();
            Shape shape = !flat ? Shape.BLOCK : !shield && s.isDamageableItem() ? Shape.GEAR : Shape.SPRITE;
            float size = shield ? SHIELD * scales[2] : shape == Shape.GEAR ? GEAR * scales[1] : shape == Shape.SPRITE ? SPRITE * scales[0] : BLOCK * scales[3];

            PoseStack ps = new PoseStack();
            lay(ps, shape, size);
            model.getTransforms().getTransform(ItemDisplayContext.FIXED).apply(false, ps);
            ps.translate(-0.5f, -0.5f, -0.5f);
            Matrix4f m = ps.last().pose();
            List<Vector3f> points = new ArrayList<>();
            RandomSource random = RandomSource.create(42);
            Direction[] sides = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
            // A sprite's two faces are its whole square, its outline is in the sides of its pixels: those first.
            for (int pass = 0; pass < 2 && points.isEmpty(); pass++) {
                for (Direction side : sides) {
                    for (BakedQuad quad : model.getQuads(null, side, random)) {
                        if (flat && pass == 0 && quad.getDirection().getAxis() == Direction.Axis.Z) continue;
                        int[] v = quad.getVertices();
                        for (int i = 0; i < v.length; i += v.length / 4) {
                            points.add(m.transformPosition(new Vector3f(Float.intBitsToFloat(v[i]), Float.intBitsToFloat(v[i + 1]),
                                    Float.intBitsToFloat(v[i + 2]))));
                        }
                    }
                }
            }
            if (points.isEmpty()) {
                // drawn by code: a shield's plate and handle, which are about the model's corner; anything else counts as a whole block
                float[] box = shield ? new float[]{-6 / 16f, -11 / 16f, -5 / 16f, 6 / 16f, 11 / 16f, 2 / 16f} : new float[]{0, 0, 0, 1, 1, 1};
                for (int i = 0; i < 8; i++) {
                    points.add(m.transformPosition(new Vector3f(box[(i & 1) * 3], box[1 + (i >> 1 & 1) * 3], box[2 + (i >> 2) * 3])));
                }
            }
            // x, y, z, and along the floor's two diagonals (what x and z are after a turn of 45 degrees)
            float[] lo = new float[5], hi = new float[5];
            java.util.Arrays.fill(lo, Float.MAX_VALUE);
            java.util.Arrays.fill(hi, -Float.MAX_VALUE);
            for (Vector3f p : points) {
                float[] at = {p.x, p.y, p.z, (p.x + p.z) * DIAGONAL, (p.z - p.x) * DIAGONAL};
                for (int k = 0; k < 5; k++) {
                    lo[k] = Math.min(lo[k], at[k]);
                    hi[k] = Math.max(hi[k], at[k]);
                }
            }
            // the tighter of the two boxes; as tight, the diagonal one: a sword lies corner to corner in its sprite
            boolean diagonal = (hi[3] - lo[3]) * (hi[4] - lo[4]) < 1.05f * (hi[0] - lo[0]) * (hi[2] - lo[2]);
            int a = diagonal ? 3 : 0, b = diagonal ? 4 : 2;
            return new Look(shape, size, (hi[a] - lo[a]) / 2, (hi[b] - lo[b]) / 2, Math.max(0.003, (hi[1] - lo[1]) / 2), diagonal ? 45 : 0,
                    new Vec3(-(lo[a] + hi[a]) / 2, -(lo[1] + hi[1]) / 2, -(lo[b] + hi[b]) / 2), null);
        }

        /** How many of the item are drawn for a stack of {@code count}. */
        int copies(int count) {
            return switch (shape) {
                case SPRITE -> count > 48 ? 4 : count > 16 ? 3 : count > 1 ? 2 : 1;
                case BLOCK -> count > 32 ? 3 : count > 1 ? 2 : 1;
                default -> 1;
            };
        }

        /** From a body's position up to the top of what is drawn for it: the pieces lie one on another. */
        double top(int count) {
            return half * (2 * copies(count) - 1);
        }
    }

    static final class Body {
        ItemStack stack;
        Look look;
        Vec3 pos;
        Vec3 vel = Vec3.ZERO;
        /**
         * Its turn about y; head over heels about its own x axis (flat at 0, face down at 180); how fast it is turning
         * about y, degrees a second.
         */
        float yaw, tumble, spin;
        float lift;
        /** The turn of its box: in the world its x axis is (cos, -sin), its z axis (sin, cos). */
        private double cos, sin;
        /** What it rests on this step (the chest's floor or the top of a body under it), and where its bottom was before the step. */
        private double floor, wasBottom;
        /** No room beside the others: it is going up between them this step; and it has, so it stays on what it came to lie on. */
        private boolean rising, squeezed;
        /** Thrown, it has come down on something: it tumbles no more. */
        private boolean touched;

        Body(ItemStack stack, Vec3 pos, float yaw) {
            this.pos = pos;
            turn(yaw);
            setStack(stack);
            wasBottom = bottom();
        }

        void turn(float by) {
            yaw = Mth.wrapDegrees(yaw + by);
            cos = Math.cos(Math.toRadians(yaw));
            sin = Math.sin(Math.toRadians(yaw));
        }

        void setStack(ItemStack s) {
            stack = s;
            look = Look.of(s);
        }

        /** Half the box's sides; a stack of sprites lies slid apart, a little wider. */
        double hx() {
            return look.hx() + (look.shape() == Shape.SPRITE && stack.getCount() > 1 ? 0.109 * look.size() : 0);
        }

        double hz() {
            return look.hz() + (look.shape() == Shape.SPRITE && stack.getCount() > 1 ? 0.109 * look.size() : 0);
        }

        /**
         * From its position down to its lowest point: half a piece's height; more while it is not flat, on an edge, and
         * for a stack that is heading down, its other pieces under the first.
         */
        double low() {
            if (tumble % 180 == 0) return look.half();
            double a = Math.toRadians(tumble), c = Math.cos(a);
            return (c >= 0 ? look.half() : look.top(stack.getCount())) * Math.abs(c) + hz() * Math.abs(Math.sin(a));
        }

        double bottom() {
            return pos.y - low();
        }

        double top() {
            return pos.y + look.top(stack.getCount());
        }

        /** How far its box reaches from its middle along a direction of the floor. */
        private double reach(double nx, double nz) {
            return hx() * Math.abs(cos * nx - sin * nz) + hz() * Math.abs(sin * nx + cos * nz);
        }

        /** Whether the point is over (or under) its box. */
        private boolean over(Vec3 p) {
            double dx = p.x - pos.x, dz = p.z - pos.z;
            return Math.abs(dx * cos - dz * sin) <= hx() && Math.abs(dx * sin + dz * cos) <= hz();
        }
    }

    /** An item shown on its way, see {@link #moved}. {@code to} null: to the hand, wherever that goes. */
    record Flight(ItemStack stack, Look look, Vec3 from, @Nullable Vec3 to, float yaw, long start) {
        /** Where it is now: speeding up into where it goes, over a low arc. */
        Vec3 at(long now, Vec3 hand) {
            float f = Mth.clamp((now - start) / (float) FLIGHT_MS, 0, 1);
            return from.lerp(to != null ? to : hand, f * f).add(0, 0.1 * Math.sin(Math.PI * f), 0);
        }
    }

    private record Saved(Item item, Vec3 pos, float yaw, float tumble) {}

    /** Where and how an item put into a slot is to appear. */
    private record Spot(Vec3 at, float yaw, float tumble, long when) {}

    /** Where the items of chests lay when they were closed, this session (by the chest's first block). */
    // shortcut: kept by position only, so another dimension's chest at the same spot may take them; key by level too if that shows.
    private static final Map<BlockPos, Saved[]> REMEMBERED = new HashMap<>();

    final Body[] bodies;
    final List<Flight> flights = new ArrayList<>();
    @Nullable Body flying;
    private long flyingSince;
    /** The last body to go (picked up): the carried item starts where and as it lay. */
    @Nullable Body lastRemoved;
    /** Where {@link #pick}'s ray met the body it found. */
    @Nullable Vec3 pickedAt;
    /** Where an item put into a slot is to appear, and from when (it is still flying in before). */
    private final Spot[] expected;
    private final long[] arriving;
    private final long createdAt = Util.getMillis();
    private final RandomSource random = RandomSource.create();
    /** Set by {@link #step}: the thrown item as it came to rest, or that it left the chest. */
    @Nullable Body landed;
    boolean wentOut;

    Pile(int slots) {
        bodies = new Body[slots];
        expected = new Spot[slots];
        arriving = new long[slots];
    }

    void expect(int slot, Vec3 at, float yaw, float tumble) {
        expected[slot] = new Spot(at, yaw, tumble, Util.getMillis());
    }

    /** Bodies for the slots as the screen shows them now (the menu's, and what a drag in progress would put in). */
    void sync(ChestView view, ChestViewScreen screen) {
        long now = Util.getMillis();
        boolean physics = Chest3DConfig.PHYSICS.get();
        flights.removeIf(f -> now >= f.start + FLIGHT_MS);
        Saved[] saved = now - createdAt < REMEMBER_MS ? REMEMBERED.get(view.blocks[0]) : null;
        for (int i = 0; i < bodies.length; i++) {
            ItemStack s = screen.shown(view.menu.getSlot(i));
            Body b = bodies[i];
            if (s.isEmpty()) {
                if (b != null) lastRemoved = b;
                bodies[i] = null;
                continue;
            }
            if (b == null) {
                if (now < arriving[i]) continue;
                Spot spot = expected[i] != null && now - expected[i].when < EXPECT_MS ? expected[i] : null;
                expected[i] = null;
                if (saved != null && i < saved.length && saved[i] != null && saved[i].item == s.getItem()) {
                    b = new Body(s, saved[i].pos, saved[i].yaw);
                    b.tumble = saved[i].tumble;
                } else if (spot != null && physics) {
                    b = new Body(s, spot.at, spot.yaw); // put down: where it was held, turned as it was
                    b.tumble = spot.tumble;
                } else {
                    // Dropped in over its cell, each from a little higher than the last: what finds no room on the floor
                    // comes down on what lies there. Without physics square to the chest, also when put down.
                    Vec3 at = spot != null ? spot.at : view.cellCenter(i).add(0, 0.15 + 0.012 * (i % 27), 0);
                    b = new Body(s, at, physics ? random.nextFloat() * 360 : 180 - view.facing.toYRot() + (random.nextFloat() - 0.5f) * 20);
                }
                bodies[i] = b;
            } else if (b.stack.getItem() != s.getItem()) {
                b.setStack(s);
            } else {
                b.stack = s;
            }
            // face down, and now a stack: over at once (its other pieces would hang under it)
            if (b.tumble != 0 && b.tumble % 180 == 0 && b.look.copies(s.getCount()) > 1) b.tumble = 0;
        }
    }

    /**
     * A click has changed the chest's slots from {@code before}. What left a slot without the hand taking it flies
     * off: to the hand that gathers all of a kind (double click), up out of the chest (the drop key), else into the
     * player's inventory (shift-click, a number key). What came from there flies in, and lies down when it is there.
     */
    void moved(ChestView view, ClickType type, ItemStack[] before) {
        if (view.pocket == null || type != ClickType.PICKUP_ALL && type != ClickType.QUICK_MOVE && type != ClickType.SWAP && type != ClickType.THROW) return;
        long start = Util.getMillis();
        for (int i = 0; i < bodies.length; i++) {
            ItemStack was = before[i], is = view.menu.getSlot(i).getItem();
            boolean same = ItemStack.isSameItemSameComponents(was, is);
            if (same && was.getCount() == is.getCount()) continue;
            Body b = bodies[i];
            Vec3 at = b != null ? b.pos : view.pointed(i);
            float yaw = b != null ? b.yaw : random.nextFloat() * 360;
            if (!was.isEmpty() && (!same || is.getCount() < was.getCount())) {
                ItemStack gone = same ? was.copyWithCount(was.getCount() - is.getCount()) : was;
                Vec3 to = type == ClickType.PICKUP_ALL ? null : type == ClickType.THROW ? at.lerp(view.camPos, 0.5) : view.pocket;
                flights.add(new Flight(gone, Look.of(gone), at, to, yaw, start));
                start += 30; // one after another
            }
            if (!is.isEmpty() && (!same || is.getCount() > was.getCount())) {
                ItemStack come = same ? is.copyWithCount(is.getCount() - was.getCount()) : is.copy();
                flights.add(new Flight(come, Look.of(come), view.pocket, at, yaw, start));
                if (!same) {
                    bodies[i] = null;
                    expect(i, at, yaw, 0);
                    arriving[i] = start + FLIGHT_MS;
                }
                start += 30;
            }
        }
    }

    void remember(ChestView view) {
        Saved[] saved = new Saved[bodies.length];
        for (int i = 0; i < bodies.length; i++) {
            if (bodies[i] != null) saved[i] = new Saved(bodies[i].stack.getItem(), bodies[i].pos, bodies[i].yaw, bodies[i].tumble);
        }
        REMEMBERED.put(view.blocks[0], saved);
    }

    /** Thrown from the hand, turned as it was held; it turns as it flies, faster the harder the throw. */
    void throwItem(ItemStack stack, Vec3 from, Vec3 velocity, float yaw, float tumble) {
        flying = new Body(stack.copy(), from, yaw);
        flying.vel = velocity;
        flying.tumble = tumble;
        flying.spin = (random.nextBoolean() ? 1 : -1) * (float) Math.min(540, 90 + 150 * velocity.horizontalDistance());
        flyingSince = Util.getMillis();
        landed = null;
        wentOut = false;
    }

    /** The slot whose body's box the ray (unit direction) meets first, or -1; {@link #pickedAt} is where it meets it. */
    int pick(Vec3 origin, Vec3 dir) {
        int best = -1;
        double bestT = Double.MAX_VALUE;
        for (int i = 0; i < bodies.length; i++) {
            Body b = bodies[i];
            if (b == null) continue;
            // The ray in the box's own frame, from the box's middle; the box a little larger: thin things are hard to
            // hit. And from where it lies up to where it is lifted when pointed at: lifted, it is still under the mouse
            // that found it (at its edge it would drop, be found, rise and drop again).
            double up = b.look.top(b.stack.getCount()), half = b.look.half();
            double ox = origin.x - b.pos.x, oy = origin.y - (b.pos.y + (up - half + b.lift) / 2), oz = origin.z - b.pos.z;
            double[] o = {ox * b.cos - oz * b.sin, oy, ox * b.sin + oz * b.cos};
            double[] d = {dir.x * b.cos - dir.z * b.sin, dir.y, dir.x * b.sin + dir.z * b.cos};
            double[] r = {b.hx() * 1.1 + 0.005, (up + half + b.lift) / 2 + 0.005, b.hz() * 1.1 + 0.005};
            double near = 0, far = Double.MAX_VALUE;
            for (int k = 0; k < 3 && near <= far; k++) {
                if (Math.abs(d[k]) < 1e-9) {
                    if (Math.abs(o[k]) > r[k]) far = -1;
                    continue;
                }
                double t1 = (-r[k] - o[k]) / d[k], t2 = (r[k] - o[k]) / d[k];
                near = Math.max(near, Math.min(t1, t2));
                far = Math.min(far, Math.max(t1, t2));
            }
            if (near <= far && near < bestT) {
                bestT = near;
                best = i;
            }
        }
        pickedAt = best < 0 ? null : origin.add(dir.scale(bestT));
        return best;
    }

    /** The empty slot whose cell is nearest {@code p}, or -1 when the chest is full. */
    int nearestEmpty(ChestView view, Vec3 p) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < bodies.length; i++) {
            if (bodies[i] != null || !view.menu.getSlot(i).getItem().isEmpty()) continue;
            Vec3 c = view.cellCenter(i);
            double d = (c.x - p.x) * (c.x - p.x) + (c.z - p.z) * (c.z - p.z);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * How two bodies' boxes overlap seen from above: the shortest move (x, z) that takes {@code b} out of {@code a},
     * or null when they are apart.
     */
    @Nullable
    static double[] overlap(Body a, Body b) {
        double dx = b.pos.x - a.pos.x, dz = b.pos.z - a.pos.z, far = a.hx() + a.hz() + b.hx() + b.hz();
        if (Math.abs(dx) > far || Math.abs(dz) > far) return null;
        double least = Double.MAX_VALUE, outX = 0, outZ = 0;
        for (int k = 0; k < 4; k++) { // along the sides of both: apart along any one of them, apart
            Body of = k < 2 ? a : b;
            double nx = k % 2 == 0 ? of.cos : of.sin, nz = k % 2 == 0 ? -of.sin : of.cos;
            double d = dx * nx + dz * nz, depth = a.reach(nx, nz) + b.reach(nx, nz) - Math.abs(d);
            if (depth <= 0) return null;
            if (depth < least) {
                least = depth;
                outX = (d < 0 ? -nx : nx) * depth;
                outZ = (d < 0 ? -nz : nz) * depth;
            }
        }
        return new double[]{outX, outZ};
    }

    /**
     * Moves everything on by {@code dt} seconds. {@code pusher}: the carried item, pushing what it touches (not the
     * hovered slot's body), null when it pushes nothing.
     */
    void step(ChestView view, float dt, boolean physics, @Nullable Body pusher, Vec3 pusherVel, int hovered) {
        AABB in = view.interior();
        double roof = view.side ? in.maxY : Double.MAX_VALUE; // a box open at its front has an upper wall
        int n = Math.max(1, Mth.ceil(dt * 120));
        float h = dt / n;
        for (int s = 0; s < n; s++) {
            for (int i = 0; i < bodies.length; i++) {
                Body b = bodies[i];
                if (b == null) continue;
                b.floor = in.minY;
                b.wasBottom = b.bottom();
                if (physics) {
                    b.vel = b.vel.add(0, -GRAVITY * h, 0);
                    b.pos = b.pos.add(b.vel.scale(h));
                    if (b.spin != 0) b.turn(b.spin * h);
                } else {
                    settle(b, view.cellCenter(i), h, in);
                }
            }
            if (physics) {
                for (int pass = 0; pass < 3; pass++) { // a crowd takes more than one pass to make room
                    collide(h, pass == 2);
                    for (Body b : bodies) if (b != null) walls(b, in, Direction.UP);
                }
                if (pusher != null) push(pusher, pusherVel, hovered);
                for (Body b : bodies) {
                    if (b == null) continue;
                    if (b.rising) { // a block a second, in place of this step's fall
                        b.pos = new Vec3(b.pos.x, b.wasBottom + b.low() + h, b.pos.z);
                        b.vel = new Vec3(b.vel.x, 0, b.vel.z);
                        b.rising = false;
                    }
                    rest(b, h, in, Direction.UP);
                    // Under the upper wall: a heap with no room left there stays in itself, not in the wall.
                    if (b.top() > roof) {
                        b.pos = new Vec3(b.pos.x, Math.max(b.floor + b.low(), b.pos.y - (b.top() - roof)), b.pos.z);
                        b.vel = new Vec3(b.vel.x, Math.min(0, b.vel.y), b.vel.z);
                    }
                }
            }
            if (flying != null) fly(h, in, view.open());
        }
    }

    /** Down onto what it rests on, which slows it and lays it flat; and in from the walls, see {@link #walls}. */
    private static void rest(Body b, float h, AABB in, Direction open) {
        double rest = b.floor + b.low(), y = b.pos.y, vx = b.vel.x, vy = b.vel.y, vz = b.vel.z;
        if (y <= rest) {
            y = rest;
            vy = vy < -0.6 ? -vy * 0.25 : 0;
            double f = Math.exp(-9 * h); // sliding friction
            vx *= f;
            vz *= f;
            b.spin = Math.abs(b.spin) < 3 ? 0 : b.spin * (float) f;
            b.touched = true;
            // Over onto the nearer face; a stack onto its bottom only: its other pieces lie on the first. As the edge
            // it stands on comes in, it is left in the air a little, and falls: it goes over no faster than that.
            float flat = b.look.copies(b.stack.getCount()) > 1 ? 360 : 180, to = Math.round(b.tumble / flat) * flat;
            b.tumble = Math.abs(b.tumble - to) < 0.5f ? to : to + (b.tumble - to) * (float) Math.exp(-20 * h);
        }
        b.pos = new Vec3(b.pos.x, y, b.pos.z);
        b.vel = vx * vx + vy * vy + vz * vz < 1e-4 ? Vec3.ZERO : new Vec3(vx, vy, vz);
        walls(b, in, open);
    }

    /**
     * The whole box inside the walls. {@code open}: the side without one. What lies in a box open at its front is kept
     * in it there too (up is given): only a thrown item leaves that way.
     */
    private static void walls(Body b, AABB in, Direction open) {
        double x = b.pos.x, z = b.pos.z, vx = b.vel.x, vz = b.vel.z;
        double rx = Math.min(b.reach(1, 0), in.getXsize() / 2), rz = Math.min(b.reach(0, 1), in.getZsize() / 2);
        if (x < in.minX + rx && open != Direction.WEST) { x = in.minX + rx; vx = Math.abs(vx) * 0.35; }
        if (x > in.maxX - rx && open != Direction.EAST) { x = in.maxX - rx; vx = -Math.abs(vx) * 0.35; }
        if (z < in.minZ + rz && open != Direction.NORTH) { z = in.minZ + rz; vz = Math.abs(vz) * 0.35; }
        if (z > in.maxZ - rz && open != Direction.SOUTH) { z = in.maxZ - rz; vz = -Math.abs(vz) * 0.35; }
        b.pos = new Vec3(x, b.pos.y, z);
        b.vel = new Vec3(vx, b.vel.y, vz);
    }

    /** Without physics: slides to its cell, falls to the floor. */
    private static void settle(Body b, Vec3 cell, float h, AABB in) {
        double k = 1 - Math.exp(-12 * h), rest = in.minY + b.look.half();
        double vy = b.vel.y - GRAVITY * h, y = b.pos.y + vy * h;
        if (y < rest) {
            y = rest;
            vy = 0;
        }
        b.pos = new Vec3(Mth.lerp(k, b.pos.x, cell.x), y, Mth.lerp(k, b.pos.z, cell.z));
        b.vel = new Vec3(0, vy, 0);
        b.tumble = 0;
    }

    /**
     * Bodies keep out of each other. One that was over another lies on it: held up by it, and sliding off it the short
     * way unless the middle of one is over the other. Side by side they are pushed apart, trading the speed along the
     * push; where that makes no room ({@code last}: the passes before have not parted them), one is squeezed out
     * upward, to lie on the other.
     */
    private void collide(float h, boolean last) {
        for (int i = 0; i < bodies.length; i++) {
            Body a = bodies[i];
            if (a == null) continue;
            for (int j = i + 1; j < bodies.length; j++) {
                Body b = bodies[j];
                double[] out = b == null ? null : overlap(a, b);
                if (out == null) continue;
                Body lo = a.wasBottom <= b.wasBottom ? a : b, hi = lo == a ? b : a;
                double depth = Math.hypot(out[0], out[1]), nx = out[0] / depth, nz = out[1] / depth;
                if (hi.wasBottom >= lo.top() - ON) {
                    hi.floor = Math.max(hi.floor, lo.top());
                    if (!hi.squeezed && hi.bottom() <= lo.top() + 0.01 && !lo.over(hi.pos) && !hi.over(lo.pos)) {
                        double move = Math.min(depth, 0.25 * h) * (hi == b ? 1 : -1);
                        hi.pos = hi.pos.add(nx * move, 0, nz * move);
                    }
                    continue;
                }
                if (last && depth > 0.008) hi.rising = hi.squeezed = true;
                a.pos = a.pos.add(-out[0] / 2, 0, -out[1] / 2);
                b.pos = b.pos.add(out[0] / 2, 0, out[1] / 2);
                double rel = (b.vel.x - a.vel.x) * nx + (b.vel.z - a.vel.z) * nz;
                if (rel < 0) {
                    double imp = -1.2 * rel / 2;
                    a.vel = a.vel.add(-nx * imp, 0, -nz * imp);
                    b.vel = b.vel.add(nx * imp, 0, nz * imp);
                }
            }
        }
    }

    private void push(Body pusher, Vec3 pusherVel, int hovered) {
        for (int i = 0; i < bodies.length; i++) {
            Body b = bodies[i];
            if (b == null || i == hovered || Math.abs(pusher.pos.y - b.pos.y) > 0.07) continue;
            double[] out = overlap(pusher, b);
            if (out == null) continue;
            double depth = Math.hypot(out[0], out[1]), nx = out[0] / depth, nz = out[1] / depth;
            b.pos = b.pos.add(out[0], 0, out[1]);
            double along = b.vel.x * nx + b.vel.z * nz, wanted = pusherVel.x * nx + pusherVel.z * nz + 0.15;
            if (along < wanted) b.vel = b.vel.add(nx * (wanted - along), 0, nz * (wanted - along));
            // pushed off its middle it turns: by how far the pusher's middle is beside the line of the push through its own
            double size = b.hx() + b.hz(), lever = Mth.clamp((pusher.pos.z - b.pos.z) * nx - (pusher.pos.x - b.pos.x) * nz, -size / 2, size / 2);
            float turn = (float) Mth.clamp(Math.toDegrees(lever * Math.max(0, wanted) / (size * size)), -360, 360);
            if (Math.abs(turn) > Math.abs(b.spin)) b.spin = turn;
        }
    }

    /**
     * The thrown item: bounces in the box below the rim, falls out past it, lands on the floor or on what lies there.
     * In a box open at its front ({@code open}) it bounces under the upper wall too, and leaves through the front only;
     * thrown at the box from outside, it comes in there or not at all.
     */
    private void fly(float h, AABB in, Direction open) {
        Body f = flying;
        Vec3 was = f.pos;
        boolean wasInside = inside(f.pos, in) && f.pos.y < in.maxY;
        f.wasBottom = f.bottom();
        f.vel = f.vel.add(0, -GRAVITY * h, 0);
        f.pos = f.pos.add(f.vel.scale(h));
        f.turn(f.spin * h);
        if (!f.touched) f.tumble += h * 540; // head over heels until it comes down on something, see rest
        f.floor = in.minY;
        for (Body b : bodies) {
            if (b != null && f.wasBottom >= b.top() - ON && overlap(b, f) != null) f.floor = Math.max(f.floor, b.top());
        }
        boolean over = inside(f.pos, in), far = f.pos.distanceTo(in.getCenter()) > 2.5, out;
        if (open == Direction.UP) {
            out = !wasInside && !(over && f.pos.y < in.maxY) && (f.pos.y < in.maxY - 0.05 || far);
            if (wasInside || (over && f.pos.y < in.maxY)) rest(f, h, in, open);
        } else if (wasInside) {
            out = false;
            if (f.pos.y > in.maxY - f.low()) {
                f.pos = new Vec3(f.pos.x, in.maxY - f.low(), f.pos.z);
                f.vel = new Vec3(f.vel.x, -Math.abs(f.vel.y) * 0.35, f.vel.z);
            }
            rest(f, h, in, open); // past the open side it is outside from the next step on
        } else {
            boolean cameIn = over && f.pos.y < in.maxY && f.pos.y >= in.minY, fromFront = switch (open) {
                case EAST -> was.x > in.maxX;
                case WEST -> was.x < in.minX;
                case SOUTH -> was.z > in.maxZ;
                default -> was.z < in.minZ;
            };
            out = (cameIn && !fromFront) || f.pos.y < in.minY || far;
        }
        if (out) {
            wentOut = true;
            flying = null;
            return;
        }
        boolean resting = f.pos.y <= f.floor + f.low() + 1e-3 && f.vel.lengthSqr() < 0.004;
        if (resting || Util.getMillis() - flyingSince > 2500) {
            landed = f;
            flying = null;
        }
    }

    private static boolean inside(Vec3 p, AABB in) {
        return p.x >= in.minX && p.x <= in.maxX && p.z >= in.minZ && p.z <= in.maxZ;
    }
}
