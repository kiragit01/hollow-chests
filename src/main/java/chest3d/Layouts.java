package chest3d;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaterniond;

/**
 * Both sides: how the items of chests lie. {@link Pile} keeps those of the player's own in a file; a server with the mod
 * keeps those of its world here, a dimension's each ({@link LayoutData}), and whoever opens a chest finds it as the last one left it.
 */
final class Layouts {
    /** An item as it lies: in {@link Pile}'s file where in the world, on a server from the chest's block. */
    record Saved(Item item, float size, Vec3 pos, Quaterniond rot, boolean still) {}

    private static final int MOST = 10000;
    /** What the shulker boxes are written under, beside the chests. */
    static final String BOXES = "boxes";
    /** By the block, see {@link #join}; the last changed last. */
    private final Map<Long, Saved[]> chests = new LinkedHashMap<>();
    /** The shulker boxes, of all dimensions, with the overworld's: they are carried from one to another. */
    final Boxes boxes = new Boxes();

    /**
     * How the items of a storage of these blocks lie, {@code each} slots a block, by slot. Each block has its own ({@code at}; null:
     * nothing known): of a double chest one half may be gone since, or put to another. Left as half of a double chest, a block's are
     * where they are among the double's slots, nothing in the others. What was not left just so is not still: what it lay on may be gone.
     */
    static Saved[] join(BlockPos[] blocks, int each, Function<BlockPos, Saved[]> at) {
        Saved[] all = new Saved[blocks.length * each];
        for (int b = 0; b < blocks.length; b++) {
            Saved[] own = at.apply(blocks[b]);
            int from = 0;
            if (own == null) { // (up to version 1.3.1 a double chest's were all at its first block)
                own = at.apply(blocks[0]);
                from = b * each;
            } else while (from + each < own.length && java.util.Arrays.stream(own, from, from + each).allMatch(java.util.Objects::isNull)) from += each;
            boolean so = own != null && own.length == all.length && from == b * each;
            for (int i = 0; own != null && i < each && from + i < own.length; i++) {
                Saved s = own[from + i];
                all[b * each + i] = s == null || so ? s : new Saved(s.item, s.size, s.pos, s.rot, false);
            }
        }
        return all;
    }

    /** What is to be kept at the {@code b}th block of these. */
    static Saved[] part(Saved[] all, int b, int each) {
        Saved[] own = new Saved[all.length];
        System.arraycopy(all, b * each, own, b * each, each);
        return own;
    }

    /** From the first block's corner. */
    Saved[] known(BlockPos[] blocks, int slots) {
        return join(blocks, slots / blocks.length, pos -> moved(chests.get(pos.asLong()), pos.subtract(blocks[0])));
    }

    void keep(BlockPos[] blocks, Saved[] saved) {
        boolean nothing = java.util.Arrays.stream(saved).allMatch(java.util.Objects::isNull);
        for (int b = 0; b < blocks.length; b++) {
            chests.remove(blocks[b].asLong());
            if (!nothing) chests.put(blocks[b].asLong(), moved(part(saved, b, saved.length / blocks.length), blocks[0].subtract(blocks[b])));
        }
        for (Iterator<Long> oldest = chests.keySet().iterator(); chests.size() > MOST; oldest.remove()) oldest.next();
    }

    @Nullable
    private static Saved[] moved(@Nullable Saved[] saved, Vec3i by) {
        if (saved == null || by.equals(Vec3i.ZERO)) return saved;
        Saved[] there = new Saved[saved.length];
        for (int i = 0; i < saved.length; i++) if (saved[i] != null) there[i] = new Saved(saved[i].item, saved[i].size, saved[i].pos.add(by.getX(), by.getY(), by.getZ()), saved[i].rot, saved[i].still);
        return there;
    }

    /** What was known of a storage ({@code saved}), with what a player in it reports: {@code filled} as {@link Rummage.Report}'s, the places with what lies there. */
    static Saved[] heard(@Nullable Saved[] saved, int slots, java.util.BitSet filled, List<Rummage.Place> places, List<ItemStack> stacks) {
        Saved[] now = new Saved[slots];
        for (int i = 0; saved != null && i < Math.min(slots, saved.length); i++) if (filled.get(i)) now[i] = saved[i];
        for (int i = 0; i < places.size(); i++) {
            Rummage.Place p = places.get(i);
            if (p.slot() >= 0 && !stacks.get(i).isEmpty()) now[p.slot()] = new Saved(stacks.get(i).getItem(), p.size(), p.at(), new Quaterniond(p.rot()), p.still());
        }
        return now;
    }

    /**
     * What is known of a storage that holds {@code items}, for who opens it. Not of what is no longer in its slot (or is in another shulker
     * box like this one): that is not for them to know. The rest is not still then, something may be gone from under it.
     */
    static void tell(Saved[] saved, List<ItemStack> items, List<Rummage.Place> places, List<ItemStack> stacks) {
        boolean all = true;
        for (int i = 0; i < saved.length; i++) all &= saved[i] == null || saved[i].item == items.get(i).getItem();
        for (int i = 0; i < saved.length; i++) {
            if (saved[i] == null || saved[i].item != items.get(i).getItem()) continue;
            places.add(new Rummage.Place(i, saved[i].size, saved[i].pos, new Quaternionf(saved[i].rot), all && saved[i].still));
            stacks.add(new ItemStack(saved[i].item));
        }
    }

    CompoundTag write() {
        CompoundTag root = new CompoundTag();
        chests.forEach((pos, saved) -> root.put(Long.toString(pos), write(saved)));
        root.put(BOXES, boxes.write());
        return root;
    }

    static Layouts read(@Nullable CompoundTag root) {
        Layouts layouts = new Layouts();
        if (root != null) for (String key : Stacks.keys(root)) {
            if (!key.equals(BOXES)) layouts.chests.put(Long.parseLong(key), readChest(root.getCompound(key))); // (the game wrote the file: keys of ours)
        }
        if (root != null) layouts.boxes.read(root.getList("boxes", Tag.TAG_COMPOUND));
        return layouts;
    }

    static CompoundTag write(Saved[] saved) {
        ListTag items = new ListTag();
        for (int i = 0; i < saved.length; i++) {
            Saved s = saved[i];
            if (s == null) continue;
            CompoundTag t = new CompoundTag();
            t.putInt("slot", i);
            t.putString("item", BuiltInRegistries.ITEM.getKey(s.item).toString());
            t.putFloat("size", s.size);
            t.putDouble("x", s.pos.x);
            t.putDouble("y", s.pos.y);
            t.putDouble("z", s.pos.z);
            t.putDouble("qx", s.rot.x);
            t.putDouble("qy", s.rot.y);
            t.putDouble("qz", s.rot.z);
            t.putDouble("qw", s.rot.w);
            t.putBoolean("still", s.still);
            items.add(t);
        }
        CompoundTag chest = new CompoundTag();
        chest.putInt("slots", saved.length);
        chest.put("items", items);
        return chest;
    }

    static Saved[] readChest(CompoundTag chest) {
        Saved[] saved = new Saved[Mth.clamp(chest.getInt("slots"), 0, 54)];
        for (Tag tag : chest.getList("items", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) tag;
            ResourceLocation id = ResourceLocation.tryParse(t.getString("item"));
            int slot = t.getInt("slot");
            if (id == null || slot < 0 || slot >= saved.length) continue;
            saved[slot] = new Saved(BuiltInRegistries.ITEM.get(id), t.getFloat("size"), new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")),
                    new Quaterniond(t.getDouble("qx"), t.getDouble("qy"), t.getDouble("qz"), t.getDouble("qw")).normalize(), t.getBoolean("still"));
        }
        return saved;
    }
}
