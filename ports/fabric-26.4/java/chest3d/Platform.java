package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

/** What the mod needs of its loader, for Fabric on Minecraft 26. */
final class Platform {
    /** Registered once: a second register of it throws. */
    private static final KeyMapping.Category KEYS = KeyMapping.Category.register(Stacks.id(Rummage.MODID));

    private Platform() {}

    static boolean isLoaded(String mod) {
        return FabricLoader.getInstance().isModLoaded(mod);
    }

    static KeyMapping key(String name, int code, boolean onScreen, boolean ctrl) {
        return new KeyMapping("key." + Rummage.MODID + "." + name, InputConstants.Type.KEYBOARD, code, KEYS);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping);
    }

    /**
     * Whether Ctrl was held, for a key that needs it ({@code modifiers}: the game's).
     * shortcut: the game has no keys with Ctrl here, so the ones that come with it need it only as long as they are the
     * default ones, and a key of the player's own is pressed by itself; a setting for it if somebody wants Ctrl with theirs.
     */
    static boolean with(KeyMapping mapping, int modifiers) {
        return !withCtrl(mapping) || (modifiers & InputConstants.MOD_CONTROL) != 0;
    }

    private static boolean withCtrl(KeyMapping mapping) {
        return (mapping == Chest3D.SORT || mapping == Chest3D.SEARCH) && mapping.isDefault();
    }

    static net.minecraft.network.chat.Component nameOf(KeyMapping mapping) {
        return withCtrl(mapping) ? net.minecraft.network.chat.Component.literal("Ctrl + ").append(mapping.getTranslatedKeyMessage()) : mapping.getTranslatedKeyMessage();
    }

    // ---- the network

    /** Whether the server has the mod. */
    static boolean serverHears() {
        return ClientPlayNetworking.canSend(FabricMod.ReportPayload.TYPE);
    }

    static void tellServer(Rummage.Report report) {
        ClientPlayNetworking.send(new FabricMod.ReportPayload(report));
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        ClientTickEvents.START_CLIENT_TICK.register(mc -> before.run());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> after.run());
    }

    /** By the tick: no films are taken in this version, only acted. */
    static void onFrame(Runnable before, Runnable after) {
        ClientTickEvents.START_CLIENT_TICK.register(mc -> before.run());
    }
}
