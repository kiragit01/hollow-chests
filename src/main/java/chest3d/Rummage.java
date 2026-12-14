package chest3d;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Quaternionf;

/**
 * Both sides: what a player does in an open chest, passed on to the players near. Their client tells the server where
 * the hand and the items are ({@link Report}); the server adds what the items are, from the menu it has open for that
 * player, and sends it on ({@link Shown}). A server without the mod, and players without it, get nothing of this.
 */
@Mod(Rummage.MODID)
public final class Rummage {
    static final String MODID = "hollowchests"; // not Chest3D's: that class is the client's
    private static final int MOST = 54;
    /** How far off a player is shown it, and how far from the block its user can be (blocks). */
    private static final double SEEN_FROM = 48, REACH = 12;

    /** Where an item is, from the chest's block ({@link Report#pos}), how turned, and how large it is drawn. Slot -1: in the hand. */
    record Place(int slot, float size, Vec3 at, Quaternionf rot) {
        static final StreamCodec<FriendlyByteBuf, Place> CODEC = StreamCodec.of((b, p) -> {
            b.writeByte(p.slot);
            b.writeFloat(p.size);
            b.writeVector3f(p.at.toVector3f());
            b.writeQuaternion(p.rot);
        }, b -> new Place(b.readByte(), b.readFloat(), new Vec3(b.readVector3f()), b.readQuaternion()));
    }

    /**
     * The chest at {@code pos} as its user has it: which slots have an item lying there ({@code filled}, a bit each),
     * those that have moved or changed since the last report ({@code places}), the hand. {@code open} false: shut.
     */
    record Report(BlockPos pos, Direction facing, boolean open, long filled, @Nullable Vec3 hand, List<Place> places) implements CustomPacketPayload {
        static final Type<Report> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MODID, "report"));
        static final StreamCodec<FriendlyByteBuf, Report> CODEC = StreamCodec.of((b, r) -> {
            b.writeBlockPos(r.pos);
            b.writeEnum(r.facing);
            b.writeBoolean(r.open);
            b.writeLong(r.filled);
            b.writeNullable(r.hand, (o, v) -> o.writeVector3f(v.toVector3f()));
            b.writeCollection(r.places, Place.CODEC);
        }, b -> new Report(b.readBlockPos(), b.readEnum(Direction.class), b.readBoolean(), b.readLong(), b.readNullable(i -> new Vec3(i.readVector3f())),
                b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MOST + 1), Place.CODEC)));

        @Override
        public Type<Report> type() {
            return TYPE;
        }

        /** Nothing in it that would upset whoever draws it. */
        private boolean sound() {
            if (hand != null && !near(hand)) return false;
            for (Place p : places) {
                float q = p.rot.lengthSquared();
                if (p.slot < -1 || !(p.size > 0 && p.size < 2) || !near(p.at) || !(q > 0.9f && q < 1.1f)) return false;
            }
            return true;
        }

        private static boolean near(Vec3 v) {
            return v.lengthSqr() < REACH * REACH; // false for NaN too
        }
    }

    /** A player's report, with the stacks of its places. */
    record Shown(int player, Report report, List<ItemStack> stacks) implements CustomPacketPayload {
        static final Type<Shown> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MODID, "shown"));
        static final StreamCodec<RegistryFriendlyByteBuf, Shown> CODEC = StreamCodec.of((b, s) -> {
            b.writeVarInt(s.player);
            Report.CODEC.encode(b, s.report);
            ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(b, s.stacks);
        }, b -> new Shown(b.readVarInt(), Report.CODEC.decode(b), ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(b)));

        @Override
        public Type<Shown> type() {
            return TYPE;
        }
    }

    public Rummage(IEventBus modBus) {
        // optional: neither side has to have the mod
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional()
                .playToServer(Report.TYPE, Report.CODEC, Rummage::pass)
                .playToClient(Shown.TYPE, Shown.CODEC, (shown, context) -> Onlooker.hear(shown)));
    }

    private static void pass(Report r, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !r.sound() || r.pos.distToCenterSqr(player.position()) > REACH * REACH) return;
        List<Place> places = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        if (r.open) {
            AbstractContainerMenu menu = player.containerMenu;
            if (!(menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu)) return;
            // an ender chest's insides are its owner's alone: the others see the hand and what it holds
            boolean own = menu instanceof ChestMenu chest && chest.getContainer() instanceof PlayerEnderChestContainer;
            int slots = menu.slots.size() - 36;
            for (Place p : r.places) {
                if (p.slot >= slots || own && p.slot >= 0) continue;
                places.add(p);
                stacks.add((p.slot < 0 ? menu.getCarried() : menu.getSlot(p.slot).getItem()).copy());
            }
        }
        Shown shown = new Shown(player.getId(), new Report(r.pos, r.facing, r.open, r.filled, r.hand, places), stacks);
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.distanceToSqr(player) < SEEN_FROM * SEEN_FROM && other.connection.hasChannel(Shown.TYPE)) {
                PacketDistributor.sendToPlayer(other, shown);
            }
        }
    }
}
