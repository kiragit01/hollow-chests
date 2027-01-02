package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.NarratorStatus;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dev only ({@code gradlew runDemo}): a flat world with a few chest scenes, each opened by a real right click, a
 * screenshot of each (run-demo/screenshots), and a click test on the 3D slots. Result lines start with "[demo]".
 * With -Pchest3d_demo_exit=true the game quits at the end.
 */
final class Demo {
    /** alice or bob: one of two clients on a server, see tools/together.sh. */
    private static final String ROLE = System.getProperty("chest3d.demo.role", "");
    private static final String WORLD = "chest3d-demo";
    static final List<Runnable> plan = new ArrayList<>();
    private static int next, wait;
    private static boolean launched, optionsApplied;
    private static int entering;
    private static int failures;

    /** Waits for the game: a loader may make its mods before there is one. */
    static void start() {
        boolean[] begun = {false};
        Platform.onTick(McDemo::deactivate, () -> {
            if (!begun[0]) begin();
            begun[0] = true;
            tick();
        });
    }

    private static void begin() {
        ChestView.selfCheck();
        Rigid.selfCheck();
        Pile.Look.selfCheck();
        Chest3D.LOGGER.info("[demo] layout self-check passed");
        try {
            java.nio.file.Files.deleteIfExists(Pile.file()); // every run from chests not opened yet, not from the last run's layouts
            java.nio.file.Path world = Pile.file().resolveSibling("saves").resolve(WORLD);
            if (ROLE.isEmpty() && java.nio.file.Files.exists(world)) try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(world)) {
                for (java.nio.file.Path p : files.filter(p -> p.toString().contains(Rummage.MODID) && p.toString().endsWith("layouts.dat")).toList()) java.nio.file.Files.delete(p);
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        Film.register();
        if (ROLE.isEmpty()) build();
        else DemoFilms.together(ROLE.equals("alice"));
    }

    /** As Tremor's autotest: silent, no first-run screens or tutorial toast, no pause when the window loses focus. */
    private static void applyOptions(Minecraft mc) {
        Options options = mc.options;
        options.pauseOnLostFocus = false;
        options.onboardAccessibility = false;
        options.joinedFirstServer = true;
        options.tutorialStep = TutorialSteps.NONE;
        options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
        options.narrator().set(NarratorStatus.OFF);
        options.save();
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        // As Tremor's autotest: the game grabs the mouse only while it thinks its window has the focus, and every grab
        // throws the cursor to the window's middle, into the hand of whoever works at the same machine.
        McDemo.deactivate();
        McDemo.clearToasts(); // advancement and recipe toasts of the demo's own /give
        if (!optionsApplied) {
            optionsApplied = true;
            applyOptions(mc);
            McDemo.ignoreMouse(); // the demo points and clicks by itself: the real one, passing over the window, would move its aim
        }
        if (mc.level == null || mc.player == null) {
            if (!launched && mc.getOverlay() == null && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                launched = true;
                openWorld(mc);
            }
            if (!launched && mc.getOverlay() == null && ++entering == 200) { // a mod's own first screen, or the loader's warnings: nobody is there to click it away
                Chest3D.LOGGER.info("[demo] past the screen {} {}", mc.screen, mc.screen == null ? "" : mc.screen.getNarrationMessage().getString());
                entering = 0;
                mc.setScreen(new TitleScreen());
            }
            // On 1.20.1 the game's own network code now and then stops reading as it logs in (two threads switch the channel's
            // reading off and on, the socket is left unread); it gives up after 30 seconds. Then once more.
            if (launched && !ROLE.isEmpty() && entering % 300 == 299) openWorld(mc);
            if (launched && ++entering == 3600) { // stuck on the way in: nobody is there to see it
                fail("not in the world after three minutes");
                mc.stop();
            }
            return;
        }
        if (wait > 0) wait--;
        else if (next < plan.size()) plan.get(next++).run();
    }

    private static void openWorld(Minecraft mc) {
        Chest3DConfig.HINTS.set(false); // not in the pictures; hintsTest has them
        if (!ROLE.isEmpty()) {
            // the server's port as tools/together.sh has it, in the run's folder: each port's test its own, side by side
            java.nio.file.Path port = java.nio.file.Path.of("server-port.txt");
            String at = "25599";
            try {
                if (java.nio.file.Files.exists(port)) at = java.nio.file.Files.readString(port).trim();
            } catch (java.io.IOException ignored) {
                // the usual one
            }
            McDemo.connect("127.0.0.1:" + at);
            return;
        }
        McDemo.openWorld(WORLD);
    }

    // ---- the plan (flat world: the ground's top is y = -61, blocks stand at y = -60)

    private static final BlockPos SINGLE = new BlockPos(0, -60, 0);

    private static void build() {
        plan.add(Demo::defaultSizes); // not what an earlier run left in the config file
        near(0);
        wait(60); // chunks and lighting
        for (String rule : McDemo.CALM) cmd(rule);
        cmd("time set noon");
        if (Boolean.getBoolean("chest3d.demo.icon")) {
            icon();
            return;
        }
        if (Boolean.getBoolean("chest3d.demo.iron")) {
            iron();
            return;
        }
        if (Boolean.getBoolean("chest3d.demo.mods")) {
            mods();
            return;
        }
        String films = System.getProperty("chest3d.demo.film", "");
        if (!films.isEmpty()) {
            DemoFilms.films(List.of(films.split(",")));
            return;
        }
        cmd("fill -4 -60 -4 64 -55 6 air");
        cmd("clear @p");
        cmd("kill @e[type=item]"); // what an earlier run threw out of a chest
        cmd("give @p minecraft:oak_planks 32");
        cmd("give @p minecraft:bread 5");
        cmd("give @p minecraft:iron_pickaxe");
        // 1: a single chest in the open
        // (few stacks: the clicks tried in it need bare floor, and at the default item size eleven stacks leave little)
        cmd("setblock 0 -60 0 chest[facing=south]" + items(0, Items.DIAMOND, 12, Items.IRON_SWORD, 1, Items.OAK_LOG, 64, Items.APPLE, 5,
                Items.TORCH, 33, Items.REDSTONE, 20, Items.BOW, 1, Items.ARROW, 40));
        // 2: a double chest between walls, a slab over its left half, glass over the right, a fence in front
        cmd("fill 5 -60 -1 8 -58 -1 stone_bricks");
        cmd("fill 5 -60 0 5 -58 0 stone_bricks");
        cmd("fill 8 -60 0 8 -58 0 stone_bricks");
        cmd("setblock 6 -60 0 chest[facing=south,type=right]" + items(0, Items.COBBLESTONE, 64, Items.COAL, 30, Items.RAW_IRON, 9, Items.EMERALD, 3));
        cmd("setblock 7 -60 0 chest[facing=south,type=left]" + items(0, Items.WHEAT, 22, Items.CARROT, 14, Items.PUMPKIN, 2, Items.CAKE, 1));
        cmd("setblock 6 -59 0 smooth_stone_slab[type=top]");
        cmd("setblock 7 -59 0 glass");
        cmd("setblock 6 -60 1 oak_fence");
        // 3: a chest facing a wall, opened from its side
        cmd("setblock 12 -60 0 chest[facing=east]" + items(4, Items.BOOK, 3, Items.FEATHER, 8, Items.INK_SAC, 2, Items.MAP, 1));
        cmd("fill 13 -60 -1 13 -58 1 stone_bricks");
        // 4: a trapped chest in a closed dark room at night, opened with a torch in hand
        cmd("fill 15 -61 -3 21 -56 5 stone hollow");
        cmd("setblock 18 -60 0 trapped_chest[facing=south]" + items(10, Items.GOLD_INGOT, 16, Items.LAPIS_LAZULI, 24, Items.ENDER_PEARL, 4,
                Items.AMETHYST_SHARD, 7));

        // 5: tools, weapons and armor; 6: every slot filled, mostly with blocks
        cmd("setblock 26 -60 0 chest[facing=south]" + items(0, Items.IRON_SWORD, 1, Items.DIAMOND_PICKAXE, 1, Items.GOLDEN_AXE, 1, Items.BOW, 1,
                Items.TRIDENT, 1, Items.SHIELD, 1, Items.IRON_HELMET, 1, Items.DIAMOND_CHESTPLATE, 1, Items.LEATHER_LEGGINGS, 1,
                Items.GOLDEN_BOOTS, 1, Items.ELYTRA, 1, Items.TURTLE_HELMET, 1, Items.SHEARS, 1));
        Object[] full = new Object[54];
        Item[] kinds = {Items.STONE, Items.OAK_PLANKS, Items.COBBLESTONE, Items.SMOOTH_STONE_SLAB, Items.WHITE_CARPET, Items.OAK_STAIRS,
                Items.GLASS, Items.GRANITE, Items.DIRT, Items.IRON_INGOT, Items.CHEST, Items.OAK_FENCE, Items.TNT};
        for (int i = 0; i < 27; i++) {
            full[2 * i] = kinds[i % kinds.length];
            full[2 * i + 1] = i % 3 == 0 ? 64 : i % 3 == 1 ? 6 : 1;
        }
        cmd("setblock 32 -60 0 chest[facing=south]" + items(0, 1, full));
        cmd("setblock 60 -60 0 barrel[facing=south]" + items(0, 1, full)); // 9: and a barrel on its side as full
        // 7: every slot filled with what is large: more than the floor holds side by side
        Item[] large = {Items.IRON_CHESTPLATE, Items.DIAMOND_SWORD, Items.GOLDEN_HELMET, Items.SHIELD, Items.IRON_LEGGINGS, Items.BOW,
                Items.DIAMOND_BOOTS, Items.IRON_PICKAXE, Items.CHAINMAIL_CHESTPLATE};
        for (int i = 0; i < 27; i++) {
            full[2 * i] = large[i % large.length];
            full[2 * i + 1] = 1;
        }
        cmd("setblock 38 -60 0 chest[facing=south]" + items(0, 1, full));

        // 9: the other storages: an ender chest, a barrel with its lid up and one on its side, a shulker box
        cmd("setblock 44 -60 0 ender_chest[facing=south]");
        Item[] ender = {Items.ENDER_PEARL, Items.DIAMOND, Items.OBSIDIAN, Items.ENDER_EYE, Items.DIAMOND_SWORD, Items.GOLDEN_APPLE};
        for (int i = 0; i < ender.length; i++) {
            cmd("item replace entity @p enderchest." + (2 + 4 * i) + " with " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(ender[i])
                    + (ender[i] == Items.DIAMOND_SWORD ? "" : " 12"));
        }
        Object[] food = {Items.COD, 20, Items.SALMON, 12, Items.WHEAT, 40, Items.BREAD, 6, Items.APPLE, 9, Items.FISHING_ROD, 1, Items.BUCKET, 1,
                Items.OAK_PLANKS, 64};
        cmd("setblock 48 -60 0 barrel[facing=up]" + items(1, 3, food));
        cmd("setblock 52 -60 0 barrel[facing=south]" + items(1, 3, food));
        cmd("setblock 56 -60 0 purple_shulker_box[facing=up]" + items(0, 3, new Object[]{Items.SHULKER_SHELL, 2, Items.CHORUS_FRUIT, 30,
                Items.END_ROD, 16, Items.ELYTRA, 1, Items.PURPUR_BLOCK, 64, Items.DIAMOND_PICKAXE, 1, Items.FIREWORK_ROCKET, 48, Items.ENDER_PEARL, 16}));

        if (Boolean.getBoolean("chest3d.demo.shulker")) {
            shulkers();
            return;
        }
        if (!LEAN.equals("false")) {
            leans();
            finish();
            return;
        }
        if (Boolean.getBoolean("chest3d.demo.lid")) {
            sideChests();
            lids();
            for (String light : new String[]{"torch", "lantern", "glowstone"}) { // held up by the hand at the lid
                cmd("item replace entity @p weapon.offhand with minecraft:" + light);
                lidTest("lid_single_" + light, "0.5 -60 2.5 180 40", SINGLE);
                lidTest("lid_double_right_" + light, DOUBLE_RIGHT, DOUBLE, 1);
            }
            cmd("item replace entity @p weapon.offhand with minecraft:torch");
            lidTest("lid_side_left_torch", "42.5 -60 13.6 180 35", new BlockPos(42, -60, 11));
            barrels();
            cmd("item replace entity @p weapon.offhand with minecraft:air");
            finish();
            return;
        }
        scene("1_single", "0.5 -60 2.5 180 40", SINGLE, 14);
        raiseTest();
        clickTest();
        throwTest();
        dragTest();
        gatherTest();
        keyTest();
        stackTest();
        drawerTest();
        turnTest();
        if (Platform.isLoaded("yyzsbackpack")) yyzTest();
        plainKeysTest();
        hintsTest();
        ownKeyTest();
        if (Boolean.getBoolean("chest3d.demo.quick")) { // -Pchest3d_demo_quick=true: the single chest's tests only
            finish();
            return;
        }
        plan.add(() -> Chest3DConfig.HAND.set(false)); // nothing over the items: no arm, no tooltip
        scene("5_gear", "26.5 -60 2.5 180 40", new BlockPos(26, -60, 0), -1);
        plan.add(() -> Chest3DConfig.HAND.set(true));
        scene("6_full", "32.5 -60 2.5 180 40", new BlockPos(32, -60, 0), 13);
        plan.add(() -> Chest3DConfig.HAND.set(false));
        scene("6_full_clear", "32.5 -60 2.5 180 40", new BlockPos(32, -60, 0), -1);
        scene("6_full_hover", "32.5 -60 2.5 180 40", new BlockPos(32, -60, 0), ON_TOP); // the light spot, on what lies under the hovered item
        pullTest();
        plainTest();
        switchesTest();
        glowTest();
        soundTest();
        sortTest();
        searchTest();
        plan.add(() -> ChestView.showBoxes = true);
        scene("5_gear_boxes", "26.5 -60 2.5 180 40", new BlockPos(26, -60, 0), -1);
        scene("7_heap", "38.5 -60 2.5 180 40", new BlockPos(38, -60, 0), -1);
        plan.add(() -> ChestView.showBoxes = false);
        scene("7_heap_clear", "38.5 -60 2.5 180 40", new BlockPos(38, -60, 0), -1);
        scene("9_ender", "44.5 -60 2.5 180 40", new BlockPos(44, -60, 0), -1);
        scene("9_barrel", "48.5 -60 2.5 180 40", new BlockPos(48, -60, 0), -1);
        scene("9_barrel_side", "52.5 -60 2.5 180 40", new BlockPos(52, -60, 0), 13);
        sideTest();
        scene("9_barrel_side_full", "60.5 -60 2.5 180 40", new BlockPos(60, -60, 0), -1);
        plan.add(Demo::scaleTest);
        scene("9_shulker", "56.5 -60 2.5 180 40", new BlockPos(56, -60, 0), -1);
        shulkerLidTest();
        plan.add(() -> Chest3DConfig.ITEM_SCALE.set(2.2)); // everything larger than it is by default, in heaps
        scene("8_big_single", "0.5 -60 2.5 180 40", SINGLE, -1);
        scene("8_big_gear", "26.5 -60 2.5 180 40", new BlockPos(26, -60, 0), -1);
        scene("8_big_full", "32.5 -60 2.5 180 40", new BlockPos(32, -60, 0), -1);
        plan.add(Demo::defaultSizes);
        plan.add(() -> Chest3DConfig.HAND.set(true));
        scene("2_double_cramped", "7.0 -60 2.8 180 35", new BlockPos(6, -60, 0), 2);
        scene("2_double_other_half", "7.0 -60 2.8 180 35", new BlockPos(6, -60, 0), 27 + 2); // the light spot lies there too
        plan.add(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK)); // the camera comes from elsewhere then
        scene("2_double_third_person", "7.0 -60 2.8 180 35", new BlockPos(6, -60, 0), 27 + 2);
        plan.add(() -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        scene("3_front_walled", "12.5 -60 2.3 180 40", new BlockPos(12, -60, 0), 6);
        cmd("time set midnight");
        cmd("item replace entity @p weapon.offhand with minecraft:torch");
        scene("4_dark_torch", "18.5 -60 2.5 180 40", new BlockPos(18, -60, 0), 12);
        // the barrels' lids held open by the hands, the torch's at the door of the one on its side
        scene("9_barrel_torch", "48.5 -60 2.5 180 40", new BlockPos(48, -60, 0), -1);
        scene("9_barrel_side_torch", "52.5 -60 2.5 180 40", new BlockPos(52, -60, 0), -1);
        sideChests();
        scene("4_side_left", "42.5 -60 13.6 180 35", new BlockPos(42, -60, 11), -1);
        scene("4_side_left_in", "42.5 -60 13.6 180 35", new BlockPos(42, -60, 11), 2);
        scene("4_side_right", "48.5 -60 13.6 180 35", new BlockPos(48, -60, 11), -1);
        scene("4_side_right_in", "48.5 -60 13.6 180 35", new BlockPos(48, -60, 11), 2);
        scene("4_front", "44.6 -60 11 90 35", new BlockPos(42, -60, 11), -1);
        for (String[] it : new String[][]{{"9_barrel", "48.5 -60 2.5 180 40", "48"}, {"4_side_left", "42.5 -60 13.6 180 35", "42"}}) {
            BlockPos at = new BlockPos(Integer.parseInt(it[2]), -60, it[0].startsWith("9") ? 0 : 11);
            open(it[1], at);
            wait(30);
            plan.add(() -> Minecraft.getInstance().player.closeContainer());
            for (int t = 0; t < 12; t++) shot("shut_" + it[0] + "_" + t);
            wait(10);
        }
        lids(); // (a torch in the other hand)
        barrels();
        plan.add(() -> Chest3DConfig.HAND.set(false));
        scene("4_dark_torch_no_hand", "18.5 -60 2.5 180 40", new BlockPos(18, -60, 0), 12);
        plan.add(() -> Chest3DConfig.HAND.set(true));
        cmd("item replace entity @p weapon.offhand with minecraft:air");
        cmd("time set noon");
        finish();
    }

    /**
     * Barrels opened from every side, standing up and on their sides: the lid hinged opposite the handle its texture has
     * there, the other hand opening it (screenshots 10_barrel_*).
     */
    private static void barrels() {
        cmd("fill -2 -60 18 30 -56 28 air");
        Object[] food = {Items.COD, 20, Items.APPLE, 9, Items.BREAD, 6, Items.OAK_PLANKS, 64};
        cmd("setblock 2 -60 22 barrel[facing=up]" + items(0, 3, food));
        cmd("setblock 10 -60 24 barrel[facing=north]" + items(0, 3, food));
        cmd("setblock 16 -60 22 barrel[facing=east]" + items(0, 3, food));
        cmd("setblock 24 -60 22 barrel[facing=west]" + items(0, 3, food));
        String[][] cases = {{"up_north", "2.5 -60 19.5 0 40", "2 22"}, {"up_east", "4.5 -60 22.5 90 40", "2 22"}, {"up_west", "0.5 -60 22.5 -90 40", "2 22"},
                {"up_south", "48.5 -60 2.5 180 40", "48 0"}, {"side_north", "10.5 -60 21.5 0 40", "10 24"}, {"side_east", "18.5 -60 22.5 90 40", "16 22"},
                {"side_west", "21.5 -60 22.5 -90 40", "24 22"}, {"side_south", "52.5 -60 2.5 180 40", "52 0"}};
        for (String[] it : cases) {
            String[] xz = it[2].split(" ");
            BlockPos pos = new BlockPos(Integer.parseInt(xz[0]), -60, Integer.parseInt(xz[1]));
            plan.add(() -> { // the game's barrel has its handle at the left of its lid's texture: west standing, on its side on the right
                ChestView v = ChestView.of(Minecraft.getInstance().level, pos, Direction.NORTH, null);
                Direction lid = Minecraft.getInstance().level.getBlockState(pos).getValue(net.minecraft.world.level.block.BarrelBlock.FACING);
                Direction handle = lid.getAxis().isHorizontal() ? lid.getCounterClockWise() : Direction.WEST;
                check(v != null && v.handle == handle, "barrel " + it[0] + ": the handle at its " + (v == null ? "?" : v.handle) + " side (" + handle + "), the lid hinged opposite");
            });
            scene("10_barrel_" + it[0], it[1], pos, -1);
            lidTest("lid_barrel_" + it[0], it[1], pos);
        }
        BlockPos up = new BlockPos(2, -60, 22);
        plan.add(() -> { // the setting off: no lid, nothing for the hand to lift
            Chest3DConfig.BARREL_LID.set(false);
            ChestView v = ChestView.of(Minecraft.getInstance().level, up, Direction.NORTH, null);
            check(v != null && v.handle == null && !v.lifts, "barrel lid off: the barrel opens without its lid");
            Chest3DConfig.BARREL_LID.set(true);
        });
    }

    /** A double chest used from its sides, with the open lid on the left and on the right. */
    private static void sideChests() {
        cmd("fill 40 -60 7 52 -56 15 air");
        cmd("time set noon");
        cmd("setblock 42 -60 10 chest[facing=east,type=left]" + items(0, Items.COAL, 30, Items.EMERALD, 3));
        cmd("setblock 42 -60 11 chest[facing=east,type=right]" + items(0, Items.CARROT, 14, Items.PUMPKIN, 2));
        cmd("setblock 48 -60 11 chest[facing=west,type=left]" + items(0, Items.COAL, 30, Items.EMERALD, 3));
        cmd("setblock 48 -60 10 chest[facing=west,type=right]" + items(0, Items.CARROT, 14, Items.PUMPKIN, 2));
        cmd("setblock 44 -60 14 chest[facing=south,type=right]" + items(0, Items.COAL, 30, Items.EMERALD, 3));
        cmd("setblock 45 -60 14 chest[facing=south,type=left]" + items(0, Items.CARROT, 14, Items.PUMPKIN, 2));
    }

    /** A double chest out in the open, facing south, and where it is opened from: in front of its right half, of its left. */
    private static final BlockPos DOUBLE = new BlockPos(45, -60, 14);
    private static final String DOUBLE_RIGHT = "45.8 -60 16.6 180 40", DOUBLE_LEFT = "44.2 -60 16.6 180 40";

    /** The other hand opening the game's chests' lids and shutting them: single, double, from their sides, an ender chest. */
    private static void lids() {
        lidTest("lid_single", "0.5 -60 2.5 180 40", SINGLE);
        lidTest("lid_double", "7.0 -60 2.8 180 35", new BlockPos(6, -60, 0));
        lidTest("lid_side_left", "42.5 -60 13.6 180 35", new BlockPos(42, -60, 11));
        lidTest("lid_side_right", "48.5 -60 13.6 180 35", new BlockPos(48, -60, 11));
        lidTest("lid_side_left_low", "42.5 -60 13.6 180 35", new BlockPos(42, -60, 11)); // the camera down at the near end, where the hand lifts it
        lidTest("lid_side_right_low", "48.5 -60 13.6 180 35", new BlockPos(48, -60, 11));
        lidTest("lid_double_right", DOUBLE_RIGHT, DOUBLE, 1); // opened from its right: the right hand lifts the right end
        lidTest("lid_double_left", DOUBLE_LEFT, DOUBLE, -1);
        lidTest("lid_walled", "12.5 -60 2.3 180 40", new BlockPos(12, -60, 0));
        lidTest("lid_ender", "44.5 -60 2.5 180 40", new BlockPos(44, -60, 0));
    }

    /**
     * Opens the chest and shuts it again: at every tick of it neither arm is in the lid or the box, as the hand that opens
     * it has the lid then. gradlew runDemo -Pchest3d_lid=true: those ticks shot too (lids only, with and without a torch).
     */
    private static void lidTest(String name, String tp, BlockPos chest) {
        lidTest(name, tp, chest, 0);
    }

    /** {@code end}: 1, the hand that opens it holds the lid's right end, as the camera has it; -1, its left end; 0, either. */
    private static void lidTest(String name, String tp, BlockPos chest, int end) {
        boolean shots = Boolean.getBoolean("chest3d.demo.lid");
        double[] deepest = {0}, off = {0}, right = {0};
        int[] seen = {0}, moving = {0}, when = {-1};
        cmd("tp @p " + tp);
        wait(10);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
        for (int t = 0; t < 26; t++) {
            int tick = t;
            if (t == 1) plan.add(() -> pointAtGui(4, name.endsWith("_low") ? Minecraft.getInstance().getWindow().getGuiScaledHeight() - ChestViewScreen.PANEL_SHUT - 4 : 4)); // at nothing: the hand at the items waits, then holds the lid too
            if (t == 13) plan.add(() -> pointAt(ON_TOP)); // shut with that hand in the box: it is to come out over the rim
            if (t == 16) plan.add(() -> Minecraft.getInstance().player.closeContainer());
            if (t == 12) plan.add(() -> right[0] = ChestView.current != null ? ChestView.current.lidHeldRight() : 0);
            plan.add(() -> {
                ChestView view = ChestView.current;
                double in = view != null ? view.armInLid() : -1, from = view != null ? view.offLid() : -1;
                if (in >= 0) seen[0]++;
                if (from >= 0) moving[0]++;
                if (in > deepest[0]) when[0] = tick;
                deepest[0] = Math.max(deepest[0], in);
                off[0] = Math.max(off[0], from);
                if (shots) McDemo.screenshot(name + "_" + tick, () -> {});
            });
        }
        wait(10);
        plan.add(() -> check(seen[0] >= 12 && deepest[0] < 0.02 && moving[0] >= 6 && off[0] < 0.08 && (end == 0 || right[0] * end > 0.5),
                name + ": the other hand opens the lid and shuts it (" + seen[0] + " ticks), at its corner while it moves (" + moving[0] + " ticks, "
                + Math.round(off[0] * 1000) + " mm off at most), no arm in the lid or the box (deepest " + Math.round(deepest[0] * 1000)
                + " mm, tick " + when[0] + "), holds it " + Math.round(right[0] * 100) / 100.0 + " right of its middle"));
    }

    /** Carried to a shulker box's lid held up over it, an item stays down by the box: up at the lid it would seem to lie on it. */
    private static void shulkerLidTest() {
        BlockPos box = new BlockPos(56, -60, 0);
        open("56.5 -60 2.5 180 40", box);
        wait(25);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("shulker lid test: the 3D screen did not open");
                return;
            }
            take(screen, Items.CHORUS_FRUIT);
            pointAt(screen.view().at(box, 0.2, 0.5, (16 + ShulkerViewRenderer.LIFT) / 16.0 - 0.15)); // the lid's front, up there
        });
        wait(10);
        shot("9_shulker_carried_at_lid");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            Vec3 at = screen.view().carriedPos;
            check(at != null && at.y < box.getY() + (4 + ShulkerViewRenderer.LIFT) / 16.0 - 0.2 && Math.abs(at.x - box.getX() - 0.5) < 0.45
                            && Math.abs(at.z - box.getZ() - 0.5) < 0.45, "shulker lid test: carried to the lid held up, the item stays down over the box (at " + at + ")");
            click(screen, screen.view().interior().getCenter()); // back in
        });
        wait(10);
        closeChest();
    }

    /**
     * gradlew runDemo -Pchest3d_shulker=true: the shulker box opening, open, an item pointed at, closing; and seen from
     * beside it, by the player's own eyes, open.
     */
    private static void shulkers() {
        BlockPos box = new BlockPos(56, -60, 0);
        {
            String n = "sh";
            cmd("tp @p 56.5 -60 2.5 180 40");
            wait(10);
            plan.add(() -> {
                Minecraft mc = Minecraft.getInstance();
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
            });
            for (int t = 0; t < 14; t++) shot(n + "_opening_" + t);
            wait(10);
            shot(n);
            plan.add(() -> pointAt(3)); // an item pointed at: the other hand lets go of the lid for it
            for (int t = 0; t < 10; t++) shot(n + "_take_" + t);
            plan.add(() -> Minecraft.getInstance().player.closeContainer());
            for (int t = 0; t < 14; t++) shot(n + "_closing_" + t);
            wait(15);
            plan.add(() -> ChestView.iconShot = true);
            open("58.2 -59 2.2 135 30", box);
            wait(20);
            shot(n + "_beside");
            closeChest();
            plan.add(() -> ChestView.iconShot = false);
        }
        shulkerLidTest();
        finish();
    }

    /** Glowstone lying in a chest lights what is around it at night; the setting off, it does not. */
    private static void glowTest() {
        BlockPos at = new BlockPos(160, -60, 0);
        cmd("fill 157 -60 -3 163 -56 5 air");
        cmd("setblock 160 -60 0 chest[facing=south]");
        DemoFilms.put("160 -60 0", 4, Items.GLOWSTONE, 8, Items.IRON_PICKAXE, 1, Items.APPLE, 5, Items.DIAMOND, 9, Items.OAK_LOG, 20, Items.BOOK, 3);
        cmd("time set 18000");
        open("160.5 -60 2.5 180 40", at);
        wait(50);
        shot("8_glow");
        double[] lit = {0, 0};
        java.util.function.Consumer<Integer> measure = k -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            ChestView view = screen.view();
            for (Pile.Body b : view.pile.bodies) {
                if (b == null || b.item == Items.GLOWSTONE) continue;
                lit[k] = Math.max(lit[k], (view.lightAt(b.pos, true) & 0xFFFF) / 16.0);
            }
        };
        plan.add(() -> {
            measure.accept(0);
            Chest3DConfig.GLOW.set(false);
        });
        // the glowstone taken into the hand lights too
        double[] carried = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            Chest3DConfig.GLOW.set(true);
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.GLOWSTONE)) {
                pointAt(seen(screen, i));
                double[] gui = screen.view().toGui(seen(screen, i).add(0, 0.02, 0), screen.width, screen.height);
                screen.mouseClicked(gui[0], gui[1], 0);
                screen.mouseReleased(gui[0], gui[1], 0);
                break;
            }
        });
        wait(15);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            ChestView view = screen.view();
            check(view.carriedPos != null && (view.lightAt(view.carriedPos.add(0.15, 0, 0), true) & 0xFFFF) / 16.0 >= 8,
                    "glow test: the glowstone in the hand lights what is by it");
            double[] gui = view.toGui(view.carriedPos, screen.width, screen.height);
            screen.mouseClicked(gui[0], gui[1], 0); // put back
            screen.mouseReleased(gui[0], gui[1], 0);
            Chest3DConfig.GLOW.set(false);
        });
        wait(15);
        wait(3);
        plan.add(() -> {
            measure.accept(1);
            check(lit[0] >= 8 && lit[1] < 4, "glow test: the glowstone lights the items by it (block light " + Math.round(lit[0]) + "; the setting off: "
                    + Math.round(lit[1]) + ")");
        });
        shot("8_glow_off");
        plan.add(() -> Chest3DConfig.GLOW.set(true));
        plan.add(() -> Minecraft.getInstance().player.closeContainer());
        cmd("time set 2500");
        wait(10);
    }

    /** The items dropped into a chest opened afresh are heard (the demo's volume is 0: counted); lying still, they are not. */
    private static void soundTest() {
        BlockPos at = new BlockPos(150, -60, 0);
        cmd("fill 147 -60 -3 153 -56 5 air");
        cmd("setblock 150 -60 0 chest[facing=south]");
        DemoFilms.put("150 -60 0", 2, Items.OAK_LOG, 30, Items.IRON_PICKAXE, 1, Items.APPLE, 5, Items.COBBLESTONE, 64, Items.DIAMOND, 9);
        int[] heard = {0};
        plan.add(() -> heard[0] = Pile.knocks);
        open("150.5 -60 2.5 180 40", at);
        wait(60);
        plan.add(() -> {
            check(Pile.knocks > heard[0], "sound test: the items dropped in are heard (" + (Pile.knocks - heard[0]) + " knocks)");
            heard[0] = Pile.knocks;
        });
        wait(60);
        plan.add(() -> check(Pile.knocks == heard[0], "sound test: lying still, they are quiet (" + (Pile.knocks - heard[0]) + " knocks in 3 s)"));
        plan.add(() -> Minecraft.getInstance().player.closeContainer());
        wait(10);
    }

    /** The sort key: the items glide into rows by kind; the slots stay as they were. On a chest of its own, its layout is not looked at again. */
    private static void sortTest() {
        BlockPos at = new BlockPos(140, -60, 0);
        Object[] goods = {Items.DIAMOND, 9, Items.APPLE, 5, Items.IRON_PICKAXE, 1, Items.OAK_LOG, 30, Items.BREAD, 6, Items.EMERALD, 3, Items.COBBLESTONE, 64,
                Items.REDSTONE, 12, Items.GOLDEN_SWORD, 1, Items.IRON_CHESTPLATE, 1};
        cmd("fill 137 -60 -3 143 -56 5 air");
        cmd("setblock 140 -60 0 chest[facing=south]");
        Object[] many = new Object[2 * 20];
        for (int i = 0; i < 20; i++) { // the kinds mixed up over the slots
            many[2 * i] = goods[2 * (i * 3 % (goods.length / 2))];
            many[2 * i + 1] = goods[2 * (i * 3 % (goods.length / 2)) + 1];
        }
        DemoFilms.put("140 -60 0", 1, many);
        open("140.5 -60 2.5 180 40", at);
        wait(60);
        shot("8_unsorted");
        List<String> before = new ArrayList<>();
        double[] mixed = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("sort test: the 3D screen did not open");
                return;
            }
            for (int i = 0; i < 27; i++) before.add(screen.getMenu().getSlot(i).getItem().toString());
            mixed[0] = kinApart(screen.view().pile.bodies);
            screen.keyPressed(Platform.keyOf(Chest3D.SORT).getValue(), 0, 0);
            check(!screen.view().pile.sorting(), "sort test: the key alone does nothing (a slip)");
            screen.keyPressed(Platform.keyOf(Chest3D.SORT).getValue(), 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL);
            check(screen.view().pile.sorting(), "sort test: Ctrl and the key set the items going");
        });
        wait(80);
        shot("8_sorted");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            ChestView view = screen.view();
            List<String> after = new ArrayList<>();
            for (int i = 0; i < 27; i++) after.add(screen.getMenu().getSlot(i).getItem().toString());
            check(before.equals(after), "sort test: the slots are as they were");
            net.minecraft.world.phys.AABB in = view.interior().inflate(0.03, 0.4, 0.03);
            int out = 0;
            for (Pile.Body body : view.pile.bodies) if (body != null && !in.contains(body.pos)) out++;
            double sorted = kinApart(view.pile.bodies);
            check(!view.pile.sorting() && out == 0 && sorted < mixed[0] * 0.8, "sort test: they lie in the chest by kind (those of a kind "
                    + Math.round(sorted * 100) + "% as far apart as any two, " + Math.round(mixed[0] * 100) + "% before; " + out + " out of it)");
        });
        plan.add(() -> Minecraft.getInstance().player.closeContainer());
        wait(10);
    }

    /** How far apart the items of a kind lie, on the whole, for how far apart any two do. */
    private static double kinApart(Pile.Body[] bodies) {
        int kin = 0, all = 0;
        double kinSum = 0, allSum = 0;
        for (int i = 0; i < bodies.length; i++) {
            for (int j = i + 1; bodies[i] != null && j < bodies.length; j++) {
                if (bodies[j] == null) continue;
                double apart = bodies[j].pos.distanceTo(bodies[i].pos);
                all++;
                allSum += apart;
                if (bodies[j].item == bodies[i].item) {
                    kin++;
                    kinSum += apart;
                }
            }
        }
        return kin == 0 ? 1 : kinSum / kin / (allSum / all);
    }

    /** A kind of storage turned off in the settings, or a block named there, keeps its usual screen; on again, the world's view. */
    @SuppressWarnings("unchecked")
    /** Ctrl+F and what is typed: the diamonds stand out, the keys typed do nothing of their own (Q drops nothing); Esc lets go of it, then of the chest. */
    private static void searchTest() {
        BlockPos at = new BlockPos(170, -60, 0);
        cmd("fill 167 -60 -3 173 -56 5 air");
        cmd("setblock 170 -60 0 chest[facing=south]");
        DemoFilms.put("170 -60 0", 2, Items.DIAMOND, 9, Items.APPLE, 5, Items.IRON_PICKAXE, 1, Items.OAK_LOG, 30, Items.DIAMOND_SWORD, 1, Items.BREAD, 6, Items.EMERALD, 3,
                Items.COBBLESTONE, 64, Items.DIAMOND, 4);
        open("170.5 -60 2.5 180 40", at);
        wait(40);
        int[] items = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("search test: the 3D screen did not open");
                return;
            }
            for (int i = 0; i < 27; i++) items[0] += screen.getMenu().getSlot(i).getItem().getCount();
            screen.keyPressed(Platform.keyOf(Chest3D.SEARCH).getValue(), 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL);
            int drop = Platform.keyOf(Minecraft.getInstance().options.keyDrop).getValue();
            for (char c : "qqqq".toCharArray()) { // the drop key, typed
                screen.keyPressed(drop, 0, 0);
                screen.charTyped(c, 0);
            }
            for (int i = 0; i < 4; i++) screen.keyPressed(com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE, 0, 0); // all of it
            for (char c : "dia".toCharArray()) screen.charTyped(c, 0);
        });
        wait(30);
        shot("8_search");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            ChestView view = screen.view();
            int found = 0, kept = 0;
            for (int i = 0; i < 27; i++) {
                if (view.found(screen.getMenu().getSlot(i).getItem())) found++;
                kept += screen.getMenu().getSlot(i).getItem().getCount();
            }
            check(view.search.equals("dia") && found == 3 && kept == items[0], "search test: \"" + view.search + "\" typed, " + found
                    + " stacks found (the diamonds, the diamond sword), " + (items[0] - kept) + " items dropped by the keys");
            screen.keyPressed(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0);
            check(Minecraft.getInstance().screen == screen && view.search.isEmpty(), "search test: Esc lets go of the search, the chest stays open");
            screen.keyPressed(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0);
        });
        wait(5); // (on 26 the screen goes in the next frame)
        plan.add(() -> check(!(Minecraft.getInstance().screen instanceof ChestViewScreen), "search test: Esc again shuts the chest"));
        wait(10);
    }

    private static void switchesTest() {
        java.util.function.Consumer<Boolean> barrels = on -> Chest3DConfig.BARRELS.set(on);
        Object[][] cases = {{barrels, "", new BlockPos(48, -60, 0), "48.5 -60 2.5 180 40", "barrels off"},
                {null, "minecraft:chest", SINGLE, "0.5 -60 2.5 180 40", "minecraft:chest excluded"},
                {null, "minecraft", new BlockPos(56, -60, 0), "56.5 -60 2.5 180 40", "the game's own excluded"}};
        for (Object[] c : cases) {
            plan.add(() -> {
                if (c[0] != null) ((java.util.function.Consumer<Boolean>) c[0]).accept(false);
                Chest3DConfig.EXCLUDED.set((String) c[1]);
            });
            open((String) c[3], (BlockPos) c[2]);
            plan.add(() -> check(!(Minecraft.getInstance().screen instanceof ChestViewScreen) && Minecraft.getInstance().screen != null,
                    "switches: " + c[4] + ", the usual screen (" + Minecraft.getInstance().screen + ")"));
            closeChest();
            plan.add(() -> {
                if (c[0] != null) ((java.util.function.Consumer<Boolean>) c[0]).accept(true);
                Chest3DConfig.EXCLUDED.set("");
            });
            open((String) c[3], (BlockPos) c[2]);
            plan.add(() -> check(Minecraft.getInstance().screen instanceof ChestViewScreen, "switches: " + c[4] + " undone, in the world again"));
            closeChest();
            wait(30); // the camera back
        }
    }

    static void finish() {
        if (ROLE.isEmpty() && LEAN.equals("false")) plan.add(() -> check(Chest3D.anew == 0, "nothing came in the camera's way, and it stayed where it was (" + Chest3D.anew + ")"));
        plan.add(() -> { // Controls gives a key's name 200 pixels, then come the buttons
            for (String language : new String[]{"en_us", "ru_ru"}) {
                try (var in = new java.io.InputStreamReader(Demo.class.getResourceAsStream("/assets/hollowchests/lang/" + language + ".json"), java.nio.charset.StandardCharsets.UTF_8)) {
                    var names = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
                    int widest = 0;
                    for (var key : Chest3D.KEYS) widest = Math.max(widest, Minecraft.getInstance().font.width(names.get(key.getName()).getAsString()));
                    check(widest <= 190, language + ": the keys' names have room in Controls (" + widest + " pixels at most)");
                } catch (java.io.IOException e) {
                    fail(language + ": " + e);
                }
            }
        });
        plan.add(() -> {
            Chest3D.LOGGER.info("[demo] finished, {} failure(s)", failures);
            if (Boolean.getBoolean("chest3d.demo.exit")) Minecraft.getInstance().stop();
        });
    }

    /**
     * gradlew runDemo -Pchest3d_icon=true: only the shot the project's icon is cut from (screenshots/icon.png): an open
     * chest of bright things on a calm dark floor, away from the other scenes, seen from over its front right corner.
     */
    private static void icon() {
        cmd("tp @p 80.5 -60 2.5 180 40");
        wait(40); // the chunks there
        cmd("fill 70 -61 -10 90 -61 12 black_concrete");
        cmd("fill 70 -60 -10 90 -52 12 air");
        cmd("setblock 80 -60 0 chest[facing=south]" + items(0, 1, new Object[]{Items.DIAMOND, 14, Items.GOLD_INGOT, 10, Items.EMERALD, 7,
                Items.DIAMOND_SWORD, 1, Items.GOLDEN_APPLE, 3, Items.AMETHYST_SHARD, 8, Items.REDSTONE, 16, Items.ENDER_PEARL, 4, Items.LAPIS_LAZULI, 9,
                Items.GOLD_BLOCK, 2, Items.DIAMOND_HELMET, 1, Items.IRON_INGOT, 9, Items.EMERALD, 5, Items.DIAMOND, 6, Items.GOLDEN_CARROT, 5,
                Items.GOLD_INGOT, 6, Items.DIAMOND_BLOCK, 1, Items.GOLDEN_PICKAXE, 1}));
        cmd("fill 81 -59 1 81 -59 2 barrier"); // to stand on, over the chest
        plan.add(() -> {
            Chest3DConfig.HAND.set(false);
            Chest3DConfig.ITEM_SCALE.set(2.0); // a chest brimming over reads better when small
            ChestView.iconShot = true;
            Minecraft.getInstance().options.fov().set(37);
        });
        scene("icon", "81.36 -58 1.98 153 56", new BlockPos(80, -60, 0), -1);
        plan.add(() -> {
            Chest3DConfig.HAND.set(true);
            defaultSizes();
            ChestView.iconShot = false;
            Minecraft.getInstance().options.fov().set(70);
        });
        finish();
    }

    /**
     * gradlew runDemo -Pchest3d_mods=true: the chests and barrels of other mods, eight of a mod at most and the first two
     * double as well: each opened and shot; which are shown in the world, and that those have all their items in it.
     */
    private static void mods() {
        plan.add(() -> {
            java.util.Map<String, Integer> of = new java.util.HashMap<>();
            int x = 0;
            for (net.minecraft.world.level.block.Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
                var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
                if (id.getNamespace().equals("minecraft") || !(block instanceof net.minecraft.world.level.block.AbstractChestBlock<?> || block instanceof net.minecraft.world.level.block.BarrelBlock
                        || block instanceof net.minecraft.world.level.block.ShulkerBoxBlock || block instanceof net.minecraft.world.level.block.EntityBlock && id.getPath().contains("chest")
                        && block.defaultBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING))) continue;
                int n = of.merge(id.getNamespace(), 1, Integer::sum);
                if (n > 8) continue;
                boolean barrel = block instanceof net.minecraft.world.level.block.BarrelBlock;
                boolean two = n <= 2 && block instanceof net.minecraft.world.level.block.ChestBlock;
                for (int halves = 1; halves <= (two ? 2 : 1); halves++) {
                    x += 6;
                    BlockPos at = new BlockPos(x, -60, 20);
                    String name = "m_" + id.getNamespace() + "_" + id.getPath() + (halves == 2 ? "_double" : ""), facing = barrel ? "[facing=up]" : block instanceof net.minecraft.world.level.block.ChestBlock
                            ? "[facing=south" + (halves == 2 ? ",type=right]" : "]")
                            : block.defaultBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING) ? "[facing=south]" : "";
                    cmd("fill " + (x - 2) + " -60 18 " + (x + 3) + " -57 24 air");
                    cmd("setblock " + x + " -60 20 " + id + facing);
                    if (halves == 2) cmd("setblock " + (x + 1) + " -60 20 " + id + "[facing=south,type=left]");
                    DemoFilms.put(x + " -60 20", 3, Items.DIAMOND, 12, Items.IRON_SWORD, 1, Items.APPLE, 5, Items.OAK_LOG, 64);
                    if (halves == 2) DemoFilms.put((x + 1) + " -60 20", 3, Items.CARROT, 12, Items.PUMPKIN, 3);
                    shot(name + "_shut");
                    scene(name, (x + halves / 2.0) + " -60 22.5 180 40", at, 0);
                    // opened and shut once more, a frame every other tick: the box all along
                    open((x + halves / 2.0) + " -60 22.5 180 40", at);
                    wait(20);
                    plan.add(() -> Minecraft.getInstance().player.closeContainer());
                    for (int t = 0; t < 6; t++) {
                        shot(name + "_closing_" + t);
                        wait(1);
                    }
                    wait(15);
                }
            }
            if (Platform.isLoaded("lootr")) lootrFound(x + 6);
            finish();
        });
    }

    /**
     * A chest and a barrel with loot as a structure has them: the game's own blocks with a loot table, which Lootr turns
     * into its own. Opened (twice): in the world, not the plain screen.
     */
    private static void lootrFound(int x) {
        String[] blocks = {"chest[facing=south]", "barrel[facing=up]"};
        for (int i = 0; i < blocks.length; i++) {
            BlockPos at = new BlockPos(x + 6 * i, -60, 20);
            String name = "m_lootr_found_" + blocks[i].substring(0, blocks[i].indexOf('['));
            cmd("fill " + (at.getX() - 2) + " -60 18 " + (at.getX() + 3) + " -57 24 air");
            cmd("setblock " + at.getX() + " -60 20 minecraft:" + blocks[i] + "{LootTable:\"minecraft:chests/simple_dungeon\"}");
            wait(20);
            for (int k = 1; k <= 2; k++) {
                int time = k;
                open((at.getX() + 0.5) + " -60 22.5 180 40", at);
                wait(20);
                shot(name + "_" + k);
                plan.add(() -> {
                    Minecraft mc = Minecraft.getInstance();
                    check(mc.screen instanceof ChestViewScreen, name + " (" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(at).getBlock())
                            + "), opened " + time + "x: in the world (" + (mc.screen == null ? "no screen" : mc.screen.getClass().getSimpleName()) + ")");
                });
                closeChest();
                wait(20);
            }
        }
    }

    /**
     * gradlew runDemo -Pchest3d_iron=true: Iron Chests' chests, of 54 to 108 slots, nearly full (run-demo/mods).
     */
    private static void iron() {
        Item[] kinds = {Items.DIAMOND, Items.IRON_INGOT, Items.OAK_LOG, Items.APPLE, Items.REDSTONE, Items.IRON_SWORD, Items.BREAD, Items.COBBLESTONE,
                Items.GOLD_INGOT, Items.TORCH, Items.BOW, Items.EMERALD, Items.COAL, Items.IRON_PICKAXE, Items.ARROW, Items.GLASS, Items.WHEAT,
                Items.LAPIS_LAZULI, Items.CARROT, Items.STONE};
        String[] chests = {"iron_chest", "gold_chest", "diamond_chest", "crystal_chest"};
        int[] sizes = {54, 81, 108, 108};
        cmd("fill 70 -60 25 120 -56 35 air");
        for (int c = 0; c < chests.length; c++) {
            int x = 72 + 6 * c, filled = sizes[c] * 4 / 5;
            cmd("setblock " + x + " -60 30 ironchest:" + chests[c] + "[facing=south]");
            Object[] pairs = new Object[2 * filled];
            for (int i = 0; i < filled; i++) {
                pairs[2 * i] = kinds[i % kinds.length];
                pairs[2 * i + 1] = i % 4 == 0 ? 64 : i % 4 == 1 ? 12 : 1;
            }
            DemoFilms.put(x + " -60 30", 1, pairs);
        }
        for (int c = 0; c < chests.length; c++) {
            int x = 72 + 6 * c;
            scene("ic_" + chests[c], x + 0.5 + " -60 32.5 180 40", new BlockPos(x, -60, 30), -1);
        }
        // the box all along, opening and shutting (it was gone in frames where the moving lid was taken for part of it)
        cmd("tp @p 84.5 -60 32.5 180 40");
        wait(10);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            BlockPos at = new BlockPos(84, -60, 30);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        });
        for (int t = 0; t < 12; t++) shot("ic_opening_" + t);
        wait(20);
        plan.add(() -> Minecraft.getInstance().player.closeContainer());
        for (int t = 0; t < 12; t++) shot("ic_closing_" + t);
        wait(20);
        // a crystal chest: opened, shut, and a while after (shut it shows what was left in it)
        {
            String st = "";
            int x = 100;
            cmd("setblock " + x + " -60 30 ironchest:crystal_chest[facing=south]");
            Object[] pairs = new Object[2 * 30];
            for (int i = 0; i < 30; i++) {
                pairs[2 * i] = kinds[i % kinds.length];
                pairs[2 * i + 1] = i % 4 == 0 ? 64 : i % 4 == 1 ? 12 : 1;
            }
            DemoFilms.put(x + " -60 30", 1, pairs);
            cmd("tp @p " + (x + 0.5) + " -60 32.5 180 40");
            wait(10);
            plan.add(() -> {
                Minecraft mc = Minecraft.getInstance();
                BlockPos at = new BlockPos(x, -60, 30);
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
            });
            for (int t = 0; t < 16; t++) shot("glass" + st + "_a" + t);
            wait(20);
            shot("glass" + st + "_open");
            plan.add(() -> Minecraft.getInstance().player.closeContainer());
            for (int t = 0; t < 16; t++) shot("glass" + st + "_b" + t);
            wait(30);
            shot("glass" + st + "_shut");
            plan.add(() -> check(Pile.remembered(new BlockPos(x, -60, 30)) != null, "iron: a shut crystal chest has what was left in it to show"));
            cmd("tp @p " + (x + 2.4) + " -59 32.4 135 35"); // beside it, shut
            wait(10);
            shot("glass" + st + "_shut_beside");
        }
        // the server takes these chests' menus too: it answers at once how the items lie, as it keeps them
        open("84.5 -60 32.5 180 40", new BlockPos(84, -60, 30));
        plan.add(() -> {
            ChestView view = ChestView.current;
            check(view != null && view.pile.answered, "iron: the server answers for a chest of 108 slots");
        });
        closeChest();
        finish();
    }

    static void open(String tp, BlockPos chest) {
        cmd("tp @p " + tp);
        wait(10);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
        wait(10);
    }

    static void closeChest() {
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer(); // another mod's chest may have come up in a plain screen
        });
        wait(15);
    }

    /** Opens the chest, points at the item in {@code hover} (wherever the real cursor is), and takes a shot. */
    private static void scene(String name, String tp, BlockPos chest, int hover) {
        open(tp, chest);
        plan.add(() -> pointAt(hover));
        wait(25); // camera move, lid, items dropping in
        rest();
        plan.add(() -> pointAt(hover));
        int[] lids = {0};
        plan.add(() -> lids[0] = ModStorages.lidsUp);
        wait(12); // the server says twice that it is open
        plan.add(() -> {
            ChestView view = ChestView.current;
            if (view != null && view.baked) check(ModStorages.lidsUp == lids[0], name + ": the lid of the mod that draws chests stays down (" + (ModStorages.lidsUp - lids[0]) + " times up)");
            Chest3D.LOGGER.info("[demo] {}: {}", name, Minecraft.getInstance().screen instanceof ChestViewScreen && view != null
                    ? String.format("3D view, camera yaw %.0f pitch %.0f at %s", view.yaw, view.pitch, view.camPos)
                    : "plain GUI (" + Minecraft.getInstance().screen + ")");
            if (view == null) return;
            check(Util.getMillis() - view.drawnAt < 1000, name + ": its inside is drawn");
            double worst = deepest(view.pile);
            check(worst < 0.008, name + ": no two items in the same space (deepest " + Math.round(worst * 1000) + " mm)");
            if (view.side) {
                double highest = -Double.MAX_VALUE;
                for (Pile.Body b : view.pile.bodies) if (b != null) highest = Math.max(highest, b.top());
                check(highest <= view.interior().maxY + 0.001, name + ": nothing in its upper wall ("
                        + Math.round((view.interior().maxY - highest) * 1000) + " mm under it)");
            }
        });
        shot(name);
        closeChest();
    }

    /** Waits for the open chest's items to come to rest, three seconds more at most. */
    static void rest() {
        rest(0.04, 12);
    }

    /** Until all of them sleep: what is still falling over when a storage is shut goes on with it when it is opened. */
    static void sleep() {
        rest(-1, 80);
    }

    private static void rest(double slow, int most) {
        int[] tries = {0};
        plan.add(() -> {
            ChestView view = ChestView.current;
            if (view == null || tries[0]++ >= most) return;
            for (Pile.Body b : view.pile.bodies) {
                if (b != null && !b.rigid.asleep && b.rigid.vel.lengthSquared() > slow) {
                    wait = 5;
                    next--; // this step again
                    return;
                }
            }
        });
    }

    /** How far two of the bodies are into each other at most, in blocks. Wakes them all: sleeping ones are not looked at. */
    static double deepest(Pile pile) {
        pile.world.wakeAll();
        pile.world.step(1 / 240.0);
        return pile.world.deepest;
    }

    /**
     * Clicks one of the three diamond stacks the drag test left, twice in place: all the diamonds must come to the hand,
     * the two other stacks flying there.
     */
    private static void gatherTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        double[][] where = {null};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("gather test: the 3D screen did not open");
                return;
            }
            Vec3 stack = null; // of one the mouse finds: nothing lies over it
            for (int i = 0; i < 27 && stack == null; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.DIAMOND)) stack = seen(screen, i);
            if (stack == null) {
                fail("gather test: no stack of diamonds to click");
                return;
            }
            pointAt(stack);
            where[0] = screen.view().toGui(stack.add(0, 0.02, 0), screen.width, screen.height);
        });
        wait(8); // the hand comes to rest there: a click while it still swings would throw what it holds
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || where[0] == null) return;
            int total = 0;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.DIAMOND)) total += screen.getMenu().getSlot(i).getItem().getCount();
            double[] at = where[0];
            for (int click = 0; click < 2; click++) {
                screen.mouseClicked(at[0], at[1], 0);
                screen.mouseReleased(at[0], at[1], 0);
            }
            int left = 0;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.DIAMOND)) left++;
            check(screen.getMenu().getCarried().getCount() == total && left == 0 && screen.view().pile.flights.size() == 2,
                    "gather test: a double click brings all " + total + " diamonds to the hand (" + screen.getMenu().getCarried().getCount()
                            + " carried, " + left + " stacks left, " + screen.view().pile.flights.size() + " flying in)");
        });
        wait(1);
        shot("1_gather");
        plan.add(() -> {
            // a third click puts the stack down while the others still fly in: they are to end there, not at the inventory
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || where[0] == null) return;
            screen.mouseClicked(where[0][0], where[0][1], 0);
            screen.mouseReleased(where[0][0], where[0][1], 0);
            ChestView view = screen.view();
            check(screen.getMenu().getCarried().isEmpty() && view.pile.flying == null && view.heldAt != null
                            && view.interior().inflate(0.05, 0.3, 0.05).contains(view.heldAt),
                    "gather test: put down by a third click, what still flies in ends in the chest (" + view.pile.flights.size() + " flying, "
                            + screen.getMenu().getCarried().getCount() + " carried, " + (view.pile.flying != null ? "thrown, " : "") + "held at " + view.heldAt + ")");
        });
        wait(10);
        closeChest();
    }

    /**
     * The keys over an item: a number key swaps it with the hotbar, shift-click sends it to the inventory, the drop
     * key throws one out; over the bare floor a number key brings the hotbar's item in. Each must show as a flight.
     */
    private static void keyTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        int[] slot = {-1, -1};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("key test: the 3D screen did not open");
                return;
            }
            // an item the mouse finds (in a heap another may lie over it), a flat one: the planks that come for it are no larger
            for (int i = 0; i < 27; i++) {
                ItemStack s = screen.getMenu().getSlot(i).getItem();
                if (s.is(Items.ARROW)) slot[1] = i;
                else if (slot[0] < 0 && Pile.Look.of(s).shape() == Pile.Shape.SPRITE && seen(screen, i) != null) slot[0] = i;
            }
            if (slot[0] < 0 || slot[1] < 0) {
                fail("key test: no item to point at, or no arrows");
                slot[0] = -1;
                return;
            }
            pointAt(seen(screen, slot[0]));
        });
        wait(4); // a frame: the key goes to the slot the screen has under the mouse
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            Pile pile = screen.view().pile;
            ItemStack hotbar = Minecraft.getInstance().player.getInventory().getItem(0).copy(), lay = screen.getMenu().getSlot(slot[0]).getItem().copy();
            screen.keyPressed(InputConstants.KEY_1, 0, 0);
            check(Stacks.same(screen.getMenu().getSlot(slot[0]).getItem(), hotbar)
                            && Stacks.same(Minecraft.getInstance().player.getInventory().getItem(0), lay) && pile.flights.size() == 2,
                    "key test: key 1 over " + lay + " swaps it with the hotbar's " + hotbar + " (" + pile.flights.size() + " flying)");
        });
        wait(1);
        shot("1_key_swap");
        wait(10);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            Pile pile = screen.view().pile;
            check(pile.bodies[slot[0]] != null && pile.bodies[slot[0]].stack.is(Items.OAK_PLANKS), "key test: the planks lie where that lay");
            screen.clicked(screen.getMenu().getSlot(slot[1]), slot[1], 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE);
            check(screen.getMenu().getSlot(slot[1]).getItem().isEmpty() && pile.flights.size() == 1,
                    "key test: shift-click sends the arrows to the inventory (" + pile.flights.size() + " flying)");
            Vec3 planks = seen(screen, slot[0]);
            pointAt(planks != null ? planks : screen.view().itemAt(slot[0]));
        });
        wait(8);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            Pile pile = screen.view().pile;
            int before = screen.getMenu().getSlot(slot[0]).getItem().getCount();
            screen.keyPressed(InputConstants.KEY_Q, 0, 0);
            check(screen.getMenu().getSlot(slot[0]).getItem().getCount() == before - 1 && pile.flights.size() == 1,
                    "key test: the drop key throws one of " + before + " planks out (" + pile.flights.size() + " flying)");
            // a place the mouse finds the bare floor at: not behind a tall item
            for (int cell = 26; cell >= 0; cell--) {
                double[] at = screen.view().toGui(screen.view().cellCenter(cell).add(0, 0.02, 0), screen.width, screen.height);
                if (screen.view().target(at[0], at[1], screen.width, screen.height, false).kind() != ChestView.Kind.FLOOR) continue;
                pointAt(screen.view().cellCenter(cell));
                return;
            }
            fail("key test: no bare floor to point at");
        });
        wait(8);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int filled = 0;
            for (int i = 0; i < 27; i++) if (!screen.getMenu().getSlot(i).getItem().isEmpty()) filled++;
            screen.keyPressed(InputConstants.KEY_2, 0, 0);
            int now = 0;
            for (int i = 0; i < 27; i++) if (!screen.getMenu().getSlot(i).getItem().isEmpty()) now++;
            check(now == filled + 1 && screen.view().pile.flights.size() == 1, "key test: key 2 over the bare floor brings the hotbar's item in");
        });
        wait(12);
        closeChest();
    }

    /** Puts the sword on the tower of logs: it must go into a slot of its own, the logs stay, and it must lie on them. */
    private static void stackTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        int[] slot = {-1, -1};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("stack test: the 3D screen did not open");
                return;
            }
            for (int i = 0; i < 27; i++) {
                if (screen.getMenu().getSlot(i).getItem().is(Items.IRON_SWORD)) slot[0] = i;
                if (screen.getMenu().getSlot(i).getItem().is(Items.OAK_LOG)) slot[1] = i;
            }
            if (slot[0] < 0 || slot[1] < 0) {
                fail("stack test: no sword or no logs in the chest");
                slot[1] = -1;
                return;
            }
            take(screen, Items.IRON_SWORD);
            Pile.Body logs = screen.view().pile.bodies[slot[1]];
            pointAt(new Vec3(logs.pos.x, logs.top() - 0.02, logs.pos.z));
        });
        wait(2);
        plan.add(() -> { // flat in the hand: the throw before may have left it leaning on a wall, and it is held as it lay
            if (Minecraft.getInstance().screen instanceof ChestViewScreen screen && screen.view().pile.held != null) screen.view().pile.held.rigid.goalRot.rotationY(0);
        });
        wait(12); // the hand comes to rest over the logs
        shot("1_over_logs");
        Pile.Body[] hand = {null};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[1] < 0) return;
            Pile.Body logs = screen.view().pile.bodies[slot[1]];
            hand[0] = screen.view().pile.held;
            click(screen, new Vec3(logs.pos.x, logs.top() - 0.02, logs.pos.z));
            slot[0] = -1;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.IRON_SWORD)) slot[0] = i;
            check(screen.getMenu().getCarried().isEmpty() && slot[0] >= 0 && screen.getMenu().getSlot(slot[1]).getItem().is(Items.OAK_LOG),
                    "stack test: clicking the logs with the sword puts the sword into slot " + slot[0] + ", the logs stay");
            pointAtGui(4, 4);
        });
        wait(1);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0 || slot[1] < 0) return;
            Pile.Body sword = screen.view().pile.bodies[slot[0]], logs = screen.view().pile.bodies[slot[1]];
            // the very body that was held: where and as it was held (how soon it slides off a narrow tower is the frames' matter)
            check(sword != null && sword == hand[0], "stack test: put down over the logs, the sword is the body that was held (" + (sword == null ? "no body"
                    : "its lowest point " + Math.round((sword.bottom() - logs.top()) * 1000) + " mm over their top") + ")");
        });
        wait(25);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0 || slot[1] < 0) return;
            // On them, leaning on them or slid off them (the tower is narrow, and by a wall the sword has no room over its
            // middle): wherever, at rest and in nothing.
            Pile.Body sword = screen.view().pile.bodies[slot[0]], logs = screen.view().pile.bodies[slot[1]];
            boolean still = sword != null && sword.rigid.vel.length() < 0.2;
            double worst = deepest(screen.view().pile);
            check(still && worst < 0.008, "stack test: the sword comes to rest, on the logs or off them (" + (sword == null ? "no body" : "it reaches "
                    + Math.round((sword.top() - logs.top()) * 1000) + " mm over their top, from " + Math.round((sword.bottom() - logs.top()) * 1000)
                    + "; deepest " + Math.round(worst * 1000) + " mm") + ")");
        });
        shot("1_stacked");
        closeChest();
    }

    /**
     * The mouse wheel raises the carried item: raised, carried across the floor up to another flat item it pushes
     * nothing, and put down over that item it lies on it.
     */
    private static void raiseTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        int[] slot = {-1, -1}; // the redstone carried, the apples it goes onto
        Vec3[] path = new Vec3[2]; // from a bare place to the apples
        double[] before = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("raise test: the 3D screen did not open");
                return;
            }
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.APPLE)) slot[1] = i;
            int[] bare = bareCells(screen, 1, 0, java.util.stream.IntStream.range(0, 27).toArray());
            if (slot[1] < 0 || bare == null || take(screen, Items.REDSTONE) < 0) {
                fail("raise test: no apples, no redstone or no bare floor in the chest");
                slot[1] = -1;
                return;
            }
            path[0] = screen.view().cellCenter(bare[0]);
            path[1] = screen.view().pile.bodies[slot[1]].pos;
            pointAt(path[0]);
        });
        wait(25); // the hand comes to rest over the bare floor (slowly past what it touches on its way)
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[1] < 0) return;
            ChestView view = screen.view();
            before[0] = view.carriedPos.y;
            double[] at = view.toGui(path[0], screen.width, screen.height);
            screen.mouseScrolled(at[0], at[1], 0, -5);
            check(view.carriedRaise == 0, "raise test: the wheel lowers the carried item no lower than where it is held");
            screen.mouseScrolled(at[0], at[1], 0, 100);
            float top = view.carriedRaise;
            screen.mouseScrolled(at[0], at[1], 0, -100);
            screen.mouseScrolled(at[0], at[1], 0, 3);
            check(top > 0.2 && top <= view.interior().getYsize() + 1e-6 && Math.abs(view.carriedRaise - 3 * ChestView.RAISE_STEP) < 1e-4,
                    "raise test: the wheel raises it by notches, up to the chest's height (" + Math.round(top * 1000) + " mm at most)");
        });
        wait(12);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[1] < 0) return;
            double up = screen.view().carriedPos.y - before[0];
            check(Math.abs(up - 3 * ChestView.RAISE_STEP) < 0.01, "raise test: three notches up, it is held " + Math.round(up * 1000) + " mm higher");
            path[1] = screen.view().pile.bodies[slot[1]].pos; // (where they lie now)
        });
        for (int step = 1; step <= 8; step++) {
            double t = step / 8.0;
            plan.add(() -> {
                if (slot[1] >= 0) pointAt(path[0].lerp(path[1], t));
            });
            wait(3);
        }
        wait(8);
        shot("1_raised");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[1] < 0) return;
            Pile.Body apples = screen.view().pile.bodies[slot[1]];
            double moved = apples.pos.subtract(path[1]).horizontalDistance();
            check(moved < 0.005, "raise test: carried raised up to the apples, it pushes nothing (they moved " + Math.round(moved * 1000) + " mm)");
            click(screen, apples.pos);
            slot[0] = -1;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.REDSTONE)) slot[0] = i;
            pointAtGui(4, 4);
        });
        wait(25);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0 || slot[1] < 0) {
                if (slot[1] >= 0) fail("raise test: the redstone was not put down");
                return;
            }
            Pile.Body red = screen.view().pile.bodies[slot[0]], apples = screen.view().pile.bodies[slot[1]];
            check(red != null && red.bottom() > apples.bottom() + 0.004,
                    "raise test: put down over the apples, the redstone lies on them (" + (red == null ? "no body"
                            : "its lowest point " + Math.round((red.bottom() - apples.top()) * 1000) + " mm over their top") + ")");
        });
        shot("1_raised_stacked");
        closeChest();
    }

    /** Picks the stack in slot 0 up by clicking it, puts it down on the floor where slot 13's cell is, opens the drawer. */
    /** Taken out from under others, an item comes up through them slowly: what lay on it is not thrown about. */
    private static void pullTest() {
        open("32.5 -60 2.5 180 40", new BlockPos(32, -60, 0));
        wait(60); // the heap comes to rest
        int[] slot = {-1};
        Vec3[] lay = new Vec3[27];
        double[] fastest = {0};
        org.joml.Quaterniond turned = new org.joml.Quaterniond();
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("pull test: the 3D screen did not open");
                return;
            }
            Pile pile = screen.view().pile;
            int most = 0; // the item with the most lying on it
            for (int i = 0; i < 27; i++) {
                Pile.Body b = pile.bodies[i];
                if (b == null) continue;
                lay[i] = b.pos;
                int over = 0;
                for (Pile.Body o : pile.bodies) {
                    if (o != null && o != b && o.bottom() > b.bottom() + 0.004 && o.pos.subtract(b.pos).horizontalDistance() < 0.09) over++;
                }
                if (over > most) {
                    most = over;
                    slot[0] = i;
                }
            }
            if (slot[0] < 0) {
                fail("pull test: nothing lies on anything in the full chest");
                return;
            }
            Chest3D.LOGGER.info("[demo] pull test: taking {} from under {} others", screen.getMenu().getSlot(slot[0]).getItem(), most);
            turned.set(pile.bodies[slot[0]].rigid.rot);
            pointAt(pile.bodies[slot[0]].pos);
            screen.clicked(screen.getMenu().getSlot(slot[0]), slot[0], 0, net.minecraft.world.inventory.ClickType.PICKUP);
        });
        for (int t = 0; t < 30; t++) {
            plan.add(() -> {
                if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
                for (Pile.Body b : screen.view().pile.bodies) if (b != null) fastest[0] = Math.max(fastest[0], b.rigid.vel.length());
            });
        }
        shot("6_pulled");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            ChestView view = screen.view();
            net.minecraft.world.phys.AABB in = view.interior();
            double moved = 0;
            boolean inside = true;
            for (int i = 0; i < 27; i++) {
                Pile.Body b = view.pile.bodies[i];
                if (b == null || lay[i] == null) continue;
                moved = Math.max(moved, b.pos.distanceTo(lay[i]));
                inside &= b.bottom() > in.minY - 0.004 && in.inflate(0.001, 1, 0.001).contains(b.pos);
            }
            check(view.carriedPos != null && view.carriedPos.y > lay[slot[0]].y + 0.03, "pull test: the item came up out of the heap ("
                    + (view.carriedPos == null ? "not held" : Math.round((view.carriedPos.y - lay[slot[0]].y) * 1000) + " mm up") + ")");
            check(fastest[0] < 2, "pull test: nothing was thrown (the fastest item went " + String.format("%.2f", fastest[0]) + " blocks a second)");
            // however it came to lie: that is how it is held
            double askew = view.pile.held == null ? 180 : Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(view.pile.held.rigid.rot.dot(turned)))));
            check(askew < 3, "pull test: in the hand the item is turned as it lay in the heap (" + Math.round(askew) + " degrees off)");
            check(moved < 0.25 && inside, "pull test: the heap stayed a heap, in the box (an item moved " + Math.round(moved * 1000) + " mm at most)");
            screen.clicked(screen.getMenu().getSlot(slot[0]), slot[0], 0, net.minecraft.world.inventory.ClickType.PICKUP); // back
        });
        wait(20);
        closeChest();
    }

    /** The physics setting off: the items lie flat on the floor, each at its slot's place; one is taken and put back there. */
    /** The search on a key of the player's own, without Ctrl: that key's letter is not typed for it. By default it is with Ctrl. */
    private static void ownKeyTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("own key test: the 3D screen did not open");
                return;
            }
            screen.keyPressed(Platform.keyOf(Chest3D.SEARCH).getValue(), 0, 0);
            for (char c : "ff".toCharArray()) screen.charTyped(c, 0); // (the first is let go by a search that began)
            check(screen.view().search.isEmpty(), "own key test: the default key without Ctrl does not search");
            bind(Chest3D.SEARCH, "key.keyboard.b", "NONE");
            screen.keyPressed(Platform.keyOf(Chest3D.SEARCH).getValue(), 0, 0);
            screen.charTyped('b', 0);
        });
        wait(3);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            screen.charTyped('d', 0);
            check(screen.view().search.equals("d"), "own key test: a key set in Controls searches by itself, \"" + screen.view().search + "\" typed after it");
            bind(Chest3D.SEARCH, "key.keyboard.f", "CONTROL");
            screen.keyPressed(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0);
        });
        closeChest();
    }

    /** As Controls does it: with what is held with it where the loader has that (Forge, NeoForge). */
    private static void bind(net.minecraft.client.KeyMapping mapping, String key, String with) {
        try {
            var k = com.mojang.blaze3d.platform.InputConstants.getKey(key);
            for (var m : net.minecraft.client.KeyMapping.class.getMethods()) {
                if (!m.getName().equals("setKeyModifierAndCode")) continue;
                for (Object modifier : m.getParameterTypes()[0].getEnumConstants()) if (modifier.toString().equals(with)) m.invoke(mapping, modifier, k);
                return;
            }
            mapping.setKey(k);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "true": all of {@link #leans}; else those whose names match it. */
    private static final String LEAN = System.getProperty("chest3d.demo.lean", "false");

    /** Whether the test of this name is to be run. */
    static boolean wanted(String name) {
        return LEAN.equals("true") || name.matches(LEAN);
    }

    /** Chests with something on them: gradlew runDemo -Pchest3d_lean=true (or a part of them: -Pchest3d_lean=lean_single|floor), shot at every other tick as they open and shut. */
    private static void leans() {
        Object[] some = {Items.DIAMOND, 12, Items.IRON_SWORD, 1, Items.OAK_LOG, 64, Items.APPLE, 5, Items.TORCH, 33, Items.REDSTONE, 20, Items.BOW, 1,
                Items.ARROW, 40, Items.IRON_CHESTPLATE, 1, Items.COBBLESTONE, 64, Items.BREAD, 6, Items.BOOK, 3, Items.GOLD_INGOT, 16};
        cmd("fill -4 -60 -4 64 -55 6 air");
        cmd("setblock 0 -60 0 chest[facing=south]" + items(0, some)); // under a chest
        cmd("setblock 0 -59 0 chest[facing=south]" + items(0, some));
        for (int y = -60; y <= -58; y++) for (int x = 6; x < 12; x += 2) { // a wall of double ones
            cmd("setblock " + x + " " + y + " 0 chest[facing=south,type=right]" + items(0, some));
            cmd("setblock " + (x + 1) + " " + y + " 0 chest[facing=south,type=left]" + items(1, some));
        }
        cmd("setblock 18 -60 0 chest[facing=south]" + items(0, some)); // under a slab
        cmd("setblock 18 -59 0 smooth_stone_slab");
        cmd("setblock 24 -60 0 ender_chest[facing=south]"); // under stairs
        cmd("setblock 24 -59 0 oak_stairs[facing=north]");
        Object[] full = new Object[54];
        Item[] kinds = {Items.STONE, Items.IRON_CHESTPLATE, Items.COBBLESTONE, Items.DIAMOND_SWORD, Items.OAK_LOG, Items.SHIELD, Items.GLASS, Items.IRON_INGOT, Items.TNT};
        for (int i = 0; i < 27; i++) {
            full[2 * i] = kinds[i % kinds.length];
            full[2 * i + 1] = i % 9 == 1 || i % 9 == 3 || i % 9 == 5 ? 1 : 64; // by hand: 26.4 makes no stacks before a world is loaded
        }
        cmd("setblock 30 -60 0 chest[facing=south]" + items(0, 1, full)); // every slot full, under a chest
        cmd("setblock 30 -59 0 chest[facing=south]");
        lean("lean_full", "30.5 -60 2.5 180 40", new BlockPos(30, -60, 0));
        lean("lean_single", "0.5 -60 2.5 180 40", SINGLE);
        lean("lean_double", "9.0 -60 2.8 180 40", new BlockPos(8, -60, 0));
        lean("lean_double_middle", "9.0 -60 2.8 180 10", new BlockPos(8, -59, 0));
        lean("lean_double_top", "9.0 -60 2.8 180 -10", new BlockPos(8, -58, 0));
        lean("lean_slab", "18.5 -60 2.5 180 40", new BlockPos(18, -60, 0));
        lean("lean_stairs", "24.5 -60 2.5 180 40", new BlockPos(24, -60, 0));
        covered(some, full);
        cover("cover_sorted", 100, "chest[facing=south]", some, true, false, false);
        cover("cover_double", 105, "chest[facing=south,type=right]", some, false, false, false);
        cover("cover_full", 110, "chest[facing=south]", full, false, false, false);
        cover("cover_full_uncovered", 115, "chest[facing=south]", full, false, true, false);
        cover("cover_barrel", 120, "barrel[facing=up]", some, true, false, false);
        cover("cover_deep_full", 125, "chest[facing=south]", full, false, false, true);
        cover("cover_deep_barrel", 130, "barrel[facing=up]", some, true, false, true);
        coverOpen("cover_open_chest", 135, "chest[facing=south]", some, false, "stone_slab", "leans");
        coverOpen("cover_open_deep", 140, "chest[facing=south,type=right]", some, true, "stone_slab", "leans");
        coverOpen("cover_open_barrel", 145, "barrel[facing=up]", some, false, "stone", "side");
        coverOpen("cover_open_walled", 150, "barrel[facing=up]", some, false, "stone", "plain");
        int at = 160;
        for (String kind : new String[]{"chest[facing=south]", "chest[facing=south,type=right]", "barrel[facing=up]", "barrel[facing=south]"}) {
            camera("camera_" + new String[]{"single", "double", "barrel", "barrel_side"}[(at - 160) / 5], at, kind, some);
            at += 5;
        }
        camera("camera_end", at, "chest[facing=south,type=right]", some);
        doubleFrom("double_from", at, some);
        plan.add(Boxes::selfCheck); // (Minecraft 26 has no stacks before a world is there)
        DemoPlaces.all();
        plan.add(() -> check(Pile.grown(1, 1) == 1 && Pile.grown(0.5f, 0.5f * ChestView.NEARER) > 0 && Pile.grown(0.5f * ChestView.NEARER, 0.5f) > 1 && Pile.grown(1, 0.9f) == 0,
                "cover: only a size that something on the chest makes keeps the places, not one of the settings'"));
    }

    /** Barrels that do not open at their lids, looked into at a side; and the settings of all this. */
    private static void covered(Object[] some, Object[] full) {
        cmd("fill 35 -60 -3 62 -57 6 air");
        cmd("setblock 36 -60 0 barrel[facing=up]" + items(0, some)); // under a block
        cmd("setblock 36 -59 0 stone");
        for (int x = 41; x < 44; x++) for (int y = -60; y < -57; y++) cmd("setblock " + x + " " + y + " 0 barrel[facing=up]" + items(0, 1, full)); // in a stack of them
        cmd("setblock 48 -60 0 barrel[facing=west]" + items(0, some)); // its lid against a wall
        cmd("setblock 47 -60 0 stone");
        cmd("setblock 48 -59 0 stone");
        cmd("setblock 54 -60 0 barrel[facing=up]" + items(0, some)); // under a hopper
        cmd("setblock 54 -59 0 hopper");
        cmd("setblock 60 -61 0 dirt"); // (one left by the last run would be emptied, and not set anew)
        cmd("setblock 60 -61 0 barrel[facing=north]" + items(0, some)); // in the ground, its lid against that
        Object[][] cases = {{"barrel_block", new BlockPos(36, -60, 0), Direction.SOUTH, "36.5 -60 2.5 180 40"}, {"barrel_stack", new BlockPos(42, -59, 0), Direction.SOUTH, "42.5 -60 2.5 180 10"},
                {"barrel_wall", new BlockPos(48, -60, 0), Direction.SOUTH, "48.5 -60 2.5 180 40"}, {"barrel_hopper", new BlockPos(54, -60, 0), null, "54.5 -60 2.5 180 40"},
                {"barrel_ground", new BlockPos(60, -61, 0), Direction.UP, "60.5 -60 1.8 180 60"}};
        for (Object[] c : cases) {
            if (!LEAN.equals("true") && !((String) c[0]).matches(LEAN)) continue;
            Direction[] open = {null};
            plan.add(() -> Chest3DConfig.LOOK_IN.set(false));
            open((String) c[3], (BlockPos) c[1]);
            wait(5);
            plan.add(() -> {
                boolean plain = Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && !(Minecraft.getInstance().screen instanceof ChestViewScreen);
                check(plain || c[2] == null, c[0] + ": with the setting off its usual screen");
                Chest3DConfig.LOOK_IN.set(true);
            });
            closeChest();
            wait(10);
            open((String) c[3], (BlockPos) c[1]);
            wait(5);
            plan.add(() -> {
                open[0] = Minecraft.getInstance().screen instanceof ChestViewScreen screen ? screen.view().open() : null;
                check(open[0] != null && (c[2] == null || open[0] == c[2]), c[0] + ": opened at its " + open[0] + " side");
            });
            closeChest();
            wait(10);
            lean((String) c[0], (String) c[3], (BlockPos) c[1]);
        }
        // the lower floor turned off and on: what lay at rest lies on the floor there is
        if (LEAN.equals("true") || "floor".matches(LEAN)) for (boolean deep : new boolean[]{false, true}) {
            plan.add(() -> Chest3DConfig.DEEP_FLOOR.set(deep));
            for (Object[] c : new Object[][]{{"full", new BlockPos(30, -60, 0), "30.5 -60 2.5 180 40"}, {"slab", new BlockPos(18, -60, 0), "18.5 -60 2.5 180 40"}}) {
                open((String) c[2], (BlockPos) c[1]);
                wait(30);
                shot("lean_" + c[0] + (deep ? "_deep" : "_usual_floor"));
                plan.add(() -> {
                    if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                        fail("lower floor, " + c[0] + ": no 3D view");
                        return;
                    }
                    double least = 1;
                    for (Pile.Body b : screen.view().pile.bodies) if (b != null) least = Math.min(least, b.bottom() - screen.view().interior().minY);
                    check(Math.abs(least) < 0.03 && Math.abs(screen.view().floor - (deep ? 1 : 4) / 16.0) < 1e-6,
                            "lower floor " + (deep ? "on" : "off") + ", " + c[0] + ": the floor at " + screen.view().floor * 16 + " px, the lowest item " + Math.round(least * 1000) + " mm over it");
                });
                closeChest();
                wait(10);
            }
        }
    }

    /**
     * A storage in use gets something put on it, and that is taken off again (or the other way round): its items lie where they
     * lay, on the floor of the moment, though larger and smaller. {@code setting}: it gets the lower floor by the setting instead.
     */
    private static void cover(String name, int x, String blocks, Object[] items, boolean sorted, boolean coveredFirst, boolean setting) {
        if (!wanted(name)) return;
        BlockPos chest = storage(x, blocks, items);
        Vec3[][] lay = {null};
        for (int n = 0; n < 3; n++) {
            boolean covered = n % 2 == 1 != coveredFirst, first = n == 0;
            if (setting) plan.add(() -> Chest3DConfig.DEEP_EVERYWHERE.set(covered));
            else over(x, blocks, !covered ? "air" : blocks.startsWith("barrel") ? "stone" : "stone_slab"); // (the game itself opens no chest under a whole block of stone)
            wait(5);
            open((x + 0.5) + " -60 -5.5 180 40", chest);
            plan.add(() -> pointAt(-1));
            wait(30);
            if (first && sorted) {
                plan.add(() -> {
                    if (Minecraft.getInstance().screen instanceof ChestViewScreen screen)
                        screen.keyPressed(Platform.keyOf(Chest3D.SORT).getValue(), 0, com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL);
                });
                wait(50);
            }
            rest();
            shot(name + "_" + n);
            plan.add(() -> {
                if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                    fail(name + ": no 3D view" + (covered ? " under a block" : ""));
                    return;
                }
                lies(screen.view(), first ? null : lay[0], name + ": " + (setting ? covered ? "the lower floor" : "the usual floor" : covered ? "under a block" : "nothing on it") + (first ? "" : ", as it lay before"));
                check(!setting || Math.abs(screen.view().floor * 16 - (covered ? screen.view().storage.walls : screen.view().storage.floorPx)) < 1e-6, name + ": the floor at " + screen.view().floor * 16 + " px");
                lay[0] = places(screen.view());
            });
            closeChest();
        }
        if (setting) plan.add(Demo::defaultSizes);
    }

    /** A chest or barrel (two chests) with these items in each, nothing around it. */
    static BlockPos storage(int x, String blocks, Object[] items) {
        near(x);
        cmd("fill " + (x - 1) + " -60 -10 " + (x + 2) + " -57 -5 air");
        wait(5);
        cmd("setblock " + x + " -60 -8 " + blocks + items(0, 1, items));
        if (blocks.contains("type=right")) cmd("setblock " + (x + 1) + " -60 -8 " + blocks.replace("right", "left") + items(0, 1, items));
        return new BlockPos(x, -60, -8);
    }

    private static void over(int x, String blocks, String block) {
        cmd("fill " + x + " -59 -8 " + (blocks.contains("type=right") ? x + 1 : x) + " -59 -8 " + block);
    }

    /** Where the items lie, by slot. */
    static Vec3[] places(ChestView view) {
        Vec3[] places = new Vec3[view.slots];
        for (int i = 0; i < view.slots; i++) if (view.pile.bodies[i] != null) places[i] = view.pile.bodies[i].pos;
        return places;
    }

    /** The items lie on the floor, in the storage, not in each other, and where they lay ({@code was}, by slot; null: not known). */
    static void lies(ChestView view, Vec3[] was, String what) {
        net.minecraft.world.phys.AABB in = view.interior();
        double low = 1, far = 0, sum = 0;
        int count = 0, out = 0;
        for (int i = 0; i < view.slots; i++) {
            Pile.Body b = view.pile.bodies[i];
            if (b == null) continue;
            count++;
            low = Math.min(low, b.bottom() - in.minY);
            if (!in.inflate(0.03).expandTowards(0, 2, 0).contains(b.pos)) out++; // (a full chest's heap is higher than its rim)
            if (was == null || was[i] == null) continue;
            double off = b.pos.subtract(was[i]).horizontalDistance();
            far = Math.max(far, off);
            sum += off;
        }
        double mean = sum / Math.max(1, count), into = deepest(view.pile);
        check(count > 0 && out == 0 && Math.abs(low) < 0.03 && into < 0.02 && mean < 0.06, what + " (" + count + " items, " + out + " out of it, moved " + Math.round(mean * 100) + " cm, at most "
                + Math.round(far * 100) + "; the lowest " + Math.round(low * 1000) + " mm over the floor, " + Math.round(into * 1000) + " mm into each other)");
    }

    /** Another player puts something on a storage while it is open, an item in the hand: the camera goes in under it, or to a barrel's side; with walls around, the plain screen comes. */
    private static void coverOpen(String name, int x, String blocks, Object[] items, boolean deep, String block, String then) {
        if (!wanted(name)) return;
        BlockPos chest = storage(x, blocks, items);
        plan.add(() -> Chest3DConfig.DEEP_EVERYWHERE.set(deep));
        open((x + 0.5) + " -60 -5.5 180 40", chest);
        wait(25);
        Vec3[][] lay = {null};
        ItemStack[] held = {ItemStack.EMPTY};
        int[] before = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            take(screen, (Item) items[0]);
            pointAt(ChestView.current.cellCenter(13));
        });
        wait(25);
        rest();
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            held[0] = screen.getMenu().getCarried().copy();
            lay[0] = places(screen.view());
            before[0] = Chest3D.anew;
        });
        if (then.equals("plain")) for (String at : new String[]{(x - 1) + " -60 -8", (x + 1) + " -60 -8", x + " -60 -9", x + " -60 -7"}) cmd("setblock " + at + " " + block);
        over(x, blocks, block);
        for (int t = 0; t < 20; t += 2) {
            int tick = t;
            plan.add(() -> McDemo.screenshot(name + "_" + tick, () -> {}));
            wait(1);
        }
        wait(25);
        rest();
        shot(name);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            ItemStack now = mc.player.containerMenu.getCarried();
            check(Chest3D.anew == before[0] + 1 && !held[0].isEmpty() && ItemStack.matches(held[0], now), name + ": put on it while it was open, looked into anew once ("
                    + (Chest3D.anew - before[0]) + "), in the hand still " + now);
            if (then.equals("plain")) {
                check(mc.screen instanceof ContainerScreen screen && screen.getMenu() == mc.player.containerMenu && ChestView.current == null, name + ": walled in, the plain screen came");
                return;
            }
            if (!(mc.screen instanceof ChestViewScreen screen)) {
                fail(name + ": no 3D view any more");
                return;
            }
            check(then.equals("side") ? screen.view().side : screen.view().leans(), name + ": " + (then.equals("side") ? "opened at its side" : "the camera is in under it"));
            lies(screen.view(), lay[0], name + ": the items as they lay");
        });
        if (!then.equals("plain")) { // and taken off again, still open: nothing changes
            over(x, blocks, "air");
            wait(20);
            plan.add(() -> check(Chest3D.anew == before[0] + 1 && Minecraft.getInstance().screen instanceof ChestViewScreen, name + ": taken off it again, the view stays"));
        }
        closeChest();
        plan.add(Demo::defaultSizes);
    }

    /** The camera's distance as set, on the usual floor and the lower one: the mouse gets to the floor's corners from anywhere. */
    /** A double chest come to from its front, from a little to the side, from its end: seen straight, slantwise, along it. All of its floor within the mouse's reach. */
    private static void doubleFrom(String name, int x, Object[] items) {
        if (!wanted(name)) return;
        BlockPos chest = storage(x, "chest[facing=south,type=right]", items);
        for (int[] from : new int[][]{{-80, -90}, {-35, -30}, {-10, 0}, {0, 0}, {10, 0}, {20, 30}, {45, 30}, {60, 90}}) { // the player's angle from its front (to the west), and the camera's
            double angle = Math.toRadians(from[0]), far = 2.3;
            open((x + 1 - Math.sin(angle) * far) + " -60 " + (-7.5 + Math.cos(angle) * far) + " " + (180 + from[0]) + " 40", chest);
            plan.add(() -> pointAt(-1));
            wait(30);
            shot(name + "_" + from[0]);
            plan.add(() -> {
                if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                    fail(name + " " + from[0] + ": no 3D view");
                    return;
                }
                float yaw = net.minecraft.util.Mth.wrapDegrees(screen.view().yaw - 180);
                double[] a = screen.view().toGui(screen.view().cellCenter(0), screen.width, screen.height), b = screen.view().toGui(screen.view().cellCenter(5), screen.width, screen.height);
                check(Math.abs(yaw - from[1]) < 0.01, name + ": come to from " + from[0] + " degrees off its front, seen from " + yaw + "; a row of six cells " + Math.round(Math.hypot(a[0] - b[0], a[1] - b[1])) + " wide");
            });
            closeChest();
        }
    }

    private static void camera(String name, int x, String blocks, Object[] items) {
        if (!wanted(name)) return;
        BlockPos chest = storage(x, blocks, items);
        double[] usual = {0};
        boolean end = name.endsWith("_end"), square = !blocks.contains("type=right"); // a double chest may be seen from a corner
        String from = end ? (x + 3.8) + " -60 -7.5 90 40" : (x + (blocks.contains("type=right") ? 2.2 : 0.5)) + " -60 -5.5 180 40";
        for (double set : new double[]{1, 0.7, 0.85, 1.5}) {
            for (boolean deep : set == 0.85 ? new boolean[]{true} : set > 1 ? new boolean[]{false} : new boolean[]{false, true}) {
                String at = name + "_" + Math.round(set * 100) + (deep ? "_deep" : "");
                plan.add(() -> {
                    Chest3DConfig.CAMERA.set(set);
                    Chest3DConfig.CAMERA_DOUBLE.set(set);
                    Chest3DConfig.DEEP_EVERYWHERE.set(deep);
                });
                open(from, chest);
                plan.add(() -> pointAt(-1));
                wait(30);
                shot(at);
                plan.add(() -> {
                    if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                        fail(at + ": no 3D view");
                        return;
                    }
                    double[] a = screen.view().toGui(screen.view().cellCenter(0), screen.width, screen.height), b = screen.view().toGui(screen.view().cellCenter(8), screen.width, screen.height);
                    double wide = Math.hypot(a[0] - b[0], a[1] - b[1]);
                    if (usual[0] == 0) usual[0] = wide;
                    double by = wide / usual[0];
                    check(set == 1 || (set < 1 ? by > (deep && set > 0.8 ? 0.95 : 1.1) : by < 0.8), at + ": the items look " + Math.round(by * 100) + "% as large");
                });
                int[] got = {0};
                float[] askew = {0};
                int[] cells = blocks.contains("type=right") ? new int[]{0, 18, 35, 53} : new int[]{0, 8, 18, 26};
                for (int cell : cells) {
                    for (int i = 0; i < 4; i++) { // the head turns after the mouse
                        plan.add(() -> pointAt(ChestView.current.cellCenter(cell)));
                        wait(3);
                    }
                    if (set == 0.7 && cell == cells[3]) shot(at + "_corner");
                    plan.add(() -> {
                        if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
                        ChestView view = screen.view();
                        if (Math.abs(net.minecraft.util.Mth.degreesDifference(Math.round(view.yaw / 90) * 90, view.yaw)) < 0.01)
                            askew[0] = Math.max(askew[0], Math.abs(net.minecraft.util.Mth.degreesDifference(view.yaw, view.yawNow())) + Math.abs(view.pitchNow() - view.pitch));
                        else if (square) askew[0] = 90;
                        double[] to = screen.view().toGui(screen.view().cellCenter(cell), screen.width, screen.height);
                        ChestView.Kind kind = screen.view().target(to[0], to[1], screen.width, screen.height, false).kind();
                        if (to[0] > 4 && to[0] < screen.width - 4 && to[1] > 4 && to[1] < screen.height - ChestViewScreen.PANEL_SHUT - 4 && (kind == ChestView.Kind.BODY || kind == ChestView.Kind.FLOOR)) got[0]++;
                    });
                }
                plan.add(() -> check(askew[0] < 0.01, at + ": looked at squarely, the camera stays so (" + askew[0] + " degrees off)"));
                plan.add(() -> check(got[0] == 4, at + ": the mouse gets to " + got[0] + " of the floor's 4 corners"));
                closeChest();
            }
        }
        // a ceiling close over it: farther than that it cannot go, nor can it take for ever to find out
        cmd("fill " + (x - 2) + " -58 -11 " + (x + 3) + " -58 -4 stone");
        for (double set : new double[]{1.5, 1.25, 0.75}) {
            plan.add(() -> {
                Chest3DConfig.CAMERA.set(set);
                Chest3DConfig.CAMERA_DOUBLE.set(set);
            });
            open(from, chest);
            wait(20);
            plan.add(() -> check(Minecraft.getInstance().screen instanceof ChestViewScreen screen && !screen.view().blocked(Minecraft.getInstance().level) && screen.view().camPos.y < -58,
                    name + ": under a ceiling, set to " + set + ", the camera at " + (ChestView.current == null ? null : ChestView.current.camPos)));
            closeChest();
        }
        plan.add(Demo::defaultSizes);
    }

    /** The mouse goes to the items in the corners and between, the head after it: it is to find them, on the screen. */
    private static void corners(String name) {
        int[] seen = {0}, all = {0}, off = {0};
        for (int slot : new int[]{0, 4, 5, 10, 12, 18, 22, 24, 26, 27, 31, 32, 45, 49, 51, 53}) { // the corners', and between
            java.util.function.Supplier<Pile.Body> body = () -> Minecraft.getInstance().screen instanceof ChestViewScreen screen
                    && slot < screen.view().pile.bodies.length ? screen.view().pile.bodies[slot] : null;
            for (int i = 0; i < 4; i++) { // the head turns after the mouse: it is to go after the item, as a player's does
                plan.add(() -> {
                    if (body.get() != null) pointAt(body.get().pos);
                });
                wait(4);
            }
            if (slot == 0 || slot == 26 || slot == 49) shot(name + "_corner_" + slot);
            plan.add(() -> {
                if (body.get() == null || !(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
                all[0]++;
                double[] at = screen.view().toGui(body.get().pos, screen.width, screen.height);
                boolean in = at[0] > 4 && at[0] < screen.width - 4 && at[1] > 4 && at[1] < screen.height - ChestViewScreen.PANEL_SHUT;
                if (!in) off[0]++;
                if (in && screen.view().target(at[0], at[1], screen.width, screen.height, false).kind() == ChestView.Kind.BODY) seen[0]++;
            });
        }
        plan.add(() -> check(all[0] > 0 && off[0] == 0 && seen[0] >= all[0] * 0.8, name + ": the mouse gets to " + seen[0] + " of "
                + all[0] + " items, " + off[0] + " off the screen"));
    }

    private static void lean(String name, String tp, BlockPos chest) {
        if (!wanted(name)) return;
        cmd("tp @p " + tp);
        wait(10);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
        double[] adrift = {0};
        for (int t = 0; t < 20; t += 2) {
            int tick = t;
            plan.add(() -> {
                if (ChestView.current != null) adrift[0] = Math.max(adrift[0], ChestView.current.armAdrift(
                        Minecraft.getInstance().getWindow().getGuiScaledWidth(), Minecraft.getInstance().getWindow().getGuiScaledHeight()));
                McDemo.screenshot(name + "_open_" + tick, () -> {});
            });
            wait(1);
        }
        plan.add(() -> pointAt(2));
        wait(15);
        shot(name);
        corners(name);
        plan.add(() -> pointAt(22)); // in the front row
        wait(10);
        shot(name + "_front");
        ItemStack[] had = {ItemStack.EMPTY};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            for (int i = 0; had[0].isEmpty(); i++) had[0] = screen.getMenu().getSlot(i).getItem().copy();
            take(screen, had[0].getItem());
        });
        for (int slot : new int[]{8, 14, 20}) { // carried over the others, to the front
            plan.add(() -> pointAt(ChestView.current.cellCenter(slot)));
            wait(12);
            shot(name + "_carried_" + slot);
        }
        plan.add(() -> {
            if (Minecraft.getInstance().screen instanceof ChestViewScreen screen)
                check(!screen.getMenu().getCarried().isEmpty() && screen.view().carriedPos != null && screen.view().interior().inflate(0.2).contains(screen.view().carriedPos) && screen.view().carriedPos.y < screen.view().camPos.y - 0.1,
                        name + ": what is carried is in the gap, at " + screen.view().carriedPos);
        });
        plan.add(() -> Minecraft.getInstance().player.closeContainer());
        for (int t = 0; t < 10; t += 2) {
            int tick = t;
            plan.add(() -> McDemo.screenshot(name + "_shut_" + tick, () -> {}));
            wait(1);
        }
        plan.add(() -> check(adrift[0] < 60, name + ": opening, no arm hangs in the air (its upper end " + Math.round(adrift[0]) + " px in from the screen's edge)"));
        wait(10);
    }

    /** The keys shown at the bottom: for a while, then never again. */
    private static void hintsTest() {
        plan.add(() -> {
            Chest3DConfig.HINTS.set(true);
            ChestViewScreen.hinted = 0;
        });
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        shot("1_hints");
        wait(2);
        plan.add(() -> {
            check(ChestViewScreen.hinted > 0.5 && Chest3DConfig.HINTS.get(), "hints: shown in an open chest");
            check(ChestViewScreen.latin("CTRL + \u041f", "\u041f", "key.keyboard.g").equals("CTRL + G") && ChestViewScreen.latin("\u0425", "\u0425", "key.keyboard.left.bracket").equals("[")
                    && ChestViewScreen.latin("\u00d6", "\u00d6", "key.keyboard.semicolon").equals("\u00d6") && ChestViewScreen.latin("Tab", "Tab", "key.keyboard.tab").equals("Tab"), "hints: a key under a Russian layout has its Latin letter");
            ChestViewScreen.hinted = ChestViewScreen.HINTS_FOR - 0.5f;
        });
        wait(40);
        shot("1_hints_gone");
        plan.add(() -> {
            boolean saved = false;
            try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(java.nio.file.Path.of("config"))) {
                for (java.nio.file.Path p : files.filter(p -> p.getFileName().toString().startsWith(Rummage.MODID + "-client.")).toList())
                    saved |= java.util.regex.Pattern.compile("(?m)^\\s*hints\\s*=\\s*false").matcher(java.nio.file.Files.readString(p)).find();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            check(!Chest3DConfig.HINTS.get() && saved, "hints: their time over they are off, in the settings' file too");
        });
        closeChest();
    }

    /** With yyz's backpack there (its jar put into run-demo/mods by hand) and a pack on the player: in the world, to the chest's own screen with the pack beside it, and back; an item out at a click. */
    private static void yyzTest() {
        cmd("item replace entity @p inventory.0 with yyzsbackpack:netherite_backpack");
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ChestViewScreen, "yyz's backpack: the chest opens in the world"));
        shot("1_yyz");
        plan.add(() -> McDemo.press(Platform.keyOf(Chest3D.PLAIN).getValue()));
        wait(25);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ContainerScreen, "yyz's backpack: the key goes on to the chest's own screen"));
        shot("1_yyz_plain");
        plan.add(() -> McDemo.press(Platform.keyOf(Chest3D.PLAIN).getValue()));
        wait(25);
        int[] from = {-1, 0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("yyz's backpack: back in the world");
                return;
            }
            for (int i = 26; i >= 0; i--) if (!screen.getMenu().getSlot(i).getItem().isEmpty()) from[0] = i;
            ItemStack taken = screen.getMenu().getSlot(from[0]).getItem().copy();
            java.util.function.IntSupplier owned = () -> screen.getMenu().slots.subList(27, screen.getMenu().slots.size()).stream().map(net.minecraft.world.inventory.Slot::getItem)
                    .filter(s -> Stacks.same(s, taken)).mapToInt(ItemStack::getCount).sum();
            from[1] = owned.getAsInt();
            screen.clicked(screen.getMenu().getSlot(from[0]), from[0], 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE);
            check(screen.getMenu().getSlot(from[0]).getItem().isEmpty() && owned.getAsInt() == from[1] + taken.getCount(), "yyz's backpack: a stack sent off is the player's (" + taken + ")");
        });
        wait(10);
        shot("1_yyz_back");
        closeChest();
        cmd("clear @p yyzsbackpack:netherite_backpack");
    }

    /** The keys for the plain GUI: one in the open chest, one held while it is opened, in place of sneaking then. */
    private static void plainKeysTest() {
        String at = "0.5 -60 2.5 180 40";
        open(at, SINGLE);
        wait(25);
        int[] from = {-1};
        ItemStack[] taken = {ItemStack.EMPTY};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("plain screen: the 3D screen did not open");
                return;
            }
            for (int i = 26; i >= 0; i--) if (!screen.getMenu().getSlot(i).getItem().isEmpty()) from[0] = i;
            screen.clicked(screen.getMenu().getSlot(from[0]), from[0], 0, net.minecraft.world.inventory.ClickType.PICKUP);
            taken[0] = screen.getMenu().getCarried().copy();
            net.minecraft.world.entity.player.Inventory inventory = Minecraft.getInstance().player.getInventory();
            check(Rummage.slots(new net.minecraft.world.inventory.ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x6, 0, inventory, new net.minecraft.world.SimpleContainer(54), 6) {{
                addSlot(new net.minecraft.world.inventory.Slot(inventory, 0, -1000, -1000));
            }}) == 54, "slots: what another mod puts after the player's own is not the chest's");
            screen.keyPressed(Platform.keyOf(Chest3D.PLAIN).getValue(), 0, 0);
        });
        wait(5);
        shot("1_plain_going");
        wait(35);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            check(mc.screen instanceof ContainerScreen && ((ContainerScreen) mc.screen).getMenu() == mc.player.containerMenu, "plain screen: its key goes on to the chest's own screen");
            check(!taken[0].isEmpty() && ItemStack.matches(taken[0], mc.player.containerMenu.getCarried()), "plain screen: what was in the hand still is (" + taken[0] + ")");
            check(ChestView.current == null, "plain screen: the camera is back");
            check(mc.level.getBlockEntity(SINGLE) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest && chest.getOpenNess(1) > 0.9, "plain screen: the chest stays open");
        });
        shot("1_plain");
        plan.add(() -> {
            int key = Platform.keyOf(Chest3D.PLAIN).getValue();
            McDemo.press(key);
            McDemo.press(key); // held on: the key's repeat
        });
        wait(2);
        shot("1_back_going");
        wait(25);
        plan.add(() -> {
            Minecraft mc = Minecraft.getInstance();
            check(mc.screen instanceof ChestViewScreen screen && screen.getMenu() == mc.player.containerMenu && ItemStack.matches(taken[0], screen.getMenu().getCarried()),
                    "plain screen: its key goes back to the chest in the world, with what is in the hand; held on, no further");
            check(ChestView.current != null && ChestView.current.lid() == 1, "plain screen: back again, the lid is up as it was");
        });
        shot("1_back");
        plan.add(() -> McDemo.press(Platform.keyOf(Chest3D.PLAIN).getValue()));
        wait(3);
        plan.add(() -> McDemo.press(Platform.keyOf(Chest3D.PLAIN).getValue())); // to and fro, the camera still on its way
        wait(10);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ChestViewScreen, "plain screen: to and fro in a hurry, in the world again"));
        closeChest(); // the server gives the player what was in the hand
        open(at, SINGLE);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || from[0] < 0) return;
            for (int i = 27; i < 63; i++) if (ItemStack.matches(screen.getMenu().getSlot(i).getItem(), taken[0])) {
                screen.clicked(screen.getMenu().getSlot(i), i, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE);
                break;
            }
        });
        closeChest();
        for (String hand : new String[]{"mainhand", "offhand"}) cmd("item replace entity @p weapon." + hand + " with minecraft:air"); // sneaking with an item opens no chest
        InputConstants.Key z = InputConstants.getKey("key.keyboard.z"), tab = InputConstants.getKey("key.keyboard.tab");
        plan.add(() -> {
            Chest3D.PLAIN_HOLD.setKey(z);
            net.minecraft.client.KeyMapping.resetMapping();
            net.minecraft.client.KeyMapping.set(tab, true);
            check(Minecraft.getInstance().options.keyPlayerList.isDown(), "plain screen: Tab in the game is still the list of players");
            net.minecraft.client.KeyMapping.set(tab, false);
        });
        wait(1);
        plan.add(() -> net.minecraft.client.KeyMapping.set(z, true));
        open(at, SINGLE);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ContainerScreen, "plain screen: its other key held, the chest opens in it"));
        closeChest();
        plan.add(() -> {
            net.minecraft.client.KeyMapping.set(z, false);
            Minecraft.getInstance().options.keyShift.setDown(true);
        });
        wait(5);
        open(at, SINGLE);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ChestViewScreen, "plain screen: with that key set, sneaking opens the chest in the world"));
        closeChest();
        plan.add(() -> {
            Chest3D.PLAIN_HOLD.setKey(InputConstants.UNKNOWN);
            net.minecraft.client.KeyMapping.resetMapping();
            Minecraft.getInstance().options.keyShift.setDown(true);
        });
        wait(5);
        open(at, SINGLE);
        plan.add(() -> check(Minecraft.getInstance().screen instanceof ContainerScreen, "plain screen: with none set, sneaking opens it"));
        closeChest();
        plan.add(() -> Minecraft.getInstance().options.keyShift.setDown(false));
        wait(5);
    }

    private static void plainTest() {
        plan.add(() -> Chest3DConfig.PHYSICS.set(false));
        open("32.5 -60 2.5 180 40", new BlockPos(32, -60, 0));
        wait(30);
        int[] slot = {-1};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("no physics: the 3D screen did not open");
                return;
            }
            ChestView view = screen.view();
            double off = 0, over = 0;
            int n = 0;
            for (int i = 0; i < view.pile.bodies.length; i++) {
                Pile.Body b = view.pile.bodies[i];
                if (b == null) continue;
                n++;
                if (slot[0] < 0) slot[0] = i;
                off = Math.max(off, b.pos.subtract(view.cellCenter(i)).horizontalDistance());
                over = Math.max(over, Math.abs(b.bottom() - view.interior().minY));
            }
            check(n > 0 && off < 0.005 && over < 0.005, "no physics: " + n + " items lie on the floor at their slots' places (" + Math.round(off * 1000)
                    + " mm off them, " + Math.round(over * 1000) + " mm off the floor)");
            if (slot[0] < 0) return;
            pointAt(view.pile.bodies[slot[0]].pos);
            screen.clicked(screen.getMenu().getSlot(slot[0]), slot[0], 0, net.minecraft.world.inventory.ClickType.PICKUP);
        });
        wait(10);
        shot("6_no_physics");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            check(screen.view().carriedPos != null && screen.view().pile.bodies[slot[0]] == null, "no physics: a clicked item is taken into the hand");
            screen.clicked(screen.getMenu().getSlot(slot[0]), slot[0], 0, net.minecraft.world.inventory.ClickType.PICKUP);
        });
        wait(20);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || slot[0] < 0) return;
            ChestView view = screen.view();
            Pile.Body b = view.pile.bodies[slot[0]];
            check(b != null && b.pos.subtract(view.cellCenter(slot[0])).horizontalDistance() < 0.005 && Math.abs(b.bottom() - view.interior().minY) < 0.005,
                    "no physics: put back, it lies at its slot's place again");
        });
        closeChest();
        plan.add(() -> Chest3DConfig.PHYSICS.set(true));
    }

    /**
     * The turn key: held, the mouse turns the carried item where it is. Put down on its end by the back wall, a sword
     * leans on it; and the chest opened again, it still does.
     */
    private static void turnTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(40);
        int key = Platform.keyOf(Chest3D.TURN).getValue();
        double[] at = new double[2], was = new double[2];
        Vec3[] lay = new Vec3[2];
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("turn test: the 3D screen did not open");
                return;
            }
            ChestView view = screen.view();
            net.minecraft.world.phys.AABB in = view.interior();
            // the barest place by the back wall (the chest faces south, the view looks north)
            Vec3 place = null;
            double clear = 0;
            for (double x = in.minX + 0.1; x <= in.maxX - 0.1; x += 0.04) {
                Vec3 p = new Vec3(x, in.minY, in.minZ + 0.09);
                double d = 1;
                for (Pile.Body b : view.pile.bodies) if (b != null) d = Math.min(d, b.pos.subtract(p).horizontalDistance());
                if (d > clear) {
                    clear = d;
                    place = p;
                }
            }
            if (clear < 0.1 || take(screen, Items.IRON_SWORD) < 0) {
                fail("turn test: no bare floor by the back wall, or no sword");
                return;
            }
            lay[0] = place;
            pointAt(place);
            double[] gui = view.toGui(place.add(0, 0.02, 0), screen.width, screen.height);
            at[0] = gui[0];
            at[1] = gui[1];
        });
        wait(15);
        plan.add(() -> { // up over the rim: by the wall there is no room to turn a sword lying flat
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            screen.mouseScrolled(at[0], at[1], 0, 100);
            // flat in the hand: the stack test before left it leaning on the logs, and it is held as it lay
            if (screen.view().pile.held != null) screen.view().pile.held.rigid.goalRot.rotationY(0);
        });
        wait(20);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            Pile.Body held = screen.view().pile.held;
            if (held == null) {
                fail("turn test: the sword is not held over the floor");
                lay[0] = null;
                return;
            }
            was[0] = held.yaw();
            lay[1] = held.pos;
            screen.mouseMoved(at[0], at[1]);
            screen.keyPressed(key, 0, 0);
            screen.mouseMoved(at[0] + 90, at[1]);
        });
        wait(10);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            Pile.Body held = screen.view().pile.held;
            double turned = net.minecraft.util.Mth.degreesDifference((float) was[0], held.yaw());
            check(Math.abs(turned - 90 * ChestView.TURN_STEP) < 6, "turn test: the key held, 90 pixels of the mouse turn the sword by " + Math.round(turned) + " degrees");
            check(held.pos.distanceTo(lay[1]) < 0.03, "turn test: it stays where it was held meanwhile (" + Math.round(held.pos.distanceTo(lay[1]) * 1000) + " mm off)");
            screen.keyReleased(key, 0, 0);
            screen.keyPressed(key, 0, 0); // a tap of the key: square to the chest again
            screen.keyReleased(key, 0, 0);
        });
        wait(10);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            Pile.Body held = screen.view().pile.held;
            float yaw = held.yaw();
            check(Math.abs(net.minecraft.util.Mth.degreesDifference(yaw, Math.round(yaw / 90) * 90)) < 3 && held.top() - held.bottom() < 0.08,
                    "turn test: a tap of the key straightens the sword (turned by " + Math.round(net.minecraft.util.Mth.degreesDifference((float) was[0], yaw))
                            + " degrees now, " + Math.round((held.top() - held.bottom()) * 1000) + " mm high)");
            // its long side along the view (north and south), then its far end up: 70 degrees
            org.joml.Vector3d along = held.rigid.rot.transform(held.look.hx() > held.look.hz() ? new org.joml.Vector3d(1, 0, 0) : new org.joml.Vector3d(0, 0, 1));
            double off = Math.toDegrees(Math.atan2(along.x, along.z)); // a turn by -off about y takes it to z
            screen.mouseMoved(at[0], at[1]);
            screen.keyPressed(key, 0, 0);
            screen.mouseMoved(at[0] - off / ChestView.TURN_STEP, at[1]);
            screen.mouseMoved(at[0] - off / ChestView.TURN_STEP, at[1] + 70 / ChestView.TURN_STEP);
        });
        wait(12);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            Pile.Body held = screen.view().pile.held;
            check(held.top() - held.bottom() > 0.2, "turn test: turned up, the sword is held on its end (" + Math.round((held.top() - held.bottom()) * 1000) + " mm high)");
            screen.keyReleased(key, 0, 0);
            screen.mouseScrolled(at[0], at[1], 0, -100); // down to the floor again
        });
        wait(15);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            screen.keyPressed(key, 0, 0);
            screen.mouseClicked(0, 0, 0); // with the key held the mouse is where the turn began: there it is put down
            screen.keyReleased(key, 0, 0);
            // the mouse shakes before the button is let go: a drag over one slot, and the sword is still put down as it is held
            screen.mouseDragged(at[0] + 1, at[1], 0, 1, 0);
            screen.mouseReleased(at[0] + 1, at[1], 0);
        });
        wait(40);
        shot("1_leaning");
        int[] slot = {-1};
        double[] high = {0};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.IRON_SWORD)) slot[0] = i;
            Pile.Body b = slot[0] < 0 ? null : screen.view().pile.bodies[slot[0]];
            check(screen.getMenu().getCarried().isEmpty() && b != null, "turn test: clicked with the key held, the sword is put down");
            if (b == null) {
                lay[0] = null;
                return;
            }
            high[0] = b.top() - b.bottom();
            lay[1] = b.pos;
            check(high[0] > 0.15 && b.rigid.vel.length() < 0.05 && b.bottom() > screen.view().interior().minY - 0.004,
                    "turn test: put down on its end by the back wall, the sword leans there (" + Math.round(high[0] * 1000) + " mm high, at rest)");
        });
        closeChest();
        plan.add(Pile::forget); // as after the game's restart: from the file
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(30);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || lay[0] == null) return;
            Pile.Body b = screen.view().pile.bodies[slot[0]];
            check(b != null && b.pos.distanceTo(lay[1]) < 0.01 && Math.abs(b.top() - b.bottom() - high[0]) < 0.01, "turn test: the chest opened again, its layout read from the file, the sword leans as it was left ("
                    + (b == null ? "no body" : Math.round(b.pos.distanceTo(lay[1]) * 1000) + " mm off, " + Math.round((b.top() - b.bottom()) * 1000) + " mm high") + ")");
        });
        shot("1_remembered");
        closeChest();
    }

    private static void clickTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        float[] turn = {0};
        int[] to = {-1};
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("click test: the 3D screen did not open");
                return;
            }
            // an item the mouse finds at its place: in a heap another may lie over it
            int from = -1;
            Vec3 at = null;
            for (int i = 0; i < 27 && at == null; i++) if ((at = seen(screen, i)) != null) from = i;
            if (at == null) {
                fail("click test: no item to be clicked");
                return;
            }
            int slot = from;
            ItemStack before = screen.getMenu().getSlot(slot).getItem().copy();
            turn[0] = screen.view().pile.bodies[slot].yaw();
            // Pointed at, an item is lifted: wherever the mouse finds it lying, it must find it lifted too.
            Pile pile = screen.view().pile;
            Pile.Body body = pile.bodies[slot];
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            int found = 0, lost = 0;
            for (int gx = -12; gx <= 12; gx++) {
                for (int gz = -12; gz <= 12; gz++) {
                    Vec3 dir = body.pos.add(gx * 0.012, 0, gz * 0.012).subtract(eye).normalize();
                    body.lift = 0;
                    if (pile.pick(eye, dir) != slot) continue;
                    found++;
                    body.lift = 0.03f;
                    if (pile.pick(eye, dir) != slot) lost++;
                }
            }
            body.lift = 0;
            check(found > 20 && lost == 0, "click test: an item pointed at stays pointed at when it lifts (" + lost + " of " + found + " rays lose it)");
            click(screen, at);
            check(Stacks.same(screen.getMenu().getCarried(), before) && screen.getMenu().getSlot(slot).getItem().isEmpty(),
                    "click test: clicking the item of slot " + slot + " picks " + before + " up");
            // the bare floor at the cell of an empty slot: what is put down there goes into that slot
            int[] cells = bareCells(screen, 1, 0, java.util.stream.IntStream.range(0, 27).map(i -> 26 - i)
                    .filter(i -> screen.getMenu().getSlot(i).getItem().isEmpty()).toArray());
            if (cells == null) fail("click test: no bare floor at an empty slot's cell");
            else pointAt(screen.view().cellCenter(to[0] = cells[0]));
        });
        wait(20); // the hand comes to rest over the bare floor
        shot("1_carrying");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || to[0] < 0) return;
            ItemStack carried = screen.getMenu().getCarried().copy();
            click(screen, screen.view().cellCenter(to[0]));
            check(screen.getMenu().getCarried().isEmpty() && Stacks.same(screen.getMenu().getSlot(to[0]).getItem(), carried),
                    "click test: clicking the floor at slot " + to[0] + "'s cell puts " + carried + " down there");
            pointAtGui(screen.width / 2.0, screen.height - 12);
        });
        wait(12);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || to[0] < 0) return;
            Pile.Body b = screen.view().pile.bodies[to[0]];
            check(b != null && Math.abs(net.minecraft.util.Mth.degreesDifference(b.yaw(), turn[0])) < 10,
                    "click test: put down, the item lies turned as it lay before (" + (b == null ? "no body" : Math.round(b.yaw()) + ", it lay at "
                            + Math.round(turn[0])) + ")");
        });
        shot("1_drawer");
        closeChest();
    }

    /** Picks the sword up, swings the mouse across the chest and clicks mid-swing: thrown, it must land in some slot. */
    private static void throwTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        Vec3[] swing = new Vec3[2];
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("throw test: the 3D screen did not open");
                return;
            }
            // Between the two places of bare floor farthest apart: let go over a heap, above the rim, it would leave the chest.
            List<Vec3> bare = new ArrayList<>();
            for (int cell = 0; cell < 27; cell++) if (bareCells(screen, 1, 0, cell) != null) bare.add(screen.view().cellCenter(cell));
            for (Vec3 a : bare) {
                for (Vec3 b : bare) {
                    if (swing[1] != null && a.distanceTo(b) <= swing[0].distanceTo(swing[1])) continue;
                    swing[0] = a;
                    swing[1] = b;
                }
            }
            if (swing[1] == null || swing[0].distanceTo(swing[1]) < 0.3) {
                fail("throw test: no two places of bare floor to swing between (" + bare.size() + " bare cells)");
                swing[1] = null;
                return;
            }
            take(screen, Items.IRON_SWORD);
            pointAt(swing[0]);
        });
        wait(6); // the hand comes to rest over the start
        for (int step = 0; step < 3; step++) { // one step a tick: across the chest in 0.15 s
            int s = step;
            plan.add(() -> {
                if (swing[1] != null) pointAt(swing[0].lerp(swing[1], (s + 1) / 3.0));
            });
        }
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || swing[1] == null) return;
            double[] at = screen.view().toGui(swing[1], screen.width, screen.height);
            screen.mouseClicked(at[0], at[1], 0);
            check(screen.view().pile.flying != null, "throw test: a click mid-swing throws the carried sword");
        });
        wait(2);
        shot("1_throw");
        wait(50);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int at = -1;
            for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.IRON_SWORD)) at = i;
            check(screen.getMenu().getCarried().isEmpty() && at >= 0, "throw test: the thrown sword landed, in slot " + at);
            Pile.Body b = at < 0 ? null : screen.view().pile.bodies[at];
            check(b != null && b.rigid.vel.length() < 0.3 && b.bottom() > screen.view().interior().minY - 0.004,
                    "throw test: it lies still, not in the floor (" + (b == null ? "no body" : Math.round((b.top() - b.bottom()) * 1000) + " mm high, "
                            + Math.round((b.bottom() - screen.view().interior().minY) * 1000) + " mm over it") + ")");
        });
        shot("1_after_throw");
        closeChest();
    }

    /**
     * Picks the diamonds up, presses on the floor and drags over three cells with the button held: the stack must show
     * dealt out to three slots while held (the menu still empty there), and be there once let go.
     */
    private static void dragTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        Vec3[][] found = {null};
        int[] total = {0};
        int cellCount = 3;
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("drag test: the 3D screen did not open");
                return;
            }
            int from = take(screen, Items.DIAMOND);
            total[0] = screen.getMenu().getCarried().getCount();
            // apart by more than a stack is wide: over one just dealt the mouse finds it, not the floor
            int[] cells = bareCells(screen, cellCount, 0.24, java.util.stream.IntStream.range(0, 27).map(i -> 26 - i).toArray());
            if (cells == null) {
                fail("drag test: no three bare places on the floor");
                if (from >= 0) screen.clicked(screen.getMenu().getSlot(from), from, 0, net.minecraft.world.inventory.ClickType.PICKUP); // back, for the tests after this
                return;
            }
            found[0] = new Vec3[cellCount];
            for (int i = 0; i < cellCount; i++) found[0][i] = screen.view().cellCenter(cells[i]);
            pointAt(found[0][0]);
        });
        wait(8); // the hand comes to rest: a press mid-swing would throw
        for (int step = 0; step <= cellCount; step++) { // the press, then a drag event over each cell, a tick apart
            int n = step;
            plan.add(() -> {
                if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || found[0] == null) return;
                Vec3 cell = found[0][Math.max(0, n - 1)];
                double[] at = screen.view().toGui(cell.add(0, 0.02, 0), screen.width, screen.height);
                pointAt(cell);
                if (n == 0) screen.mouseClicked(at[0], at[1], 0);
                else screen.mouseDragged(at[0], at[1], 0, 1, 0);
            });
            wait(2);
        }
        wait(8);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int shown = 0, inMenu = 0;
            for (int i = 0; i < 27; i++) {
                Pile.Body b = screen.view().pile.bodies[i];
                if (b != null && b.stack.is(Items.DIAMOND)) shown++;
                if (screen.getMenu().getSlot(i).getItem().is(Items.DIAMOND)) inMenu++;
            }
            check(shown == cellCount && inMenu == 0, "drag test: with the button held " + shown + " slots show the dragged diamonds ("
                    + inMenu + " in the menu yet)");
            int filled = 0;
            for (int i = 0; i < 27; i++) if (!screen.getMenu().getSlot(i).getItem().isEmpty()) filled++;
            check(screen.used() == filled + cellCount, "drag test: the counter counts them too (" + screen.used() + " taken, " + filled + " in the menu)");
        });
        shot("1_dragging");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || found[0] == null) return;
            double[] at = screen.view().toGui(found[0][cellCount - 1].add(0, 0.02, 0), screen.width, screen.height);
            screen.mouseReleased(at[0], at[1], 0);
            int inMenu = 0, count = 0;
            for (int i = 0; i < 27; i++) {
                ItemStack s = screen.getMenu().getSlot(i).getItem();
                if (s.is(Items.DIAMOND)) {
                    inMenu++;
                    count += s.getCount();
                }
            }
            check(inMenu == cellCount && count + screen.getMenu().getCarried().getCount() == total[0],
                    "drag test: let go, " + total[0] + " diamonds lie in " + inMenu + " slots (" + count + " of them, the rest carried)");
            if (!screen.getMenu().getCarried().isEmpty()) click(screen, found[0][0]); // the rest, were there any
        });
        wait(10);
        closeChest();
    }

    /**
     * Carries the torches off the chest: they must stay an item in the world there, and be the cursor's sprite over the
     * drawer only. Then drags them over three empty hotbar slots: while the button is held the slots must show their shares.
     */
    private static void drawerTest() {
        open("0.5 -60 2.5 180 40", SINGLE);
        wait(25);
        int[] total = {0};
        int[] slots = new int[3];
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
                fail("drawer test: the 3D screen did not open");
                return;
            }
            for (int i = 0; i < 27; i++) { // by its slot, not by a click at it: something may lie on it
                if (screen.getMenu().getSlot(i).getItem().is(Items.TORCH)) screen.clicked(screen.getMenu().getSlot(i), i, 0, net.minecraft.world.inventory.ClickType.PICKUP);
            }
            total[0] = screen.getMenu().getCarried().getCount();
            pointAtGui(screen.width * 0.12, screen.height * 0.3);
        });
        wait(8);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            check(total[0] > 0 && screen.view().carriedPos != null, "drawer test: carried off the chest, the " + total[0] + " torches are an item in the world");
        });
        shot("1_outside");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int found = 0;
            for (int i = 54; i < 63 && found < 3; i++) if (screen.getMenu().getSlot(i).getItem().isEmpty()) slots[found++] = i;
            if (found < 3) fail("drawer test: no three empty hotbar slots");
            int[] box = screen.slotBox(slots[0]);
            pointAtGui(box[0] + 9, box[1] + 9);
        });
        wait(6);
        for (int step = 0; step <= 3; step++) { // the press, then a drag event over each slot, a tick apart
            int n = step;
            plan.add(() -> {
                if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
                int[] box = screen.slotBox(slots[Math.max(0, n - 1)]);
                pointAtGui(box[0] + 9, box[1] + 9);
                if (n == 0) {
                    check(screen.view().carriedPos == null, "drawer test: over the drawer they are the cursor's sprite");
                    screen.mouseClicked(box[0] + 9, box[1] + 9, 0);
                } else {
                    screen.mouseDragged(box[0] + 9, box[1] + 9, 0, 1, 0);
                }
            });
            wait(2);
        }
        wait(3);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            check(screen.previewed == 3 && screen.getMenu().getSlot(slots[0]).getItem().isEmpty(),
                    "drawer test: with the button held " + screen.previewed + " hotbar slots show the dragged torches");
        });
        shot("1_drawer_drag");
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int[] box = screen.slotBox(slots[2]);
            screen.mouseReleased(box[0] + 9, box[1] + 9, 0);
            int count = 0;
            for (int i : slots) if (screen.getMenu().getSlot(i).getItem().is(Items.TORCH)) count += screen.getMenu().getSlot(i).getItem().getCount();
            check(count + screen.getMenu().getCarried().getCount() == total[0] && count >= 3,
                    "drawer test: let go, " + count + " of " + total[0] + " torches lie in the three slots");
        });
        wait(5);
        closeChest();
    }

    static void defaultSizes() {
        Chest3DConfig.ITEM_SCALE.set(Chest3DConfig.ITEM_SCALE.getDefault());
        Chest3DConfig.TOOL_SCALE.set(1.0);
        Chest3DConfig.ARMOR_SCALE.set(1.0);
        Chest3DConfig.BLOCK_SCALE.set(1.0);
        Chest3DConfig.CAMERA.set(1.0);
        Chest3DConfig.CAMERA_DOUBLE.set(Chest3DConfig.CAMERA_DOUBLE.getDefault());
        Chest3DConfig.DEEP_EVERYWHERE.set(false);
    }

    /** Each kind's size setting is to change the size of its kind only. */
    private static void scaleTest() {
        ItemStack[] kinds = {new ItemStack(Items.APPLE), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.SHIELD), new ItemStack(Items.STONE)};
        float[] plain = new float[kinds.length];
        for (int i = 0; i < kinds.length; i++) plain[i] = Pile.Look.of(kinds[i]).size();
        Chest3DConfig.TOOL_SCALE.set(1.5);
        Chest3DConfig.ARMOR_SCALE.set(0.5);
        Chest3DConfig.BLOCK_SCALE.set(2.0);
        float[] want = {1, 1.5f, 0.5f, 0.5f, 2};
        StringBuilder got = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < kinds.length; i++) {
            float ratio = Pile.Look.of(kinds[i]).size() / plain[i];
            got.append(i == 0 ? "" : ", ").append(ratio);
            ok &= Math.abs(ratio - want[i]) < 1e-3;
        }
        defaultSizes();
        check(ok, "size settings: item, tool, armor, shield, block change by " + got + " (tools 1.5, armor 0.5, blocks 2)");
    }

    /**
     * The barrel on its side: looked into through its lid's side. An item thrown at its back wall and up stays in it,
     * under its upper wall; one thrown out of its front leaves it.
     */
    private static void sideTest() {
        open("52.5 -60 2.5 180 40", new BlockPos(52, -60, 0));
        wait(25);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen) || !screen.view().side) {
                fail("side barrel: no 3D view from its front");
                return;
            }
            ChestView view = screen.view();
            double[] at = view.toGui(view.cellCenter(8), screen.width, screen.height);
            ChestView.Kind kind = view.target(at[0], at[1], screen.width, screen.height, false).kind();
            check(view.pitch < 65 && (kind == ChestView.Kind.FLOOR || kind == ChestView.Kind.BODY),
                    "side barrel: looked into from its lid's side (pitch " + Math.round(view.pitch) + "), the mouse finds its floor (" + kind + ")");
            throwRod(screen, -2, 4);
        });
        wait(60);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            int at = rod(screen);
            Pile.Body b = at < 0 ? null : screen.view().pile.bodies[at];
            check(screen.getMenu().getCarried().isEmpty() && b != null && b.top() < screen.view().interior().maxY,
                    "side barrel: thrown at its back wall and up, the rod stays in it (slot " + at + ")");
            if (at >= 0) throwRod(screen, 3, 1);
        });
        wait(60);
        plan.add(() -> {
            if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
            check(screen.getMenu().getCarried().isEmpty() && rod(screen) < 0, "side barrel: thrown out of its front, the rod has left it");
        });
        closeChest();
    }

    private static int rod(ChestViewScreen screen) {
        for (int i = 0; i < 27; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.FISHING_ROD)) return i;
        return -1;
    }

    /** Takes the rod and throws it from the middle of the inside: {@code forward} to the box's front, and {@code up}. */
    private static void throwRod(ChestViewScreen screen, double forward, double up) {
        ChestView view = screen.view();
        int at = rod(screen);
        screen.clicked(screen.getMenu().getSlot(at), at, 0, net.minecraft.world.inventory.ClickType.PICKUP);
        Vec3 front = Vec3.atLowerCornerOf(view.facing.getNormal());
        view.pile.throwItem(screen.getMenu().getCarried(), view.interior().getCenter(), front.scale(forward).add(0, up, 0));
    }

    /** At a slot's item; -1: off the chest, at the screen's corner. */
    /** For {@link #pointAt(int)}: the item that lies highest, on the others. */
    private static final int ON_TOP = -2;

    private static void pointAt(int slot) {
        if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) return;
        if (slot == ON_TOP) {
            Pile.Body[] bodies = screen.view().pile.bodies;
            for (int i = 0; i < bodies.length; i++) {
                if (bodies[i] != null && (slot < 0 || bodies[i].bottom() > bodies[slot].bottom())) slot = i;
            }
        }
        if (slot < 0) pointAtGui(4, 4);
        else pointAt(screen.view().itemAt(slot));
    }

    /**
     * {@code n} of the cells at whose middles the mouse, carrying, finds the bare floor, those farthest from any item
     * first, each at least {@code apart} from the others; null: there are fewer.
     */
    private static int[] bareCells(ChestViewScreen screen, int n, double apart, int... cells) {
        ChestView view = screen.view();
        List<Integer> found = new ArrayList<>();
        // the clearest first: what is carried to a cell pushes the items around it, and one pushed onto the cell takes the click
        int[] clearest = java.util.Arrays.stream(cells).boxed().sorted(java.util.Comparator.comparingDouble((Integer cell) -> {
            double d = Double.MAX_VALUE;
            for (Pile.Body b : view.pile.bodies) if (b != null) d = Math.min(d, b.pos.subtract(view.cellCenter(cell)).horizontalDistance());
            return -d;
        })).mapToInt(Integer::intValue).toArray();
        for (int cell : clearest) {
            Vec3 c = view.cellCenter(cell);
            double[] at = view.toGui(c.add(0, 0.02, 0), screen.width, screen.height);
            boolean bare = view.target(at[0], at[1], screen.width, screen.height, true).kind() == ChestView.Kind.FLOOR;
            for (int f : found) bare &= view.cellCenter(f).distanceTo(c) >= apart;
            if (bare) found.add(cell);
            if (found.size() == n) return found.stream().mapToInt(Integer::intValue).toArray();
        }
        return null;
    }

    /** A point of the slot's item at which the mouse finds it, and not what lies over it; null: there is none, or no item. */
    static Vec3 seen(ChestViewScreen screen, int slot) {
        ChestView view = screen.view();
        Pile.Body b = view.pile.bodies[slot];
        for (double[] off : new double[][]{{0, 0}, {0.04, 0}, {-0.04, 0}, {0, 0.04}, {0, -0.04}}) {
            if (b == null) break;
            Vec3 p = b.pos.add(off[0], 0, off[1]);
            double[] at = view.toGui(p.add(0, 0.02, 0), screen.width, screen.height);
            ChestView.Target t = view.target(at[0], at[1], screen.width, screen.height, false);
            if (t.kind() == ChestView.Kind.BODY && t.slot() == slot) return p;
        }
        return null;
    }

    /** Takes the chest's first stack of the item into the hand, by its slot: at its place another item may lie over it. The slot, or -1. */
    static int take(ChestViewScreen screen, Item item) {
        for (int i = 0; i < 27; i++) {
            if (!screen.getMenu().getSlot(i).getItem().is(item)) continue;
            screen.clicked(screen.getMenu().getSlot(i), i, 0, net.minecraft.world.inventory.ClickType.PICKUP);
            return i;
        }
        return -1;
    }

    /** Puts the game's own idea of the mouse over a world point (the real cursor stays where it is). */
    private static void pointAt(Vec3 p) {
        if (Minecraft.getInstance().screen instanceof ChestViewScreen screen) {
            double[] at = screen.view().toGui(p.add(0, 0.02, 0), screen.width, screen.height);
            pointAtGui(at[0], at[1]);
        }
    }

    static void pointAtGui(double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        try {
            // xpos and ypos, its first two doubles: they go by other names in a game as players have it
            int n = 0;
            for (Field f : MouseHandler.class.getDeclaredFields()) {
                if (f.getType() != double.class || java.lang.reflect.Modifier.isStatic(f.getModifiers()) || n > 1) continue;
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, n++ == 0 ? x * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth()
                        : y * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight());
            }
        } catch (ReflectiveOperationException e) {
            fail("cannot move the virtual mouse: " + e);
        }
    }

    private static void click(ChestViewScreen screen, Vec3 p) {
        double[] at = screen.view().toGui(p.add(0, 0.02, 0), screen.width, screen.height);
        screen.mouseClicked(at[0], at[1], 0);
        screen.mouseReleased(at[0], at[1], 0);
    }

    static void check(boolean ok, String what) {
        if (ok) Chest3D.LOGGER.info("[demo] PASS {}", what);
        else fail(what);
    }

    private static void fail(String what) {
        failures++;
        Chest3D.LOGGER.error("[demo] FAIL {} [{} fps]", what, Minecraft.getInstance().getFps());
    }

    static void cmd(String command) {
        plan.add(() -> send(command));
        wait(2);
    }

    private static void send(String command) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) { // on a server, as its operator
            Minecraft.getInstance().player.connection.sendCommand(command);
            return;
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /** The player goes there, if an earlier run has left them far away: nothing can be built where the level is not loaded. */
    private static void near(int x) {
        plan.add(() -> {
            if (Math.abs(Minecraft.getInstance().player.getX() - x) < 64) return;
            send("tp @p " + (x + 0.5) + " -60 2.5 180 40");
            wait = 40;
        });
    }

    /** A screenshot; "s_" before the name under a shader mod, so that a run with shaders keeps the plain run's shots. */
    static void shot(String name) {
        String file = (Platform.isLoaded("iris") ? "s_" : "") + name;
        plan.add(() -> McDemo.screenshot(file, () -> Chest3D.LOGGER.info("[demo] screenshot {}", file)));
    }

    /** Goes on once it is so, or after this many ticks. */
    static void until(java.util.function.BooleanSupplier so, int most) {
        int[] tries = {0};
        plan.add(() -> {
            if (!so.getAsBoolean() && tries[0]++ < most) next--; // this step again
        });
    }

    static void wait(int ticks) {
        plan.add(() -> wait = ticks);
    }

    /** Chest contents as block entity data: item/count pairs from slot {@code first} on, a slot apart. */
    private static String items(int first, Object... pairs) {
        return items(first, 2, pairs);
    }

    /** Item/count pairs from slot {@code first} on, every {@code step}th slot. */
    static String items(int first, int step, Object[] pairs) {
        StringBuilder s = new StringBuilder("{Items:[");
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) s.append(',');
            s.append(McDemo.stackNbt(first + i / 2 * step, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey((Item) pairs[i]).toString(), (int) pairs[i + 1]));
        }
        return s.append("]}").toString();
    }
}
