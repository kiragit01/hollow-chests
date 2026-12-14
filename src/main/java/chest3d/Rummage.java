package chest3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.phys.HitResult;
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
        long filled = 0;
        if (r.open) {
            AbstractContainerMenu menu = player.containerMenu;
            if (player.isSpectator() || player.isInvisible() || !isOf(menu, player, r.pos)) return;
            // an ender chest's insides are its owner's alone: the others see the hand and what it holds, not even which slots are taken
            boolean own = menu.getSlot(0).container instanceof PlayerEnderChestContainer;
            int slots = own ? 0 : Math.min(MOST, menu.slots.size() - 36);
            for (int i = 0; i < slots; i++) if (menu.getSlot(i).hasItem()) filled |= r.filled & 1L << i;
            if (!menu.getCarried().isEmpty()) filled |= r.filled & 1L << 63;
            for (Place p : r.places) {
                if (p.slot >= slots) continue;
                places.add(p);
                stacks.add(outside(p.slot < 0 ? menu.getCarried() : menu.getSlot(p.slot).getItem()));
            }
        }
        Shown shown = new Shown(player.getId(), new Report(r.pos, r.facing, r.open, filled, r.hand, places), stacks);
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.distanceToSqr(player) < SEEN_FROM * SEEN_FROM && other.connection.hasChannel(Shown.TYPE)
                    && (!r.open || sees(other, player.getEyePosition()) || sees(other, Vec3.atBottomCenterOf(r.pos).add(0, 1.1, 0)))) {
                PacketDistributor.sendToPlayer(other, shown);
            }
        }
    }

    /** Whether the menu is of the storage block at {@code pos}, and not of something else shown as a chest (another's inventory, a server's own menu). */
    private static boolean isOf(AbstractContainerMenu menu, ServerPlayer player, BlockPos pos) {
        if (!(menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu) || !menu.stillValid(player)) return false;
        BlockEntity block = player.level().getBlockEntity(pos);
        Container container = menu.getSlot(0).container;
        return block != null && (container == block || container instanceof CompoundContainer both && block instanceof Container half && both.contains(half)
                || container instanceof PlayerEnderChestContainer ender && block instanceof EnderChestBlockEntity chest && ender.isActiveChest(chest));
    }

    /** The stack as it looks from outside: the item, how many, and only those of its components that are drawn. */
    private static ItemStack outside(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(stack.getItem(), stack.getCount());
        s.copyFrom(stack, DataComponents.DYED_COLOR, DataComponents.TRIM, DataComponents.CUSTOM_MODEL_DATA, DataComponents.BANNER_PATTERNS,
                DataComponents.BASE_COLOR, DataComponents.PROFILE, DataComponents.UNBREAKABLE);
        if (stack.hasFoil()) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) s.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(potion.getColor()), List.of())); // its color alone
        return s;
    }

    /** No wall between: what is in a chest is told to nobody who could not look at it. */
    private static boolean sees(ServerPlayer other, Vec3 point) {
        return other.level().clip(new ClipContext(other.getEyePosition(), point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, other)).getType() == HitResult.Type.MISS;
    }
}
