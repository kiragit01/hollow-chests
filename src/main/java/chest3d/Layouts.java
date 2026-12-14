package chest3d;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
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
    /** By the chest's first block; the last changed last. */
    private final Map<Long, Saved[]> chests = new LinkedHashMap<>();

    /** What a player in the chest reports of it: {@code filled} as {@link Rummage.Report}'s, the places with what lies there. */
    void keep(BlockPos pos, int slots, long filled, List<Rummage.Place> places, List<ItemStack> stacks) {
        Saved[] saved = chests.remove(pos.asLong());
        if (saved == null || saved.length != slots) saved = new Saved[slots];
        for (int i = 0; i < slots; i++) if ((filled >> i & 1) == 0) saved[i] = null;
        for (int i = 0; i < places.size(); i++) {
            Rummage.Place p = places.get(i);
            if (p.slot() >= 0 && !stacks.get(i).isEmpty()) saved[p.slot()] = new Saved(stacks.get(i).getItem(), p.size(), p.at(), new Quaterniond(p.rot()), p.still());
        }
        if (filled << 1 == 0) return; // nothing lies there (the last bit is the hand's)
        chests.put(pos.asLong(), saved);
        Iterator<Long> oldest = chests.keySet().iterator();
        if (chests.size() > MOST) {
            oldest.next();
            oldest.remove();
        }
    }

    /** What is known of the chest, for who opens it. */
    void tell(BlockPos pos, Collection<Rummage.Place> places, Collection<ItemStack> stacks) {
        Saved[] saved = chests.get(pos.asLong());
        for (int i = 0; saved != null && i < saved.length; i++) {
            if (saved[i] == null) continue;
            places.add(new Rummage.Place(i, saved[i].size, saved[i].pos, new Quaternionf(saved[i].rot), saved[i].still));
            stacks.add(new ItemStack(saved[i].item));
        }
    }

    CompoundTag write() {
        CompoundTag root = new CompoundTag();
        chests.forEach((pos, saved) -> root.put(Long.toString(pos), write(saved)));
        return root;
    }

    static Layouts read(@Nullable CompoundTag root) {
        Layouts layouts = new Layouts();
        if (root != null) for (String key : Stacks.keys(root)) {
            layouts.chests.put(Long.parseLong(key), readChest(root.getCompound(key))); // (the game wrote the file: keys of ours)
        }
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
