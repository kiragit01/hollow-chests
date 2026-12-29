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
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** What {@link Demo} and {@link Film} need of the game in Minecraft 1.21.1. */
final class McDemo {
    private McDemo() {}

    /** The rules of a quiet world. */
    static final String[] CALM = {"gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false"};
    static final String NO_FEEDBACK = "gamerule sendCommandFeedback false";

    /** The game is to take its window for one without the focus. */
    static void deactivate() {
        Minecraft.getInstance().setWindowActive(false);
    }

    static void clearToasts() {
        Minecraft.getInstance().getToasts().clear();
    }

    static void hideGui(boolean hide) {
        Minecraft.getInstance().options.hideGui = hide;
    }

    static void screenshot(String name, Runnable done) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> done.run());
    }

    /** The frame as it is, from the bottom up, four bytes a pixel. */
    static void readFrame(ByteBuffer into) {
        Minecraft.getInstance().getMainRenderTarget().bindRead();
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, into);
    }

    static void ignoreMouse() {
        long window = Minecraft.getInstance().getWindow().getWindow();
        GLFW.glfwSetCursorPosCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetScrollCallback(window, null);
        // minimized by who works at the machine, the window is 0 by 0: the demo's mouse would be stuck in the corner
        org.lwjgl.glfw.GLFWWindowSizeCallback sized = GLFW.glfwSetWindowSizeCallback(window, null);
        if (sized != null) GLFW.glfwSetWindowSizeCallback(window, (w, x, y) -> {
            if (x > 0 && y > 0) sized.invoke(w, x, y);
        });
    }

    static void connect(String address) {
        ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(address), new ServerData("demo", address, ServerData.Type.OTHER), false, null);
    }

    /** The world of this name; a new flat one if there is none. */
    static void openWorld(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().openWorld(name, () -> mc.setScreen(new TitleScreen()));
        else mc.createWorldOpenFlows().createFreshLevel(name,
                new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(0, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** A key struck, as the window tells the game of it: through the loader's events, to the screen. */
    static void press(int key) {
        Minecraft mc = Minecraft.getInstance();
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, 0, GLFW.GLFW_PRESS, 0);
    }

    /** An item in a block's data. */
    static String stackNbt(int slot, String item, int count) {
        return "{Slot:" + slot + "b,id:\"" + item + "\",count:" + count + "}";
    }
}
