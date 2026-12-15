package chest3d;

import java.util.List;
import java.util.Set;
import java.util.Optional;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;

/** Stacks and names as the game has them in Minecraft 26, for both sides: a server loads this, and none of {@link Mc}. */
final class Stacks {
    private Stacks() {}

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Rummage.MODID, path);
    }

    /** Whether the two stack: the same item with the same data. */
    static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    /** The stack as it looks from outside: the item, how many, and only those of its components that are drawn. */
    static ItemStack outside(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(stack.getItem(), stack.getCount());
        for (DataComponentType<?> drawn : List.of(DataComponents.DYED_COLOR, DataComponents.TRIM, DataComponents.CUSTOM_MODEL_DATA, DataComponents.ITEM_MODEL,
                DataComponents.BANNER_PATTERNS, DataComponents.BASE_COLOR, DataComponents.PROFILE, DataComponents.UNBREAKABLE)) copy(drawn, stack, s);
        if (stack.hasFoil()) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) s.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(potion.getColor()), List.of(), Optional.empty())); // its color alone
        return s;
    }

    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        to.set(type, from.get(type));
    }

    static void writeStacks(FriendlyByteBuf b, List<ItemStack> stacks) {
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode((RegistryFriendlyByteBuf) b, stacks);
    }

    static List<ItemStack> readStacks(FriendlyByteBuf b) {
        return ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode((RegistryFriendlyByteBuf) b);
    }

    static Set<String> keys(CompoundTag tag) {
        return tag.keySet();
    }
}
