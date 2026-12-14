package chest3d;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** The server's side of the network. Not in {@link Platform}: that is the client's, and a server has none of its classes. */
final class Wire {
    private Wire() {}

    static boolean hears(ServerPlayer player) {
        return player.connection.hasChannel(NeoForgeMod.ShownPayload.TYPE);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        PacketDistributor.sendToPlayer(player, new NeoForgeMod.ShownPayload(shown));
    }
}
