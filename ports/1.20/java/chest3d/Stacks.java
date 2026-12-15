package chest3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionUtils;

/** Stacks and names as the game has them in Minecraft 1.20.1, for both sides: a server loads this, and none of {@link Mc}. */
final class Stacks {
    private Stacks() {}

    static ResourceLocation id(String path) {
        return new ResourceLocation(Rummage.MODID, path);
    }

    /** Whether the two stack: the same item with the same data. */
    static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameTags(a, b);
    }

    /** The stack as it looks from outside: the item, how many, and only what is drawn of its data. */
    static ItemStack outside(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(stack.getItem(), stack.getCount());
        CompoundTag tag = stack.getTag();
        if (tag == null) return s;
        if (tag.contains("CustomModelData", Tag.TAG_ANY_NUMERIC)) s.getOrCreateTag().put("CustomModelData", tag.get("CustomModelData").copy());
        if (tag.contains("Trim", Tag.TAG_COMPOUND)) s.getOrCreateTag().put("Trim", tag.getCompound("Trim").copy());
        if (tag.contains("SkullOwner")) s.getOrCreateTag().put("SkullOwner", tag.get("SkullOwner").copy());
        if (stack.getItem() instanceof DyeableLeatherItem dyed && dyed.hasCustomColor(stack)) dyed.setColor(s, dyed.getColor(stack));
        CompoundTag block = tag.getCompound("BlockEntityTag"), shown = new CompoundTag(); // a banner's and a shield's
        for (String key : new String[]{"Patterns", "Base"}) if (block.contains(key)) shown.put(key, block.get(key).copy());
        if (!shown.isEmpty()) s.getOrCreateTag().put("BlockEntityTag", shown);
        if (stack.getItem() instanceof PotionItem || stack.getItem() instanceof TippedArrowItem) {
            s.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, PotionUtils.getColor(stack)); // its color alone
        }
        if (stack.isEnchanted() && !s.hasFoil()) { // an enchantment of no name: the glint, and not whose
            net.minecraft.nbt.ListTag none = new net.minecraft.nbt.ListTag();
            none.add(new CompoundTag());
            s.getOrCreateTag().put("Enchantments", none);
        }
        return s;
    }

    static void writeStacks(FriendlyByteBuf b, List<ItemStack> stacks) {
        b.writeCollection(stacks, FriendlyByteBuf::writeItem);
    }

    static List<ItemStack> readStacks(FriendlyByteBuf b) {
        return b.readCollection(ArrayList::new, FriendlyByteBuf::readItem);
    }

    static Set<String> keys(CompoundTag tag) {
        return tag.getAllKeys();
    }
}
