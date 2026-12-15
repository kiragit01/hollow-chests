package chest3d;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Both sides, for NeoForge: {@link Rummage}'s messages. */
@Mod(Rummage.MODID)
public final class NeoForgeMod {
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

    public NeoForgeMod(IEventBus modBus) {
        // optional: neither side has to have the mod
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional()
                .playToServer(ReportPayload.TYPE, ReportPayload.CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer player) Rummage.pass(p.report, player);
                })
                .playToClient(ShownPayload.TYPE, ShownPayload.CODEC, (p, context) -> Onlooker.hear(p.shown)));
    }
}
