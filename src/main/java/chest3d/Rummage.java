package chest3d;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Both sides: what a player does in an open chest, passed on to the players near. Their client tells the server where
 * the hand and the items are ({@link Report}); the server adds what the items are, from the menu it has open for that
 * player, and sends it on ({@link Shown}). A server without the mod, and players without it, get nothing of this.
 */
public final class Rummage {
    static final String MODID = "hollowchests"; // here: Chest3D is the client's
    /** The most slots a chest has (Iron Chests' largest); bit {@code MOST} of the filled ones is the hand's. */
    static final int MOST = 108;
    /** How far off a player is shown it, and how far from the block its user can be (blocks). */
    private static final double SEEN_FROM = 48, REACH = 12;

    /** Where an item is, from the chest's block ({@link Report#pos}), how turned, how large it is drawn, and whether it lies at rest. Slot -1: in the hand. */
    record Place(int slot, float size, Vec3 at, Quaternionf rot, boolean still) {
        private static void write(FriendlyByteBuf b, Place p) {
            b.writeByte(p.slot);
            b.writeFloat(p.size);
            b.writeVector3f(p.at.toVector3f());
            b.writeQuaternion(p.rot);
            b.writeBoolean(p.still);
        }

        private static Place read(FriendlyByteBuf b) {
            return new Place(b.readByte(), b.readFloat(), new Vec3(b.readVector3f()), b.readQuaternion(), b.readBoolean());
        }
    }

    /**
     * The chest at {@code pos} as its user has it: which slots have an item lying there ({@code filled}, a bit each),
     * those that have moved or changed since the last report ({@code places}), the hand. {@code open} false: shut.
     * {@code ask}: only to be told how the items lie there, just opened. {@code laid}: they lie as the player has laid them, to be kept
     * for the next one (and not in rows, physics off).
     */
    record Report(BlockPos pos, Direction facing, boolean open, boolean ask, boolean laid, BitSet filled, @Nullable Vec3 hand, List<Place> places) {
        void write(FriendlyByteBuf b) {
            b.writeBlockPos(pos);
            b.writeEnum(facing);
            b.writeBoolean(open);
            b.writeBoolean(ask);
            b.writeBoolean(laid);
            b.writeFixedBitSet(filled, MOST + 1);
            b.writeNullable(hand, (o, v) -> o.writeVector3f(v.toVector3f()));
            b.writeVarInt(places.size());
            for (Place p : places) Place.write(b, p);
        }

        static Report read(FriendlyByteBuf b) {
            BlockPos pos = b.readBlockPos();
            Direction facing = b.readEnum(Direction.class);
            boolean open = b.readBoolean(), ask = b.readBoolean(), laid = b.readBoolean();
            BitSet filled = b.readFixedBitSet(MOST + 1);
            Vec3 hand = b.readNullable(i -> new Vec3(i.readVector3f()));
            int n = b.readVarInt();
            if (n < 0 || n > MOST + 1) throw new DecoderException("too many items of a chest: " + n);
            List<Place> places = new ArrayList<>();
            while (n-- > 0) places.add(Place.read(b));
            return new Report(pos, facing, open, ask, laid, filled, hand, places);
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

    /** A player's report, with the stacks of its places. To that player: what was asked for. */
    record Shown(int player, Report report, List<ItemStack> stacks) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(player);
            report.write(b);
            Stacks.writeStacks(b, stacks);
        }

        static Shown read(FriendlyByteBuf b) {
            return new Shown(b.readVarInt(), Report.read(b), Stacks.readStacks(b));
        }
    }

    private Rummage() {}

    /** On the server: what this player reports goes on to those who can see it. */
    static void pass(Report r, ServerPlayer player) {
        if (!r.sound() || r.pos.distToCenterSqr(player.position()) > REACH * REACH) return;
        List<Place> places = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        BitSet filled = new BitSet();
        if (r.open) {
            AbstractContainerMenu menu = player.containerMenu;
            boolean of = !player.isSpectator() && isOf(menu, player, r.pos);
            if (r.ask && !of) { // (Lootr's chests: one's own inside) nothing to tell, at once: the items are not to wait for it
                Wire.tell(player, new Shown(player.getId(), new Report(r.pos, r.facing, true, true, false, new BitSet(), null, places), stacks));
                return;
            }
            if (!of) return;
            // an ender chest's insides are its owner's alone: the others see the hand and what it holds, not even which slots are taken
            boolean own = menu.getSlot(0).container instanceof PlayerEnderChestContainer;
            int slots = own ? 0 : Math.min(MOST, slots(menu));
            ServerLevel level = player.serverLevel();
            boolean box = boxAt(level, r.pos) != null;
            BlockPos[] blocks = blocks(level.getBlockState(r.pos), r.pos, slots);
            LayoutData kept = LayoutData.of(level), boxes = LayoutData.of(level.getServer().overworld());
            if (r.ask) {
                List<ItemStack> items = menu.slots.subList(0, slots).stream().map(Slot::getItem).toList();
                Layouts.Saved[] lay = own ? new Layouts.Saved[0] : !box ? null
                        : boxes.layouts.boxes.open(dimension(level), r.pos, r.facing, items, (name, pos) -> {
                            for (ServerLevel l : level.getServer().getAllLevels()) if (dimension(l).equals(name)) return boxAt(l, pos);
                            return null;
                        });
                if (box) boxes.setDirty();
                Layouts.tell(lay != null ? lay : kept.layouts.known(blocks, slots), items, places, stacks);
                Wire.tell(player, new Shown(player.getId(), new Report(r.pos, r.facing, true, true, false, new BitSet(), null, places), stacks));
                return;
            }
            for (int i = 0; i < slots; i++) if (menu.getSlot(i).hasItem() && r.filled.get(i)) filled.set(i);
            if (!menu.getCarried().isEmpty() && r.filled.get(MOST)) filled.set(MOST);
            for (Place p : r.places) {
                if (p.slot >= slots) continue;
                places.add(p);
                stacks.add(Stacks.outside(p.slot < 0 ? menu.getCarried() : menu.getSlot(p.slot).getItem()));
            }
            if (!own && r.laid) {
                if (box) boxes.layouts.boxes.keep(dimension(level), r.pos, r.facing, Layouts.heard(boxes.layouts.boxes.at(dimension(level), r.pos), slots, filled, places, stacks));
                else kept.layouts.keep(blocks, Layouts.heard(kept.layouts.known(blocks, slots), slots, filled, places, stacks));
                (box ? boxes : kept).setDirty();
            }
            if (player.isInvisible()) return;
        }
        Shown shown = new Shown(player.getId(), new Report(r.pos, r.facing, r.open, false, false, filled, r.hand, places), stacks);
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.distanceToSqr(player) < SEEN_FROM * SEEN_FROM && Wire.hears(other)
                    && (!r.open || sees(other, player.getEyePosition()) || sees(other, Vec3.atBottomCenterOf(r.pos).add(0, 1.1, 0)))) {
                Wire.tell(other, shown);
            }
        }
    }

    /** The blocks of the storage whose first one this is, as {@link ChestView}'s: the other half of a double chest too. */
    private static BlockPos[] blocks(BlockState state, BlockPos pos, int slots) {
        return slots != 54 || !state.hasProperty(ChestBlock.TYPE) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE ? new BlockPos[]{pos}
                : new BlockPos[]{pos, pos.relative(ChestBlock.getConnectedDirection(state))};
    }

    /** The shulker box that stands there; null: none, or the level is not loaded there. */
    static Boxes.Standing boxAt(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock ? new Boxes.Standing(level.getChunkAt(pos), level.getBlockEntity(pos)) : null;
    }

    static String dimension(Level level) {
        return level.dimension().location().toString();
    }

    /** How many slots of {@code menu} are its storage's: the first ones, before the player's own 36. Another mod may have put more after those (yyz's backpack: 256). */
    static int slots(AbstractContainerMenu menu) {
        int first = 0;
        while (first < menu.slots.size() && !(menu.getSlot(first).container instanceof Inventory)) first++;
        return Math.min(first, menu.slots.size() - 36);
    }

    /** Whether the menu is of the storage block at {@code pos}, and not of something else shown as a chest (another's inventory, a server's own menu). */
    private static boolean isOf(AbstractContainerMenu menu, ServerPlayer player, BlockPos pos) {
        if (menu.slots.isEmpty() || !menu.stillValid(player)) return false;
        BlockEntity block = player.level().getBlockEntity(pos);
        Container container = menu.getSlot(0).container;
        // another mod's menu (Iron Chests') only of its block's own container, its slots first
        if (!(menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu)) return block instanceof Container own && container == own && slots(menu) == own.getContainerSize();
        return block != null && (container == block || container instanceof CompoundContainer both && block instanceof Container half && both.contains(half)
                || container instanceof PlayerEnderChestContainer ender && block instanceof EnderChestBlockEntity chest && ender.isActiveChest(chest));
    }

    /** No wall between: what is in a chest is told to nobody who could not look at it. */
    private static boolean sees(ServerPlayer other, Vec3 point) {
        return other.level().clip(new ClipContext(other.getEyePosition(), point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, other)).getType() == HitResult.Type.MISS;
    }
}
