package chest3d;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** A dimension's {@link Layouts}, saved with the world by the game. */
final class LayoutData extends SavedData {
    final Layouts layouts;

    private LayoutData(Layouts layouts) {
        this.layouts = layouts;
    }

    static LayoutData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> new LayoutData(new Layouts()), (tag, registries) -> new LayoutData(Layouts.read(tag)), null),
                Rummage.MODID + "_layouts");
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return tag.merge(layouts.write());
    }
}
