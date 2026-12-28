package chest3d;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** What {@link Demo} and {@link Film} need of the game in Minecraft 26. */
final class McDemo {
    private McDemo() {}

    /** The rules of a quiet world. */
    static final String[] CALM = {"gamerule advance_time false", "gamerule spawn_mobs false", "gamerule advance_weather false"};
    static final String NO_FEEDBACK = "gamerule send_command_feedback false";

    // the demo's window without the focus, deaf to the real mouse: mixins see to that (DemoWindowMixin, DemoMouseMixin)

    static void deactivate() {}

    static void screenshot(String name, Runnable done) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, message -> done.run());
    }

    /** shortcut: the films are taken in 1.21.1; read the picture back here when one of this version is wanted. */
    static void readFrame(ByteBuffer into) {}

    static void ignoreMouse() {}

    static void clearToasts() {
        Minecraft.getInstance().gui.toastManager().clear();
    }

    static void hideGui(boolean hide) {}

    static void connect(String address) {
        ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(address), new ServerData("demo", address, ServerData.Type.OTHER), false, null);
    }

    /** The world of this name; a new flat one if there is none. */
    static void openWorld(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().openWorld(name, () -> mc.gui.setScreen(new TitleScreen()));
        else mc.createWorldOpenFlows().createFreshLevel(name,
                new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(0, false, false), registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** A key struck, as the window tells the game of it: through the loader's events, to the screen. */
    static void press(int key) {
        Minecraft mc = Minecraft.getInstance();
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, new net.minecraft.client.input.KeyEvent(key, 0, 0, false));
    }

    /** An item in a block's data. */
    static String stackNbt(int slot, String item, int count) {
        return "{Slot:" + slot + "b,id:\"" + item + "\",count:" + count + "}";
    }
}
