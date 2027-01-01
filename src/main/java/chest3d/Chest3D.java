package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The client's side: a vanilla chest menu opened from a chest, an ender chest, a barrel or a shulker box is shown in the
 * world instead of its GUI. The server sees the usual menu and clicks, so a vanilla server works.
 * With the mod on the server too, players see each other at it: {@link Rummage}, {@link Onlooker}.
 * The loader's events come in here, bound by a class of each loader's own.
 */
public final class Chest3D {
    public static final String MODID = Rummage.MODID;
    public static final Logger LOGGER = LogUtils.getLogger();
    /** Held in an open chest, the mouse turns the carried item. */
    static final KeyMapping TURN = Platform.key("turn", InputConstants.KEY_R, true, false);
    /** With Ctrl, not to be hit by a slip; a key of the player's own as it is set. (Till 1.3.1 "sort", kept in the options without its Ctrl.) */
    static final KeyMapping SORT = Platform.key("arrange", InputConstants.KEY_G, true, true);
    static final KeyMapping SEARCH = Platform.key("search", InputConstants.KEY_F, true, true);
    /** In an open chest: on to the plain GUI, and back. */
    static final KeyMapping PLAIN = Platform.key("plain", InputConstants.KEY_TAB, true, false);
    /** Held while a chest is opened, the plain GUI comes up at once. Not bound: sneaking does that. */
    static final KeyMapping PLAIN_HOLD = Platform.key("plain_hold", InputConstants.UNKNOWN.getValue(), false, false);
    static final KeyMapping[] KEYS = {TURN, SORT, SEARCH, PLAIN, PLAIN_HOLD};

    /** The block the local player last used: the menu that opens next belongs to it. */
    private static BlockPos lastUsed;
    private static long lastUsedAt;

    /** The plain GUI last opened of a storage that can be shown in the world, and where that is: {@link #PLAIN} goes to it and back. */
    @Nullable private static AbstractContainerScreen<?> plain;
    private static BlockPos plainAt;
    /** {@link #PLAIN} is down since it was last heeded: its repeats are not to switch to and fro. */
    private static boolean held;

    private Chest3D() {}

    static void tick() {
        if (held && Mc.released(Platform.keyOf(PLAIN))) held = false;
        if (Minecraft.getInstance().screen instanceof ChestViewScreen screen) lookAnew(screen);
        Onlooker.tick();
    }

    /** For the demo: how often {@link #lookAnew} had to. */
    static int anew;

    /** Something has come in the camera's way, another player put a block on the open chest: it is looked into from elsewhere then, or shown in the plain GUI. */
    private static void lookAnew(ChestViewScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || plain == null || plain.getMenu() != screen.getMenu() || !screen.view().blocked(mc.level)) return;
        anew++;
        Screen shown = inWorld(plain, plainAt, true);
        screen.view().lidStays = true;
        mc.setScreen(shown != null ? shown : plain);
    }

    /** Whether the key pressed is this one, with what is to be held with it (Ctrl). */
    static boolean pressed(KeyMapping mapping, int key, int scanCode, int modifiers) {
        return Mc.matches(mapping, key, scanCode) && Platform.with(mapping, modifiers);
    }

    /** Whether {@link #PLAIN} is pressed anew, and not held on. */
    static boolean pressedAnew() {
        boolean anew = !held;
        held = true;
        return anew;
    }

    /** A key in any screen; true: it was ours. In the plain GUI of a storage, {@link #PLAIN} shows it in the world (again). */
    static boolean keyIn(Screen screen, int key, int scanCode, int modifiers) {
        if (screen != plain || !pressed(PLAIN, key, scanCode, modifiers)) return false;
        Screen shown = pressedAnew() ? inWorld(plain, plainAt, true) : null;
        if (shown != null) Minecraft.getInstance().setScreen(shown);
        return true;
    }

    static void used(BlockPos pos) {
        lastUsed = pos;
        lastUsedAt = Util.getMillis();
    }

    /** Whether a storage has just been used, to be opened: what is held is not used then (that is for sneaking). */
    static boolean opens() {
        Minecraft mc = Minecraft.getInstance();
        return lastUsed != null && Util.getMillis() - lastUsedAt < 500 && mc.level != null && mc.player != null && Chest3DConfig.ENABLED.get()
                && ChestView.hideable(mc.level.getBlockState(lastUsed).getBlock())
                && !(mc.player.isSecondaryUseActive() && !(mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty()));
    }

    /** The screen to open in place of this one: the view in the world for a storage's, else itself. */
    @Nullable
    static Screen opening(@Nullable Screen opened) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = lastUsed;
        lastUsed = null;
        if (!(opened instanceof AbstractContainerScreen<?> screen) || pos == null || mc.level == null
                || !(screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen || ModStorages.lidded(mc.level, pos)
                || mc.level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.AbstractChestBlock<?>) || Util.getMillis() - lastUsedAt > 2000 || !Chest3DConfig.ENABLED.get()
                || mc.level == null || mc.player == null) return opened;
        plain = screen;
        plainAt = pos;
        // Its key held keeps the plain GUI; without one, sneaking (with an empty hand, or the chest would not open).
        Screen shown = (PLAIN_HOLD.isUnbound() ? mc.player.isShiftKeyDown() : PLAIN_HOLD.isDown()) ? null : inWorld(screen, pos, false);
        return shown != null ? shown : opened;
    }

    /** The menu of {@code screen} in the world; null: not a storage shown there, or no free place to look at it from. {@code open}: its lid is up already. */
    @Nullable
    private static Screen inWorld(AbstractContainerScreen<?> screen, BlockPos pos, boolean open) {
        Minecraft mc = Minecraft.getInstance();
        ChestView view = ChestView.create(mc.level, pos, screen.getMenu(), mc.player.getEyePosition());
        if (view == null) return null;
        if (open) view.goOnFrom(ChestView.current);
        ChestView.show(view);
        return new ChestViewScreen(screen.getMenu(), mc.player.getInventory(), screen.getTitle(), view, screen);
    }

    // ---- the camera, on its way between the player's eyes (0) and the open chest (1)

    static float blend() {
        ChestView view = ChestView.current;
        return view == null || ChestView.iconShot ? 0 : view.blend();
    }

    static float yaw(float own, float k) {
        ChestView view = ChestView.current;
        return view == null ? own : own + Mth.wrapDegrees(view.yawNow() - own) * k;
    }

    static float pitch(float own, float k) {
        ChestView view = ChestView.current;
        return view == null ? own : Mth.lerp(k, own, view.pitchNow());
    }

    static Vec3 position(Vec3 own, float k) {
        ChestView view = ChestView.current;
        return view == null ? own : own.lerp(view.eye(own), k);
    }

    static float fov(float own, float k) {
        ChestView view = ChestView.current;
        return view == null ? own : (view.fov = Mth.lerp(k, own, view.fovNow()));
    }
}
