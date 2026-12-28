package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/** What the mod needs of its loader, for NeoForge on Minecraft 26. */
final class Platform {
    static final KeyMapping.Category KEYS = new KeyMapping.Category(Stacks.id(Rummage.MODID));

    private Platform() {}

    static boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    /** {@code onScreen}: for an open chest, else for the game itself. */
    static KeyMapping key(String name, int code, boolean onScreen) {
        return new KeyMapping("key." + Rummage.MODID + "." + name, onScreen ? KeyConflictContext.GUI : KeyConflictContext.IN_GAME, InputConstants.Type.KEYBOARD, code, KEYS);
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
