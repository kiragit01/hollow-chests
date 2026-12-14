package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** What the mod needs of its loader, for NeoForge on Minecraft 26. */
final class Platform {
    static final KeyMapping.Category KEYS = new KeyMapping.Category(Stacks.id(Rummage.MODID));

    private Platform() {}

    static boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    static KeyMapping turnKey() {
        return new KeyMapping("key." + Rummage.MODID + ".turn", KeyConflictContext.GUI, InputConstants.Type.KEYBOARD, InputConstants.KEY_R, KEYS);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return mapping.getKey();
    }

    // ---- the network

    /** Whether the server has the mod. */
    static boolean serverHears() {
        return Minecraft.getInstance().getConnection() != null && Minecraft.getInstance().getConnection().hasChannel(NeoForgeMod.ReportPayload.TYPE);
    }

    static void tellServer(Rummage.Report report) {
        ClientPacketDistributor.sendToServer(new NeoForgeMod.ReportPayload(report));
    }

    static boolean hears(ServerPlayer player) {
        return player.connection.hasChannel(NeoForgeMod.ShownPayload.TYPE);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        PacketDistributor.sendToPlayer(player, new NeoForgeMod.ShownPayload(shown));
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> before.run());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> after.run());
    }

    static void onFrame(Runnable before, Runnable after) {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> before.run());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> after.run());
    }
}
