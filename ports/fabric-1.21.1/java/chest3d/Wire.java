package chest3d;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** The server's side of the network. Not in {@link Platform}: that is the client's, and a server has none of its classes. */
final class Wire {
    private Wire() {}

    static boolean hears(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, FabricMod.ShownPayload.TYPE);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        ServerPlayNetworking.send(player, new FabricMod.ShownPayload(shown));
    }
}
