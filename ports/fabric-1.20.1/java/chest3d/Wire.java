package chest3d;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** The server's side of the network. Not in {@link Platform}: that is the client's, and a server has none of its classes. */
final class Wire {
    private Wire() {}

    static boolean hears(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, FabricMod.SHOWN);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        FriendlyByteBuf b = PacketByteBufs.create();
        shown.write(b);
        ServerPlayNetworking.send(player, FabricMod.SHOWN, b);
    }
}
