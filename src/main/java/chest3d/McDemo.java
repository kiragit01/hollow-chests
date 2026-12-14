package chest3d;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** What {@link Demo} needs of the game's version, 1.21.1. Not in {@link Mc}: a server loads that, and has no screens. */
final class McDemo {
    private McDemo() {}

    static void connect(String address) {
        ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(address), new ServerData("demo", address, ServerData.Type.OTHER), false, null);
    }

    /** The world of this name; a new flat one if there is none. */
    static void openWorld(String name, LevelSettings settings, WorldOptions options) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().openWorld(name, () -> mc.setScreen(new TitleScreen()));
        else mc.createWorldOpenFlows().createFreshLevel(name, settings, options,
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** An item in a block's data. */
    static String stackNbt(int slot, String item, int count) {
        return "{Slot:" + slot + "b,id:\"" + item + "\",count:" + count + "}";
    }
}
