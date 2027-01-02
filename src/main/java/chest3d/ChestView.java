package chest3d;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One chest open in the world: its inside, where the camera looks from, what the mouse points at, the hands, the light,
 * and the drawing of all that ({@link #renderContents}).
 * Positions in a chest block are given as (u, v): to the right and to the front of the block's middle, as seen from the
 * chest's front. A double chest's slots 0..26 belong to {@code blocks[0]} (on the left), 27..53 to {@code blocks[1]}.
 */
public final class ChestView {
    /** Narrow first: from farther off the floor (the items) shows larger against the rim. Wider where there is no room. */
    private static final float[] FOVS = {45, 60, 75};
    /**
     * What is opened, and how its box is cut, in pixels (sixteenths of the block): half its outer width, how thick its
     * walls are, the heights of the inside's floor and of the rim.
     */
    enum Storage {
        CHEST(7, 1, 4, 10), ENDER(7, 1, 4, 10), BARREL(8, 2, 5, 16), SHULKER(8, 1, 2, 8);

        final int half, walls, floorPx, rimPx;

        Storage(int half, int walls, int floorPx, int rimPx) {
            this.half = half;
            this.walls = walls;
            this.floorPx = floorPx;
            this.rimPx = rimPx;
        }
    }

    private static final int COLS = 6, ROWS = 5;
    private static final float[] PITCHES = {70, 62, 78, 55, 85};
    /** A shulker box's, its lid held up over its back wall in sight. */
    private static final float[] HELD_LID_PITCHES = {58, 54, 62, 50, 66};
    /** For a box open at its front: low enough that its back wall and what lies by it are in sight, not only its floor. */
    private static final float[] SIDE_PITCHES = {30, 26, 34, 22, 38, 42};
    /** Under another chest: wide, from that near. */
    private static final float[] LEAN_FOVS = {70, 80, 90};
    /** The head turns after the mouse then, by so much at the screen's edges (degrees). */
    private static final float TURN = 18, NOD = 10;
    /** The room the camera needs around it under another chest: its near plane's corners. */
    private static final double HEAD = 0.12;
    private static final double NEAREST = 0.8, FARTHEST = 3.4, STEP = 0.05;
    /** The arm's size against the player model's: a full-size arm hides a third of the chest. */
    private static final float ARM_SCALE = 0.8f;
    private static final long OPEN_MS = 350, CLOSE_MS = 450, OVER_MS = 600;
    /**
     * The hand at a lid of the game's chests ({@link #lidHand}), in ms: it comes to the lid's front edge, lifts it; shutting,
     * it comes to the open lid's edge and takes it down, before the camera is back.
     */
    private static final long REACH_MS = 250, LIFT_MS = 350, CLOSE_REACH_MS = 120, LOWER_MS = 230;
    /** Hand speed (blocks a second) from which a click while carrying throws the item instead of putting it down. */
    private static final double THROW_SPEED = 1.6;
    /** Shoulder to fingertips, as the player model's arm. */
    private static final double ARM = 10 / 16.0;
    private static final ResourceLocation GLOW = Stacks.id("textures/glow.png");
    /** Dev (the demo's): the bodies' boxes drawn as lines. */
    static boolean showBoxes;
    /** Dev (the demo's, for the project's icon): the open chest alone, seen by the player's own eyes: no counts, no screen, no camera move. */
    static boolean iconShot;
    enum Kind { NONE, BODY, ONTO, FLOOR, CHEST, WORLD }

    /**
     * What the mouse points at: an item's body; the top of one the carried item is put on (ONTO) or the floor, with
     * the empty slot a drop there goes to (-1: the chest is full); the chest; the world.
     */
    record Target(Kind kind, int slot, @Nullable Vec3 point) {
        static final Target NONE = new Target(Kind.NONE, -1, null);
    }

    /** The chest shown now, or closing; null when the camera is the player's again. Read by the threads that build the level's sections too. */
    @Nullable static volatile ChestView current;

    static {
        Punchy.ask();
    }

    final BlockPos[] blocks;
    final Storage storage;
    /** Which way the box's front is: a chest's own; for what has none, the side the player stands on. */
    final Direction facing;
    private final Direction right;
    /**
     * Opened at its front, not at its top: a barrel lying on its side, looked into from its lid's side. Its floor is
     * the inside of its lower wall, and {@link #rim} that of the upper one.
     */
    final boolean side;
    /** Heights of the inside's floor and of the rim; from a block's edge to the inside of the wall (all in the block). */
    /** The inside's floor and the rim, over the block's bottom. The floor is lower in a glass chest (ModChestRenderer). */
    double floor;
    final double rim;
    /**
     * How much lower the floor is than where this storage's usually is: looked into under a block, or a barrel at a side.
     * What the server and the other players are told, and what is remembered, is as on the usual one.
     */
    double sunk;
    private final double wall, vMin, vMax;
    /** Where the open lids stand, see the constructor. */
    private final List<AABB> lids = new ArrayList<>();
    @Nullable final AbstractContainerMenu menu;
    final int slots;
    /** Slots a block: 27, or another mod's larger chest's (Iron Chests: 45 to 108). */
    final int perBlock;
    final Pile pile;

    Vec3 camPos = Vec3.ZERO;
    float yaw, pitch;
    /** The FOV the view goes to, and the one the level was last drawn with (for the mouse ray). */
    float fovTarget = FOVS[0], fov = FOVS[0];

    private long openedAt = Util.getMillis();
    private long closedAt = -1;
    /** The view goes, but the storage stays open, in the plain GUI: its lid is not shut. */
    boolean lidStays;
    /** The storage was open already, in the plain GUI: its lid is up from the first frame on. */
    private boolean lidUp;
    /** The camera is in under what is over the storage, see {@link #leanIn}: it takes longer, for the lid to be out of its way. */
    private boolean leans;
    /** What the camera is to have in sight, see {@link #findViewpoint}. */
    private List<Vec3> targets = List.of();
    /** Turned by so much toward the mouse, see {@link #followMouse} (degrees); how much of that it does: 0 where all is on the screen anyway, or it moves instead; 1 under a block. */
    private float headYaw, headPitch, turns;
    /** Near a storage looked at squarely the camera moves after the mouse, looking the way it did: by so much now; at most by so much to the left, the right, up and down. */
    private Vec3 moved = Vec3.ZERO;
    private Vec3[] ways = {Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO};
    /** The view this one took over from, the storage open all the while ({@link Chest3D#tick}): the camera is on its way from there. Null: not, or it is here. */
    @Nullable private ChestView before;
    private final long madeAt = Util.getMillis();
    private float closeFrom;
    private long lastFrame = openedAt;

    private Target target = Target.NONE;
    /** Where the carried item is drawn in the world; null: it is the cursor's sprite, over the inventory panel. */
    @Nullable Vec3 carriedPos;
    /**
     * Where the carried item is, in the world or behind the cursor's sprite; once it is put down, where it last was:
     * what flies to the hand ends there.
     */
    @Nullable Vec3 heldAt;
    private boolean wasCarrying;
    /** How far the mouse wheel has raised the carried item over where it is held (with physics): over what it would push, onto what it would not reach. */
    float carriedRaise;
    static final double RAISE_STEP = 0.035;
    /** Degrees the carried item turns for a GUI pixel of the mouse's way, with the turn key held. */
    static final double TURN_STEP = 0.7;
    /** What is looked for (ChestViewScreen: Ctrl+F); empty: nothing. */
    String search = "";
    /** The light of what is not looked for while something is: block and sky light 1 of 15. */
    private static final int DIMMED = 1 << 4 | 1 << 20;

    /** Whether the stack is one of those looked for: by its name as shown, or its id. */
    boolean found(net.minecraft.world.item.ItemStack s) {
        if (search.isEmpty()) return false;
        String q = search.toLowerCase(java.util.Locale.ROOT);
        return s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains(q)
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString().contains(q);
    }
    @Nullable private Vec3 glow, hand, handAnchor, lightHand, lightAnchor, lightPos;
    /** Where the player's inventory is, for what flies there and from there: under the screen's panel, short of the chest. */
    @Nullable Vec3 pocket;
    /** The floor under the mouse takes no more: every slot is filled. */
    private boolean noRoom;
    private float glowRadius;
    /**
     * The block drawn last in this frame so far, and the one that was in the last frame: the contents are drawn with
     * that one. With the other half of a double chest its floor would be drawn after the light spot, and over it.
     */
    private BlockPos drawnLast, drawsContents;
    /** When its inside was last drawn; for the demo: with a mod that draws chests its own way it may never be. */
    long drawnAt;
    /** The carried stack as it shows (less what a drag over slots has dealt out), and how it is drawn. */
    private ItemStack carriedShown = ItemStack.EMPTY;
    private Pile.Look carriedLook;
    /** Where the carried item is wanted, followed with a lag; and how fast that goes: the swing of a throw. */
    @Nullable private Vec3 swing;
    private Vec3 handVel = Vec3.ZERO;
    private ItemStack lightItem = ItemStack.EMPTY;
    private int lightEmission, chestLight;
    /** The items that give light: where (x, y, z) and how much. */
    private final List<double[]> glowing = new ArrayList<>();
    private boolean armsSwapped;
    /** Where the player's eyes were when it was opened. */
    private Vec3 opener = Vec3.ZERO;
    /**
     * Its lid is opened by the other hand, not the one at the items, and drawn as that hand has it ({@link #lid}): a chest
     * drawn by our own renderer, a shulker box.
     */
    boolean lifts;
    /**
     * Whether a mod has this chest or shulker box drawn with the level, as a block (Enhanced Block Entities, FastChest): its model
     * is to be hidden, as a barrel's, and nobody asks its renderer to draw it (ModStorages#drawBaked).
     */
    boolean baked;
    /** Its renderer was asked by the game all the same, in this frame. */
    private boolean asked;
    /** While {@link ModStorages#drawBaked} draws. */
    static boolean drawingBaked;
    /** At the close: how far the lid was open, where the hands were. */
    private float lidAtClose;
    @Nullable private Vec3 handAtClose, lightAtClose;
    /** The side of a barrel's lid its handle is at, as its model has its texture: the lid is hinged opposite it. Null: not known. */
    @Nullable final Direction handle;

    ChestView(BlockPos[] blocks, Storage storage, Direction facing, boolean side, @Nullable Direction handle, @Nullable AbstractContainerMenu menu, int perBlock) {
        this.blocks = blocks;
        this.handle = handle;
        drawnLast = drawsContents = blocks[0];
        this.storage = storage;
        this.facing = facing;
        this.right = facing.getCounterClockWise();
        this.side = side;
        this.floor = (side ? storage.walls : storage.floorPx) / 16.0;
        this.rim = (side ? 16 - storage.walls : storage.rimPx) / 16.0;
        this.wall = (8 - storage.half + storage.walls) / 16.0;
        this.vMin = -0.5 + wall;
        this.vMax = side ? 0.5 : 0.5 - wall;
        this.menu = menu;
        this.perBlock = perBlock;
        this.slots = blocks.length * perBlock;
        this.pile = new Pile(slots, blocks[0].asLong());
        for (BlockPos p : blocks) {
            // A chest's open lid stands up from the back edge, 5 px thick behind it. A shulker box's is lifted straight up
            // (ShulkerViewRenderer). A barrel's is swung open on its hinge (BarrelViewRenderer).
            if (storage == Storage.SHULKER) lids.add(new AABB(at(p, -0.5, -0.5, (4 + ShulkerViewRenderer.LIFT) / 16.0),
                    at(p, 0.5, 0.5, (16 + ShulkerViewRenderer.LIFT) / 16.0))); // lifted over the box
            else if (storage == Storage.BARREL) {
                if (handle != null) lids.add(openLid(p)); // none: the setting off, or a lid not known
            }
            else {
                double w = blocks.length == 1 ? 7 / 16.0 : 0.5;
                lids.add(new AABB(at(p, -w, -0.5 - 4 / 16.0, 9 / 16.0), at(p, w, -0.5 + 1 / 16.0, 23 / 16.0)));
            }
        }
    }

    /**
     * The view of the storage block at {@code pos} that {@code menu} was opened from, or null where there is none: not
     * a block shown this way, not the usual 27 slots a block, or no free place to look at it from.
     */
    @Nullable
    static ChestView create(ClientLevel level, BlockPos pos, AbstractContainerMenu menu, Vec3 eye) {
        ChestView view = of(level, pos, Direction.fromYRot(Math.toDegrees(Math.atan2(pos.getX() + 0.5 - eye.x, eye.z - pos.getZ() - 0.5))), menu, null);
        // shortcut: only vanilla sizes, a modded size gets the plain GUI; lay out other grids when such chests matter.
        if (view == null || menu.slots.size() - 36 != view.slots) return null;
        if (view.findViewpoint(level, eye)) return view;
        if (view.storage != Storage.BARREL || !Chest3DConfig.LOOK_IN.get()) return null;
        // a barrel not to be looked into there: at another side the player is on, the one most faced first, the top last
        Vec3 off = eye.subtract(Vec3.atCenterOf(pos));
        List<Direction> sides = new ArrayList<>(List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST));
        sides.sort(Comparator.comparingDouble(d -> -off.dot(Vec3.atLowerCornerOf(d.getNormal()))));
        sides.add(Direction.UP);
        for (Direction d : sides) {
            if (d == view.open() || off.dot(Vec3.atLowerCornerOf(d.getNormal())) <= 0.5) continue;
            ChestView other = of(level, pos, d, menu, d);
            if (other != null && other.findViewpoint(level, eye)) return other;
        }
        return null;
    }

    /** Whether what stands at the block's {@code side} is all over it: a lid there does not open. */
    private static boolean covered(ClientLevel level, BlockPos pos, Direction side) {
        BlockPos there = pos.relative(side);
        Vec3 o = Vec3.atLowerCornerOf(side.getNormal());
        AABB lid = AABB.ofSize(new Vec3(0.5, 0.5, 0.5).subtract(o.scale(0.49)), o.x != 0 ? 0.01 : 0.6, o.y != 0 ? 0.01 : 0.6, o.z != 0 ? 0.01 : 0.6);
        return !Shapes.joinIsNotEmpty(Shapes.create(lid), level.getBlockState(there).getCollisionShape(level, there), BooleanOp.ONLY_FIRST);
    }

    /** The storage block at {@code pos} as a view with no viewpoint yet, or null: not one shown this way. {@code toPlayer}: the side it is used from. */
    @Nullable
    static ChestView of(ClientLevel level, BlockPos pos, Direction toPlayer, @Nullable AbstractContainerMenu menu) {
        return of(level, pos, toPlayer, menu, null);
    }

    /** {@code openAt}: the side to open a barrel at; null: at its lid, or where that is {@link #covered}, at the side it is used from. */
    @Nullable
    private static ChestView of(ClientLevel level, BlockPos pos, Direction toPlayer, @Nullable AbstractContainerMenu menu, @Nullable Direction openAt) {
        BlockState state = level.getBlockState(pos);
        BlockPos[] blocks = {pos};
        Storage storage;
        Direction facing = toPlayer, handle = null;
        boolean side = false;
        double usual = -1;
        if (state.getBlock() instanceof AbstractChestBlock<?> chest && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            storage = chest instanceof EnderChestBlock ? Storage.ENDER : Storage.CHEST;
            facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
                // The menu holds the RIGHT half first (ChestBlock.getBlockType), which is on the viewer's left.
                blocks = state.getValue(ChestBlock.TYPE) == ChestType.RIGHT ? new BlockPos[]{pos, other} : new BlockPos[]{other, pos};
            }
        } else if (ModStorages.lidded(level, pos)) {
            storage = Storage.CHEST; // another mod's single chest of its own kind of block (Iron Chests')
            facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        } else if (state.getBlock() instanceof BarrelBlock) {
            // On its side it is opened at its lid, and looked into from there; with the lid up, from above.
            // shortcut: with the lid down too, at its bottom then: nobody looks into a barrel from under it.
            storage = Storage.BARREL;
            // Its lid covered (it is in a stack), a side of it opens as a cupboard's door does.
            Direction lid = state.getValue(BarrelBlock.FACING).getAxis().isHorizontal() ? state.getValue(BarrelBlock.FACING) : Direction.UP;
            usual = (lid == Direction.UP ? storage.floorPx : storage.walls) / 16.0;
            if (openAt != null) lid = openAt;
            else if ((menu == null || Chest3DConfig.LOOK_IN.get()) && covered(level, pos, lid) && !covered(level, pos, toPlayer)) lid = toPlayer;
            side = lid.getAxis().isHorizontal();
            if (side) facing = lid;
            HollowChest.Face[] shut = HollowChest.faces(state.trySetValue(BarrelBlock.OPEN, false), pos, new Quaternionf());
            handle = shut == null || !Chest3DConfig.BARREL_LID.get() ? null : side && lid != state.getValue(BarrelBlock.FACING) ? facing.getClockWise() // a door, not a flap over it
                    : HollowChest.left(shut[lid.ordinal()]);
            if (!side && handle != null) facing = handle; // standing: its front at the handle, the lid hinged at its back as a chest's
        } else if (state.getBlock() instanceof ShulkerBoxBlock && state.getValue(ShulkerBoxBlock.FACING) == Direction.UP) {
            // shortcut: a shulker box on a wall or a ceiling opens sideways or down, and gets the plain GUI; open it at
            // its front as a barrel on its side is (its lid drawn there) when such boxes matter.
            storage = Storage.SHULKER;
        } else {
            return null;
        }
        if (!wanted(storage, state)) return null;
        for (BlockPos block : blocks) if (!ModStorages.shown(level, block, facing)) return null;
        int perBlock = blocks.length == 1 && level.getBlockEntity(pos) instanceof net.minecraft.world.Container c ? Math.max(27, c.getContainerSize()) : 27;
        if (perBlock * blocks.length > Rummage.MOST) return null; // more than a box has room for, or the server tells of (a netherite chest's 270)
        ChestView view = new ChestView(blocks, storage, facing, side, handle, menu, perBlock);
        if (ModStorages.glass(level, pos)) view.floor = 1 / 16.0; // a glass chest's items show through: not half way up it
        if (usual >= 0) view.sunk = usual - view.floor;
        if (Chest3DConfig.DEEP_EVERYWHERE.get() && storage != Storage.SHULKER) view.deepen(); // (a shulker box's is a pixel over its bottom)
        view.lightUp(level); // lit from the first frame on: the level draws it before the screen's first frame, and it was black then
        view.baked = storage != Storage.BARREL && Mc.baked(state);
        view.lifts = storage == Storage.SHULKER || storage == Storage.BARREL && handle != null || ModStorages.ours(level, pos); // another mod's renderer draws its lid as the game has it
        return view;
    }

    /** Whether the settings have this kind of storage, and this block, opened in the world. */
    private static boolean wanted(Storage storage, BlockState state) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), mod = id.substring(0, id.indexOf(':'));
        for (String no : Chest3DConfig.EXCLUDED.get().split(",")) {
            String n = no.trim();
            if (!n.isEmpty() && (n.equals(id) || n.equals(mod))) return false;
        }
        if (!mod.equals("minecraft") && !Chest3DConfig.OTHER_MODS.get()) return false;
        return switch (storage) {
            case CHEST -> Chest3DConfig.CHESTS.get();
            case ENDER -> Chest3DConfig.ENDER_CHESTS.get();
            case BARREL -> Chest3DConfig.BARRELS.get();
            case SHULKER -> Chest3DConfig.SHULKER_BOXES.get();
        };
    }

    /** The view this block is drawn by: the own open chest's, or another player's ({@link Onlooker}); null: none. */
    @Nullable
    static ChestView at(BlockPos pos) {
        ChestView view = current;
        return view != null && view.shows(pos) ? view : Onlooker.at(pos);
    }

    /** Makes {@code view} the one shown. */
    static void show(ChestView view) {
        ChestView old = current;
        current = view;
        if (old != null) old.redraw();
        view.redraw();
    }

    /**
     * Whether the block at {@code pos} is drawn by the view in place of its block model: an open barrel, which unlike
     * a chest is part of the level's drawing (see BarrelViewRenderer); or a chest a mod has made that ({@link #baked}).
     */
    static boolean hides(BlockPos pos) {
        ChestView view = at(pos);
        return view != null && (view.storage == Storage.BARREL || view.baked);
    }

    /** Whether the block may be one {@link #hides} is asked about: its models are to be wrapped. A chest of a mod's own kind goes by its name. */
    static boolean hideable(net.minecraft.world.level.block.Block block) {
        return block instanceof BarrelBlock || block instanceof AbstractChestBlock<?> || block instanceof ShulkerBoxBlock
                || block instanceof net.minecraft.world.level.block.EntityBlock && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath().contains("chest");
    }

    /** The blocks of the views, and of one just shut, that a mod has made part of the level: see {@link #baked}. {@code toDraw}: that the game did not draw in this frame. */
    static java.util.Set<BlockPos> baked(boolean toDraw) {
        java.util.Set<BlockPos> all = new java.util.LinkedHashSet<>();
        List<ChestView> views = Onlooker.views();
        if (current != null) views.add(current);
        for (ChestView view : views) {
            if (view.baked && !(toDraw && view.asked)) all.addAll(List.of(view.blocks));
            if (toDraw) view.asked = false;
        }
        if (shutBaked) for (BlockPos p : shut) if (justShut(p) && at(p) == null) all.add(p); // till the level has its model back
        return all;
    }

    /** Has the level draw the view's blocks anew, now: with or without their block models, see {@link #hides}. */
    void redraw() {
        Minecraft mc = Minecraft.getInstance();
        if (storage != Storage.BARREL && !baked || mc.level == null) return;
        for (BlockPos p : blocks) Mc.redraw(p);
    }

    /** The side the box is open at: up, or its front. */
    Direction open() {
        return side ? facing : Direction.UP;
    }

    // ---- a barrel's lid (BarrelViewRenderer)

    /** Degrees a barrel's lid swings open by, held there by the other hand. */
    static final float LID_SWING = 105;
    /** A barrel's lid's thickness, in blocks: a pixel, a hand at its edge has it in its fingers from either face. */
    private static final double LID_THICK = 1 / 16.0;

    /**
     * The side a barrel's lid is hinged at: opposite its handle, it is opened by that. Standing, its back (its front is at
     * the handle), as a chest's. The game's barrel on its side has the handle on the right: a door hinged on the left.
     */
    private Direction hingeSide() {
        return (handle != null ? handle : side ? right : facing).getOpposite();
    }

    /** A barrel's lid shut, in the block (in blocks): the opening between the walls, flush with its rim. */
    AABB lidBox() {
        Vec3 o = Vec3.atLowerCornerOf(open().getNormal());
        double t = LID_THICK, w = 1 - storage.walls / 8.0;
        return AABB.ofSize(new Vec3(0.5, 0.5, 0.5).add(o.scale(0.5 - t / 2)), o.x != 0 ? t : w, o.y != 0 ? t : w, o.z != 0 ? t : w);
    }

    /**
     * Where a barrel's lid turns, in the block (in blocks): its inside's edge by the wall at the hinge. Its outside's edge
     * goes into that wall, and the lid stays out of the opening.
     */
    Vector3f hinge() {
        return open().step().mul((float) (0.5 - LID_THICK)).add(hingeSide().step().mul(0.5f - storage.walls / 16f)).add(0.5f, 0.5f, 0.5f);
    }

    /** The turn of a barrel's lid {@code k} (0..1) of the way open, about {@link #hinge}: its free edge out and over to the hinge's side. */
    Quaternionf swing(float k) {
        return new Quaternionf().rotationAxis((float) Math.toRadians(LID_SWING * k), open().step().cross(hingeSide().step()));
    }

    /** Where a point of a barrel's shut lid (in the block, in blocks) is in the world, the lid {@code k} of the way open. */
    Vec3 swung(BlockPos p, Vector3f in, float k) {
        Vector3f h = hinge(), at = swing(k).transform(new Vector3f(in).sub(h)).add(h);
        return new Vec3(p.getX() + at.x, p.getY() + at.y, p.getZ() + at.z);
    }

    /** Where a point in the world is in the block (in blocks), turned back shut with a barrel's lid {@code k} of the way open. */
    private Vector3f unswung(Vec3 p, float k) {
        Vector3f h = hinge();
        return swing(k).conjugate().transform(p.subtract(Vec3.atLowerCornerOf(blocks[0])).toVector3f().sub(h)).add(h);
    }

    /**
     * Where a hand holds a barrel's lid {@code k} of the way open: by its free edge, a hair over its outside; by its end
     * farthest {@code toward} (shut, over the lid, not the wall beside it: the arm then goes out over that wall), null: at
     * its middle, the handle.
     */
    private Vec3 lidGrip(@Nullable Vec3 toward, float k) {
        Vec3 o = Vec3.atLowerCornerOf(open().getNormal()), h = Vec3.atLowerCornerOf(hingeSide().getNormal());
        Vec3 along = toward == null ? Vec3.ZERO : o.cross(h).scale(0.5 - storage.walls / 16.0 - 0.02);
        Vec3 edge = lidBox().getCenter().subtract(h.scale(0.5 - storage.walls / 16.0 - 0.03)).add(o.scale(LID_THICK / 2 + 0.01));
        Vec3 a = swung(blocks[0], edge.add(along).toVector3f(), k), b = swung(blocks[0], edge.subtract(along).toVector3f(), k);
        return toward != null && a.subtract(b).dot(toward) > 0 ? a : b;
    }

    /** Around a barrel's lid all open. */
    private AABB openLid(BlockPos p) {
        AABB b = lidBox(), around = null;
        for (int i = 0; i < 8; i++) {
            Vec3 c = swung(p, new Vector3f((float) (i % 2 == 0 ? b.minX : b.maxX), (float) (i / 2 % 2 == 0 ? b.minY : b.maxY), (float) (i / 4 == 0 ? b.minZ : b.maxZ)), 1);
            around = around == null ? new AABB(c, c) : around.minmax(new AABB(c, c));
        }
        return around;
    }

    boolean shows(BlockPos pos) {
        for (BlockPos b : blocks) if (b.equals(pos)) return true;
        return false;
    }

    // ---- layout

    private double uMin(int b) {
        return blocks.length == 2 && b == 1 ? -0.5 : -0.5 + wall;
    }

    private double uMax(int b) {
        return blocks.length == 2 && b == 0 ? 0.5 : 0.5 - wall;
    }

    /** World position of the point {@code u} to the right and {@code v} to the front of the block's middle. */
    Vec3 at(BlockPos p, double u, double v, double y) {
        return new Vec3(p.getX() + 0.5 + right.getStepX() * u + facing.getStepX() * v, p.getY() + y,
                p.getZ() + 0.5 + right.getStepZ() * u + facing.getStepZ() * v);
    }

    private double u(int b, Vec3 p) {
        return (p.x - blocks[b].getX() - 0.5) * right.getStepX() + (p.z - blocks[b].getZ() - 0.5) * right.getStepZ();
    }

    private double v(int b, Vec3 p) {
        return (p.x - blocks[b].getX() - 0.5) * facing.getStepX() + (p.z - blocks[b].getZ() - 0.5) * facing.getStepZ();
    }

    /**
     * The middle of a slot's cell on the floor: per block a square-ish grid, 6 columns by 5 rows for 27, back to front,
     * the last row centered.
     */
    Vec3 cellCenter(int slot) {
        int cols = (int) Math.ceil(Math.sqrt(perBlock)), rows = (perBlock + cols - 1) / cols;
        int b = slot / perBlock, j = scatter(slot % perBlock), row = j / cols, col = j % cols;
        double shift = row == rows - 1 ? (cols - (perBlock - (rows - 1) * cols)) / 2.0 : 0;
        return at(blocks[b], uMin(b) + (col + shift + 0.5) * (uMax(b) - uMin(b)) / cols,
                vMin + (row + 0.5) * (vMax - vMin) / rows, floor);
    }

    /**
     * The cell of a block's {@code j}th slot. 27: in order. More (Iron Chests'): spread over the floor, so that the first
     * few, as most chests have, do not all lie along the back wall: a step through the cells about 0.618 of them long,
     * that has no divisor in common with their number (every cell once).
     */
    private int scatter(int j) {
        if (perBlock <= 27) return j;
        int step = (int) Math.round(perBlock * 0.618);
        while (gcd(step, perBlock) != 1) step++;
        return j * step % perBlock;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** How much smaller the items are where the camera leans in: seen from nearer then; and a full chest's heap is not to reach the camera. */
    static final float NEARER = 0.7f;

    /** How much smaller than in a chest of 27 its items are drawn. */
    float crowding() {
        // a little smaller up to 81 slots (Iron Chests' iron and gold ones); more so past that, to lie side by side (diamond)
        float near = leans ? NEARER : 1;
        return perBlock <= 27 ? near : near * (float) Math.pow(27.0 / perBlock, perBlock > 81 ? 0.5 : 0.25);
    }

    private boolean inInterior(Vec3 p, double margin) {
        for (int b = 0; b < blocks.length; b++) {
            double u = u(b, p), v = v(b, p);
            if (u >= uMin(b) + (b == 0 ? margin : 0) && u <= uMax(b) - (b == blocks.length - 1 ? margin : 0) && v >= vMin + margin && v <= vMax - margin) return true; // (no wall between the two halves)
        }
        return false;
    }

    private boolean onFootprint(Vec3 p) {
        for (int b = 0; b < blocks.length; b++) if (Math.abs(u(b, p)) <= 0.5 && Math.abs(v(b, p)) <= 0.5) return true;
        return false;
    }

    /** Where the ray comes to the opening's plane on its way in; null: it does not go in. */
    @Nullable
    private Vec3 entry(Vec3 o, Vec3 d) {
        if (!side) return onPlane(o, d, blocks[0].getY() + (storage == Storage.SHULKER ? 4 / 16.0 : rim)); // a shulker box's walls are that high between its teeth
        double along = d.x * facing.getStepX() + d.z * facing.getStepZ();
        return along > -1e-4 ? null : o.add(d.scale((0.5 - v(0, o)) / along));
    }

    /** Whether a point of the opening's plane is in the opening, {@code margin} off the walls. */
    private boolean inOpening(Vec3 p, double margin) {
        if (!side) return inInterior(p, margin);
        double u = u(0, p), y = p.y - blocks[0].getY();
        return u >= uMin(0) + margin && u <= uMax(0) - margin && y >= floor + margin && y <= rim - margin;
    }

    /** Whether a point is in the box, past its opening: lit as the inside is. */
    boolean inBox(Vec3 p) {
        return side ? v(0, p) < 0.5 : p.y < blocks[0].getY() + rim;
    }

    /** The inside of the box: floor to rim, wall to wall. */
    AABB interior() {
        int last = blocks.length - 1;
        return new AABB(at(blocks[0], uMin(0), vMin, floor), at(blocks[last], uMax(last), vMax, rim));
    }

    // ---- camera

    private record Direction2(float azimuth, float elevation, double penalty) {}

    /**
     * Looks for a camera place around the chest from which the floor's corners and middle are in sight: not inside a
     * block, nothing (see-through blocks aside) and not the open lid in between, in through the chest's opening.
     * Prefers the player's side, then the chest's front, then a 70 degree look down; for each such direction the
     * nearest distance at which the whole chest fits in the screen above the inventory panel; from there nearer or farther,
     * as the player has it set. Where none fits (cramped places), the nearest place in sight.
     */
    private boolean findViewpoint(ClientLevel level, Vec3 eye) {
        opener = eye;
        int last = blocks.length - 1;
        Vec3 c = interior().getCenter();
        // open at its front: looked at half way from its middle to its opening, from low: its back wall in sight, and near
        c = side ? c.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.25)) : new Vec3(c.x, blocks[0].getY() + floor, c.z);
        targets = new ArrayList<>(List.of(c.add(0, 0.04, 0)));
        List<Vec3> frame = new ArrayList<>();
        for (double v : new double[]{vMin + 0.06, vMax - 0.06}) {
            targets.add(at(blocks[0], uMin(0) + 0.06, v, floor + 0.04));
            targets.add(at(blocks[last], uMax(last) - 0.06, v, floor + 0.04));
        }
        double half = storage.half / 16.0;
        for (double v : new double[]{-half, half}) {
            if (side) { // the face it is open at, and the floor's far edge
                frame.add(at(blocks[0], v, 0.5, 0));
                frame.add(at(blocks[0], v, 0.5, 1));
                frame.add(at(blocks[0], v * 0.75, vMin, floor));
                continue;
            }
            frame.add(at(blocks[0], -half, v, rim));
            frame.add(at(blocks[last], half, v, rim));
            frame.add(at(blocks[0], uMin(0), v * 0.85, floor));
            frame.add(at(blocks[last], uMax(last), v * 0.85, floor));
        }
        if (storage == Storage.SHULKER) { // the hands holding the lid up in sight too
            double low = (4 + ShulkerViewRenderer.LIFT) / 16.0;
            for (int u = -1; u <= 1; u += 2) frame.add(at(blocks[0], u * 0.45, 0.5, low + 0.3)); // the lid and the hands at it
        } // a barrel's door is let out of the frame: framing it too took the camera far back from the barrel's inside
        float[] pitches = side ? SIDE_PITCHES : storage == Storage.SHULKER ? HELD_LID_PITCHES : PITCHES;
        Window window = Minecraft.getInstance().getWindow();
        double aspect = (double) window.getWidth() / window.getHeight();
        // the screen above the inventory panel, in NDC: the chest is framed there, the camera looks that much lower
        double bottom = -1 + 2.0 * (ChestViewScreen.PANEL_SHUT + 8) / window.getGuiScaledHeight();

        float front = facing.toYRot();
        float toPlayer = (float) Math.toDegrees(Math.atan2(-(eye.x - c.x), eye.z - c.z)), aside = Mth.degreesDifference(front, toPlayer);
        boolean two = blocks.length > 1;
        // a double chest as it is come to: straight from its front, slantwise from a little aside of that, along it from its end
        if (two && Math.abs(aside) < 130) toPlayer = front + Math.signum(aside) * (Math.abs(aside) < 15 ? 0 : Math.abs(aside) < 50 ? 30 : 90);
        List<Direction2> directions = new ArrayList<>();
        for (int k = 0; k < 12; k++) {
            float a = front + k * 30;
            for (float p : pitches) {
                // square to the chest first: a diagonal look at a box reads badly (at a long one it is good)
                directions.add(new Direction2(a, p, Math.abs(Mth.degreesDifference(a, toPlayer))
                        + 0.5 * Math.abs(Mth.degreesDifference(a, front)) + 0.7 * Math.abs(p - pitches[0]) + (k % 3 == 0 || two && (k == 1 || k == 11) ? 0 : 60)));
            }
        }
        directions.sort(Comparator.comparingDouble(Direction2::penalty));
        for (float f : FOVS) {
            double tan = Math.tan(Math.toRadians(f / 2));
            float lower = (float) Math.toDegrees(Math.atan((1 + bottom) / 2 * tan));
            for (Direction2 dir : directions) {
                float lookPitch = Math.min(89, dir.elevation + lower);
                for (double d = NEAREST; d <= FARTHEST; d += STEP) {
                    Vec3 pos = place(c, dir, d);
                    if (!fits(pos, dir.azimuth + 180, lookPitch, frame, tan, aspect, bottom) || !inSight(level, pos, targets, lids)) continue;
                    double set = (two ? Chest3DConfig.CAMERA_DOUBLE : Chest3DConfig.CAMERA).get();
                    if (two && dir.azimuth == front) set = Math.max(1, set); // straight, all of it is in the screen from as near as that
                    for (int i = 20; i > 0 && set != 1; i--) { // as far on the way there as there is room
                        double far = 1 + (set - 1) * i / 20;
                        Vec3 there = place(c, dir, d * far);
                        // its edges are off the screen then. Looked down at, a turn to them rolls the picture: a chest that stood square was askew.
                        boolean square = Math.round(dir.azimuth - front) % 90 == 0;
                        Vec3[] to = !square ? ways : beyond(there, dir.azimuth + 180, lookPitch, frame, tan, aspect, bottom);
                        if (!inSight(level, there, to)) continue;
                        pos = there;
                        ways = to;
                        if (!square) turns = (float) Mth.clamp((1 - far) / 0.3, 0, 1);
                        break;
                    }
                    look(pos, dir.azimuth + 180, lookPitch, f);
                    lookUnder(level, aspect, bottom);
                    return true;
                }
            }
        }
        // nowhere the whole chest fits (cramped): the farthest place its inside is in sight from, wide
        for (Direction2 dir : directions) {
            for (double d = 2; d >= NEAREST; d -= STEP) {
                Vec3 pos = place(c, dir, d);
                if (!inSight(level, pos, targets, lids)) continue;
                look(pos, dir.azimuth + 180, dir.elevation, FOVS[FOVS.length - 1]);
                lookUnder(level, aspect, bottom);
                return true;
            }
        }
        if (side || storage == Storage.SHULKER || !Chest3DConfig.LOOK_IN.get()) return false; // open at its front, or its lid held up over it: no gap to look in at
        double usual = floor;
        if (Chest3DConfig.DEEP_FLOOR.get()) { // seen from that near its items need the room
            deepen();
            if (leanIn(level, aspect, bottom)) return true;
            sunk -= usual - floor;
            floor = usual;
        }
        return leanIn(level, aspect, bottom);
    }

    /**
     * From the place found, what stands over a part of the opening hides the chest's rim, a stair: from a little lower more of it is in
     * sight under that, or all. Looked at from the same side as it was, from as near to that place as can be, in a view not much wider.
     */
    private void lookUnder(ClientLevel level, double aspect, double bottom) {
        if (side || storage == Storage.SHULKER) return;
        List<Vec3> edge = edge();
        boolean hidden = false;
        for (Vec3 p : edge) {
            BlockHitResult hit = level.clip(Mc.sight(camPos, p));
            hidden |= hit.getType() != HitResult.Type.MISS && hit.getBlockPos().getY() > blocks[0].getY() && shows(hit.getBlockPos().atY(blocks[0].getY()));
        }
        if (!hidden) return;
        Vec3 was = camPos;
        float usual = fovTarget;
        double best = -0.1 * edge.stream().filter(e -> !covers(level, was, e) && fits(was, yaw, pitch, List.of(e), Math.tan(Math.toRadians(usual / 2)), aspect, bottom)).count();
        for (int x = -7; x <= 7; x++) for (int y = -7; y <= 0; y++) for (int z = -7; z <= 7; z++) {
            Vec3 pos = was.add(x * 0.05, y * 0.05, z * 0.05);
            // no nearer to the open lid, at the back: the arm that holds it would be all over the screen
            if (v(0, pos) < v(0, was) - 1e-3 || pos.distanceTo(was) - 0.1 * edge.size() >= best || !inSight(level, pos, targets, lids)) continue;
            List<Vec3> seen = new ArrayList<>(edge);
            seen.removeIf(e -> covers(level, pos, e));
            for (float f = usual; f <= 90; f += 5) for (float p = 85; p >= 45; p -= 5) {
                double tan = Math.tan(Math.toRadians(f / 2)), cost = pos.distanceTo(was) + 0.01 * (f - usual);
                if (cost - 0.1 * seen.size() >= best || !fits(pos, yaw, p, targets, tan, aspect, bottom)) continue;
                for (Vec3 e : seen) if (fits(pos, yaw, p, List.of(e), tan, aspect, bottom)) cost -= 0.1;
                if (cost >= best) continue;
                best = cost;
                look(pos, yaw, p, f);
                ways = new Vec3[]{Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO}; // all of the floor is in the screen
                turns = 0;
            }
        }
    }

    /** Points along the edge of its opening, a little over it. */
    List<Vec3> edge() {
        double half = storage.half / 16.0 - 0.03;
        List<Vec3> edge = new ArrayList<>();
        for (BlockPos b : blocks) for (int i = 0; i < 9; i++) if (i != 4) edge.add(at(b, (i % 3 - 1) * half, (i / 3 - 1) * half, rim + 0.02));
        return edge;
    }

    /** Its floor as thick as its walls, no more. */
    private void deepen() {
        double thin = Math.min(floor, storage.walls / 16.0);
        sunk += floor - thin;
        floor = thin;
    }

    /** Whether something has come in the camera's way since it was put there: a block another player has placed on the storage, or before it. */
    boolean blocked(ClientLevel level) {
        return leans ? !roomFor(level, camPos) : !inSight(level, camPos, ways);
    }

    /** Where what is told of this storage's items is measured from: its first block's corner, as if its floor were the usual one. */
    Vec3 origin() {
        return Vec3.atLowerCornerOf(blocks[0]).add(0, -sunk, 0);
    }

    /**
     * From nowhere is all of its floor in sight: there is another chest on this one, or a slab. The camera puts its head
     * in at the chest's front then, under what is over it, to where the most of its slots are seen from; of places as
     * good, the one with the narrower view.
     * shortcut: from the middle of the front only; try to its sides too when a chest is met with that place taken.
     */
    private boolean leanIn(ClientLevel level, double aspect, double bottom) {
        float yaw = facing.toYRot() + 180;
        double best = 0;
        for (double y = rim + 0.8; y >= rim + HEAD; y -= 0.03) {
            for (double v = 0; v < 1.4; v += 0.05) {
                Vec3 pos = at(blocks[0], (blocks.length - 1) / 2.0, v, y);
                if (!roomFor(level, pos)) continue;
                List<Vec3> seen = new ArrayList<>();
                for (int i = 0; i < slots; i++) {
                    Vec3 item = cellCenter(i).add(0, 0.08, 0);
                    if (sees(level, pos, item, lids)) seen.add(item);
                }
                if (seen.size() + (0.5 * y - 0.004 * LEAN_FOVS[0]) * slots / 27 <= best) continue; // no better, however it looks from there
                for (float f : LEAN_FOVS) {
                    double tan = Math.tan(Math.toRadians(f / 2));
                    for (float p = 25; p <= 75; p += 2) {
                        double score = (0.5 * y - 0.004 * f) * slots / 27; // from higher, it is less of a close-up
                        for (Vec3 item : seen) if (fits(pos, yaw, p, List.of(item), tan, aspect, bottom)) score++;
                        if (score <= best) continue;
                        best = score;
                        look(pos, yaw, p, f);
                    }
                }
            }
        }
        turns = 1;
        return leans = best > slots * 0.7;
    }

    /** Under another chest, or set to be near, the head turns to where the mouse is, or moves there, smoothly: hardly in the middle of the screen, most at its edges. */
    private void followMouse(double mouseX, double mouseY, int guiWidth, int guiHeight, float dt) {
        double x = Mth.clamp(2 * mouseX / guiWidth - 1, -1, 1), y = Mth.clamp(2 * mouseY / (guiHeight - ChestViewScreen.PANEL_SHUT) - 1, -1, 1);
        float k = 1 - (float) Math.exp(-dt * 6);
        headYaw += ((float) (x * Math.abs(x)) * TURN * turns - headYaw) * k;
        headPitch += ((float) (y * Math.abs(y)) * NOD * turns - headPitch) * k;
        moved = moved.lerp(ways[x < 0 ? 0 : 1].scale(x * x).add(ways[y < 0 ? 2 : 3].scale(y * y)), k);
    }

    /** Whether the camera has room at {@code pos}; this storage's own block is no hindrance: it is open. */
    private boolean roomFor(ClientLevel level, Vec3 pos) {
        AABB head = new AABB(pos, pos).inflate(HEAD);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(head.minX, head.minY, head.minZ), BlockPos.containing(head.maxX, head.maxY, head.maxZ)))
            if (!shows(p)) for (AABB box : level.getBlockState(p).getCollisionShape(level, p).toAabbs()) if (box.move(p).intersects(head)) return false;
        return true;
    }

    private static Vec3 place(Vec3 c, Direction2 dir, double d) {
        double h = Math.cos(Math.toRadians(dir.elevation)) * d;
        return c.add(-Math.sin(Math.toRadians(dir.azimuth)) * h, Math.sin(Math.toRadians(dir.elevation)) * d,
                Math.cos(Math.toRadians(dir.azimuth)) * h);
    }

    private void look(Vec3 pos, float yaw, float pitch, float fov) {
        camPos = pos;
        this.yaw = Mth.wrapDegrees(yaw);
        this.pitch = pitch;
        fovTarget = fov;
    }

    /** Whether all the points are on screen, above {@code bottom} (NDC), seen from {@code pos} looking at yaw/pitch. */
    private static boolean fits(Vec3 pos, float yaw, float pitch, List<Vec3> points, double tan, double aspect, double bottom) {
        Vec3 f = Vec3.directionFromRotation(pitch, yaw);
        Vec3 r = new Vec3(-Math.cos(Math.toRadians(yaw)), 0, -Math.sin(Math.toRadians(yaw)));
        Vec3 u = r.cross(f);
        for (Vec3 p : points) {
            Vec3 rel = p.subtract(pos);
            double z = rel.dot(f);
            if (z < 0.1) return false;
            double x = rel.dot(r) / z / (tan * aspect), y = rel.dot(u) / z / tan;
            if (Math.abs(x) > 0.92 || y > 0.95 || y < bottom + 0.03) return false;
        }
        return true;
    }

    /** The ways to the left, the right, up and down that the camera has to go for the points off the screen there to be on it, as {@link #fits} has it. */
    private static Vec3[] beyond(Vec3 pos, float yaw, float pitch, List<Vec3> points, double tan, double aspect, double bottom) {
        Vec3 f = Vec3.directionFromRotation(pitch, yaw);
        Vec3 r = new Vec3(-Math.cos(Math.toRadians(yaw)), 0, -Math.sin(Math.toRadians(yaw)));
        Vec3 u = r.cross(f);
        double left = 0, right = 0, up = 0, down = 0;
        for (Vec3 p : points) {
            Vec3 rel = p.subtract(pos);
            double x = rel.dot(r), y = rel.dot(u), high = rel.dot(f) * tan, wide = high * aspect * 0.92;
            left = Math.max(left, -x - wide);
            right = Math.max(right, x - wide);
            up = Math.max(up, y - high * 0.95);
            down = Math.max(down, high * (bottom + 0.03) - y);
        }
        return new Vec3[]{r.scale(-left), r.scale(right), u.scale(up), u.scale(-down)};
    }

    /** From {@code cam}, and from wherever it goes after the mouse there ({@link #ways}). */
    private boolean inSight(ClientLevel level, Vec3 cam, Vec3[] ways) {
        for (int k = 0; k < 4; k++) if (!inSight(level, cam.add(ways[k % 2]).add(ways[2 + k / 2]), targets, lids)) return false;
        return inSight(level, cam, targets, lids);
    }

    private boolean inSight(ClientLevel level, Vec3 cam, List<Vec3> targets, List<AABB> lids) {
        AABB room = new AABB(cam, cam).inflate(0.15);
        // out before the opening: over the rim, or in front of a box open there; and clear of a shulker box as it will be, half as high again once it is open
        if ((side ? v(0, cam) <= 0.55 : cam.y <= blocks[0].getY() + rim + 0.05) || !level.noCollision(room)
                || storage == Storage.SHULKER && new AABB(blocks[0]).expandTowards(0, 0.5, 0).intersects(room)) return false;
        for (Vec3 t : targets) if (!sees(level, cam, t, lids)) return false;
        return true;
    }

    /** Whether a block is in between; the storage itself is none. */
    boolean covers(ClientLevel level, Vec3 cam, Vec3 t) {
        BlockHitResult hit = level.clip(Mc.sight(cam, t));
        return hit.getType() != HitResult.Type.MISS && !shows(hit.getBlockPos());
    }

    /** For the demo: whether nothing is before it, seen from where the camera stands. */
    boolean seen(Vec3 item) {
        return sees(Minecraft.getInstance().level, camPos, item, lids);
    }

    private boolean sees(ClientLevel level, Vec3 cam, Vec3 t, List<AABB> lids) {
        Vec3 in = entry(cam, t.subtract(cam).normalize());
        if (in == null || !inOpening(in, 0.005)) return false; // in through the opening, not through a wall
        if (covers(level, cam, t)) return false;
        if (storage == Storage.BARREL && handle != null) { // its door as it stands, turned back shut: its box round it hid the hinge's corner from near by
            Vector3f a = unswung(cam, 1), b = unswung(t, 1);
            return lidBox().clip(new Vec3(a.x, a.y, a.z), new Vec3(b.x, b.y, b.z)).isEmpty();
        }
        for (AABB lid : lids) if (lid.clip(cam, t).isPresent()) return false;
        return true;
    }

    /** Smaller as the camera comes in under another chest: from that near it hid half of the inside. */
    private float armScale() {
        if (!leans) return ARM_SCALE;
        double far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(interior().getCenter());
        return ARM_SCALE * (float) Mth.clamp(far, 0.45, 1);
    }

    /**
     * For the demo: while the lid is still shut, how far in from the screen's edge (GUI pixels) the upper end of the arm that comes
     * to it is seen: hung in the air, cut off there. The other arm is not to be seen yet: 999.
     */
    double armAdrift(int guiWidth, int guiHeight) {
        if (!leans || closedAt >= 0 || !lifts || lid() > 0 || lightHand == null) return 0;
        if (hand != null) return 999;
        double[] at = toGui(lightHand.subtract(armDir(lightAnchor, lightHand).scale(ARM * armScale())), guiWidth, guiHeight); // (the anchor is before the camera, and so is it)
        return Math.max(0, Math.min(Math.min(at[0], guiWidth - at[0]), Math.min(at[1], guiHeight - at[1])));
    }

    /** Whether the hands hold the lid up: a shulker box's (ShulkerViewRenderer). */
    private boolean holdsLid() {
        return storage == Storage.SHULKER;
    }

    /**
     * The storage last shut, and when: a barrel's block model is back only once the level has drawn its section anew; a
     * chest's lid, shut by the hand, is down before the game's, which comes down when the server tells (ChestViewRenderer).
     */
    private static BlockPos[] shut = {};
    private static boolean shutBaked;
    private static long shutAt;

    /**
     * Whether the storage at {@code pos} was shut so lately that the level may not draw a barrel's model yet (a few frames,
     * longer in Minecraft 26), or the game's lid of a chest may not be down yet.
     * shortcut: a chest another player opens in that half second is drawn shut until then; keep the hand's lid down only
     * while the game's comes down, if that is seen.
     */
    static boolean justShut(BlockPos pos) {
        if (Util.getMillis() - shutAt > 500) return false;
        for (BlockPos p : shut) if (p.equals(pos)) return true;
        return false;
    }

    /** How far the camera is on its way in, 0 to 1. Evenly; in under another chest most of it at first, to have the hand at the lid near by, and the rest as the lid goes up. */
    private float way(long now) {
        if (closedAt < 0 && leans && !lidUp) return (float) Math.pow(Mth.clamp((now - openedAt) / (float) (REACH_MS + OPEN_MS), 0, 1), 0.6);
        return closedAt < 0 ? Mth.clamp((now - openedAt) / (float) OPEN_MS, 0, 1) : closeFrom * (1 - Math.min(1, (now - closedAt) / (float) CLOSE_MS));
    }

    /** 0 = the player's own camera, 1 = looking at the chest. Ends the view once it has closed. */
    float blend() {
        long now = Util.getMillis();
        float k = way(now);
        if (closedAt >= 0 && k <= 0 && current == this) {
            current = null;
            if (storage == Storage.BARREL || lifts && (baked || !lidStays)) {
                shut = blocks;
                shutBaked = baked;
                shutAt = now;
            }
            redraw();
        }
        return ease(k);
    }

    private static float ease(float k) {
        return k * k * (3 - 2 * k);
    }

    /** How far the lid the hand lifts is open as the hand has it now, 0 shut to 1 open: see {@link #lidHand}. */
    float lid() {
        long now = Util.getMillis();
        if (closedAt < 0 || lidStays) return lidUp ? 1 : ease(Mth.clamp((now - openedAt - REACH_MS) / (float) LIFT_MS, 0, 1));
        return lidAtClose * (1 - ease(Mth.clamp((now - closedAt - CLOSE_REACH_MS) / (float) LOWER_MS, 0, 1)));
    }

    /**
     * Comes after the storage's plain GUI: the camera goes on from where {@code before}'s is on its way back, if it still is.
     * Or after a view of it still open: from where that has it, the items as they lie there.
     */
    void goOnFrom(@Nullable ChestView before) {
        lidUp = true;
        if (before == null) return;
        if (before.closedAt < 0) {
            openedAt -= (long) (before.way(openedAt) * OPEN_MS);
            this.before = before;
            before.before = null;
            if (before.pile.answered) pile.asked = pile.answered = true; // (that remembers them as it goes; the server hears a little later)
        } else openedAt -= (long) (before.closeFrom * Math.max(0, 1 - (openedAt - before.closedAt) / (float) CLOSE_MS) * OPEN_MS);
    }

    /** How far the camera is over from {@link #before}'s place, 0 to 1. */
    private float over() {
        float t = before == null ? 1 : (Util.getMillis() - madeAt) / (float) OVER_MS;
        if (t < 1) return ease(t);
        before = null;
        return 1;
    }

    /** The camera's place now; {@code own}: the player's eyes. On its way from another it goes out by them and in again, not through what has come in its way. */
    Vec3 eye(Vec3 own) {
        float t = over();
        Vec3 to = camPos.add(moved);
        return t == 1 ? to : before.camPos.add(before.moved).lerp(own, t).lerp(own.lerp(to, t), t);
    }

    /** The camera's turns now, and the FOV it goes to. */
    float yawNow() {
        float t = over(), to = yaw + headYaw;
        return t == 1 ? to : Mth.rotLerp(t, before.yaw + before.headYaw, to);
    }

    float pitchNow() {
        float t = over(), to = pitch + headPitch;
        return t == 1 ? to : Mth.lerp(t, before.pitch + before.headPitch, to);
    }

    float fovNow() {
        float t = over();
        return t == 1 ? fovTarget : Mth.lerp(t, before.fovTarget, fovTarget);
    }

    /** For the demo: the camera is in under what is on the storage. */
    boolean leans() {
        return leans;
    }

    void close() {
        lidAtClose = lid();
        closeFrom = way(Util.getMillis());
        closedAt = Util.getMillis();
        target = Target.NONE;
        carriedPos = glow = null;
        // the hands go on (renderContents): the other one shuts the lid, they go off toward the screen's corners
        handAtClose = hand;
        lightAtClose = lightHand;
        pile.flying = null;
        pile.remember(this);
    }

    // ---- mouse

    private Vec3 rayDir(double mouseX, double mouseY, int guiWidth, int guiHeight) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Window window = Minecraft.getInstance().getWindow();
        double t = Math.tan(Math.toRadians(fov) / 2), aspect = (double) window.getWidth() / window.getHeight();
        double x = (2 * mouseX / guiWidth - 1) * t * aspect, y = (1 - 2 * mouseY / guiHeight) * t;
        Vector3f f = new Vector3f(camera.getLookVector()), up = new Vector3f(camera.getUpVector()), left = new Vector3f(camera.getLeftVector());
        return new Vec3(f.x - left.x * x + up.x * y, f.y - left.y * x + up.y * y, f.z - left.z * x + up.z * y).normalize();
    }

    @Nullable
    private static Vec3 onPlane(Vec3 o, Vec3 d, double y) {
        return d.y > -1e-4 ? null : o.add(d.scale((y - o.y) / d.y));
    }

    Target target(double mouseX, double mouseY, int guiWidth, int guiHeight, boolean carrying) {
        Vec3 o = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), d = rayDir(mouseX, mouseY, guiWidth, guiHeight);
        int slot = pile.pick(o, d);
        if (slot >= 0) {
            Pile.Body b = pile.bodies[slot];
            // Carrying what does not go into this stack: put down on top of it, into a slot of its own. With physics
            // only, and while a slot is free: in a full chest the click swaps the two, as in the vanilla screen.
            ItemStack carried = menu.getCarried();
            if (carrying && Chest3DConfig.PHYSICS.get()
                    && (!Stacks.same(carried, b.stack) || b.stack.getCount() >= b.stack.getMaxStackSize())) {
                int free = pile.nearestEmpty(this, b.pos);
                // found by its side: onto the middle of its top, from there it would only fall off
                if (free >= 0) return new Target(Kind.ONTO, free, pile.pickedAt.y < b.top() - 0.02 ? new Vec3(b.rigid.pos.x, b.top(), b.rigid.pos.z) : pile.pickedAt);
            }
            return new Target(Kind.BODY, slot, b.pos);
        }
        if (holdsLid()) return boxTarget(o, d);
        Vec3 r = entry(o, d);
        if (r != null && inOpening(r, 0)) {
            AABB in = interior();
            Vec3 f = onPlane(o, d, in.minY);
            if (f == null) f = r; // a level look into a box open at its front: the floor's near edge
            f = new Vec3(Mth.clamp(f.x, in.minX + Pile.RADIUS, in.maxX - Pile.RADIUS), in.minY, Mth.clamp(f.z, in.minZ + Pile.RADIUS, in.maxZ - Pile.RADIUS));
            return new Target(Kind.FLOOR, pile.nearestEmpty(this, f), f);
        }
        if (side) {
            if (new AABB(blocks[0]).clip(o, o.add(d.scale(8))).isPresent()) return new Target(Kind.CHEST, -1, null);
        } else if (r != null && onFootprint(r)) {
            return new Target(Kind.CHEST, -1, r);
        }
        for (AABB lid : lids) if (lid.clip(o, o.add(d.scale(4))).isPresent()) return new Target(Kind.CHEST, -1, null);
        return new Target(Kind.WORLD, -1, null);
    }

    /**
     * What the mouse points at of a shulker box, by its parts as they are drawn: its walls are low, with a tooth on each, and the
     * lid hangs over it. Its inside (also seen through a tooth, or out over a low wall) and a wall's top: the floor by that. Its
     * outside, and between it and the lid: the rim there, where nothing is put down and nothing is thrown out.
     */
    private Target boxTarget(Vec3 o, Vec3 d) {
        BlockPos p = blocks[0];
        AABB in = interior();
        Vec3 far = o.add(d.scale(8)), enters = in.clip(o, far).orElse(null), lid = nearest(o, far, lidParts()), wall = nearest(o, far, boxWalls());
        Vec3 first = enters != null ? enters : wall;
        if (lid != null && (first == null || o.distanceToSqr(lid) < o.distanceToSqr(first))) return new Target(Kind.CHEST, -1, null);
        // where the ray leaves the inside: on the floor, at a wall
        Vec3 f = enters != null ? in.clip(far, o).orElse(enters) : wall;
        if (enters == null && (wall == null || Math.abs(wall.y - p.getY() - 4 / 16.0) > 1e-4 && Math.abs(wall.y - p.getY() - rim) > 1e-4)) { // no wall's top
            f = wall != null ? wall : new AABB(at(p, -0.5, -0.5, rim), at(p, 0.5, 0.5, (4 + ShulkerViewRenderer.LIFT) / 16.0)).clip(far, o).orElse(null);
            return f == null ? new Target(Kind.WORLD, -1, null) : new Target(Kind.CHEST, -1, new Vec3(Mth.clamp(f.x, in.minX, in.maxX), in.maxY, Mth.clamp(f.z, in.minZ, in.maxZ)));
        }
        f = new Vec3(Mth.clamp(f.x, in.minX + Pile.RADIUS, in.maxX - Pile.RADIUS), in.minY, Mth.clamp(f.z, in.minZ + Pile.RADIUS, in.maxZ - Pile.RADIUS));
        return new Target(Kind.FLOOR, pile.nearestEmpty(this, f), f);
    }

    /** A shulker box's walls, a pixel thick: each four pixels high, its middle half four more (HollowChest#teeth). */
    private List<AABB> boxWalls() {
        List<AABB> walls = new ArrayList<>();
        for (int k = 0; k < 8; k++) { // the back and the front, the left and the right; the wall, and its tooth
            double out = k % 2 == 0 ? -0.5 : 0.5, in = out * 7 / 8, along = k < 4 ? 0.5 : 0.25, y = k < 4 ? 0 : 0.25;
            walls.add(k % 4 < 2 ? new AABB(at(blocks[0], -along, out, y), at(blocks[0], along, in, y + 0.25)) : new AABB(at(blocks[0], out, -along, y), at(blocks[0], in, along, y + 0.25)));
        }
        return walls;
    }

    /** Its lid as it is held up over it, all open: a pixel less where the teeth go (HollowChest#notches). */
    private List<AABB> lidParts() {
        BlockPos p = blocks[0];
        double y = (4 + ShulkerViewRenderer.LIFT) / 16.0;
        List<AABB> parts = new ArrayList<>(List.of(new AABB(at(p, -0.5, -0.5, y + 0.25), at(p, 0.5, 0.5, y + 0.75)), new AABB(at(p, -7 / 16.0, -7 / 16.0, y), at(p, 7 / 16.0, 7 / 16.0, y + 0.25))));
        for (int k = 0; k < 4; k++) parts.add(new AABB(at(p, k % 2 - 0.5, k / 2 - 0.5, y), at(p, (k % 2 - 0.5) / 2, (k / 2 - 0.5) / 2, y + 0.25)));
        return parts;
    }

    /** Where the way from one point to the other first meets one of these boxes; null: none. */
    @Nullable
    private static Vec3 nearest(Vec3 from, Vec3 to, List<AABB> boxes) {
        Vec3 best = null;
        for (AABB box : boxes) {
            Vec3 met = box.clip(from, to).orElse(null);
            if (met != null && (best == null || from.distanceToSqr(met) < from.distanceToSqr(best))) best = met;
        }
        return best;
    }

    /** GUI position of a world point: the mouse ray turned around. For the demo. */
    double[] toGui(Vec3 p, int guiWidth, int guiHeight) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Window window = Minecraft.getInstance().getWindow();
        double t = Math.tan(Math.toRadians(fov) / 2), aspect = (double) window.getWidth() / window.getHeight();
        Vec3 r = p.subtract(camera.getPosition());
        Vector3f f = new Vector3f(camera.getLookVector()), up = new Vector3f(camera.getUpVector()), left = new Vector3f(camera.getLeftVector());
        double z = r.x * f.x + r.y * f.y + r.z * f.z;
        double x = -(r.x * left.x + r.y * left.y + r.z * left.z) / z / (t * aspect), y = (r.x * up.x + r.y * up.y + r.z * up.z) / z / t;
        return new double[]{(x + 1) / 2 * guiWidth, (1 - y) / 2 * guiHeight};
    }

    /** For the demo. */
    private boolean onScreen(Vec3 p) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        double[] at = toGui(p, 1, 1);
        return p.subtract(camera.getPosition()).dot(new Vec3(camera.getLookVector())) > 0 && at[0] >= 0 && at[0] <= 1 && at[1] >= 0 && at[1] <= 1;
    }

    /** Where an item put down by a click appears: where it is held. */
    Vec3 dropPoint(Target t) {
        return carriedPos != null ? carriedPos : t.point().add(0, 0.08, 0);
    }

    /**
     * A click puts the carried item into this slot: it stays where and as it is held. {@code at}: one of the stack
     * dealt out there instead (a drag over the floor).
     */
    void expectDrop(int slot, @Nullable Vec3 at) {
        if (at == null && pile.held != null && !pile.parked) pile.expect(slot, pile.held);
        else if (at != null) pile.expect(slot, at, dealtYaw());
    }

    /** Where one of the carried items dealt out at this point comes to lie: between the walls, turned as it is held. */
    Vec3 dealt(Vec3 p) {
        AABB in = interior();
        double[] w = dealtSize(), a = {Math.abs(w[2]), Math.abs(w[3])};
        double x = w[0] * a[0] + w[1] * a[1], z = w[0] * a[1] + w[1] * a[0];
        return new Vec3(between(p.x, in.minX + x, in.maxX - x), p.y, between(p.z, in.minZ + z, in.maxZ - z));
    }

    /** Whether two of them dealt out at these places lie side by side, and not in each other. */
    boolean apart(Vec3 one, Vec3 other) {
        double[] w = dealtSize();
        double x = other.x - one.x, z = other.z - one.z;
        return Math.abs(x * w[2] - z * w[3]) > 2 * w[0] + 0.002 || Math.abs(x * w[3] + z * w[2]) > 2 * w[1] + 0.002;
    }

    /** Half the sides of one of them lying flat, and the cosine and the sine of its turn. */
    private double[] dealtSize() {
        double turn = Math.toRadians(dealtYaw());
        return new double[]{pile.held != null ? pile.held.hx() : carriedLook.hx(), pile.held != null ? pile.held.hz() : carriedLook.hz(), Math.cos(turn), Math.sin(turn)};
    }

    private float dealtYaw() {
        return pile.held != null ? pile.held.yaw() : yaw + 180;
    }

    /** {@code v} between the two; their middle, when there is no room between them. */
    static double between(double v, double low, double high) {
        return low > high ? (low + high) / 2 : Mth.clamp(v, low, high);
    }

    /** The carried item square to the chest again: the nearest pose in which it is flat, on its side or on its end. */
    void straightenHeld() {
        if (pile.held != null && !pile.parked && pile.flying == null) pile.held.rigid.goalRot.set(Rigid.straight(pile.held.rigid.goalRot));
    }

    /** The hand's swing starts anew: the mouse was elsewhere while it turned the item, and that was no swing. */
    void steady() {
        swing = null;
        handVel = Vec3.ZERO;
    }

    /**
     * Turns the carried item, as the mouse moves with the turn key held: sideways about the upright, up and down
     * about the view's level axis, {@code roll} (the wheel's notches) about the view's own.
     */
    void turnHeld(double dx, double dy, double roll) {
        if (pile.held == null || pile.parked || pile.flying != null) return;
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f left = new Vector3f(camera.getLeftVector()), look = new Vector3f(camera.getLookVector());
        pile.held.rigid.goalRot.premul(new Quaterniond().rotateAxis(Math.toRadians(dx * TURN_STEP), 0, 1, 0)
                .rotateAxis(Math.toRadians(dy * TURN_STEP), -left.x, -left.y, -left.z).rotateAxis(Math.toRadians(roll * 15), look.x, look.y, look.z)).normalize();
    }

    /**
     * Where the carried item is held outside the chest: on the mouse's ray, level with the rim; nearer where the ray
     * meets a block or the open lid first (clear of its face), or where the rim's level is far off (a flat look).
     */
    private Vec3 outside(Vec3 o, Vec3 d) {
        double t = 1.5 * o.distanceTo(interior().getCenter());
        Vec3 level = onPlane(o, d, blocks[0].getY() + rim + 0.1);
        if (level != null) t = Math.min(t, o.distanceTo(level));
        BlockHitResult hit = Minecraft.getInstance().level.clip(Mc.sight(o, o.add(d.scale(t))));
        if (hit.getType() != HitResult.Type.MISS) {
            Direction n = hit.getDirection();
            // back along the ray until it is 0.12 off the face: under the cursor still, and not in the block
            t = o.distanceTo(hit.getLocation()) - 0.12 / Math.max(0.2, Math.abs(d.x * n.getStepX() + d.y * n.getStepY() + d.z * n.getStepZ()));
        }
        // A shulker box's lid, held up over it: the item over the box at the rim, where the ray would come to it through the lid; up
        // at the lid it would seem to lie on it.
        if (holdsLid() && nearest(o, o.add(d.scale(Math.max(0.3, t))), lidParts()) != null) {
            Vec3 there = level != null ? level : o.add(d.scale(1000));
            return at(blocks[0], Mth.clamp(u(0, there), -0.3, 0.3), Mth.clamp(v(0, there), -0.3, 0.3), rim + 0.1);
        }
        for (AABB lid : holdsLid() ? List.<AABB>of() : lids) { // the open lid is no block shape
            var met = lid.clip(o, o.add(d.scale(Math.max(0.3, t))));
            if (met.isPresent()) t = o.distanceTo(met.get()) - 0.3;
        }
        return o.add(d.scale(Math.max(0.3, t)));
    }

    /** Where an item that comes into an empty slot by itself (a number key) lies down: the floor pointed at, else over its cell. */
    Vec3 pointed(int slot) {
        return target.kind() == Kind.FLOOR && target.slot() == slot ? target.point().add(0, 0.1, 0) : cellCenter(slot).add(0, 0.2, 0);
    }

    /** Where a slot's item lies now (its cell when empty). For the demo. */
    Vec3 itemAt(int slot) {
        Pile.Body b = pile.bodies[slot];
        return b != null ? b.pos : cellCenter(slot);
    }

    /**
     * Whether the hand swings fast enough for a throw. Along the floor only, here and in the throw: the hand's rise and
     * fall is the carried item going over what lies there, no move of the player's.
     */
    boolean handFast() {
        return Chest3DConfig.PHYSICS.get() && handVel.horizontalDistance() > THROW_SPEED;
    }

    /**
     * The mouse wheel: raises or lowers the carried item by {@code notches}, from where it is held up to the box's
     * height (under the roof of a box open at its side). False: there is nothing to raise (no physics: items lie at their slots).
     */
    boolean raise(double notches) {
        if (!Chest3DConfig.PHYSICS.get() || menu.getCarried().isEmpty() || carriedLook == null) return false;
        AABB in = interior();
        double max = side ? in.getYsize() - 2 * carriedLook.half() - 0.06 : in.getYsize();
        carriedRaise = (float) Mth.clamp(carriedRaise + notches * RAISE_STEP, 0, Math.max(0, max));
        return true;
    }

    /** Throws the carried item from where it is drawn, with the hand's swing. */
    void throwCarried() {
        Vec3 from = carriedPos != null ? carriedPos : hand != null ? hand : interior().getCenter();
        double speed = handVel.horizontalDistance();
        pile.throwItem(menu.getCarried(), from, new Vec3(handVel.x * 1.15, 0.4 + 0.5 * speed, handVel.z * 1.15));
        carriedPos = null;
    }

    // ---- each frame

    /** Once a frame while the screen is open: target, items, hands, light; a thrown item that landed is put in a slot. */
    void frame(double mouseX, double mouseY, int guiWidth, int guiHeight, boolean overPanel, ChestViewScreen screen) {
        drawsContents = drawnLast;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float k = 1 - (float) Math.exp(-dt * 14);
        followMouse(mouseX, mouseY, guiWidth, guiHeight, dt);
        boolean physics = Chest3DConfig.PHYSICS.get();
        ItemStack carried = menu.getCarried();
        boolean carrying = !carried.isEmpty() && pile.flying == null;

        pile.sync(this, screen); // first: the mouse is to find the bodies of this frame's slots
        if (carrying && !wasCarrying) carriedRaise = 0;
        wasCarrying = carrying;
        target = overPanel ? Target.NONE : target(mouseX, mouseY, guiWidth, guiHeight, carrying);
        ItemStack shown = screen.shownCarried();
        if (carriedLook == null || shown.getItem() != carriedShown.getItem()) carriedLook = Pile.Look.of(shown);
        carriedShown = shown;
        lightUp(mc.level);

        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cam = camera.getPosition(), up = new Vec3(camera.getUpVector());
        AABB in = interior();

        double near = 0.6 * cam.distanceTo(in.getCenter());
        pocket = cam.add(rayDir(guiWidth / 2.0, guiHeight - ChestViewScreen.PANEL_SHUT / 2.0, guiWidth, guiHeight).scale(near));

        // the carried item: over the hovered item, low over the floor (pushing what it meets), over the rim, off the
        // chest on the mouse's ray; over the inventory panel it is the cursor's sprite
        Vec3 ray = rayDir(mouseX, mouseY, guiWidth, guiHeight);
        Vec3 carriedTarget = null;
        boolean inChest = target.kind() == Kind.BODY || target.kind() == Kind.ONTO || target.kind() == Kind.FLOOR;
        if (carrying && !overPanel) {
            Pile.Body over = target.kind() == Kind.BODY ? pile.bodies[target.slot()] : null, held = pile.held;
            // From its position down to its lowest point, as the hand turns it. (Not as it is turned just now: taken as it
            // leaned, the floor it is held over would press it flat, and it would hang the lower for it.)
            double under = held != null && !pile.parked ? held.reach(0, -1, 0) : carriedLook.half();
            carriedTarget = switch (target.kind()) {
                case BODY -> new Vec3(target.point().x, over.top() + 0.07 + under, target.point().z);
                case ONTO -> target.point().add(0, 0.07 + under, 0);
                case FLOOR -> target.point().add(0, physics ? Math.max(0.045, under + 0.006) : 0.12, 0);
                default -> target.point() != null ? target.point().add(0, Math.max(0.1, under + 0.02), 0) : outside(cam, ray);
            };
            if (physics && inChest) carriedTarget = carriedTarget.add(0, carriedRaise, 0);
            // No higher than a heap can be: what lies on the carried item is under the mouse too, and would be gone over for ever.
            if (physics && inChest && !side) carriedTarget = new Vec3(carriedTarget.x, Math.min(carriedTarget.y, leans ? camPos.y - 0.2 : in.maxY + 0.3 + under), carriedTarget.z); // in sight, under the camera
            // Between the walls, no nearer one than it has room as it is turned: held into a wall, it would be pressed out of it askew.
            if (physics && inChest && held != null && !pile.parked && carriedTarget.y - under < in.maxY) {
                carriedTarget = new Vec3(between(carriedTarget.x, in.minX + held.reach(-1, 0, 0), in.maxX - held.reach(1, 0, 0)),
                        side ? between(carriedTarget.y, in.minY + under, in.maxY - held.reach(0, 1, 0)) : carriedTarget.y,
                        between(carriedTarget.z, in.minZ + held.reach(0, 0, -1), in.maxZ - held.reach(0, 0, 1)));
            }
        }
        // its body: in the box among the others, outside through everything
        if (carriedTarget == null) pile.park();
        else pile.pull(shown, carriedTarget, physics && inChest, yaw + 180, in);
        // the light spot: under the hovered item, or where the carried one would come down
        glow = switch (target.kind()) {
            case BODY -> new Vec3(target.point().x, pile.bodies[target.slot()].bottom(), target.point().z);
            case ONTO -> target.point();
            case FLOOR -> carrying ? target.point() : null;
            default -> null;
        };
        noRoom = carrying && target.kind() == Kind.FLOOR && target.slot() < 0;
        // as wide as what it is under: the hovered item, or the carried one that would come down there
        Pile.Body lit = target.kind() == Kind.BODY ? pile.bodies[target.slot()] : null;
        glowRadius = (float) Mth.clamp(1.8 * (lit != null ? Math.hypot(lit.hx(), lit.hz()) : carrying ? Math.hypot(carriedLook.hx(), carriedLook.hz()) : 0),
                0.12, 0.35);

        Vec3 l = anchorArms();
        double ex = Math.abs(l.x) * in.getXsize() / 2 + Math.abs(l.z) * in.getZsize() / 2;

        // the right hand: the carried item at its fingertips; beside what is pointed at, not over it; else holding on to
        // the rim, near and right (before the lower right corner of a box open at its front)
        Vec3 held = carriedTarget != null && carriedPos != null ? carriedPos : carriedTarget != null ? carriedTarget
                : target.kind() == Kind.BODY || target.kind() == Kind.FLOOR || holdsLid() ? target.point() : null; // (off a shulker box alone it goes to the lid, over there)
        Vec3 away = new Vec3(up.x, 0, up.z).normalize();
        double ez = Math.abs(away.x) * in.getXsize() / 2 + Math.abs(away.z) * in.getZsize() / 2;
        Vec3 handTarget;
        if (held == null) {
            // a double chest seen across: on the front wall by its middle, on this hand's side, not over at the lid's far end
            double across = l.x * right.getStepX() + l.z * right.getStepZ();
            handTarget = this.side ? new Vec3(in.getCenter().x, in.minY + 0.1, in.getCenter().z).subtract(l.scale(ex)).subtract(away.scale(ez + 0.12))
                    : holdsLid() ? shulkerLid(1) : lids.isEmpty() || storage == Storage.BARREL ? onRim(in, l.add(away).scale(-1)) // a barrel's lid can stand on this side
                    : blocks.length > 1 && Math.abs(across) > 0.7 ? onFront(in, -Math.signum(across) * 0.3) : onLid(l.scale(-1));
        } else {
            Vec3 back = handAnchor.subtract(held).multiply(1, 0, 1).normalize();
            handTarget = held.add(back.scale(carriedTarget != null ? 0.1 : 0.15)).add(0, carriedTarget != null ? 0.03 : 0.08, 0);
            if (inBox(handTarget)) { // beside an item by a wall: in the box still, not in the wall (a barrel's are 2 px)
                AABB room = in.deflate(0.03);
                handTarget = new Vec3(Mth.clamp(handTarget.x, room.minX, room.maxX), Mth.clamp(handTarget.y, room.minY, room.maxY), Mth.clamp(handTarget.z, room.minZ, room.maxZ));
            }
        }
        // While the other hand opens the lid, this one waits by the screen's corner; it comes in from there, not out of nowhere.
        boolean waits = lifts && lid() < 0.8f;
        if (waits) handTarget = handAnchor.lerp(handTarget, 0.35);
        // (under another chest the camera is still far off then: off the screen, a third of that way is half across it)
        hand = leans && waits ? null : hand == null ? handAnchor.lerp(handTarget, leans ? 0.1 : 0.3) : hand.lerp(handTarget, 1 - (float) Math.exp(-dt * 16));
        // The swing that throws is the mouse's, not the item's: among the others that one is slow to follow.
        Vec3 swung = swing;
        swing = carriedTarget == null ? null : swing == null ? carriedTarget : swing.lerp(carriedTarget, 1 - (float) Math.exp(-dt * 8));
        handVel = swing == null || swung == null || dt <= 0 ? Vec3.ZERO : handVel.lerp(swing.subtract(swung).scale(1 / dt), 1 - (float) Math.exp(-dt * 25));

        // a light in either hand is held up over the chest in the left hand, and lights it
        lightItem = ItemStack.EMPTY;
        lightEmission = 0;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = mc.player.getItemInHand(h);
            int e = Block.byItem(s.getItem()).defaultBlockState().getLightEmission();
            if (e > lightEmission) {
                lightEmission = e;
                lightItem = s;
            }
        }
        // what gives light among the items lights what lies around it (the setting)
        glowing.clear();
        for (Pile.Body b : Chest3DConfig.GLOW.get() ? pile.bodies : new Pile.Body[0]) {
            int e = b == null ? 0 : Block.byItem(b.item).defaultBlockState().getLightEmission();
            if (e > 0) glowing.add(new double[]{b.pos.x, b.pos.y + 0.05, b.pos.z, e});
        }
        // and the one in the hand, or thrown (last frame's place: near enough)
        Vec3 inHand = pile.flying != null ? pile.flying.pos : carriedPos;
        int e = inHand == null || !Chest3DConfig.GLOW.get() ? 0
                : Block.byItem(pile.flying != null ? pile.flying.item : carriedShown.getItem()).defaultBlockState().getLightEmission();
        if (e > 0) glowing.add(new double[]{inHand.x, inHand.y + 0.05, inHand.z, e});
        if (lifts) {
            // the other hand opens the lid and holds it open (with the light, if there is one)
            Vec3 holds = holding(l), atLid = lidHand(holds, lightAnchor, lightAtClose);
            lightHand = atLid != null ? atLid : holds;
            lightPos = lightEmission <= 0 ? null : holdsLid() ? lightHand : lightHand.add(0, 0.1, 0);
        } else if (lightEmission > 0) {
            // holding on to the rim on the other hand's side, off the floor's view; before the upper corner of a box open at its front
            Vec3 lightTarget = this.side ? new Vec3(in.getCenter().x, in.maxY - 0.1, in.getCenter().z).add(l.scale(ex)).subtract(away.scale(ez + 0.25))
                    : !lids.isEmpty() ? onLid(l) : onRim(in, l.subtract(away.scale(0.35)));
            lightHand = lightHand == null ? lightAnchor.lerp(lightTarget, 0.3) : lightHand.lerp(lightTarget, k);
            lightPos = lightHand.add(0, 0.1, 0);
        } else {
            lightHand = lightPos = null;
        }

        for (int i = 0; i < slots; i++) {
            Pile.Body b = pile.bodies[i];
            if (b != null) b.lift += ((target.kind() == Kind.BODY && target.slot() == i ? 0.03f : found(b.stack) ? 0.02f : 0) - b.lift) * k;
        }
        pile.step(this, dt, physics);
        carriedPos = pile.held != null && !pile.parked && pile.flying == null ? pile.held.pos : null;
        if (carrying) heldAt = carriedPos != null ? carriedPos : cam.add(ray.scale(near));

        if (pile.landed != null) {
            Pile.Body landed = pile.landed;
            pile.landed = null;
            int slot = pile.nearestEmpty(this, landed.pos);
            if (slot >= 0) {
                pile.expect(slot, landed); // it stays where and as it lies
                screen.place(slot);
                pile.sync(this, screen); // now: there is to be no frame without it
            } else {
                pile.held = landed; // a full chest: the item stays carried, and comes back to the hand from there
            }
        }
        if (pile.wentOut) {
            pile.wentOut = false;
            screen.throwOut();
        }
    }

    /**
     * Puts the arms' anchors where the arms come from as the camera is now: the screen's lower corners' side, off screen
     * between camera and chest. Gives the light hand's side, level: the camera's left where it comes to, its right with
     * the arms swapped.
     */
    private Vec3 anchorArms() {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cam = camera.getPosition(), look = new Vec3(camera.getLookVector()), up = new Vec3(camera.getUpVector());
        Window window = mc.getWindow();
        double tan = Math.tan(Math.toRadians(fov) / 2), depth = 0.55 * cam.distanceTo(interior().getCenter());
        double side = tan * window.getWidth() / window.getHeight() * depth * 1.3, down = tan * depth * 1.35;
        // The open lid stands at the chest's back: with that on the camera's right the arms swap sides, so that the
        // busy one does not reach through the lid.
        // By where the camera comes to, not where it is on the way: else a hand crosses the chest while it turns in.
        Vec3 ends = new Vec3(Math.cos(Math.toRadians(yaw)), 0, Math.sin(Math.toRadians(yaw)));
        // A barrel's door (on its side) swings out to its hinge's side: the other hand, that opens it, comes from there.
        Direction lidSide = this.side && handle != null ? hingeSide() : facing.getOpposite();
        double front = -(ends.x * lidSide.getStepX() + ends.z * lidSide.getStepZ()); // a chest's front to the camera's left
        // A double chest seen across, opened from its end on the camera's right: the right hand lifts that end, the left
        // one takes the items; else the left hand would reach over to the far left end.
        double from = opener.subtract(interior().getCenter()).dot(new Vec3(right.getStepX(), 0, right.getStepZ()));
        armsSwapped = !holdsLid() && (front > 0.5 || blocks.length > 1 && front > -0.5 && from * (right.getStepX() * ends.x + right.getStepZ() * ends.z) < 0);
        Vec3 sideways = new Vec3(camera.getLeftVector()).scale(armsSwapped ? -side : side);
        handAnchor = cam.add(look.scale(depth)).subtract(sideways).subtract(up.scale(down));
        lightAnchor = cam.add(look.scale(depth)).add(sideways).subtract(up.scale(down));
        return ends.scale(armsSwapped ? -1 : 1);
    }

    /**
     * Where the hand that opens the lid is while it opens or shuts it; null: it is not at that. {@code grip}: where it
     * has the lid as the lid is now ({@link #holding}). Opening, it comes from {@code anchor}'s side to the shut lid's grip,
     * and lifts it by that up to where it holds it open; shutting, it comes from where it was at the close to that place,
     * takes the lid down and lets go. Going up and down it is at the grip, not after it: the lid does not get ahead of the hand.
     */
    @Nullable
    private Vec3 lidHand(Vec3 grip, Vec3 anchor, @Nullable Vec3 atClose) {
        if (closedAt < 0) {
            long t = Util.getMillis() - openedAt;
            // not from the anchor itself: a hand there would have no way to point. From off the screen, once the camera is near, where that
            // starts far off (under another chest): an arm hung in the air there.
            double from = leans ? 0.05 : 0.3, wait = leans ? 100 : 0;
            return t >= REACH_MS + LIFT_MS ? null : t >= REACH_MS ? grip : anchor.lerp(grip, from + (1 - from) * ease((float) Math.max(0, (t - wait) / (REACH_MS - wait))));
        }
        long t = Util.getMillis() - closedAt;
        if (t < CLOSE_REACH_MS) return (atClose != null ? atClose : anchor.lerp(grip, 0.3)).lerp(grip, ease(t / (float) CLOSE_REACH_MS));
        // down with the lid, then off toward the screen's corner as the camera goes back; from a standing barrel's lid, in its
        // rim, up first: going down, the arm would be in the wall
        float off = ease(Mth.clamp((t - CLOSE_REACH_MS - LOWER_MS) / (float) (CLOSE_MS - CLOSE_REACH_MS - LOWER_MS), 0, 1));
        if (storage == Storage.BARREL && !side) return off < 0.4f ? grip.add(0, 0.6 * off, 0) : grip.add(0, 0.24, 0).lerp(anchor, 0.7 * (off - 0.4f) / 0.6f);
        return grip.lerp(anchor, 0.7 * off);
    }

    /**
     * Where a hand that was at {@code from} at the close is on its way off toward {@code anchor}'s side (the screen's
     * corner), as the camera goes back: out of the box first, up over its rim, not through its wall.
     */
    private Vec3 gone(Vec3 from, Vec3 anchor) {
        float k = ease(Math.min(1, (Util.getMillis() - closedAt) / (float) CLOSE_MS));
        // on its side, out through its opening first, before it: else off sideways through its wall
        Vec3 out = !inBox(from) ? from : side ? from.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.5 - v(0, from) + 0.15))
                : new Vec3(from.x, blocks[0].getY() + rim + 0.25, from.z);
        return k < 0.4f ? from.lerp(out, k / 0.4f) : out.lerp(anchor, 0.7 * (k - 0.4f) / 0.6f);
    }

    /**
     * Where the other hand, the one that opens the lid, has it as it is now ({@link #lid}): a chest's turned with the lid
     * from {@link #lidHold}; a shulker box's at its left side, lifted with it.
     */
    private Vec3 holding(Vec3 l) {
        // a barrel's: on its side by the handle; standing, by the end of the free edge on its side, of two the nearer to the camera
        if (storage == Storage.BARREL) return lidGrip(side ? null : l.add(camPos.subtract(interior().getCenter()).multiply(1, 0, 1).normalize().scale(0.5)), lid());
        return holdsLid() ? shulkerLid(-1) : onLid(lidHold(l), lid());
    }

    /**
     * Where the hand that opens a chest's lid holds it open: beside the lid's end on its side {@code l} (of two as far,
     * the one nearer the camera), by the corner of the end's top at the lid's front. Shut, that corner is the lid's lower
     * front one: the hand lifts it by that, from the end, its arm outside the lid and the box also where it comes from the
     * lid's side (the chest seen from a side).
     */
    private Vec3 lidHold(Vec3 l) {
        Vec3 near = l.add(camPos.subtract(interior().getCenter()).multiply(1, 0, 1).normalize().scale(0.5));
        Vec3 a = at(blocks[0], -7 / 16.0 - 0.03, -7 / 16.0 - 0.03, 23 / 16.0 - 0.04), b = at(blocks[0], blocks.length - 1 + 7 / 16.0 + 0.03, -7 / 16.0 - 0.03, 23 / 16.0 - 0.04);
        return b.subtract(a).dot(near) > 0 ? b : a;
    }

    /**
     * Where a hand that holds the open lid at {@code hold} has it with the lid {@code open} (0 shut, 1 open): turned down
     * with the lid about its hinge, the box's top at its back wall (the model's lid: 14 px deep from it, 5 px thick). Shut,
     * the open lid's top is its front; the hand is out of that face then, under the lid's front edge: it comes at it from the side.
     */
    private Vec3 onLid(Vec3 hold, double open) {
        double a = (1 - open) * Math.PI / 2, v = v(0, hold) + 7 / 16.0, y = hold.y - blocks[0].getY() - 9 / 16.0 + 0.04 * (1 - open); // off the hinge
        return at(blocks[0], u(0, hold), -7 / 16.0 + v * Math.cos(a) + y * Math.sin(a), 9 / 16.0 - v * Math.sin(a) + y * Math.cos(a));
    }

    /**
     * For the demo: how deep in the lid or the box's walls the hand's arm is at most, along its middle, where it is on the screen,
     * as the hand has the lid now (blocks; the fingertips' 4 cm are let be: they hold on to it); -1: the hand is not at the lid.
     */
    double armInLid() {
        if (!lifts || holdsLid()) return -1;
        Vec3 l = anchorArms(), opens = lidHand(holding(l), lightAnchor, lightAtClose);
        if (opens == null || hand == null) return -1;
        return Math.max(armIn(lightAnchor, opens), armIn(handAnchor, closedAt < 0 ? hand : gone(handAtClose, handAnchor)));
    }

    /**
     * For the demo: how far the hand that opens a chest's lid is from the lid's lower front corner at its end, while the
     * lid goes up or down (as the model's lid has that corner: turned about the hinge); -1: the lid does not move now.
     */
    double offLid() {
        float open = lid();
        if (!lifts || holdsLid() || open <= 0 || open >= 1) return -1;
        Vec3 tip = lidHand(holding(anchorArms()), lightAnchor, lightAtClose);
        if (tip == null) return -1;
        if (storage == Storage.BARREL) { // from its free edge, between its faces, as the lid is drawn now (turned back shut)
            double half = 0.5 - storage.walls / 16.0;
            Vec3 h = Vec3.atLowerCornerOf(hingeSide().getNormal()), along = Vec3.atLowerCornerOf(open().getNormal()).cross(h);
            Vector3f at = unswung(tip, open);
            Vec3 rel = new Vec3(at.x, at.y, at.z).subtract(lidBox().getCenter().subtract(h.scale(half)));
            return rel.subtract(along.scale(Mth.clamp(rel.dot(along), -half, half))).length();
        }
        double a = open * Math.PI / 2, end = u(0, tip) < (blocks.length - 1) / 2.0 ? -7 / 16.0 : blocks.length - 1 + 7 / 16.0;
        return tip.distanceTo(at(blocks[0], end, -7 / 16.0 + 14 / 16.0 * Math.cos(a), 9 / 16.0 + 14 / 16.0 * Math.sin(a)));
    }

    /** For the demo: how far right of the chest's middle, as the camera has it, the hand that opens the lid holds it (blocks). */
    double lidHeldRight() {
        return holding(anchorArms()).subtract(interior().getCenter()).dot(new Vec3(-Math.cos(Math.toRadians(yaw)), 0, -Math.sin(Math.toRadians(yaw))));
    }

    /** How deep in the lid as the hand has it now, or in the box's walls, the arm from {@code anchor}'s side to {@code tip} is at most (see armInLid). */
    private double armIn(Vec3 anchor, Vec3 tip) {
        Vec3 dir = armDir(anchor, tip);
        if (storage == Storage.BARREL) { // in its lid as that is drawn now, or in the barrel's walls
            AABB lid = lidBox(), in = interior(), block = new AABB(blocks[0]);
            double deepest = 0;
            for (double s = 0.04; s <= ARM * armScale(); s += 0.005) {
                Vec3 p = tip.subtract(dir.scale(s));
                if (!onScreen(p)) continue;
                Vector3f at = unswung(p, lid());
                deepest = Math.max(deepest, inside(at.x - lid.minX, lid.maxX - at.x, at.y - lid.minY, lid.maxY - at.y, at.z - lid.minZ, lid.maxZ - at.z));
                if (!in.contains(p)) deepest = Math.max(deepest, inside(p.x - block.minX, block.maxX - p.x, p.y - block.minY, block.maxY - p.y, p.z - block.minZ, block.maxZ - p.z));
            }
            return deepest;
        }
        double a = lid() * Math.PI / 2, far = blocks.length - 1 + 7 / 16.0, deepest = 0; // the box's and the lid's sides, off blocks[0]'s middle
        AABB in = interior();
        for (double s = 0.04; s <= ARM * armScale(); s += 0.005) {
            Vec3 p = tip.subtract(dir.scale(s));
            if (!onScreen(p)) continue;
            double u = u(0, p), v = v(0, p) + 7 / 16.0, y = p.y - blocks[0].getY();
            // in the lid: along it from the hinge, and up through it
            double along = v * Math.cos(a) + (y - 9 / 16.0) * Math.sin(a), across = (y - 9 / 16.0) * Math.cos(a) - v * Math.sin(a);
            deepest = Math.max(deepest, inside(u + 7 / 16.0, far - u, along, 14 / 16.0 - along, across, 5 / 16.0 - across));
            if (!in.contains(p)) deepest = Math.max(deepest, inside(u + 7 / 16.0, far - u, v, 14 / 16.0 - v, y, 10 / 16.0 - y));
        }
        return deepest;
    }

    /** How deep in a box a point is, by how far in it is from each of the box's faces; 0: outside. */
    private static double inside(double... in) {
        double least = Double.MAX_VALUE;
        for (double d : in) least = Math.min(least, d);
        return Math.max(0, least);
    }

    /**
     * At the top of the open lid, by its corner farthest {@code toward}: where a hand holds it open, its fingertips over
     * the edge (on the arm's side of it: the arm is not to go through the lid). Of two as far, the one at its front edge
     * (it was lifted by that edge, down low at the front of the shut lid), and the one nearer the camera.
     */
    private Vec3 onLid(Vec3 toward) {
        Vec3 to = toward.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(1e-3)).add(camPos.subtract(interior().getCenter()).multiply(1, 0, 1).normalize().scale(1e-4));
        Vec3 best = null;
        for (AABB lid : List.of(lids.get(0), lids.get(lids.size() - 1))) {
            // in from its ends, just off its faces
            AABB top = right.getAxis() == Direction.Axis.X ? lid.deflate(0.06, 0, -0.01) : lid.deflate(-0.01, 0, 0.06);
            for (double x : new double[]{top.minX, top.maxX}) {
                for (double z : new double[]{top.minZ, top.maxZ}) {
                    Vec3 p = new Vec3(x, lid.maxY - 0.01, z);
                    if (best == null || p.subtract(best).dot(to) > 1e-6) best = p;
                }
            }
        }
        return best;
    }

    /** A hand's place at a side of a shulker box's lid held up, a little up it: {@code side} 1 the right, -1 the left. */
    private Vec3 shulkerLid(int side) {
        return at(blocks[0], side * 0.49, 0, (4 + ShulkerViewRenderer.LIFT * lid()) / 16.0 + 0.2);
    }

    /** The place on top of the walls farthest {@code toward}, for a hand to hold on to: not at the back, where the open lid stands. */
    private Vec3 onRim(AABB in, Vec3 toward) {
        Vec3 f = Vec3.atLowerCornerOf(facing.getNormal()), s = Vec3.atLowerCornerOf(right.getNormal()), c = new Vec3(in.getCenter().x, in.maxY + 0.05, in.getCenter().z), best = null;
        double hf = (Math.abs(f.x) * in.getXsize() + Math.abs(f.z) * in.getZsize()) / 2, hs = (Math.abs(s.x) * in.getXsize() + Math.abs(s.z) * in.getZsize()) / 2;
        for (int i = -4; i <= 4; i++) {
            Vec3[] places = {c.add(f.scale(hf + wall0())).add(s.scale(hs * i / 4)), // the front wall; the sides', from their middle on
                    c.add(s.scale(hs + wall0())).add(f.scale(hf * Math.max(i, 0) / 4)), c.subtract(s.scale(hs + wall0())).add(f.scale(hf * Math.max(i, 0) / 4))};
            for (Vec3 p : places) if (best == null || p.subtract(best).dot(toward) > 1e-6) best = p;
        }
        return best;
    }

    /** On top of the front wall, {@code along} blocks off its middle toward {@link #right}: for a hand to hold on to. */
    private Vec3 onFront(AABB in, double along) {
        Vec3 f = Vec3.atLowerCornerOf(facing.getNormal()), s = Vec3.atLowerCornerOf(right.getNormal());
        double hf = (Math.abs(f.x) * in.getXsize() + Math.abs(f.z) * in.getZsize()) / 2;
        return new Vec3(in.getCenter().x, in.maxY + 0.05, in.getCenter().z).add(f.scale(hf + wall0())).add(s.scale(along));
    }

    /** Half a wall's thickness: from the inside to the rim's middle. */
    private double wall0() {
        return storage.walls / 32.0;
    }

    // ---- light

    /** The world's light at the chest. Before its opening too: a barrel is a solid block, with no light of its own place. */
    private void lightUp(ClientLevel level) {
        int here = Mc.lightAt(level, blocks[0]), front = Mc.lightAt(level, blocks[0].relative(open()));
        chestLight = LightTexture.pack(Math.max(LightTexture.block(here), LightTexture.block(front)), Math.max(LightTexture.sky(here), LightTexture.sky(front)));
    }

    /** The brightest light at the block's sides: a solid one has none in it, nor has a side with another at it. */
    static int lightAround(net.minecraft.world.level.Level level, BlockPos pos) {
        int block = 0, sky = 0;
        for (Direction d : Direction.values()) {
            int light = Mc.lightAt(level, pos.relative(d));
            block = Math.max(block, LightTexture.block(light));
            sky = Math.max(sky, LightTexture.sky(light));
        }
        return LightTexture.pack(block, sky);
    }

    /** Where the hand is now, null: nowhere yet. */
    @Nullable
    Vec3 reaching() {
        return hand;
    }

    /**
     * The light at a point of the chest: the world's light at the chest, dimmer down inside the box (sky light most),
     * and a held light source's, falling off quickly and flickering a little.
     */
    int lightAt(Vec3 p, boolean inside) {
        double block = LightTexture.block(chestLight), sky = LightTexture.sky(chestLight);
        if (inside) { // by how far in from the opening
            double depth = Mth.clamp(side ? (0.5 - v(0, p)) / (0.5 - vMin) : (blocks[0].getY() + rim - p.y) / (rim - floor), 0, 1);
            block -= 1.5 * depth;
            sky -= 5 * depth;
        }
        if (lightPos != null) {
            double t = Util.getMillis() / 1000.0, flicker = (0.5 + 0.5 * Math.sin(t * 9.1) * Math.sin(t * 5.3 + 1)) * 0.8;
            block = Math.max(block, lightEmission - 1 - p.distanceTo(lightPos) * 5 - flicker);
        }
        for (double[] g : glowing) block = Math.max(block, g[3] - 1 - Math.sqrt(p.distanceToSqr(g[0], g[1], g[2])) * 5);
        // fractions of a level too: the lightmap is sampled smoothly
        return (int) (Mth.clamp(block, 0, 15) * 16) | (int) (Mth.clamp(sky, 0, 15) * 16) << 16;
    }

    // ---- drawing, from the block entity renderer of one of the blocks

    /**
     * In a shut glass chest (ModChestRenderer), the items as one last left them there; false: none remembered.
     * shortcut: by their kinds alone, as remembered (not their counts, nor what has changed since).
     */
    static boolean drawRemembered(net.minecraft.world.level.Level level, BlockPos pos, PoseStack ps, MultiBufferSource buffers) {
        Layouts.Saved[] saved = Pile.remembered(pos);
        if (saved == null || !(level instanceof ClientLevel client)) return false;
        Direction facing = level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
        ChestView ghost = of(client, pos, facing, null);
        if (ghost == null) return false;
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        MultiBufferSource moving = ShaderCompat.asEntities(buffers);
        for (int i = 0; i < saved.length; i++) {
            Layouts.Saved s = saved[i];
            if (s == null) continue;
            ItemStack stack = new ItemStack(s.item());
            Vec3 c = s.pos().add(0, i * 7 % 54 * 0.00025, 0);
            ghost.drawItem(ps, moving, ghost.lightAt(c, true), stack, Pile.Look.of(stack).sized(s.size()), c, origin, new Quaternionf().set(s.rot()), i, -1);
        }
        return true;
    }

    void renderContents(BlockPos pos, PoseStack ps, MultiBufferSource given) {
        drawnLast = pos;
        asked |= !drawingBaked;
        drawnAt = Util.getMillis();
        if (!pos.equals(drawsContents)) return;
        MultiBufferSource buffers = ShaderCompat.asEntities(given); // all of this moves
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        if (menu == null) lightUp(Minecraft.getInstance().level);
        Onlooker.draw(this, ps, buffers, origin);
        if (menu == null) return; // another player's
        long t = Util.getMillis();
        for (int i = 0; i < slots; i++) {
            Pile.Body b = pile.bodies[i];
            if (b == null) continue;
            boolean hovered = target.kind() == Kind.BODY && target.slot() == i;
            float wobble = hovered ? (float) Math.sin(t / 160.0) * 8 : 0;
            // each a hair higher than the last: where two lie over each other their faces are not in one plane (flicker)
            Vec3 c = b.pos.add(0, b.lift + i * 7 % 54 * 0.00025, 0);
            Quaternionf rot = new Quaternionf().rotationY((float) Math.toRadians(wobble)).mul(new Quaternionf(b.rigid.rot));
            drawItem(ps, buffers, found(b.stack) || search.isEmpty() ? lightAt(c, true) : DIMMED, b.stack, b.look, c, origin, rot, i, b.top() - b.pos.y);
        }
        if (pile.flying != null) {
            Pile.Body f = pile.flying;
            drawItem(ps, buffers, lightAt(f.pos, inBox(f.pos)), f.stack, f.look, f.pos, origin, new Quaternionf(f.rigid.rot), -1, -1);
        }
        for (Pile.Flight f : pile.flights) {
            Vec3 at = f.at(t, heldAt != null ? heldAt : pocket);
            drawItem(ps, buffers, lightAt(at, inBox(at)), f.stack(), f.look(), at, origin, new Quaternionf().rotationY((float) Math.toRadians(f.yaw())), -3, -1);
        }
        if (showBoxes) {
            for (Rigid.Body body : pile.world.bodies) {
                if (body.fixed) continue;
                for (Rigid.Box box : body.boxes) {
                    ps.pushPose();
                    ps.translate(box.wc.x - origin.x, box.wc.y - origin.y, box.wc.z - origin.z);
                    ps.mulPose(new Quaternionf(new Quaterniond().setFromNormalized(new Matrix3d(box.ax[0], box.ax[1], box.ax[2]))));
                    Mc.drawBox(ps, given, box.h.x, box.h.y, box.h.z);
                    ps.popPose();
                }
            }
        }
        if (glow != null) {
            // The spot lies on what is under the hovered item too: that has to be drawn first, now, and not at the
            // frame's end, where the game draws items. (A shader pack's buffers draw see-through things last themselves.)
            if (!ShaderCompat.packInUse()) Mc.flush(given);
            drawGlow(ps, ShaderCompat.marksOnly() ? given : buffers, glow.subtract(origin), glowRadius, noRoom);
        }
        Minecraft mc = Minecraft.getInstance();
        if (carriedPos != null && !carriedShown.isEmpty() && pile.held != null && pile.flying == null) {
            Pile.Body h = pile.held;
            drawItem(ps, buffers, lightAt(carriedPos, inBox(carriedPos)), carriedShown, h.look, carriedPos, origin, new Quaternionf(h.rigid.rot), -2,
                    h.top() - h.pos.y);
        }
        if (lifts || closedAt >= 0) {
            // At the lid as it is drawn in this frame, not in the last one (the screen's frame() comes after the level); shutting,
            // there is no screen any more, and the anchors are to go with the camera too.
            Vec3 l = anchorArms();
            if (lifts && !lidStays && lightHand != null) {
                Vec3 holds = holding(l), atLid = lidHand(holds, lightAnchor, lightAtClose);
                lightHand = atLid != null ? atLid : holds;
            } else if (closedAt >= 0 && lightAtClose != null) {
                lightHand = gone(lightAtClose, lightAnchor);
            }
            if (closedAt >= 0 && handAtClose != null) hand = gone(handAtClose, handAnchor);
            if (lightPos != null && lightHand != null) lightPos = holdsLid() ? lightHand : lightHand.add(0, 0.1, 0);
        }
        boolean arms = Chest3DConfig.HAND.get();
        if (arms && hand != null && handAnchor != null) drawArm(ps, buffers, origin, handAnchor, hand, !armsSwapped);
        if (lightHand != null && lightAnchor != null) {
            if (arms) drawArm(ps, buffers, origin, lightAnchor, lightHand, armsSwapped);
        }
        // shortcut: a light in the hand that holds a shulker box's lid is not drawn (it lights all the same); draw it by the lid if missed
        if (lightHand != null && lightAnchor != null && lightPos != null && !holdsLid()) drawLight(ps, buffers, origin);
    }

    /**
     * The light in the fist of the hand at the lid (about as large to the arm as the game has a held item): a block on
     * the fist, upright, turned with the arm; a sprite (a torch, a lantern) as the game has one in the first person, up
     * out of the fist and before it, upright on the screen, its face to the camera. The camera looks down: upright in the
     * world a sprite would be a sliver, and one hanging from the fist would be behind it; square to the arm it would lie
     * on its side where the arm goes up the screen; in the fist, the fist's top would hide its foot.
     */
    private void drawLight(PoseStack ps, MultiBufferSource buffers, Vec3 origin) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 arm = armDir(lightAnchor, lightHand), fist = lightHand.subtract(arm.scale(0.1)), up, face;
        boolean solid = Mc.model(lightItem).solid();
        float size;
        if (solid) { // square to the arm, as far up as that goes, its face back along the arm; on the fist (0.1 thick), a little in it
            Vec3 square = new Vec3(0, 1, 0).subtract(arm.scale(arm.y));
            up = square.lengthSqr() > 0.04 ? square.normalize() : new Vec3(0, 1, 0);
            face = arm.scale(-1).subtract(up.scale(-arm.dot(up)));
            face = (face.lengthSqr() > 1e-6 ? face : up.cross(new Vec3(1, 0, 0))).normalize();
            size = 0.4f; // FIXED: a block half as large as given
            fist = fist.add(up.scale(0.1 + size / 4 - 0.02));
        } else { // held 3 px over the sprite's bottom (16 px; FIXED: as large as given), a torch's stick's foot
            up = new Vec3(camera.getUpVector());
            face = new Vec3(camera.getLookVector()).scale(-1);
            size = 0.45f;
            fist = fist.add(up.scale(5 / 16.0 * size)).add(face.scale(0.12));
        }
        Vec3 across = up.cross(face);
        ps.pushPose();
        ps.translate(fist.x - origin.x, fist.y - origin.y, fist.z - origin.z);
        ps.mulPose(new Quaternionf(new Quaterniond().setFromNormalized(new Matrix3d(across.x, across.y, across.z, up.x, up.y, up.z, face.x, face.y, face.z))));
        // FIXED turns a sprite's face away: back to the camera, a little round, so that its thickness shows
        if (!solid) ps.mulPose(Axis.YP.rotationDegrees(160));
        ps.scale(size, size, size);
        Mc.drawItem(ps, buffers, LightTexture.FULL_BRIGHT, lightItem, 0);
        ps.popPose();
    }

    /**
     * An item at {@code at} (the middle of its lowest piece), as its {@link Pile.Look} has it lie, turned by {@code rot}.
     * {@code top}: how far over {@code at} its count is written; negative: no count.
     */
    void drawItem(PoseStack ps, MultiBufferSource buffers, int light, ItemStack s, Pile.Look look, Vec3 at, Vec3 origin,
                          Quaternionf rot, int seed, double top) {
        Minecraft mc = Minecraft.getInstance();
        int copies = look.copies(s.getCount());
        ps.pushPose();
        ps.translate(at.x - origin.x, at.y - origin.y, at.z - origin.z);
        ps.mulPose(rot);
        float size = look.size();
        if (look.shape() == Pile.Shape.ARMOR) Armor.draw(ps, buffers, light, s, look.armor(), size);
        else for (int n = 0; n < copies; n++) {
            ps.pushPose();
            if (look.shape() == Pile.Shape.BLOCK) {
                // a stack of blocks: a tower, each turned a little on the one under it
                ps.translate(0, n * (2 * look.half() + 0.0005), 0);
                ps.mulPose(Axis.YP.rotationDegrees(n * 23));
            } else {
                // a stack of sprites: slid apart, one on another
                ps.translate((n - (copies - 1) / 2f) * 0.127 * size, n * size / 16, (n % 2 - 0.5 * Math.min(1, copies - 1)) * 0.109 * size);
                ps.mulPose(Axis.YP.rotationDegrees(n * 13));
            }
            // into its box, see Pile.Look
            ps.translate(look.shift().x, look.shift().y, look.shift().z);
            ps.mulPose(Axis.YP.rotationDegrees(look.turn()));
            Pile.Look.lay(ps, look.shape(), size);
            Mc.drawItem(ps, buffers, light, s, seed + n);
            ps.popPose();
        }
        ps.popPose();

        if (top >= 0 && s.getCount() > 1 && !iconShot) {
            ps.pushPose();
            ps.translate(at.x - origin.x, at.y - origin.y + top + 0.035, at.z - origin.z);
            ps.mulPose(Mc.facingCamera());
            ps.scale(0.004f, -0.004f, 0.004f);
            // a shadow, not a background: in this orientation the background lands in front of the text
            Mc.drawText(ps, buffers, String.valueOf(s.getCount()));
            ps.popPose();
        }
    }

    /**
     * The player's arm with its own skin and proportions, its fingertips at {@code tip}, coming from {@code anchor}'s
     * side (a screen corner): an arm of its own in the air, not stretched to the screen's edge. The model's arm hangs
     * from its shoulder joint along +y, 10 px down to the hand.
     */
    private void drawArm(PoseStack ps, MultiBufferSource buffers, Vec3 origin, Vec3 anchor, Vec3 tip, boolean rightArm) {
        Vec3 dir = armDir(anchor, tip);
        Vec3 shoulder = tip.subtract(dir.scale(ARM * armScale()));
        ps.pushPose();
        ps.translate(shoulder.x - origin.x, shoulder.y - origin.y, shoulder.z - origin.z);
        ps.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) dir.x, (float) dir.y, (float) dir.z));
        ps.scale(armScale(), armScale(), armScale());
        // the arm part's shoulder joint to the origin, and its box (off the joint by a pixel) onto the line
        ps.translate((rightArm ? 6 : -6) / 16f, -2 / 16f, 0);
        Mc.drawArm(ps, buffers, lightAt(tip, false), rightArm);
        ps.popPose();
    }

    /** Which way an arm from {@code anchor}'s side points, shoulder to fingertips at {@code tip}. */
    private Vec3 armDir(Vec3 anchor, Vec3 tip) {
        if (side) { // a box open at its front: the same in it turned to stand open at its top, as BarrelViewRenderer draws it
            Quaternionf turn = open().getRotation(), back = new Quaternionf(turn).conjugate();
            Vec3 c = Vec3.atCenterOf(blocks[0]);
            Vector3f a = back.transform(anchor.subtract(c).toVector3f()), t = back.transform(tip.subtract(c).toVector3f());
            AABB in = interior().move(c.scale(-1));
            Vector3f lo = back.transform(new Vector3f((float) in.minX, (float) in.minY, (float) in.minZ)), hi = back.transform(new Vector3f((float) in.maxX, (float) in.maxY, (float) in.maxZ));
            Vector3f dir = turn.transform(overWall(new Vec3(t).subtract(new Vec3(a)).normalize(), new Vec3(t), new AABB(new Vec3(lo), new Vec3(hi))).toVector3f());
            return new Vec3(dir);
        }
        return overWall(tip.subtract(anchor).normalize(), tip, interior());
    }

    /** {@code dir}, the arm's way to the fingertips at {@code tip}, steeper where the box {@code in}'s wall is in its way. */
    private Vec3 overWall(Vec3 dir, Vec3 tip, AABB in) {
        // reaching in, it goes over the wall, not through it: as steep as the way from the fingertips to the rim needs
        double x = dir.x > 0 ? tip.x - in.minX : in.maxX - tip.x, z = dir.z > 0 ? tip.z - in.minZ : in.maxZ - tip.z, flat = dir.horizontalDistance();
        double back = flat < 1e-3 || x <= 0 || z <= 0 ? 0 : Math.min(x / Math.max(1e-6, Math.abs(dir.x)), z / Math.max(1e-6, Math.abs(dir.z))) * flat;
        // up: how much higher than the fingertips it is to be over the wall; less than nothing for fingertips over the rim, its
        // way up to them from the shoulder then no steeper than keeps it over the wall. Where: going up from fingertips under
        // the rim, at the wall's inner edge (by its outer one it is higher still); coming up to them, past its outer edge.
        double up = in.maxY + 0.11 * armScale() / 0.8 - tip.y, way = back <= 0 ? 0 : up > 0 ? back : back + wall;
        if (way > 0 && way < ARM * armScale() && -dir.y / flat < up / way) dir = new Vec3(dir.x / flat, -up / way, dir.z / flat).normalize();
        return dir;
    }

    /**
     * A soft light spot, on the floor and on what lies there: under the hovered item, or where the carried one would
     * go (red: nowhere, the chest is full). It leaves the depth alone: what is drawn after it and under it is not cut out.
     */
    private static void drawGlow(PoseStack ps, MultiBufferSource buffers, Vec3 at, float r, boolean noRoom) {
        float y = (float) at.y + 0.004f;
        float[][] corners = {{-r, -r, 0, 0}, {-r, r, 0, 1}, {r, r, 1, 1}, {r, -r, 1, 0}};
        // under Photon or BSL a mark on what is there, as the cracks on a block (SpotType): an emissive one is bright and solid there
        var pack = ShaderCompat.marksOnly() ? SpotType.of(noRoom) : null;
        Mc.draw(ps, buffers, pack != null ? pack : RenderType.entityTranslucentEmissive(GLOW), (pose, vc) -> {
            for (float[] c : corners) Mc.vertex(vc, pose, (float) at.x + c[0], y, (float) at.z + c[1], 255, pack != null ? 255 : noRoom ? 70 : 236, pack != null ? 255 : noRoom ? 50 : 190,
                    pack != null ? 255 : noRoom ? 210 : 170, c[2], c[3],
                    OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0, 1, 0);
        });
    }

    /**
     * Self-check of the layout: every cell inside the box and apart from the others, for every facing and both sizes; and
     * of the opening hand's hold on the lid: where it holds it open with the lid open, beside its lower front corner shut.
     */
    static void selfCheck() {
        for (Direction f : Direction.Plane.HORIZONTAL) {
            for (int n = 1; n <= 2; n++) {
                BlockPos a = new BlockPos(3, 5, -7);
                ChestView v = new ChestView(n == 1 ? new BlockPos[]{a} : new BlockPos[]{a, a.relative(f.getCounterClockWise())}, Storage.CHEST, f, false, null, null, 27);
                for (int i = 0; i < v.slots; i++) {
                    Vec3 c = v.cellCenter(i);
                    if (!v.inInterior(c, Pile.RADIUS * 0.9)) throw new IllegalStateException("layout: cell " + i + " off the floor, " + f + " size " + n);
                    for (int j = 0; j < i; j++) {
                        if (c.distanceTo(v.cellCenter(j)) < 0.09) throw new IllegalStateException("layout: cells " + j + ", " + i + " overlap, " + f);
                    }
                }
                for (Direction side : new Direction[]{f.getClockWise(), f.getCounterClockWise()}) {
                    Vec3 hold = v.lidHold(Vec3.atLowerCornerOf(side.getNormal())), shut = v.onLid(hold, 0);
                    double u = v.u(0, shut), front = v.v(0, shut) - 7 / 16.0, low = shut.y - a.getY() - 9 / 16.0;
                    if (v.onLid(hold, 1).distanceTo(hold) > 1e-9 || u > -7 / 16.0 && u < n - 1 + 7 / 16.0 || Math.abs(front) > 0.02 || low < 0 || low > 0.06) {
                        throw new IllegalStateException("lid: the opening hand's hold on it shut " + shut + " is not beside its lower front corner, " + f + " size " + n);
                    }
                }
            }
            // a barrel's lid all open: swung out, and out of the way of the look in, standing up or lying on its side
            // (its handle, which it is hinged opposite, on any side of the lid)
            for (boolean side : new boolean[]{false, true}) {
                for (Direction handle : Direction.values()) {
                    if (handle.getAxis() == (side ? f : Direction.UP).getAxis()) continue;
                    BlockPos a = new BlockPos(3, 5, -7);
                    ChestView v = new ChestView(new BlockPos[]{a}, Storage.BARREL, f, side, handle, null, 27);
                    Vec3 o = Vec3.atLowerCornerOf(v.open().getNormal());
                    AABB lid = v.lids.get(0);
                    if (lid.getCenter().subtract(Vec3.atCenterOf(a)).dot(o) < 0.6 || lid.deflate(1e-4).intersects(v.interior().expandTowards(o.scale(2)))) {
                        throw new IllegalStateException("barrel lid: not out of the opening, " + f + (side ? " on its side" : "") + ", handle " + handle);
                    }
                }
            }
        }
    }
}
