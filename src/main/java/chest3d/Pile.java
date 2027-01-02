package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The chest's items as bodies lying in it, one per filled slot. Which slot an item is in stays the menu's business: a
 * body only follows it (appears when the slot fills, goes when it empties). With physics the bodies are rigid bodies
 * ({@link Rigid}) in the box: each the shape of its item ({@link Look}), lying on and against each other and the walls
 * as they come to; without, each slides to its slot's cell.
 * The carried item is a body too, {@link #held}: pulled to where the hand has it, pushing what is in its way. Put
 * down, it is the slot's body from then on, where and as it was held. Thrown, it flies as {@link #flying} while the
 * menu still has it carried, and is put into a slot where it lands.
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
    private static final float DIAGONAL = (float) Math.sqrt(0.5);
    private static final long EXPECT_MS = 1500, REMEMBER_MS = 1000, ANSWER_MS = 1000;
    static final long FLIGHT_MS = 220;
    /** The carried item is slippery: pulled out from under others, it leaves them where they are. */
    private static final double HELD_GRIP = 0.25;
    /** The walls' and the floor's thickness for the bodies: whatever a crowd presses into them comes back out on the inside. */
    private static final double WALL = 2;

    enum Shape { SPRITE, GEAR, BLOCK, ARMOR }

    /**
     * How an item lies in the chest and the room it takes: a sprite flat, a tool or weapon larger, a block as a small
     * block (a stack of them as a tower), armor as the model that is worn, on its back.
     * {@code size}: the scale it is drawn with. {@code hx}, {@code hz}: half the sides of the box around it, along
     * the body's own axes. {@code half}: half the height of one piece; a body's position is the middle of its lowest
     * piece. {@code turn} (degrees about y), {@code shift}: how the drawing is turned, then moved, to be in that box.
     * {@code armor}: the armor's slot. {@code parts}: a tool's or weapon's own boxes, by its sprite's pixels, in
     * place of the one box (null: the one box).
     */
    record Look(Shape shape, float size, double hx, double hz, double half, float turn, Vec3 shift, @Nullable EquipmentSlot armor,
                @Nullable List<Rigid.Box> parts) {
        /** The boxes of items drawn by their models, by item, at the scales they were measured for. */
        // shortcut: kept for the session, a resource reload that reshapes a model keeps the old box; clear on reload if that shows.
        private static final Map<Item, Look> MEASURED = new HashMap<>();
        private static float[] measuredScales = new float[0];

        static Look of(ItemStack s) {
            // Without physics every item lies in its slot's cell: larger than 1 they would lie in each other.
            float item = Chest3DConfig.ITEM_SCALE.get().floatValue() * (ChestView.current == null ? 1 : ChestView.current.crowding());
            if (!Chest3DConfig.PHYSICS.get()) item = Math.min(item, 1);
            // by kind: plain items, tools and weapons, armor and shields, blocks
            float[] scales = {item, item * Chest3DConfig.TOOL_SCALE.get().floatValue(), item * Chest3DConfig.ARMOR_SCALE.get().floatValue(),
                    item * Chest3DConfig.BLOCK_SCALE.get().floatValue()};
            EquipmentSlot worn = Armor.slot(s);
            if (worn != null) {
                // the piece in model pixels, as it lies on its back: half its width, its height, its depth
                return switch (worn) {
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
            return new Look(Shape.ARMOR, size, x * size / 16, z * size / 16, y * size / 16, 0, Vec3.ZERO, slot, null);
        }

        /** How one piece is laid down, before the item model's own transform: a sprite on its back. */
        static void lay(PoseStack ps, Shape shape, float size) {
            if (shape != Shape.BLOCK) ps.mulPose(Axis.XP.rotationDegrees(90));
            ps.scale(size, size, size);
        }

        /** The box of an item drawn by its model: around the model's points, where the drawing puts them. */
        private static Look measure(ItemStack s, float[] scales) {
            ItemModel model = Mc.model(s);
            // a shield's model stands upright: laid down like a sprite, and as large as a shield is
            boolean shield = s.getItem() instanceof ShieldItem && model.byCode(), flat = shield || !model.solid();
            Shape shape = !flat ? Shape.BLOCK : !shield && s.isDamageableItem() ? Shape.GEAR : Shape.SPRITE;
            float size = shield ? SHIELD * scales[2] : shape == Shape.GEAR ? GEAR * scales[1] : shape == Shape.SPRITE ? SPRITE * scales[0] : BLOCK * scales[3];

            PoseStack ps = new PoseStack();
            lay(ps, shape, size);
            model.pose().accept(ps);
            Matrix4f m = ps.last().pose();
            List<Vector3f> points = new ArrayList<>();
            // A sprite's two faces are its whole square, its outline is in the sides of its pixels: those first.
            for (int pass = 0; pass < 2 && points.isEmpty(); pass++) {
                for (ItemModel.Face face : model.faces()) {
                    if (flat && pass == 0 && face.side().getAxis() == Direction.Axis.Z) continue;
                    for (Vector3f corner : face.corners()) points.add(m.transformPosition(new Vector3f(corner)));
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
            float turn = diagonal ? 45 : 0;
            Vec3 shift = new Vec3(-(lo[a] + hi[a]) / 2, -(lo[1] + hi[1]) / 2, -(lo[b] + hi[b]) / 2);
            return new Look(shape, size, (hi[a] - lo[a]) / 2, (hi[b] - lo[b]) / 2, Math.max(0.003, (hi[1] - lo[1]) / 2), turn, shift, null,
                    shape == Shape.GEAR ? parts(model, new Matrix4f().translate((float) shift.x, (float) shift.y, (float) shift.z)
                            .rotateY((float) Math.toRadians(turn)).mul(m)) : null);
        }

        /**
         * A tool's or weapon's boxes, in the frame the item is drawn in ({@code m}: from its model's): its sprite's
         * pixels covered by a few boxes, see {@link #cover}. Null when its model is no plain sprite: the one box then.
         */
        @Nullable
        private static List<Rigid.Box> parts(ItemModel model, Matrix4f m) {
            boolean[][] mask = null;
            for (ItemModel.Face face : model.faces()) {
                if (face.side() != Direction.SOUTH || face.outer()) continue; // a sprite's face, one per layer
                SpriteContents c = face.sprite();
                if (mask == null) mask = new boolean[16][16];
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        if (!c.isTransparent(0, (2 * x + 1) * c.width() / 32, (31 - 2 * y) * c.height() / 32)) mask[x][y] = true;
                    }
                }
            }
            if (mask == null) return null;
            List<Rigid.Box> boxes = new ArrayList<>();
            for (double[] r : cover(mask)) {
                Vector3f c = m.transformPosition(new Vector3f((float) r[0] / 16, (float) r[1] / 16, 0.5f));
                Vector3f u = m.transformDirection(new Vector3f((float) r[2], (float) r[3], 0)), v = m.transformDirection(new Vector3f((float) -r[3], (float) r[2], 0)),
                        w = m.transformDirection(new Vector3f(0, 0, 1));
                double lu = u.length(), lv = v.length(), lw = w.length();
                boxes.add(new Rigid.Box(new Vector3d(c), new Matrix3d(u.x / lu, u.y / lu, u.z / lu, v.x / lv, v.y / lv, v.z / lv, w.x / lw, w.y / lw, w.z / lw),
                        new Vector3d(r[4] / 16 * lu, r[5] / 16 * lv, lw / 32)));
            }
            return boxes.isEmpty() ? null : boxes;
        }

        /**
         * Up to three rectangles that cover a sprite's pixels ({@code mask[x][y]}, y up), each along the square's
         * sides or along its diagonals: the one that takes in the most pixels still to cover, less the empty ones in
         * it, then the next. Each: its middle x, y; its first side's direction x, y; half its sides, along that and
         * across. In pixels.
         */
        static List<double[]> cover(boolean[][] mask) {
            int total = 0;
            for (boolean[] column : mask) for (boolean pixel : column) if (pixel) total++;
            boolean[][] done = new boolean[16][16];
            List<double[]> out = new ArrayList<>();
            for (int n = 0; n < 3; n++) {
                int best = 0;
                int[] rect = null;
                for (int d = 0; d < 2; d++) { // along the sides: by x, y; along the diagonals: by x + y, y - x
                    int size = d == 0 ? 16 : 31;
                    int[][] sum = new int[size + 1][size + 1];
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) sum[(d == 0 ? x : x + y) + 1][(d == 0 ? y : y - x + 15) + 1] = !mask[x][y] ? -1 : done[x][y] ? 0 : 1;
                    }
                    for (int i = 1; i <= size; i++) for (int j = 1; j <= size; j++) sum[i][j] += sum[i - 1][j] + sum[i][j - 1] - sum[i - 1][j - 1];
                    for (int a0 = 0; a0 < size; a0++) {
                        for (int a1 = a0; a1 < size; a1++) {
                            for (int b0 = 0; b0 < size; b0++) {
                                for (int b1 = b0; b1 < size; b1++) {
                                    int gain = sum[a1 + 1][b1 + 1] - sum[a0][b1 + 1] - sum[a1 + 1][b0] + sum[a0][b0];
                                    if (gain > best) {
                                        best = gain;
                                        rect = new int[]{d, a0, a1, b0, b1};
                                    }
                                }
                            }
                        }
                    }
                }
                if (rect == null || n > 0 && best < Math.max(3, total / 10)) break; // what is left is not worth a box
                boolean diagonal = rect[0] == 1;
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        int a = diagonal ? x + y : x, b = diagonal ? y - x + 15 : y;
                        if (a >= rect[1] && a <= rect[2] && b >= rect[3] && b <= rect[4]) done[x][y] = true;
                    }
                }
                if (diagonal) {
                    // a pixel's middle along a diagonal, and half a pixel around it (its corners reach further, its sides less)
                    double s0 = (rect[1] + 1) * DIAGONAL - 0.5, s1 = (rect[2] + 1) * DIAGONAL + 0.5, t0 = (rect[3] - 15) * DIAGONAL - 0.5,
                            t1 = (rect[4] - 15) * DIAGONAL + 0.5, s = (s0 + s1) / 2, t = (t0 + t1) / 2;
                    out.add(new double[]{(s - t) * DIAGONAL, (s + t) * DIAGONAL, DIAGONAL, DIAGONAL, (s1 - s0) / 2, (t1 - t0) / 2});
                } else {
                    out.add(new double[]{(rect[1] + rect[2] + 1) / 2.0, (rect[3] + rect[4] + 1) / 2.0, 1, 0, (rect[2] - rect[1] + 1) / 2.0, (rect[4] - rect[3] + 1) / 2.0});
                }
            }
            return out;
        }

        /** Self-check of {@link #cover}: a sword's pixels are a long box corner to corner, and a short one across it for its guard. */
        static void selfCheck() {
            boolean[][] sword = new boolean[16][16];
            for (int i = 1; i < 15; i++) sword[i][i] = sword[i + 1][i] = true;
            for (int i = 0; i < 5; i++) sword[3 + i][8 - i] = sword[4 + i][8 - i] = true;
            List<double[]> boxes = cover(sword);
            if (boxes.size() != 2 || boxes.get(0)[4] < 9 || boxes.get(0)[5] > 1.5 || boxes.get(1)[5] < 2 || boxes.get(1)[4] > 1.5) {
                throw new IllegalStateException("a sword's boxes: " + boxes.stream().map(java.util.Arrays::toString).toList());
            }
        }

        /** The same at another drawn size: as another player has it, with sizes set otherwise. */
        Look sized(float to) {
            double k = to / size;
            return k == 1 ? this : new Look(shape, to, hx * k, hz * k, half * k, turn, shift.scale(k), armor, null);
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
        /** The stack's item: the stack itself is the slot's, and empty once it is taken out. */
        Item item;
        Look look;
        /** Its body among the others: about its middle of mass, which {@link #pos} is not. */
        Rigid.Body rigid;
        /** The middle of its lowest piece. */
        Vec3 pos;
        /** Drawn this much higher: pointed at. */
        float lift;
        /** When it was last heard to knock against something. */
        long knockedAt;
        private int copies;

        Body(ItemStack stack, Vec3 pos, Quaterniond rot) {
            this.stack = stack;
            item = stack.getItem();
            look = Look.of(stack);
            copies = look.copies(stack.getCount());
            build(pos, rot);
        }

        /** Its boxes: a tool's own, else one around what is drawn (a stack's pieces lie one on another, sprites slid apart). */
        private void build(Vec3 at, Quaterniond rot) {
            List<Rigid.Box> boxes = new ArrayList<>();
            if (look.parts() != null) {
                for (Rigid.Box p : look.parts()) boxes.add(new Rigid.Box(p.c, p.r, p.h));
            } else {
                double top = look.top(stack.getCount());
                boxes.add(new Rigid.Box(0, (top - look.half()) / 2, 0, hx(), (top + look.half()) / 2, hz()));
            }
            Rigid.Body was = rigid;
            // shortcut: every item weighs the same, so a feather pushes an anvil; weigh by size if that shows.
            rigid = new Rigid.Body(boxes, 1);
            rigid.rot.set(rot);
            if (was != null) {
                rigid.vel.set(was.vel);
                rigid.spin.set(was.spin);
                rigid.goal = was.goal;
                rigid.goalRot.set(was.goalRot);
                rigid.ghost = was.ghost;
                rigid.kept = was.kept;
                rigid.friction = was.friction;
                rigid.passing = was.passing;
                rigid.ignore = was.ignore;
            }
            moveTo(at);
        }

        /** Another stack in its place. True: its boxes are others now (another item, more or fewer pieces drawn). */
        boolean setStack(ItemStack s) {
            Look was = look;
            int n = copies;
            stack = s;
            item = s.getItem();
            look = Look.of(s);
            copies = look.copies(s.getCount());
            if (look.equals(was) && copies == n) return false;
            build(pos, rigid.rot);
            return true;
        }

        void moveTo(Vec3 at) {
            Vector3d c = rigid.rot.transform(new Vector3d(rigid.com));
            rigid.pos.set(at.x + c.x, at.y + c.y, at.z + c.z);
            rigid.place();
            pos = at;
        }

        /** After the bodies have moved. */
        void update() {
            Vector3d c = rigid.rot.transform(new Vector3d(rigid.com));
            pos = new Vec3(rigid.pos.x - c.x, rigid.pos.y - c.y, rigid.pos.z - c.z);
        }

        /** Half the sides of the box around it; a stack of sprites lies slid apart, a little wider. */
        double hx() {
            return look.hx() + (look.shape() == Shape.SPRITE && stack.getCount() > 1 ? 0.109 * look.size() : 0);
        }

        double hz() {
            return look.hz() + (look.shape() == Shape.SPRITE && stack.getCount() > 1 ? 0.109 * look.size() : 0);
        }

        /** How far from its position it reaches along a direction, when it is turned as the hand wants it. */
        double reach(double nx, double ny, double nz) {
            return reach(rigid.goalRot, nx, ny, nz);
        }

        /** The same, when it is turned as {@code q}. */
        private double reach(Quaterniond q, double nx, double ny, double nz) {
            Vector3d c = q.transform(new Vector3d(rigid.com));
            return rigid.extent(q, nx, ny, nz) + c.x * nx + c.y * ny + c.z * nz;
        }

        /** Where it is to be for it to lie between the walls as it is turned, and not under the floor: in the middle, where there is no room for it. */
        private Vec3 within(AABB in) {
            Quaterniond q = rigid.rot;
            return new Vec3(ChestView.between(pos.x, in.minX + reach(q, -1, 0, 0), in.maxX - reach(q, 1, 0, 0)), Math.max(pos.y, in.minY + reach(q, 0, -1, 0)),
                    ChestView.between(pos.z, in.minZ + reach(q, 0, 0, -1), in.maxZ - reach(q, 0, 0, 1)));
        }

        /** Its lowest and its highest point, as it lies. */
        double bottom() {
            return rigid.low();
        }

        double top() {
            return rigid.high();
        }

        /** Its turn about y, degrees: which way its own x axis points along the floor. */
        float yaw() {
            Vector3d x = rigid.rot.transform(new Vector3d(1, 0, 0));
            return (float) Math.toDegrees(Math.atan2(-x.z, x.x));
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


    /** Where and how an item put into a slot is to appear: at a place turned by {@code yaw}, or as {@code from} (its body itself, or one like it). */
    private record Spot(Vec3 at, float yaw, @Nullable Body from, long when) {}

    /**
     * Where the items of chests lay when they were closed, by world, dimension and block (see {@link Layouts#join}); the last
     * closed last. Kept in a file in the game's folder: read at the first chest opened, written at every one closed.
     */
    private static final Map<String, Layouts.Saved[]> REMEMBERED = new LinkedHashMap<>();
    /** The same of shulker boxes: they are taken elsewhere. */
    private static Boxes boxes = new Boxes();
    private static final int REMEMBERED_MOST = 2000;
    private static boolean loaded;

    final Body[] bodies;
    final Rigid world = new Rigid();
    final List<Flight> flights = new ArrayList<>();
    /** The carried item's body; {@link #parked}: not in the chest's view now (the item is the cursor's sprite, over the inventory panel). */
    @Nullable Body held;
    boolean parked;
    @Nullable Body flying;
    private long flyingSince;
    /** How long the thrown item has lain still; and whether it has been in the box (one open at its front). */
    private float flyingCalm;
    private boolean cameIn;
    /** Where {@link #pick}'s ray met the body it found. */
    @Nullable Vec3 pickedAt;
    /** Where an item put into a slot is to appear, and from when (it is still flying in before). */
    private final Spot[] expected;
    private final long[] arriving;
    /** When the chest was opened; once the server has answered, when it did. */
    private long createdAt = Util.getMillis();
    /** The server was asked how the items lie here; it has answered, or there is nothing to wait for. Nothing lies there before. */
    boolean asked, answered;
    /** As the one who last had the chest open left it, by the server; null: it knows nothing. */
    private Layouts.Saved[] shared;
    /** As it is remembered here ({@link #left}); null: not looked up yet. */
    private Layouts.Saved[] left;
    /** The chest holds just what it held when it was closed (null: not looked at yet, nothing lies there). */
    @Nullable Boolean asLeft;
    /** By the chest's place: opened afresh, a chest's items fall in the same way every time. */
    private final RandomSource random;
    /** Set by {@link #step}: the thrown item as it came to rest, or that it left the chest. */
    @Nullable Body landed;
    boolean wentOut;

    Pile(int slots, long seed) {
        random = RandomSource.create(seed);
        bodies = new Body[slots];
        expected = new Spot[slots];
        arriving = new long[slots];
    }

    void expect(int slot, Vec3 at, float yaw) {
        expected[slot] = new Spot(at, yaw, null, Util.getMillis());
    }

    /** The slot's item is to be this body (the held one, the thrown one), where and as it is. */
    void expect(int slot, Body from) {
        expected[slot] = new Spot(from.pos, from.yaw(), from, Util.getMillis());
    }

    /** What one last left in the single chest at {@code first}, as remembered here; null: nothing. */
    static Layouts.Saved[] remembered(BlockPos first) {
        return REMEMBERED.get(key(first));
    }

    /** The world and the dimension the player is in. */
    private static String here() {
        Minecraft mc = Minecraft.getInstance();
        // a world of one's own by its folder, a server by its address
        String world = mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString()
                : mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "";
        return world + " " + Rummage.dimension(mc.level);
    }

    private static String key(BlockPos block) {
        return here() + " " + block.toShortString();
    }

    /** How the items lay when this storage was last shut, by slot; null: a shulker box whose items the server has not told of yet, that is known by them. */
    private Layouts.Saved[] left(ChestView view) {
        if (left != null) return left;
        if (view.storage == ChestView.Storage.SHULKER) {
            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < bodies.length; i++) items.add(view.menu.getSlot(i).getItem());
            if (items.stream().allMatch(ItemStack::isEmpty)) return null;
            left = open(view, items);
        }
        return left != null ? left : (left = Layouts.join(view.blocks, view.perBlock, block -> REMEMBERED.get(key(block))));
    }

    /** As {@link Boxes#open}, in the world's coordinates. */
    private static Layouts.Saved[] open(ChestView view, List<ItemStack> items) {
        String here = here();
        return moved(boxes.open(here, view.blocks[0], view.facing, items, (dimension, pos) -> dimension.equals(here) ? Rummage.boxAt(Minecraft.getInstance().level, pos) : null),
                Vec3.atLowerCornerOf(view.blocks[0]));
    }

    private static Layouts.Saved[] moved(Layouts.Saved[] saved, Vec3 by) {
        if (saved == null) return null;
        Layouts.Saved[] there = new Layouts.Saved[saved.length];
        for (int i = 0; i < saved.length; i++) if (saved[i] != null) there[i] = new Layouts.Saved(saved[i].item(), saved[i].size(), saved[i].pos().add(by), saved[i].rot(), saved[i].still());
        return there;
    }

    static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve(Chest3D.MODID + "-layouts.dat");
    }

    /** For the demo: as after the game's restart, what is remembered is what the file has. */
    static void forget() {
        REMEMBERED.clear();
        boxes = new Boxes();
        loaded = false;
    }

    private static void load() {
        loaded = true;
        try {
            CompoundTag root = Mc.read(file());
            for (String key : Stacks.keys(root)) {
                if (!key.equals(Layouts.BOXES)) REMEMBERED.put(key, Layouts.readChest(root.getCompound(key)));
            }
            boxes.read(root.getList("boxes", Tag.TAG_COMPOUND));
        } catch (IOException | RuntimeException e) {
            // no file yet, or not one of ours: chests start afresh
        }
    }

    /** Writes what is remembered; the file itself off the game's thread. */
    private static void save() {
        CompoundTag root = new CompoundTag();
        REMEMBERED.forEach((key, saved) -> root.put(key, Layouts.write(saved)));
        root.put(Layouts.BOXES, boxes.write());
        Path file = file();
        Util.ioPool().execute(() -> {
            synchronized (REMEMBERED) { // one write at a time
                try {
                    Mc.write(root, file);
                } catch (IOException e) {
                    Chest3D.LOGGER.warn("Could not write {}", file, e);
                }
            }
        });
    }

    /**
     * The box for the bodies: its floor and walls (a roof for one open at its front). Where it is open, and over
     * the rim, walls that only what lies in it meets: a heap stays in, a thrown item gets out.
     */
    private void walls(ChestView view) {
        AABB in = view.interior();
        Direction open = view.open();
        double cx = in.getCenter().x, cz = in.getCenter().z, hx = in.getXsize() / 2 + WALL, hy = in.getYsize() / 2, hz = in.getZsize() / 2 + WALL;
        List<Rigid.Box> real = new ArrayList<>(), keeping = new ArrayList<>();
        real.add(new Rigid.Box(cx, in.minY - WALL / 2, cz, hx, WALL / 2, hz));
        if (open != Direction.UP) real.add(new Rigid.Box(cx, in.maxY + WALL / 2, cz, hx, WALL / 2, hz));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            boolean alongX = d.getAxis() == Direction.Axis.X;
            double x = cx + d.getStepX() * (hx - WALL / 2), z = cz + d.getStepZ() * (hz - WALL / 2), bx = alongX ? WALL / 2 : hx, bz = alongX ? hz : WALL / 2;
            if (d != open) real.add(new Rigid.Box(x, in.minY + hy, z, bx, hy, bz));
            // (from far below the floor: what is put down half over a wall is pushed back in, not down onto the wall's top to stay there)
            if (d == open || open == Direction.UP) keeping.add(new Rigid.Box(x, in.minY + hy, z, bx, 8, bz));
        }
        world.add(new Rigid.Body(real));
        Rigid.Body keeper = new Rigid.Body(keeping);
        keeper.keeper = true;
        world.add(keeper);
    }

    /**
     * How much larger an item is than when it was left, if it can lie as it lay: 1, or by {@link ChestView#NEARER} where
     * something was put on the chest since, or taken off it. 0: another size (the settings'), it is laid anew.
     */
    static float grown(float was, float now) {
        float by = now / was;
        if (Math.abs(by - 1) < 1e-4) return 1;
        return Math.abs(by - ChestView.NEARER) < 1e-4 || Math.abs(by * ChestView.NEARER - 1) < 1e-4 ? by : 0;
    }

    /** Another stack for a body; its new boxes, if it has, in the old ones' place. */
    private void restack(Body b, ItemStack s) {
        Rigid.Body was = b.rigid;
        if (!b.setStack(s)) return;
        int at = world.bodies.indexOf(was);
        if (at >= 0) world.bodies.set(at, b.rigid);
        b.rigid.wake();
    }

    /** Bodies for the slots as the screen shows them now (the menu's, and what a drag in progress would put in), and for the carried item. */
    void sync(ChestView view, ChestViewScreen screen) {
        if (world.bodies.isEmpty()) walls(view);
        long now = Util.getMillis();
        if (!asked) {
            asked = true;
            answered = !Onlooker.ask(view);
        }
        if (!answered) {
            if (now - createdAt < ANSWER_MS) return;
            answered = true;
            createdAt = now;
        }
        boolean physics = Chest3DConfig.PHYSICS.get();
        flights.removeIf(f -> now >= f.start + FLIGHT_MS);
        if (!loaded) load();
        Layouts.Saved[] known = now - createdAt < REMEMBER_MS ? left(view) : null, saved = known != null && shared != null ? shared : known;
        boolean told = view.menu.getStateId() != 0; // the server has told what is in it: that may come a frame after the screen has opened
        for (int i = 0; i < bodies.length && !told; i++) told = view.menu.getSlot(i).hasItem(); // (a server of an older version, behind a proxy, counts nothing)
        if (asLeft == null && told) {
            // Everything as it was left: what lay at rest sleeps on. Else something may be gone from under it.
            asLeft = saved != null && saved.length == bodies.length;
            for (int i = 0; asLeft && i < bodies.length; i++) {
                ItemStack s = view.menu.getSlot(i).getItem();
                asLeft = saved[i] == null ? s.isEmpty() : saved[i].item() == s.getItem();
            }
        }
        ItemStack carried = screen.shownCarried();
        Body gone = null;
        Map<Integer, Body> fresh = new LinkedHashMap<>(); // those that come in now, not where one lay or is held
        AABB in = view.interior();
        for (int i = 0; i < bodies.length; i++) {
            ItemStack s = screen.shown(view.menu.getSlot(i));
            Body b = bodies[i];
            if (s.isEmpty()) {
                if (b != null) {
                    // Picked up: the carried item's body from now on, as it lies. Anything else that goes, goes.
                    if (gone == null && held == null && flying == null && carried.is(b.item)) gone = b;
                    else world.remove(b.rigid);
                }
                bodies[i] = null;
                continue;
            }
            if (b != null) {
                restack(b, s);
                continue;
            }
            if (now < arriving[i]) continue;
            Spot spot = expected[i] != null && now - expected[i].when < EXPECT_MS ? expected[i] : null;
            expected[i] = null;
            // (what is put down in the chest's first moment is where it is put, not where its kind lay when the chest was left)
            float grown = spot == null && saved != null && i < saved.length && saved[i] != null && saved[i].item() == s.getItem() ? grown(saved[i].size(), Look.of(s).size()) : 0;
            if (grown > 0) {
                Vec3 at = saved == shared ? saved[i].pos() : saved[i].pos().add(0, -view.sunk, 0);
                b = new Body(s, at.add(0, (at.y - in.minY) * (grown - 1), 0), saved[i].rot()); // (a heap is as much lower as its items are smaller)
                if (b.within(in).distanceTo(b.pos) > 0.03) { // past a wall: it lay over in the half of a double chest that is gone
                    if (b.pos.x < in.minX || b.pos.x > in.maxX || b.pos.z < in.minZ || b.pos.z > in.maxZ) b.moveTo(view.cellCenter(i).add(0, 0.15, 0));
                    fresh.put(i, b);
                    continue;
                }
                b.rigid.asleep = physics && asLeft != null && asLeft && grown == 1 && saved[i].still(); // as it lay: nothing moves until something comes to it
            } else if (spot != null && spot.from != null && physics && !java.util.Arrays.asList(bodies).contains(spot.from)) { // not one that lies in a slot by now
                if (spot.from == held && !carried.isEmpty()) {
                    // one of the carried ones put down: a body like the held one, where that is; the two part as this one falls
                    b = new Body(s, held.pos, held.rigid.rot);
                    b.rigid.ignore = held.rigid;
                } else {
                    b = spot.from; // put down, or landed: where and as it is
                    if (b == held) held = null;
                    restack(b, s);
                    b.rigid.goal = null;
                    b.rigid.ghost = b.rigid.passing = false;
                    b.rigid.kept = true;
                    b.rigid.friction = Rigid.FRICTION;
                    b.rigid.wake();
                }
            } else {
                // Dropped in over its cell. Without physics square to the chest, also when put down.
                Vec3 at = spot != null ? spot.at : view.cellCenter(i).add(0, 0.15, 0);
                float yaw = spot != null && physics ? spot.yaw : physics ? random.nextFloat() * 360 : 180 - view.facing.toYRot() + (random.nextFloat() - 0.5f) * 20;
                b = new Body(s, at, new Quaterniond().rotationY(Math.toRadians(yaw)));
                if (spot != null && held != null) b.rigid.ignore = held.rigid; // dealt out from under the hand
                fresh.put(i, b);
                continue;
            }
            bodies[i] = b;
            world.add(b.rigid);
        }
        // Once all the others are there: between the walls, into the lowest room there that nothing is in. So nothing is born in
        // a wall or in another, and what finds no room on the floor comes down on what lies there.
        fresh.forEach((i, b) -> {
            if (physics) {
                b.moveTo(b.within(in));
                for (Rigid.Body o = world.in(b.rigid); o != null; o = world.in(b.rigid)) b.moveTo(b.pos.add(0, o.high() + 0.005 - b.bottom(), 0));
                // (a barrel's upper wall, over one open at a side: under it, the two are pushed apart)
                if (view.side && b.top() > in.maxY) b.moveTo(b.pos.add(0, in.maxY - b.top(), 0));
            }
            bodies[i] = b;
            world.add(b.rigid);
        });
        if (carried.isEmpty() || flying != null) {
            if (held != null) world.remove(held.rigid);
            if (gone != null) world.remove(gone.rigid);
            held = null;
        } else if (held != null) {
            restack(held, carried);
        } else if (gone != null) {
            held = gone;
            restack(held, carried);
            held.rigid.passing = true; // out from under what lies on it
            // as it lies now, however it came to; or straightened (the setting)
            held.rigid.goalRot.set(Chest3DConfig.STRAIGHTEN.get() ? Rigid.straight(held.rigid.rot) : held.rigid.rot);
            held.rigid.wake();
            parked = false;
        }
    }

    /**
     * The carried item's body goes to {@code to} (the middle of its lowest piece): pushing what is in its way, or
     * ({@code solid} false) through everything. A new one, when there is none, lies flat, turned by {@code yaw}.
     * {@code in}: the box's inside.
     */
    void pull(ItemStack stack, Vec3 to, boolean solid, float yaw, AABB in) {
        if (held == null) {
            held = new Body(stack, to, new Quaterniond().rotationY(Math.toRadians(yaw)));
            held.rigid.goalRot.set(held.rigid.rot);
            held.rigid.ghost = true;
        } else if (parked) {
            held.rigid.vel.zero();
            held.rigid.spin.zero();
            held.rigid.rot.set(held.rigid.goalRot);
            held.moveTo(to);
        }
        parked = false;
        Rigid.Body r = held.rigid;
        world.add(r);
        // Into the box as it came out of it, through everything: it is among the others again once it is in the box
        // and clear of them (coming down into a heap, it is not to burst it).
        boolean was = r.ghost;
        r.ghost = !solid || was && (r.pos.x < in.minX || r.pos.x > in.maxX || r.pos.z < in.minZ || r.pos.z > in.maxZ);
        if (was && !r.ghost) r.passing = true;
        r.kept = false;
        r.friction = HELD_GRIP;
        r.goal = r.goalRot.transform(new Vector3d(r.com)).add(to.x, to.y, to.z); // its middle of mass, when it is there and turned as wanted
        r.wake();
    }

    /** The carried item leaves the chest's view (it is the cursor's sprite now): its body waits, out of everything's way. */
    void park() {
        if (held == null || parked) return;
        parked = true;
        held.rigid.ghost = held.rigid.asleep = true;
        held.rigid.goal = null;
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
            boolean same = Stacks.same(was, is);
            if (same && was.getCount() == is.getCount()) continue;
            Body b = bodies[i];
            Vec3 at = b != null ? b.pos : view.pointed(i);
            float yaw = b != null ? b.yaw() : random.nextFloat() * 360;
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
                    expect(i, at, yaw);
                    arriving[i] = start + FLIGHT_MS;
                }
                start += 30;
            }
        }
    }

    /** The server's answer: the places from {@code origin}, what lies at each. */
    void answer(ChestView view, Vec3 origin, List<Rummage.Place> places, List<ItemStack> stacks) {
        if (answered) return; // too late: they have fallen by themselves
        answered = true;
        createdAt = Util.getMillis();
        AABB in = view.interior().inflate(0.5); // (stood on end, they reach over the rim)
        for (int i = 0; i < Math.min(places.size(), stacks.size()); i++) {
            Rummage.Place p = places.get(i);
            Vec3 at = origin.add(p.at());
            if (p.slot() < 0 || p.slot() >= bodies.length || !in.contains(at)) continue;
            if (shared == null) shared = new Layouts.Saved[bodies.length];
            shared[p.slot()] = new Layouts.Saved(stacks.get(i).getItem(), p.size(), at, new Quaterniond(p.rot()).normalize(), p.still());
        }
    }

    /** For the demo: how many items lie where the server said. */
    int asTold() {
        int n = 0;
        for (int i = 0; shared != null && i < bodies.length; i++) if (shared[i] != null && bodies[i] != null && bodies[i].pos.distanceTo(shared[i].pos()) < 0.005) n++;
        return n;
    }

    void remember(ChestView view) {
        if (!answered) return; // shut before anything lay there
        if (!Chest3DConfig.PHYSICS.get()) return; // laid out by their slots: not a layout of one's own, and the last one is kept
        Layouts.Saved[] saved = new Layouts.Saved[bodies.length];
        for (int i = 0; i < bodies.length; i++) {
            if (bodies[i] != null) saved[i] = new Layouts.Saved(bodies[i].item, bodies[i].look.size(), bodies[i].pos.add(0, view.sunk, 0), new Quaterniond(bodies[i].rigid.rot), bodies[i].rigid.asleep);
        }
        if (view.storage == ChestView.Storage.SHULKER) {
            if (left == null) open(view, List.of()); // it was empty: not one of those that were there before
            boxes.keep(here(), view.blocks[0], view.facing, moved(saved, Vec3.atLowerCornerOf(view.blocks[0]).scale(-1)));
        } else for (int b = 0; b < view.blocks.length; b++) {
            String key = key(view.blocks[b]);
            REMEMBERED.remove(key);
            REMEMBERED.put(key, Layouts.part(saved, b, view.perBlock));
            if (REMEMBERED.size() > REMEMBERED_MOST) REMEMBERED.remove(REMEMBERED.keySet().iterator().next());
        }
        save();
    }

    /** The carried item thrown from the hand, as it is held; it turns as it flies, faster the harder the throw. */
    void throwItem(ItemStack stack, Vec3 from, Vec3 velocity) {
        if (held == null || parked) pull(stack, from, true, 0, new AABB(from, from));
        flying = held;
        held = null;
        Rigid.Body r = flying.rigid;
        r.goal = null;
        r.ghost = r.passing = false;
        r.friction = Rigid.FRICTION;
        r.vel.set(velocity.x, velocity.y, velocity.z);
        // head over heels the way it goes, and about the upright
        double along = velocity.horizontalDistance(), turn = Math.min(12, 3 + 3 * along);
        if (along > 1e-3) r.spin.set(velocity.z * turn / along, 0, -velocity.x * turn / along);
        r.spin.y = (random.nextBoolean() ? 0.5 : -0.5) * turn;
        r.wake();
        flyingSince = Util.getMillis();
        flyingCalm = 0;
        cameIn = false;
        landed = null;
        wentOut = false;
    }

    /** The slot whose body the ray (unit direction) meets first, or -1; {@link #pickedAt} is where it meets it. */
    int pick(Vec3 origin, Vec3 dir) {
        int best = -1;
        double bestT = Double.MAX_VALUE;
        Vector3d o = new Vector3d(origin.x, origin.y, origin.z), d = new Vector3d(dir.x, dir.y, dir.z);
        for (int i = 0; i < bodies.length; i++) {
            if (bodies[i] == null) continue;
            // A little larger: thin things are hard to hit. And up to where it is lifted when pointed at: lifted, it
            // is still under the mouse that found it (at its edge it would drop, be found, rise and drop again).
            double t = Rigid.ray(bodies[i].rigid, o, d, 0.007, bodies[i].lift);
            if (t >= 0 && t < bestT) {
                bestT = t;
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

    /** Since when the items go to their places laid out anew ({@link #sort}); 0: they do not. */
    private long sortedAt;
    static final long SORT_MS = 900;

    /**
     * The items laid out anew, by kind, in rows from the back (the cells' order); square to the chest. Each glides to
     * its place through the others, then lies there among them again. Only how they lie: the slots stay as they are.
     */
    void sort(ChestView view) {
        if (!Chest3DConfig.PHYSICS.get() || held != null || flying != null) return; // without physics they lie by their slots already
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < bodies.length; i++) if (bodies[i] != null) order.add(i);
        order.sort(java.util.Comparator.comparing((Integer i) -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(bodies[i].item).toString())
                .thenComparing(i -> -bodies[i].stack.getCount()).thenComparing(i -> i));
        // In rows from the back, each from the viewer's left, each item as wide and deep as it is (armor takes more room
        // than an apple): a row is full when the next does not fit. The room left over goes between them; too many rows
        // for the floor are pressed together, and what overlaps then is pushed apart as they lie down.
        AABB in = view.interior();
        Direction front = view.facing, right = front.getCounterClockWise();
        double w = Math.abs(right.getStepX()) * in.getXsize() + Math.abs(right.getStepZ()) * in.getZsize(),
                d = Math.abs(front.getStepX()) * in.getXsize() + Math.abs(front.getStepZ()) * in.getZsize();
        List<List<Integer>> rows = new ArrayList<>();
        List<double[]> sizes = new ArrayList<>(); // a row's width and depth
        for (int i : order) {
            double bw = 2 * bodies[i].hx(), bd = 2 * bodies[i].hz();
            if (rows.isEmpty() || !rows.get(rows.size() - 1).isEmpty() && sizes.get(rows.size() - 1)[0] + bw > w) {
                rows.add(new ArrayList<>());
                sizes.add(new double[2]);
            }
            rows.get(rows.size() - 1).add(i);
            double[] size = sizes.get(rows.size() - 1);
            size[0] += bw;
            size[1] = Math.max(size[1], bd);
        }
        double deep = 0;
        for (double[] size : sizes) deep += size[1];
        double squeeze = Math.min(1, d / deep), between = Math.max(0, (d - deep) / (rows.size() + 1)), v = -d / 2 + between;
        Vec3 c = in.getCenter();
        for (int r = 0; r < rows.size(); r++) {
            double rowDeep = sizes.get(r)[1] * squeeze, apart = Math.max(0, (w - sizes.get(r)[0]) / (rows.get(r).size() + 1)), u = -w / 2 + apart;
            for (int i : rows.get(r)) {
                Body b = bodies[i];
                double bw = 2 * b.hx(), mid = rows.get(r).size() == 1 && bw > w ? 0 : u + bw / 2;
                Vec3 at = c.add(right.getStepX() * mid + front.getStepX() * (v + rowDeep / 2), 0, right.getStepZ() * mid + front.getStepZ() * (v + rowDeep / 2));
                Rigid.Body body = b.rigid;
                body.goalRot.rotationY(Math.toRadians(180 - view.facing.toYRot()));
                body.goal = body.goalRot.transform(new Vector3d(body.com)).add(at.x, in.minY + b.look.half() + 0.002, at.z);
                body.ghost = true;
                body.wake();
                u += bw + apart;
            }
            v += rowDeep + between;
        }
        sortedAt = Util.getMillis();
    }

    /** For the demo: whether the items are on their way to the places {@link #sort} gave them. */
    boolean sorting() {
        return sortedAt != 0;
    }

    /** Moves everything on by {@code dt} seconds. */
    void step(ChestView view, float dt, boolean physics) {
        AABB in = view.interior();
        if (sortedAt != 0 && Util.getMillis() - sortedAt > SORT_MS) { // there: among the others again
            sortedAt = 0;
            for (Body b : bodies) {
                if (b == null || b.rigid.goal == null) continue;
                b.rigid.goal = null;
                b.rigid.ghost = false;
                b.rigid.vel.zero();
                b.rigid.spin.zero();
                b.rigid.wake();
            }
        }
        if (!physics) for (int i = 0; i < bodies.length; i++) if (bodies[i] != null) settle(bodies[i], view.cellCenter(i), dt, in);
        double[] speed = new double[bodies.length + 1];
        for (int i = 0; i < bodies.length; i++) if (bodies[i] != null) speed[i] = bodies[i].rigid.vel.length();
        if (flying != null) speed[bodies.length] = flying.rigid.vel.length();
        world.step(dt);
        for (Body b : bodies) if (b != null) b.update();
        if (held != null) held.update();
        Body thrown = flying;
        if (flying != null) {
            flying.update();
            fly(dt, in, view.open());
        }
        if (!physics) return; // they glide to their cells: nothing falls
        for (int i = 0; i <= bodies.length; i++) {
            Body b = i < bodies.length ? bodies[i] : thrown;
            // stopped short (the floor, a wall, another item), not slowed by sliding or driven by the hand
            if (b != null && b.rigid.goal == null && !b.rigid.ghost && speed[i] > KNOCK && speed[i] - b.rigid.vel.length() > KNOCK) knock(view, b, speed[i]);
        }
    }

    /** How much speed an item is to lose at once to be heard (m/s): more than a frame's fall at 10 frames a second. */
    private static final double KNOCK = 0.6;
    /** For the demo: how many knocks were heard. */
    static int knocks;
    private long lastKnock;

    /**
     * An item stopped short: heard as what it is if it is a block (a log as wood, cobblestone as stone), else as what
     * it falls in (a chest's wood, an ender chest's stone); the harder, the louder; the smaller, the higher. Not more
     * than one at a time, nor again from the same item at once: a heap coming down is a clatter, not a roar.
     */
    private void knock(ChestView view, Body b, double speed) {
        long now = Util.getMillis();
        if (now - lastKnock < 45 || now - b.knockedAt < 150) return;
        lastKnock = b.knockedAt = now;
        knocks++;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        net.minecraft.world.level.block.Block block = net.minecraft.world.level.block.Block.byItem(b.item);
        float volume = (float) Mth.clamp(speed / 5, 0.08, 0.45), pitch = (float) Mth.clamp(0.95 / Math.sqrt(Math.max(0.3, b.look.size())), 0.7, 1.5)
                * (0.92f + random.nextFloat() * 0.16f);
        Mc.hit(mc.level, block != net.minecraft.world.level.block.Blocks.AIR ? block.defaultBlockState() : mc.level.getBlockState(view.blocks[0]), b.pos, volume, pitch);
    }

    /** Without physics: slides to its cell, falls to the floor, lies flat; in nothing's way. */
    private static void settle(Body b, Vec3 cell, float h, AABB in) {
        Rigid.Body r = b.rigid;
        r.ghost = r.asleep = true;
        double k = 1 - Math.exp(-12 * h), rest = in.minY + b.look.half();
        r.vel.set(0, r.vel.y - Rigid.GRAVITY * h, 0);
        double y = b.pos.y + r.vel.y * h;
        if (y < rest) {
            y = rest;
            r.vel.y = 0;
        }
        r.rot.rotationY(Math.toRadians(b.yaw()));
        b.moveTo(new Vec3(Mth.lerp(k, b.pos.x, cell.x), y, Mth.lerp(k, b.pos.z, cell.z)));
    }

    /**
     * The thrown item: whether it has left the box (over the rim and down outside; out through the front of a box
     * open there, once it has been in it), or lies still, in the box (landed) or not (out as well).
     */
    private void fly(float dt, AABB in, Direction open) {
        Body f = flying;
        Vector3d p = f.rigid.pos;
        Vec3 c = in.getCenter();
        boolean over = p.x >= in.minX && p.x <= in.maxX && p.z >= in.minZ && p.z <= in.maxZ, inside = over && p.y >= in.minY && p.y <= in.maxY;
        boolean far = p.distance(c.x, c.y, c.z) > 2.5, out;
        if (open == Direction.UP) {
            inside = over;
            out = !over && (f.bottom() < in.maxY + 0.02 || far);
        } else {
            cameIn |= inside;
            double past = (p.x - c.x) * open.getStepX() + (p.z - c.z) * open.getStepZ() - (open.getAxis() == Direction.Axis.X ? in.getXsize() : in.getZsize()) / 2;
            out = far || p.y < in.minY - 0.3 || cameIn && past > 0.05;
        }
        flyingCalm = f.rigid.vel.lengthSquared() < 0.04 && f.rigid.spin.lengthSquared() < 4 ? flyingCalm + dt : 0;
        boolean rested = flyingCalm > 0.12 || Util.getMillis() - flyingSince > 2500;
        if (out || rested && !inside) {
            wentOut = true;
            world.remove(f.rigid);
            flying = null;
        } else if (rested) {
            landed = f;
            flying = null;
        }
    }
}
