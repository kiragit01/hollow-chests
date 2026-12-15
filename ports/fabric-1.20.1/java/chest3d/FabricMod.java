package chest3d;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;

/** Both sides, for Fabric: {@link Rummage}'s messages. */
public final class FabricMod implements ModInitializer {
    static final ResourceLocation REPORT = Stacks.id("report_2"), SHOWN = Stacks.id("shown_2");

    @Override
    public void onInitialize() {
        ServerPlayNetworking.registerGlobalReceiver(REPORT, (server, player, handler, b, sender) -> {
            Rummage.Report report = Rummage.Report.read(b);
            server.execute(() -> Rummage.pass(report, player));
        });
    }

    /** The client's. */
    static void hearShown() {
        ClientPlayNetworking.registerGlobalReceiver(SHOWN, (mc, handler, b, sender) -> {
            Rummage.Shown shown = Rummage.Shown.read(b);
            mc.execute(() -> Onlooker.hear(shown));
        });
    }
}
