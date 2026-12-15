package chest3d;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Both sides, for Fabric: {@link Rummage}'s messages. */
public final class FabricMod implements ModInitializer {
    record ReportPayload(Rummage.Report report) implements CustomPacketPayload {
        static final Type<ReportPayload> TYPE = new Type<>(Stacks.id("report_2"));
        static final StreamCodec<RegistryFriendlyByteBuf, ReportPayload> CODEC = StreamCodec.of((b, p) -> p.report.write(b), b -> new ReportPayload(Rummage.Report.read(b)));

        @Override
        public Type<ReportPayload> type() {
            return TYPE;
        }
    }

    record ShownPayload(Rummage.Shown shown) implements CustomPacketPayload {
        static final Type<ShownPayload> TYPE = new Type<>(Stacks.id("shown_2"));
        static final StreamCodec<RegistryFriendlyByteBuf, ShownPayload> CODEC = StreamCodec.of((b, p) -> p.shown.write(b), b -> new ShownPayload(Rummage.Shown.read(b)));

        @Override
        public Type<ShownPayload> type() {
            return TYPE;
        }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(ReportPayload.TYPE, ReportPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShownPayload.TYPE, ShownPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ReportPayload.TYPE, (p, context) -> Rummage.pass(p.report, context.player()));
    }

    /** The client's. */
    static void hearShown() {
        ClientPlayNetworking.registerGlobalReceiver(ShownPayload.TYPE, (p, context) -> Onlooker.hear(p.shown));
    }
}
