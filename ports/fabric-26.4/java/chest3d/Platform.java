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

    static KeyMapping key(String name, int code, boolean onScreen) {
        return new KeyMapping("key." + Rummage.MODID + "." + name, InputConstants.Type.KEYBOARD, code, KEYS);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping);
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
