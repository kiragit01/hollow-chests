package chest3d;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** A dimension's {@link Layouts}, saved with the world by the game. */
final class LayoutData extends SavedData {
    private static final SavedDataType<LayoutData> TYPE = new SavedDataType<>(Stacks.id("layouts"), () -> new LayoutData(new Layouts()),
            CompoundTag.CODEC.xmap(tag -> new LayoutData(Layouts.read(tag)), data -> data.layouts.write()), null);

    final Layouts layouts;

    private LayoutData(Layouts layouts) {
        this.layouts = layouts;
    }

    static LayoutData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }
}
