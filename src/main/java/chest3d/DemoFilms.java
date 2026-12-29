package chest3d;

import static chest3d.Demo.cmd;
import static chest3d.Demo.items;
import static chest3d.Demo.plan;

import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Dev only: the films for the mod's page ({@code gradlew runDemo -Pchest3d_film=physics,turn,light,storages,mods}, with a
 * shader pack: {@code -Pchest3d_shaders=true}), and the test and film of two players on a server (tools/together.sh).
 */
final class DemoFilms {
    private DemoFilms() {}

    // ---- the acts

    private static void use(BlockPos chest) {
        Film.act(() -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
    }

    private static void shut() {
        Film.act(() -> {
            if (Film.screen() != null) Minecraft.getInstance().player.closeContainer();
        });
    }

    /** The chest opened and shut again, unseen: its items have come to rest by the film's start. */
    private static void settle(BlockPos chest) {
        use(chest);
        Film.pause(3);
        shut();
        Film.pause(1);
    }

    /** The mouse onto this item, where nothing lies over it; then it is taken. */
    private static void takeUp(double seconds, Item item) {
        Film.glideTo(seconds, () -> {
            ChestViewScreen screen = Film.screen();
            for (int i = 0; i < screen.view().slots; i++) {
                if (!screen.getMenu().getSlot(i).getItem().is(item)) continue;
                Vec3 p = Demo.seen(screen, i);
                return (p != null ? p : screen.view().itemAt(i)).add(0, 0.02, 0);
            }
            return null;
        });
        Film.pause(0.2);
        Film.act(() -> {
            if (Film.screen() != null && Film.screen().getMenu().getCarried().isEmpty()) Demo.take(Film.screen(), item);
        });
        Film.pause(0.2);
    }

    /** A point of the floor: {@code u} to the right, {@code v} to the front of the box's middle, 1 at its walls (all film chests face south). */
    private static Supplier<Vec3> spot(double u, double v) {
        return () -> {
            var in = Film.screen().view().interior();
            return new Vec3(in.getCenter().x + u * in.getXsize() / 2, in.minY + 0.02, in.getCenter().z + v * in.getZsize() / 2);
        };
    }

    private static void scroll(double seconds, double notches) {
        Film.act(seconds, () -> {}, f -> {
            if (Film.screen() != null) Film.screen().mouseScrolled(Film.mouseX, Film.mouseY, 0, notches);
        });
    }

    /** Takes a tool, stands it on its end by the back wall at {@code u}, and lets it lean there. */
    private static void stand(Item tool, double u) {
        int key = Platform.keyOf(Chest3D.TURN).getValue();
        takeUp(0.45, tool);
        Film.glideTo(0.5, spot(u, -0.72));
        scroll(0.2, 1.5);
        double[] from = new double[3];
        Film.act(() -> {
            if (Film.screen() == null || Film.screen().view().pile.held == null) return;
            Pile.Body held = Film.screen().view().pile.held;
            // its long side along the view first, then its far end up
            Vector3d along = held.rigid.rot.transform(held.look.hx() > held.look.hz() ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1));
            double off = Math.toDegrees(Math.atan2(along.x, along.z));
            from[0] = Film.mouseX;
            from[1] = Film.mouseY;
            from[2] = (off > 90 ? off - 180 : off < -90 ? off + 180 : off) / ChestView.TURN_STEP;
            Film.screen().mouseMoved(from[0], from[1]);
            Film.screen().keyPressed(key, 0, 0);
        });
        Film.act(0.4, () -> {}, f -> {
            if (Film.screen() != null) Film.screen().mouseMoved(from[0] - from[2] * f, from[1]);
        });
        Film.act(0.4, () -> {}, f -> {
            if (Film.screen() != null) Film.screen().mouseMoved(from[0] - from[2], from[1] + 74 / ChestView.TURN_STEP * f);
        });
        Film.pause(0.15);
        Film.act(() -> {
            if (Film.screen() != null) Film.screen().keyReleased(key, 0, 0);
        });
        scroll(0.25, -3);
        Film.pause(0.15);
        Film.click();
        Film.pause(0.2);
    }

    private static void onServer(java.util.function.Consumer<ServerPlayer> what) {
        Film.act(() -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> what.accept(server.getPlayerList().getPlayers().get(0)));
        });
    }

    // ---- the films

    /** Runs the acts, to the end of the film. */
    private static void film(Runnable acts) {
        plan.add(() -> {
            var window = Minecraft.getInstance().getWindow();
            McDemo.hideGui(true);
            Film.mouse(window.getGuiScaledWidth() * 0.62, window.getGuiScaledHeight() * 0.6);
            acts.run();
            Film.wrap();
        });
        Demo.until(Film::done, 100000);
        Demo.wait(20);
    }

    /** A glade about (x, 0): grass, flowers, trees round it. */
    private static void glade(int x, boolean row) {
        cmd("tp @p " + (x + 0.5) + " -60 2.6 180 40");
        Demo.wait(60);
        cmd("fill " + (x - 12) + " -60 -12 " + (x + 12) + " -50 12 air");
        cmd("time set 2500");
        for (int[] t : new int[][]{{-6, -6}, {-2, -9}, {4, -8}, {8, -5}, {-9, -1}, {9, 2}, {-8, 6}}) {
            if (row && t[1] > -8) continue; // no shade on the row of storages
            cmd("place feature minecraft:" + (t[0] % 2 == 0 ? "birch" : "oak") + " " + (x + t[0]) + " -60 " + t[1]);
        }
        String[] green = {"short_grass", "short_grass", "fern", "poppy", "oxeye_daisy", "short_grass", "cornflower"};
        Random random = new Random(x);
        for (int i = 0; i < 70; i++) {
            int dx = random.nextInt(21) - 10, dz = random.nextInt(19) - 10;
            if (Math.abs(dx) >= (row ? 9 : 4) || dz <= -2 || dz >= 5) cmd("setblock " + (x + dx) + " -60 " + dz + " " + green[i % green.length] + " keep");
        }
    }

    static void films(List<String> names) {
        cmd("clear @p");
        if (names.contains("physics")) {
            glade(100, false);
            cmd("setblock 100 -60 0 chest[facing=south]" + items(0, 1, new Object[]{Items.DIAMOND_PICKAXE, 1, Items.GRASS_BLOCK, 40, Items.GOLD_INGOT, 20, Items.OAK_LOG, 30,
                    Items.EMERALD, 5, Items.IRON_SWORD, 1, Items.TNT, 8, Items.APPLE, 12, Items.DIAMOND, 9, Items.COBBLESTONE, 64, Items.BREAD, 3, Items.PUMPKIN, 2,
                    Items.GOLDEN_HELMET, 1, Items.REDSTONE, 24, Items.AMETHYST_SHARD, 4}));
            Demo.wait(40);
            film(() -> {
                BlockPos chest = new BlockPos(100, -60, 0);
                settle(chest);
                Film.roll("physics");
                Film.pause(0.4);
                use(chest);
                Film.pause(0.9);
                takeUp(0.6, Items.OAK_LOG);
                Film.glideTo(0.6, spot(-0.8, 0.6));
                Film.glideTo(0.8, spot(0.75, 0.5));
                Film.glideTo(0.8, spot(-0.6, -0.5));
                Film.pause(0.3);
                Film.click();
                Film.pause(0.3);
                takeUp(0.5, Items.IRON_SWORD);
                Film.glideTo(0.5, spot(-0.8, 0.8));
                Film.pause(0.2);
                Film.glideTo(0.25, spot(0.8, -0.5)); // a swing, and let go at the end of it
                Film.click();
                Film.pause(1.3);
                takeUp(0.5, Items.APPLE);
                Film.glideTo(0.4, spot(0.5, 0));
                Film.pause(0.2);
                Film.glideTo(0.25, spot(-1.3, 0.6)); // and one over the rim
                Film.click();
                Film.pause(1.2);
                shut();
                Film.pause(0.7);
            });
        }
        if (names.contains("turn")) {
            glade(140, false);
            cmd("setblock 140 -60 0 chest[facing=south]" + items(18, 1, new Object[]{Items.DIAMOND_SWORD, 1, Items.BREAD, 4, Items.IRON_PICKAXE, 1,
                    Items.EMERALD, 6, Items.GOLDEN_AXE, 1, Items.DIAMOND, 12}));
            Demo.wait(40);
            film(() -> {
                BlockPos chest = new BlockPos(140, -60, 0);
                settle(chest);
                Film.roll("turn");
                Film.pause(0.3);
                use(chest);
                Film.pause(0.8);
                stand(Items.DIAMOND_SWORD, -0.75);
                stand(Items.IRON_PICKAXE, -0.05);
                stand(Items.GOLDEN_AXE, 0.65);
                Film.glideTo(0.5, spot(0.2, 1.6));
                Film.pause(0.5);
                shut();
                Film.pause(0.8);
                use(chest); // and there they stand still
                Film.pause(1.6);
                shut();
                Film.pause(0.5);
            });
        }
        if (names.contains("light")) {
            cmd("tp @p 180.5 -60 2.6 180 40");
            Demo.wait(60);
            cmd("fill 174 -61 -5 187 -54 7 deepslate_bricks hollow");
            cmd("time set midnight");
            cmd("setblock 180 -60 0 chest[facing=south]" + items(0, 2, new Object[]{Items.GOLD_INGOT, 30, Items.EMERALD, 9, Items.DIAMOND_SWORD, 1, Items.ENDER_PEARL, 6,
                    Items.GOLDEN_APPLE, 3, Items.DIAMOND, 14, Items.GOLDEN_CHESTPLATE, 1, Items.AMETHYST_SHARD, 12, Items.GOLD_BLOCK, 3}));
            Demo.wait(40);
            film(() -> {
                BlockPos chest = new BlockPos(180, -60, 0);
                settle(chest);
                Film.roll("light");
                use(chest);
                Film.pause(1.8);
                shut();
                Film.pause(0.6);
                onServer(p -> p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH)));
                Film.pause(0.6);
                use(chest);
                Film.pause(1.1);
                takeUp(0.6, Items.DIAMOND_SWORD);
                Film.glideTo(0.8, spot(-0.6, 0.3));
                Film.glideTo(0.8, spot(0.6, 0.4));
                Film.pause(0.3);
                Film.click();
                Film.pause(0.5);
                shut();
                Film.pause(0.6);
            });
            cmd("item replace entity @p weapon.offhand with minecraft:air");
        }
        if (names.contains("storages")) {
            glade(220, true);
            Object[] goods = {Items.EMERALD, 9, Items.IRON_PICKAXE, 1, Items.GOLD_INGOT, 20, Items.OAK_LOG, 30, Items.APPLE, 12, Items.DIAMOND, 9, Items.COBBLESTONE, 64,
                    Items.BOOK, 4, Items.DIAMOND_CHESTPLATE, 1};
            cmd("setblock 214 -60 0 chest[facing=south,type=right]" + items(0, 2, goods));
            cmd("setblock 215 -60 0 chest[facing=south,type=left]" + items(1, 3, goods));
            cmd("setblock 218 -60 0 ender_chest[facing=south]");
            String[] ender = {"ender_pearl 12", "diamond 9", "obsidian 20", "ender_eye 5", "diamond_sword", "golden_apple 3"};
            for (int i = 0; i < ender.length; i++) cmd("item replace entity @p enderchest." + (2 + 4 * i) + " with " + ender[i]);
            cmd("setblock 221 -60 0 barrel[facing=up]" + items(0, 3, new Object[]{Items.COD, 20, Items.SALMON, 12, Items.WHEAT, 40, Items.BREAD, 6, Items.APPLE, 9,
                    Items.FISHING_ROD, 1}));
            cmd("setblock 224 -60 0 barrel[facing=south]" + items(0, 3, new Object[]{Items.POTATO, 20, Items.CARROT, 12, Items.PUMPKIN, 5, Items.MELON_SLICE, 6, Items.BUCKET, 1,
                    Items.OAK_PLANKS, 64}));
            cmd("setblock 227 -60 0 purple_shulker_box[facing=up]" + items(0, 3, new Object[]{Items.SHULKER_SHELL, 2, Items.CHORUS_FRUIT, 30, Items.END_ROD, 16,
                    Items.PURPUR_BLOCK, 64, Items.DIAMOND_PICKAXE, 1, Items.ENDER_PEARL, 16}));
            Demo.wait(40);
            film(() -> {
                double[] stand = {215, 218.5, 221.5, 224.5, 227.5};
                int[] at = {214, 218, 221, 224, 227};
                for (boolean seen : new boolean[]{false, true}) { // unseen first: the items come to rest
                    for (int i = 0; i < at.length; i++) {
                        double x = stand[i];
                        BlockPos chest = new BlockPos(at[i], -60, 0);
                        onServer(p -> p.connection.teleport(x, -60, 2.6, 180, 35));
                        Film.pause(0.8);
                        if (!seen) {
                            settle(chest);
                            continue;
                        }
                        Film.roll("storages");
                        Film.pause(0.1);
                        use(chest);
                        Film.glideTo(0.7, spot(-0.5, 0.3));
                        Film.pause(0.2);
                        Film.glideTo(0.8, spot(0.5, -0.2));
                        shut();
                        Film.pause(0.4);
                        Film.cut();
                    }
                }
            });
        }
        if (names.contains("mods")) { // run-demo/mods: Quark, More Chest Variants, Iron Chests
            glade(260, true);
            Object[] goods = {Items.EMERALD, 9, Items.IRON_PICKAXE, 1, Items.GOLD_INGOT, 20, Items.OAK_LOG, 30, Items.APPLE, 12, Items.DIAMOND, 9, Items.COBBLESTONE, 64,
                    Items.BOOK, 4, Items.DIAMOND_CHESTPLATE, 1, Items.REDSTONE, 24, Items.BREAD, 6, Items.ARROW, 32};
            cmd("setblock 254 -60 0 quark:ancient_chest[facing=south]");
            cmd("setblock 257 -60 0 lolmcv:cherry_chest[facing=south,type=right]");
            cmd("setblock 258 -60 0 lolmcv:cherry_chest[facing=south,type=left]");
            cmd("setblock 261 -60 0 ironchest:diamond_chest[facing=south]");
            cmd("setblock 264 -60 0 ironchest:crystal_chest[facing=south]");
            for (int x : new int[]{254, 257, 258}) put(x + " -60 0", 3, goods);
            Object[] many = new Object[2 * 48];
            for (int i = 0; i < 48; i++) {
                many[2 * i] = goods[2 * (i % (goods.length / 2))];
                many[2 * i + 1] = goods[2 * (i % (goods.length / 2)) + 1];
            }
            for (int x : new int[]{261, 264}) put(x + " -60 0", 1, many);
            Demo.wait(40);
            film(() -> {
                double[] stand = {254.5, 258, 261.5, 264.5};
                int[] at = {254, 257, 261, 264};
                for (boolean seen : new boolean[]{false, true}) { // unseen first: the items come to rest (and the crystal chest shut shows them)
                    for (int i = 0; i < at.length; i++) {
                        double x = stand[i];
                        BlockPos chest = new BlockPos(at[i], -60, 0);
                        onServer(p -> p.connection.teleport(x, -60, 2.6, 180, 35));
                        Film.pause(0.8);
                        if (!seen) {
                            settle(chest);
                            continue;
                        }
                        Film.roll("mods");
                        Film.pause(0.4);
                        use(chest);
                        Film.glideTo(0.7, spot(-0.5, 0.3));
                        Film.pause(0.2);
                        Film.glideTo(0.8, spot(0.5, -0.2));
                        shut();
                        Film.pause(0.5);
                        Film.cut();
                    }
                }
            });
        }
        plan.add(() -> McDemo.hideGui(false));
        Demo.finish();
    }

    // ---- two players

    /** Item/count pairs into every {@code step}th slot, a command each: before 1.20.5 a player's command has 256 letters at most. */
    static void put(String storage, int step, Object... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            cmd("item replace block " + storage + " container." + i / 2 * step + " with " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey((Item) pairs[i]) + " " + pairs[i + 1]);
        }
    }

    /**
     * Alice rummages in a double chest, a barrel on its side and an ender chest; Bob looks on, films it, and checks
     * what he sees: the items lying there (none of an ender chest: they are hers), what she carries on the move, and
     * the chest shut again.
     */
    static void together(boolean alice) {
        int[] xs = {0, 4, 8}, lying = {10, 3, 0};
        Item[] takes = {Items.DIAMOND_PICKAXE, Items.PUMPKIN, Items.DIAMOND};
        if (java.nio.file.Files.exists(Pile.file().resolveSibling("again"))) { // tools/together.sh has started the server anew, on the same world
            plan.add(Demo::defaultSizes);
            Demo.wait(40);
            for (int k = 0; k < 2; k++) {
                int n = k;
                cmd("tp @s " + (xs[n] + (n == 0 ? 1 : 0.5)) + " -60 1.7 180 35");
                Demo.wait(40);
                plan.add(() -> use(new BlockPos(xs[n], -60, 0)));
                Demo.wait(60);
                plan.add(() -> {
                    int same = Minecraft.getInstance().screen instanceof ChestViewScreen screen ? screen.view().pile.asTold() : -1;
                    Demo.check(same == lying[n], "together: the server started anew, " + same + " items (of " + lying[n] + ") of storage " + n + " lie as it remembers them");
                });
                plan.add(DemoFilms::shut);
                Demo.wait(20);
            }
            Demo.finish();
            return;
        }
        plan.add(Demo::defaultSizes);
        plan.add(() -> Film.live = true);
        Demo.until(() -> Minecraft.getInstance().level.players().size() > 1, 6000);
        Demo.wait(40);
        if (alice) {
            cmd(McDemo.NO_FEEDBACK);
            for (String rule : McDemo.CALM) cmd(rule);
            for (String c : new String[]{"time set 8500",
                    "gamemode creative @a", "clear @a", "kill @e[type=!player]", "fill -10 -60 -10 14 -51 10 air"}) cmd(c);
            for (int[] t : new int[][]{{-6, -6}, {-2, -9}, {4, -8}, {10, -7}, {-6, 0}, {-8, 4}, {-5, 7}}) cmd("place feature minecraft:birch " + t[0] + " -60 " + t[1]);
            for (int i = -9; i < 13; i += 2) cmd("setblock " + i + " -60 " + (-3 - (i & 3)) + " " + (i % 3 == 0 ? "poppy" : "short_grass") + " keep");
            for (int i = 0; i < 24; i++) cmd("setblock " + (-2 - i * 5 % 8) + " -60 " + (i * 7 % 13 - 5) + " " + (i % 5 == 0 ? "oxeye_daisy" : i % 4 == 0 ? "poppy" : "short_grass") + " keep");
            cmd("setblock 0 -60 0 chest[facing=south,type=right]");
            cmd("setblock 1 -60 0 chest[facing=south,type=left]");
            put("0 -60 0", 2, Items.DIAMOND_PICKAXE, 1, Items.GRASS_BLOCK, 40, Items.GOLD_INGOT, 20, Items.OAK_LOG, 30,
                    Items.EMERALD, 5, Items.IRON_SWORD, 1, Items.APPLE, 12, Items.DIAMOND, 9, Items.COBBLESTONE, 64, Items.PUMPKIN, 2);
            cmd("setblock 4 -60 0 barrel[facing=south]");
            put("4 -60 0", 3, Items.POTATO, 20, Items.CARROT, 12, Items.PUMPKIN, 5);
            cmd("setblock 8 -60 0 ender_chest[facing=south]");
            cmd("item replace entity @s enderchest.3 with diamond 5");
        }
        Vec3[][] left = new Vec3[xs.length][];
        for (int n = 0; n < xs.length; n++) {
            int k = n;
            BlockPos at = new BlockPos(xs[k], -60, 0);
            if (alice) {
                double x = xs[k] + (k == 0 ? 1 : 0.5);
                cmd("tp @s " + x + " -60 1.7 180 35");
                cmd("tp Bob " + (x + 2.5) + " -59.3 1.1 86 29");
                Demo.wait(60);
                plan.add(() -> {
                    Film.mouse(200, 120);
                    use(at);
                    Film.pause(1.5);
                    takeUp(0.8, takes[k]);
                    for (int i = 0; i < 2; i++) {
                        Film.glideTo(1.2, spot(-0.6, 0.4));
                        Film.glideTo(1.2, spot(0.7, 0.2));
                    }
                    Film.glideTo(0.8, spot(0.2, 0.5));
                    Film.pause(0.4);
                    Film.click();
                    Film.pause(1.5);
                    shut();
                });
                Demo.until(Film::done, 2000);
                Demo.wait(60);
            } else {
                int[] most = {0};
                double[] way = {0};
                Vec3[] first = {null};
                plan.add(() -> {
                    McDemo.hideGui(true);
                    Minecraft.getInstance().player.getAbilities().flying = true;
                });
                Demo.until(() -> Onlooker.at(at) != null, 2400);
                plan.add(() -> {
                    Film.roll("together" + k);
                    Film.pause(8.5);
                    Film.wrap();
                });
                for (int t = 0; t < 150; t++) {
                    plan.add(() -> {
                        most[0] = Math.max(most[0], Onlooker.lying(at));
                        Vec3 p = Onlooker.carried(at);
                        if (p != null && first[0] == null) first[0] = p;
                        if (p != null) way[0] = Math.max(way[0], p.distanceTo(first[0]));
                    });
                    if (t == 90) Demo.shot("together_" + k);
                }
                Demo.until(() -> {
                    if (Onlooker.lying(at) > 0) left[k] = Onlooker.places(at);
                    return Film.done() && Onlooker.at(at) == null;
                }, 200);
                plan.add(() -> {
                    Demo.check(most[0] == lying[k] && way[0] > 0.1, "together: at storage " + k + " Bob sees " + most[0] + " items lying (of " + lying[k]
                            + " to be seen), and one carried about, " + Math.round(way[0] * 1000) + " mm");
                    Demo.check(Onlooker.at(at) == null, "together: storage " + k + " is shut again for Bob");
                });
            }
        }
        for (int k = 0; k < 2 && !alice; k++) { // and then Bob opens them himself
            int n = k;
            BlockPos at = new BlockPos(xs[n], -60, 0);
            plan.add(() -> McDemo.hideGui(false));
            cmd("tp @s " + (xs[n] + (n == 0 ? 1 : 0.5)) + " -60 1.7 180 35");
            Demo.wait(40);
            plan.add(() -> use(at));
            Demo.wait(60);
            plan.add(() -> {
                int same = 0;
                double off = 0;
                if (Minecraft.getInstance().screen instanceof ChestViewScreen screen && left[n] != null) for (int i = 0; i < screen.view().slots; i++) {
                    Pile.Body b = screen.view().pile.bodies[i];
                    if (b == null || left[n][i] == null) continue;
                    same++;
                    off = Math.max(off, b.pos.distanceTo(left[n][i]));
                }
                Demo.check(same == lying[n] && off < 0.005, "together: Bob opens storage " + n + " himself: " + same + " items (of " + lying[n]
                        + ") lie as Alice left them, " + Math.round(off * 1000) + " mm off at most");
            });
            Demo.shot("together_opened_" + n);
            plan.add(DemoFilms::shut);
            Demo.wait(20);
        }
        covered(alice, left[0]);
        Demo.finish();
    }

    /**
     * Bob has the double chest open, Alice puts slabs on it: his camera goes in under them, the items stay where they lay, and
     * she sees them still. He opens it covered, and then bare with the lower floor, which she does not have: the same.
     */
    private static void covered(boolean alice, Vec3[] left) {
        BlockPos at = new BlockPos(0, -60, 0), sign = new BlockPos(-9, -60, 12);
        Minecraft mc = Minecraft.getInstance();
        if (alice) {
            cmd("tp @s 0.9 -60 -1.6 0 35");
            cmd("item replace entity @s weapon.mainhand with stone_slab 8");
            Demo.until(() -> mc.level.getBlockState(sign).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK) && Onlooker.lying(at) > 0, 2400);
            plan.add(() -> mc.options.keyShift.setDown(true)); // sneaking, a block is put on a chest
            Demo.wait(40);
            for (int x = 0; x < 2; x++) {
                BlockPos on = at.offset(x, 0, 0);
                plan.add(() -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.375, 0), Direction.UP, on, false)));
                Demo.wait(6);
            }
            plan.add(() -> mc.options.keyShift.setDown(false));
            Demo.wait(50);
            Demo.shot("together_covered_by");
            plan.add(() -> Demo.check(mc.level.getBlockState(at.above()).is(net.minecraft.world.level.block.Blocks.STONE_SLAB) && Onlooker.lying(at) == 10,
                    "together: Alice has put slabs on the chest Bob has open, and sees its " + Onlooker.lying(at) + " items still (of 10)"));
            Demo.until(() -> Onlooker.at(at) == null, 600);
            return;
        }
        cmd("tp @s 1 -60 1.7 180 35");
        Demo.wait(40);
        plan.add(() -> use(at));
        Demo.wait(40);
        cmd("setblock -9 -60 12 gold_block");
        Demo.until(() -> mc.level.getBlockState(at.above()).is(net.minecraft.world.level.block.Blocks.STONE_SLAB) && mc.level.getBlockState(at.offset(1, 1, 0)).is(net.minecraft.world.level.block.Blocks.STONE_SLAB), 1200);
        Demo.wait(40);
        Demo.shot("together_covered");
        plan.add(() -> lies(left, true, "together: Alice has put slabs on the chest, Bob looks in under them"));
        Demo.wait(60); // for Alice to look
        plan.add(DemoFilms::shut);
        Demo.wait(30);
        plan.add(() -> use(at));
        Demo.wait(50);
        plan.add(() -> lies(left, true, "together: Bob opens the covered chest"));
        plan.add(DemoFilms::shut);
        cmd("fill 0 -59 0 1 -59 0 air");
        for (boolean deep : new boolean[]{true, false}) { // the usual one last: so the server is to have it as it starts anew
            Demo.wait(30);
            plan.add(() -> Chest3DConfig.DEEP_EVERYWHERE.set(deep));
            plan.add(() -> use(at));
            Demo.wait(50);
            plan.add(() -> lies(left, false, "together: Bob opens it with nothing on it again, its floor " + (deep ? "lower" : "the usual one")));
            plan.add(DemoFilms::shut);
        }
        Demo.wait(30);
    }

    private static void lies(Vec3[] left, boolean under, String what) {
        if (!(Minecraft.getInstance().screen instanceof ChestViewScreen screen)) {
            Demo.check(false, what + ": no 3D view");
            return;
        }
        Demo.check(screen.view().leans() == under, what + ": the camera is " + (under ? "in" : "over it"));
        Demo.lies(screen.view(), left, what + ", the items as Alice left them");
    }
}
