package chest3d;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Both sides, for Forge: {@link Rummage}'s messages. */
@Mod(Rummage.MODID)
public final class ForgeMod {
    private static final String VERSION = "1";
    /** Optional: neither side has to have the mod. */
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(Stacks.id("main_2"), () -> VERSION, // a new name (1.2.0: up to 108 slots): an older one is missing to it, no mismatch
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    public ForgeMod() {
        CHANNEL.messageBuilder(Rummage.Report.class, 0, NetworkDirection.PLAY_TO_SERVER).encoder(Rummage.Report::write).decoder(Rummage.Report::read)
                .consumerMainThread((report, context) -> Rummage.pass(report, context.get().getSender())).add();
        CHANNEL.messageBuilder(Rummage.Shown.class, 1, NetworkDirection.PLAY_TO_CLIENT).encoder(Rummage.Shown::write).decoder(Rummage.Shown::read)
                .consumerMainThread((shown, context) -> Onlooker.hear(shown)).add();
        if (FMLEnvironment.dist.isClient()) ForgeClient.start(FMLJavaModLoadingContext.get().getModEventBus());
    }
}
