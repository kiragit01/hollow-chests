package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.level.ServerPlayer;

/** What the mod needs of its loader, for Fabric on Minecraft 26. */
final class Platform {
    private Platform() {}

    static boolean isLoaded(String mod) {
        return FabricLoader.getInstance().isModLoaded(mod);
    }

    static KeyMapping turnKey() {
        return new KeyMapping("key." + Rummage.MODID + ".turn", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, KeyMapping.Category.register(Stacks.id(Rummage.MODID)));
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

    static boolean hears(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, FabricMod.ShownPayload.TYPE);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        ServerPlayNetworking.send(player, new FabricMod.ShownPayload(shown));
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
