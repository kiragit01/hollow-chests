package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Other players at their open chests, see {@link Rummage}: tells of the own one, and shows theirs. Their chest is drawn
 * hollow with the items as they have them, the carried item moves in it, and the player leans over with an arm to it.
 */
final class Onlooker {
    /** Ticks between two reports, and between two that tell of everything (for who has only just come near). */
    private static final int EVERY = 2, WHOLE = 20;
    /** A player not heard of for so long is shown no more; a shut chest is, until its lid is down. */
    private static final long LOST_MS = 3000, SHUT_MS = 450;

    private static final class Piece {
        ItemStack stack;
        Pile.Look look;
        Vec3 at, to;
        final Quaternionf rot = new Quaternionf(), rotTo = new Quaternionf();
    }

    /** One player's open chest. */
    private static final class Seen {
        final int player;
        final ChestView view;
        /** By slot; the last one: in the hand. */
        final Piece[] pieces = new Piece[Rummage.MOST + 1];
        @Nullable Vec3 hand, handTo;
        long heard = Util.getMillis(), shut = -1, moved = heard;

        Seen(int player, ChestView view) {
            this.player = player;
            this.view = view;
        }

        /** Everything on its way to where it was last heard of. */
        void move() {
            long now = Util.getMillis();
            float k = 1 - (float) Math.exp(-(now - moved) / 1000f * 14);
            moved = now;
            if (handTo != null) hand = hand == null ? handTo : hand.lerp(handTo, k);
            for (Piece p : pieces) {
                if (p == null) continue;
                p.at = p.at.lerp(p.to, k);
                p.rot.slerp(p.rotTo, k);
            }
        }
    }

    /** By the player's id. Read by the threads that build the level's sections too. */
    private static final Map<Integer, Seen> SEEN = new ConcurrentHashMap<>();

    private Onlooker() {}

    // ---- the own chest, told of

    /** What was last told, by slot (the last one: the hand's); whose view it was. */
    private static final Rummage.Place[] told = new Rummage.Place[Rummage.MOST + 1];
    private static final ItemStack[] toldStacks = new ItemStack[Rummage.MOST + 1];
    @Nullable private static ChestView tellingOf;
    @Nullable private static Vec3 toldHand;
    private static java.util.BitSet toldFilled = new java.util.BitSet();
    private static int ticks;
    /** For the demo: as on a server without the mod. */
    static boolean alone;

    /** Asks the server how the items of a chest just opened were left; false: there is nobody to ask. */
    static boolean ask(ChestView view) {
        if (alone || !Platform.serverHears()) return false;
        Platform.tellServer(new Rummage.Report(view.blocks[0], view.facing, true, true, false, new java.util.BitSet(), null, List.of()));
        return true;
    }

    private static void tell() {
        Minecraft mc = Minecraft.getInstance();
        ChestView view = mc.screen instanceof ChestViewScreen screen ? screen.view() : null;
        if (alone || !Platform.serverHears()) {
            tellingOf = null;
            return;
        }
        if (tellingOf != null && tellingOf != view) {
            Platform.tellServer(new Rummage.Report(tellingOf.blocks[0], tellingOf.facing, false, false, false, new java.util.BitSet(), null, List.of()));
            tellingOf = null;
        }
        if (view == null || view.pile.asLeft == null) return; // (told with nobody near too: the server keeps how the items lie. Not before they do: it would forget)
        boolean whole = tellingOf == null || ticks % WHOLE == 0;
        if (!whole && ticks % EVERY != 0) return;
        tellingOf = view;
        Vec3 origin = view.origin();
        List<Rummage.Place> places = new ArrayList<>();
        java.util.BitSet filled = new java.util.BitSet();
        for (int i = 0; i < told.length; i++) {
            boolean inHand = i == told.length - 1;
            Pile.Body b = inHand ? view.pile.flying != null ? view.pile.flying : view.pile.parked ? null : view.pile.held : i < view.slots ? view.pile.bodies[i] : null;
            if (b == null) {
                told[i] = null;
                continue;
            }
            if (!inHand) filled.set(i);
            ItemStack stack = inHand ? view.menu.getCarried() : view.menu.getSlot(i).getItem();
            Rummage.Place now = new Rummage.Place(inHand ? -1 : i, b.look.size(), b.pos.subtract(origin), new Quaternionf(b.rigid.rot), b.rigid.asleep), was = told[i];
            if (!whole && was != null && was.size() == now.size() && was.still() == now.still() && was.at().distanceToSqr(now.at()) < 1e-6 && Math.abs(was.rot().dot(now.rot())) > 0.99995f
                    && ItemStack.matches(toldStacks[i], stack)) continue;
            told[i] = now;
            toldStacks[i] = stack.copy();
            places.add(now);
        }
        if (told[told.length - 1] != null) filled.set(Rummage.MOST); // the hand has something
        Vec3 hand = view.reaching() == null ? null : view.reaching().subtract(origin);
        if (!whole && places.isEmpty() && filled.equals(toldFilled) && (hand == null || toldHand != null && hand.distanceToSqr(toldHand) < 1e-5)) return;
        toldHand = hand;
        toldFilled = filled;
        Platform.tellServer(new Rummage.Report(view.blocks[0], view.facing, true, false, Chest3DConfig.PHYSICS.get(), filled, hand, places));
    }

    // ---- the others', shown

    static void hear(Rummage.Shown shown) {
        Minecraft mc = Minecraft.getInstance();
        Rummage.Report r = shown.report();
        if (r.ask()) {
            ChestView own = mc.screen instanceof ChestViewScreen screen ? screen.view() : null;
            if (own != null && own.blocks[0].equals(r.pos())) own.pile.answer(own, own.origin(), r.places(), shown.stacks());
            return;
        }
        Seen seen = SEEN.get(shown.player());
        if (mc.level == null || !Chest3DConfig.ENABLED.get()) return;
        if (!r.open()) {
            if (seen != null && seen.shut < 0) seen.shut = Util.getMillis();
            return;
        }
        if (seen == null || seen.shut >= 0 || !seen.view.blocks[0].equals(r.pos())) {
            ChestView view = ChestView.of(mc.level, r.pos(), r.facing(), null);
            if (view == null) return;
            if (seen != null) end(seen);
            SEEN.put(shown.player(), seen = new Seen(shown.player(), view));
            view.redraw();
        }
        seen.heard = Util.getMillis();
        Vec3 origin = seen.view.origin();
        seen.handTo = r.hand() == null ? null : origin.add(r.hand());
        for (int i = 0; i < seen.pieces.length; i++) if (!r.filled().get(i)) seen.pieces[i] = null;
        for (int i = 0; i < Math.min(r.places().size(), shown.stacks().size()); i++) {
            Rummage.Place p = r.places().get(i);
            ItemStack stack = shown.stacks().get(i);
            int slot = p.slot() < 0 ? Rummage.MOST : p.slot();
            if (slot >= seen.pieces.length || stack.isEmpty()) continue; // (a drag's preview: not in the slot yet)
            Piece piece = seen.pieces[slot];
            Vec3 to = origin.add(p.at());
            if (piece == null || !ItemStack.isSameItem(piece.stack, stack)) { // a new one: there at once
                piece = seen.pieces[slot] = new Piece();
                piece.at = to;
                piece.rot.set(p.rot());
            }
            piece.stack = stack;
            piece.look = Pile.Look.of(stack).sized(p.size());
            piece.to = to;
            piece.rotTo.set(p.rot()).normalize();
        }
    }

    private static void end(Seen seen) {
        SEEN.remove(seen.player, seen);
        if (Minecraft.getInstance().level != null) seen.view.redraw();
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            SEEN.clear();
            tellingOf = null;
            return;
        }
        ticks++;
        tell();
        long now = Util.getMillis();
        for (Seen seen : SEEN.values()) {
            BlockPos pos = seen.view.blocks[0];
            if (now - seen.heard > LOST_MS || seen.shut >= 0 && now - seen.shut > SHUT_MS || mc.level.getEntity(seen.player) == null
                    || ChestView.of(mc.level, pos, seen.view.facing, null) == null) end(seen); // (the block may be gone)
        }
    }

    /** The views of the other players' open chests. */
    static List<ChestView> views() {
        List<ChestView> views = new java.util.ArrayList<>();
        for (Seen seen : SEEN.values()) views.add(seen.view);
        return views;
    }

    /** The view of another player's open chest that this block is of, or null. */
    @Nullable
    static ChestView at(BlockPos pos) {
        for (Seen seen : SEEN.values()) if (seen.view.shows(pos)) return seen.view;
        return null;
    }

    /**
     * What the others have in the chest {@code view} at its first block: its items, when it is one of theirs, and what
     * each of them holds there (in the own chest too, when two are at it).
     */
    static void draw(ChestView view, PoseStack ps, MultiBufferSource buffers, Vec3 origin) {
        for (Seen seen : SEEN.values()) {
            if (!seen.view.shows(view.blocks[0])) continue;
            seen.move();
            for (int i = 0; i < seen.pieces.length; i++) {
                Piece p = seen.pieces[i];
                if (p == null || i < Rummage.MOST && seen.view != view) continue;
                Vec3 at = i < Rummage.MOST ? p.at.add(0, i * 7 % 54 * 0.00025, 0) : p.at;
                view.drawItem(ps, buffers, view.lightAt(at, view.inBox(at)), p.stack, p.look, at, origin, p.rot, i, -1);
            }
        }
    }

    /** For the demo: how many items are shown lying in another player's chest. */
    static int lying(BlockPos pos) {
        int n = 0;
        for (Seen seen : SEEN.values()) if (seen.view.shows(pos)) for (int i = 0; i < Rummage.MOST; i++) if (seen.pieces[i] != null) n++;
        return n;
    }

    /** For the demo: where each of them lies, by slot. */
    static Vec3[] places(BlockPos pos) {
        Vec3[] places = new Vec3[Rummage.MOST];
        for (Seen seen : SEEN.values()) if (seen.view.shows(pos)) for (int i = 0; i < Rummage.MOST; i++) if (seen.pieces[i] != null) places[i] = seen.pieces[i].to;
        return places;
    }

    /** For the demo: where what its player carries is shown, or null. */
    @Nullable
    static Vec3 carried(BlockPos pos) {
        for (Seen seen : SEEN.values()) if (seen.view.shows(pos) && seen.pieces[Rummage.MOST] != null) return seen.pieces[Rummage.MOST].at;
        return null;
    }

    // ---- the player at it

    /** Whether the player is drawn leaning over a chest, an arm to it. */
    static boolean leans(Entity player) {
        Seen seen = SEEN.get(player.getId());
        return seen != null && seen.hand != null && seen.shut < 0 && !player.isPassenger();
    }

    /** The right arm to the hand's place and the head after it, for one that {@link #leans}; the model is crouching. */
    static void pose(HumanoidModel<?> model, LivingEntity entity) {
        Seen seen = SEEN.get(entity.getId());
        if (seen == null || seen.hand == null) return;
        float partial = Mc.partialTick();
        // the model's frame: turned with the body, upside down, its shoulder joint 5 px to the side and 5 px down from the neck
        float turn = (float) Math.toRadians(180 - Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
        Vec3 d = seen.hand.subtract(entity.getPosition(partial));
        Vector3f to = d.toVector3f().rotateY(-turn).sub(0.29f, 1.1f, 0);
        to.set(-to.x, -to.y, to.z).normalize();
        // the arm hangs along +y: up by xRot, then about the upright by yRot
        model.rightArm.xRot = -(float) Math.acos(Mth.clamp(to.y, -1, 1)) - 0.4f; // (the lean adds 0.4)
        model.rightArm.yRot = (float) Math.atan2(-to.x, -to.z);
        model.rightArm.zRot = 0;
        model.head.yRot = Mth.clamp((float) Math.atan2(-to.x, -to.z), -1.2f, 1.2f);
        model.head.xRot = Mth.clamp((float) Math.atan2(to.y, Math.hypot(to.x, to.z)), -0.5f, 1);
    }
}
