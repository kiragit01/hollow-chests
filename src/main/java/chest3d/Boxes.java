package chest3d;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Both sides: how the items of shulker boxes lie. A box is broken and put down elsewhere with what is in it, and nothing else
 * of it comes along (the game's loot tables): there it is known again by its items.
 * shortcut: of two boxes with the same items in the same slots, both carried about, the first one put down gets the layout of the
 * one laid out last; mark the boxes themselves if that is ever seen.
 */
final class Boxes {
    /**
     * A box where it stands, or stood last. {@code dimension}: its name, on a client after its world's and a space. The items
     * from its block's corner; {@code front}: the side it was last looked into from; {@code as}: what it was there then, null: not known
     * (before the game's start).
     */
    private record Box(String dimension, BlockPos pos, Direction front, Layouts.Saved[] items, Standing as) {
        private boolean at(String dimension, BlockPos pos) {
            return this.dimension.equals(dimension) && this.pos.equals(pos);
        }

        private String world() {
            return dimension.substring(0, dimension.lastIndexOf(' ') + 1);
        }

        /** Whether it may stand there still; {@code now}: what box does, null: none is known to. */
        private boolean stands(Standing now) {
            return now != null && (as == null || as.chunk.get() != now.chunk.get() || stood(now));
        }

        /** Whether it is known to have stood there all the time. */
        private boolean stood(Standing now) {
            return as != null && now != null && as.block.get() == now.block.get();
        }
    }

    /**
     * A box that stands somewhere: its block entity, and the chunk that is in. Another block entity in the same chunk: another box, or the same
     * one broken and put down there again. Another chunk: it was unloaded meanwhile, and all in it is made anew; it may well be the same box.
     */
    record Standing(WeakReference<Object> chunk, WeakReference<Object> block) {
        Standing(Object chunk, Object block) {
            this(new WeakReference<>(chunk), new WeakReference<>(block));
        }
    }

    private static final int MOST = 1000;
    /** The last changed last. */
    private final List<Box> boxes = new ArrayList<>();

    /**
     * How the {@code items} in the box opened there are to lie, as they were left; null: not known. The box is the one last left
     * with the same in it, there or elsewhere, or with the most of it (a hopper may have been at it). If it has stood there since, they
     * lie as they lay, whichever side it is opened from. Put down anew, there or elsewhere, it is as it was seen last: turned to the side
     * it is opened from now. {@code standing}: the box known to be at a place now, or null.
     */
    Layouts.Saved[] open(String dimension, BlockPos pos, Direction front, List<ItemStack> items, BiFunction<String, BlockPos, Standing> standing) {
        Box now = new Box(dimension, pos, front, new Layouts.Saved[items.size()], standing.apply(dimension, pos)), best = null;
        double most = 0;
        boolean stands = false;
        for (Box box : boxes) {
            double like = like(box.items, items);
            if (like < 0.5 || !box.world().equals(now.world())) continue;
            boolean still = box.stands(standing.apply(box.dimension, box.pos));
            like += !still ? 0 : box.at(dimension, pos) ? 0.2 : -0.2; // one that stands elsewhere is another, with the same in it
            if (like < most) continue;
            most = like;
            best = box;
            stands = still;
        }
        if (best != null) {
            boolean at = best.at(dimension, pos), here = at && best.stood(now.as);
            for (int i = 0; i < Math.min(items.size(), best.items.length); i++) now.items[i] = here ? best.items[i] : turned(best.items[i], best.front, front);
            if (at || !stands) boxes.remove(best);
        }
        boxes.removeIf(box -> box.at(dimension, pos) && Arrays.stream(box.items).allMatch(Objects::isNull)); // asked of here before, and never laid out: one is enough
        add(now); // also one not known: what is heard of this place from now on is of this box, not of one that was there before
        return best == null ? null : now.items;
    }

    /** How the items lie in the box opened there last, see {@link #open}; null: none was. */
    Layouts.Saved[] at(String dimension, BlockPos pos) {
        for (int i = boxes.size() - 1; i >= 0; i--) if (boxes.get(i).at(dimension, pos)) return boxes.get(i).items;
        return null;
    }

    /** That they lie so in it now. */
    void keep(String dimension, BlockPos pos, Direction front, Layouts.Saved[] items) {
        Standing as = null;
        for (int i = boxes.size() - 1; i >= 0; i--) {
            if (!boxes.get(i).at(dimension, pos)) continue;
            as = boxes.remove(i).as;
            break;
        }
        add(new Box(dimension, pos, front, items, as));
    }

    private void add(Box box) {
        boxes.add(box);
        if (boxes.size() > MOST) boxes.remove(0);
    }

    /** How much of what is in the two is the same, slot by slot: 0 to 1. */
    private static double like(Layouts.Saved[] was, List<ItemStack> is) {
        int filled = 0, same = 0;
        for (int i = 0; i < Math.max(was.length, is.size()); i++) {
            Item a = i < was.length && was[i] != null ? was[i].item() : null, b = i < is.size() && !is.get(i).isEmpty() ? is.get(i).getItem() : null;
            if (a != null || b != null) filled++;
            if (a != null && a == b) same++;
        }
        return filled == 0 ? 0 : same / (double) filled;
    }

    /** An item with its box turned about, its side {@code from} to {@code to}. */
    private static Layouts.Saved turned(Layouts.Saved s, Direction from, Direction to) {
        if (s == null) return null;
        Quaterniond turn = new Quaterniond().rotationY(Math.toRadians(from.toYRot() - to.toYRot()));
        Vector3d p = turn.transform(new Vector3d(s.pos().x - 0.5, s.pos().y, s.pos().z - 0.5));
        return new Layouts.Saved(s.item(), s.size(), new Vec3(p.x + 0.5, p.y, p.z + 0.5), turn.mul(s.rot(), new Quaterniond()), s.still());
    }

    ListTag write() {
        ListTag list = new ListTag();
        for (Box box : boxes) {
            CompoundTag t = Layouts.write(box.items);
            t.putString("dimension", box.dimension);
            t.putInt("x", box.pos.getX());
            t.putInt("y", box.pos.getY());
            t.putInt("z", box.pos.getZ());
            t.putInt("front", box.front.get2DDataValue());
            list.add(t);
        }
        return list;
    }

    void read(ListTag list) {
        for (Tag tag : list) {
            CompoundTag t = (CompoundTag) tag;
            add(new Box(t.getString("dimension"), new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z")), Direction.from2DDataValue(t.getInt("front")), Layouts.readChest(t), null));
        }
    }

    /** Self-check (the demo's start): a box goes with its items, not with its place; one of two alike keeps its own. */
    static void selfCheck() {
        ItemStack a = new ItemStack(net.minecraft.world.item.Items.APPLE), b = new ItemStack(net.minecraft.world.item.Items.STONE), c = new ItemStack(net.minecraft.world.item.Items.STICK);
        BlockPos one = new BlockPos(1, 2, 3), two = one.east(5);
        Boxes boxes = new Boxes();
        java.util.Map<BlockPos, Standing> standing = new java.util.HashMap<>(); // (string constants are never collected)
        BiFunction<String, BlockPos, Standing> stands = (d, pos) -> standing.get(pos);
        standing.put(one, new Standing("chunk", "first"));
        must(boxes.open("w o", one, Direction.SOUTH, List.of(a, b), stands) == null, "one never seen is known");
        boxes.keep("w o", one, Direction.SOUTH, new Layouts.Saved[]{lies(a, 0.2, 0.9), lies(b, 0.5, 0.5)});
        must(boxes.open("x o", one, Direction.SOUTH, List.of(a, b), stands) == null, "one of another world is known");
        // another with the same in it is laid as the first, which keeps its own
        standing.put(two, new Standing("chunk", "second"));
        must(boxes.open("w o", two, Direction.SOUTH, List.of(a, b), stands)[0].pos().x == 0.2, "one like it is not laid as it is");
        boxes.keep("w o", two, Direction.SOUTH, new Layouts.Saved[]{lies(a, 0.7, 0.7), lies(b, 0.5, 0.5)});
        must(boxes.open("w o", one, Direction.SOUTH, List.of(a, b), stands)[0].pos().x == 0.2, "the first has lost its own to one like it");
        // opened from another side, its items lie as they lie; broken and put down there again, as they were seen last
        Vec3 was = new Vec3(0.2, 0, 0.9), turned = new Vec3(0.9, 0, 0.8);
        must(boxes.open("w o", one, Direction.EAST, List.of(a, b), stands)[0].pos().distanceTo(was) < 1e-9, "one that has stood there is turned after who opens it");
        boxes.open("w o", one, Direction.SOUTH, List.of(a, b), stands);
        standing.put(one, new Standing("chunk", "first put down again"));
        must(boxes.open("w o", one, Direction.EAST, List.of(a, b), stands)[0].pos().distanceTo(turned) < 1e-9, "put down where it was broken, it is not as it was seen");
        // the second one laid out and taken up since, the first one unloaded and loaded again: it goes by its own way, as it was seen
        boxes.open("w o", two, Direction.SOUTH, List.of(a, b), stands);
        Standing second = standing.remove(two);
        standing.put(one, new Standing("chunk loaded again", "first loaded again"));
        must(boxes.open("w o", one, Direction.SOUTH, List.of(a, b), stands)[0].pos().distanceTo(was) < 1e-9, "unloaded and loaded, the first goes by the way of one like it");
        // the second one in the first one's place: by its own too
        standing.put(two, second);
        boxes.open("w o", two, Direction.SOUTH, List.of(a, b), stands);
        standing.remove(two);
        standing.put(one, new Standing("chunk loaded again", "second"));
        must(boxes.open("w o", one, Direction.SOUTH, List.of(a, b), stands)[0].pos().x == 0.7, "the second in the first one's place goes by that one's way");
        boxes = new Boxes();
        standing.put(two, second);
        boxes.open("w o", two, Direction.SOUTH, List.of(a, b), stands);
        boxes.keep("w o", two, Direction.SOUTH, new Layouts.Saved[]{lies(a, 0.2, 0.9), lies(b, 0.5, 0.5)});
        // taken to another dimension and opened from the east: what was at its front on the left is so still
        standing.clear();
        Vec3 there = boxes.open("w n", two, Direction.EAST, List.of(a, b), stands)[0].pos();
        must(there.distanceTo(turned) < 1e-9, "turned from the south to the east, what lay at 0.2, 0.9 lies at " + there);
        // another box where it was, and then this one there again
        must(boxes.open("w o", one, Direction.SOUTH, List.of(c, c), stands) == null, "one with other things in it is taken for it");
        boxes.keep("w o", one, Direction.SOUTH, new Layouts.Saved[]{lies(c, 0.3, 0.3), lies(c, 0.6, 0.6)});
        must(boxes.open("w o", one, Direction.EAST, List.of(a, b), stands)[0].pos().distanceTo(turned) < 1e-9, "back where another was since, it is not known");
        must(boxes.open("w o", one.above(), Direction.SOUTH, List.of(c, c), stands)[0].pos().x == 0.3, "the other one is lost");
        // who opens one that is half like it is not told what else is in that one; and opened over and over, it takes one place here
        List<Rummage.Place> told = new ArrayList<>();
        List<ItemStack> half = List.of(a, new ItemStack(net.minecraft.world.item.Items.DIRT)), none = List.of(ItemStack.EMPTY, ItemStack.EMPTY);
        Layouts.tell(boxes.open("w o", two, Direction.SOUTH, half, stands), half, told, new ArrayList<>());
        must(told.size() == 1 && told.get(0).slot() == 0 && !told.get(0).still(), "of a box like another is told " + told);
        for (int i = 0; i < 3; i++) boxes.open("w o", two.below(), Direction.SOUTH, none, stands);
        must(boxes.boxes.stream().filter(box -> box.at("w o", two.below())).count() == 1, "an empty one opened three times is kept three times");
        Boxes again = new Boxes();
        again.read(boxes.write());
        must(again.open("w o", one.below(), Direction.SOUTH, List.of(c, ItemStack.EMPTY), stands)[0].pos().x == 0.3, "read back, with an item taken out, it is not known");
    }

    private static Layouts.Saved lies(ItemStack s, double x, double z) {
        return new Layouts.Saved(s.getItem(), 1, new Vec3(x, 0, z), new Quaterniond(), true);
    }

    private static void must(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("shulker boxes: " + what);
    }
}
