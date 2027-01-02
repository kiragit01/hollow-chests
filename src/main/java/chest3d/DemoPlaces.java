package chest3d;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dev only, parts of {@link Demo}'s -Pchest3d_lean: where items lie when the storage is no longer what it was (half of a
 * double chest gone, a shulker box taken elsewhere), a stack dealt out over the floor, the mouse over a shulker box.
 */
final class DemoPlaces {
    private static final Object[] SOME = {Items.DIAMOND, 12, Items.IRON_SWORD, 1, Items.OAK_LOG, 64, Items.APPLE, 5, Items.TORCH, 33, Items.REDSTONE, 20,
            Items.BOW, 1, Items.ARROW, 40, Items.IRON_CHESTPLATE, 1, Items.COBBLESTONE, 64, Items.BREAD, 6, Items.BOOK, 3, Items.GOLD_INGOT, 16};

    private DemoPlaces() {}

    static void all() {
        halves("halves_right_gone", 190, true);
        halves("halves_left_gone", 195, false);
        alone(true); // as on a server without the mod: what the client itself remembers
        halves("halves_right_gone_alone", 190, true);
        boxMoved("box_moved_alone", 220);
        alone(false);
        deal("deal_creative", 200, "chest[facing=south,type=right]", Items.REDSTONE_BLOCK, 2);
        deal("deal_creative_bows", 205, "pink_shulker_box[facing=up]", Items.BOW, 2);
        deal("deal_even", 210, "chest[facing=south]", Items.COBBLESTONE, 0);
        deal("deal_ones", 215, "chest[facing=south]", Items.OAK_LOG, 1);
        boxMoved("box_moved", 225);
        boxMouse(230);
        late("late_chest", 340, "chest[facing=south]");
        late("late_box", 345, "pink_shulker_box[facing=up]");
        heaps("heaps", 350, "chest[facing=south]");
        heaps("heaps_barrel", 360, "barrel[facing=south]");
        alone(true);
        heaps("heaps_alone", 355, "pink_shulker_box[facing=up]");
        alone(false);
        rim("rim_chest", 365, "chest[facing=south]");
        rim("rim_box", 370, "pink_shulker_box[facing=up]");
        swords("swords", 375);
        corners(235);
        rows(275);
        punchy(270);
    }

    private static void alone(boolean alone) {
        Demo.plan.add(() -> Onlooker.alone = alone);
    }

    private static ChestViewScreen screen() {
        return Minecraft.getInstance().screen instanceof ChestViewScreen screen ? screen : null;
    }

    /** What of a body is past the storage's walls, or under its floor, at most (blocks). */
    private static double past(ChestView view, Pile.Body b) {
        AABB in = view.interior();
        Rigid.Body r = b.rigid;
        double x1 = r.pos.x + r.extent(r.rot, 1, 0, 0) - in.maxX, x0 = in.minX - r.pos.x + r.extent(r.rot, -1, 0, 0), z1 = r.pos.z + r.extent(r.rot, 0, 0, 1) - in.maxZ,
                z0 = in.minZ - r.pos.z + r.extent(r.rot, 0, 0, -1);
        return Math.max(Math.max(Math.max(x0, x1), Math.max(z0, z1)), in.minY - b.bottom());
    }

    private static double past(ChestView view) {
        double out = 0;
        for (Pile.Body b : view.pile.bodies) if (b != null) out = Math.max(out, past(view, b));
        return out;
    }

    /** All there, between the walls and not in each other. */
    private static void inside(ChestView view, int count, String what) {
        int lie = 0;
        double into = Demo.deepest(view.pile), out = past(view);
        for (Pile.Body b : view.pile.bodies) if (b != null) lie++;
        Demo.check(lie == count && out < 0.03 && into < 0.01, what + ": " + lie + " items (of " + count + "), " + Math.round(out * 1000) + " mm past a wall at most, "
                + Math.round(into * 1000) + " mm into each other");
    }

    /** They lie where they lay ({@code was}, by slot; null: not to be looked at), all but {@code but} at most: pushed by what has come in, fallen over. */
    private static void asTheyLay(ChestView view, Vec3[] was, String what, int but) {
        List<Long> off = new ArrayList<>();
        for (int i = 0; i < view.slots; i++) if (was[i] != null && view.pile.bodies[i] != null) off.add(Math.round(view.pile.bodies[i].pos.distanceTo(was[i]) * 1000));
        java.util.Collections.sort(off);
        Demo.check(off.size() > but && off.get(off.size() - 1 - but) < 50, what + ": " + off.size() + " items as they lay, mm off: " + off);
    }

    // ---- a stair's corner over the chest

    /**
     * Stairs upside down that go round a corner over the chest, a chest to its left: seen into from under them. By the corner: the lower
     * half of the block over it is at two sides (two rows before it, or one), at one quarter, at the back alone, at the front alone.
     */
    private static void corners(int x) {
        String[][] kinds = { // the block over the chest, and those around it
                {"corner_inner_front", "facing=north", "0 -59 -7 facing=east", "0 -59 -6 facing=east"},
                {"corner_inner", "facing=north", "0 -59 -7 facing=west", "1 -59 -8 facing=north"},
                {"corner_outer", "facing=north", "0 -59 -9 facing=east", "1 -59 -8 facing=north"},
                {"corner_back", "facing=north", "-1 -59 -8 facing=north", "1 -59 -8 facing=north"},
                {"corner_front", "facing=south", "-1 -59 -8 facing=south", "1 -59 -8 facing=south"},
                {"corner_double", "facing=north", "0 -59 -7 facing=west", "1 -59 -8 facing=north"},
                {"corner_inner_back", "facing=south", "0 -59 -9 facing=east", "0 -59 -10 facing=east"}};
        for (String[] kind : kinds) {
            int at = x;
            x += 5;
            if (!Demo.wanted(kind[0])) continue;
            BlockPos chest = Demo.storage(at, kind[0].equals("corner_double") ? "chest[facing=south,type=right]" : "chest[facing=south]", SOME);
            Demo.cmd("setblock " + (at - 1) + " -60 -8 chest[facing=south]");
            for (int k = 2; k < kind.length; k++) {
                String[] there = kind[k].split(" ");
                Demo.cmd("setblock " + (at + Integer.parseInt(there[0])) + " " + there[1] + " " + there[2] + " birch_stairs[half=top," + there[3] + "]");
            }
            Demo.cmd("setblock " + at + " -59 -8 birch_stairs[half=top," + kind[1] + "]");
            Demo.wait(5);
            Demo.plan.add(() -> Chest3D.LOGGER.info("[demo] {}: over the chest {}", kind[0], Minecraft.getInstance().level.getBlockState(chest.above())));
            Demo.cmd("tp @p " + (at - 0.6) + " -60 -5.6 205 20");
            Demo.wait(20);
            Demo.shot(kind[0] + "_outside");
            Demo.open((at - 0.6) + " -60 -5.6 205 30", chest);
            Demo.wait(30);
            Demo.rest();
            Demo.plan.add(() -> Demo.pointAtGui(4, 4));
            Demo.wait(20);
            Demo.shot(kind[0]);
            plan(() -> {
                ChestView view = screen().view();
                List<Vec3> items = new ArrayList<>();
                for (int i = 0; i < view.slots; i++) items.add(view.cellCenter(i).add(0, 0.08, 0));
                int slots = (int) items.stream().filter(p -> onScreen(view, p) && view.seen(p)).count(), all = view.edge().size();
                long edge = view.edge().stream().filter(p -> onScreen(view, p) && !view.covers(Minecraft.getInstance().level, view.camPos, p)).count();
                Chest3D.LOGGER.info("[demo] {}: the camera {}, {} down, {} wide", kind[0], off(view, view.camPos), view.pitchNow(), view.fovNow());
                Demo.check(slots >= view.slots - 2 && (edge >= all - 1 || view.slots > 27), kind[0] + ": " + slots + " of " + view.slots + " slots seen, " + edge + " of " + all + " points of its edge");
            });
            Demo.closeChest();
        }
    }

    // ---- one of many that stand side by side

    /** One of a row, come to from the row's end or its side: the camera finds its place at once, and does not go to another once the storage is open. */
    private static void rows(int x) {
        String box = "pink_shulker_box[facing=up]", chest = "chest[facing=south]", east = "chest[facing=east]", barrel = "barrel[facing=up]";
        String along = "0,1 0,-1 0,-2", all = "0,1 0,-1 1,0 -1,0 1,1 1,-1 -1,1 -1,-1";
        String[][] kinds = { // the storage, where the player stands from its middle on, and where he looks, the others like it beside it
                {"row_boxes_end", box, "-0.1 1 2.1 180 37", along},
                {"row_boxes_end_low", box, "-0.1 0 2.3 180 20", along},
                {"row_boxes_on", box, "0.1 1 1 180 60", along},
                {"row_boxes_aside", box, "1.1 0 2.1 155 25", along},
                {"row_boxes_side", box, "2 0 0.1 90 30", along},
                {"row_boxes_all", box, "-0.1 1 2.1 180 37", all},
                {"row_boxes_pair", box, "-0.1 0 1.9 180 30", "1,0"},
                {"row_chests_end", chest, "-0.1 1 2.1 180 37", along},
                {"row_chests_east", east, "-0.1 1 2.1 180 37", along},
                {"row_chests_all", chest, "-0.1 1 2.1 180 37", all},
                {"row_barrels_end", barrel, "-0.1 1 2.1 180 37", along},
                {"row_barrels_all", barrel, "-0.1 1 2.1 180 37", all}};
        for (String[] kind : kinds) {
            int at = x;
            x += 5;
            if (!Demo.wanted(kind[0])) continue;
            BlockPos block = Demo.storage(at, kind[1], SOME);
            for (String other : kind[3].split(" ")) Demo.cmd("setblock " + (at + Integer.parseInt(other.split(",")[0])) + " -60 " + (-8 + Integer.parseInt(other.split(",")[1])) + " " + kind[1]);
            String[] to = kind[2].split(" ");
            String tp = (at + 0.5 + Double.parseDouble(to[0])) + " " + (-60 + Integer.parseInt(to[1])) + " " + (-7.5 + Double.parseDouble(to[2])) + " " + to[3] + " " + to[4];
            if (to[1].equals("1") && Double.parseDouble(to[2]) > 1.5) Demo.cmd("setblock " + at + " -60 -6 grass_block");
            Demo.cmd("tp @p " + tp);
            Demo.wait(20);
            Demo.shot(kind[0] + "_outside");
            int[] anew = {0};
            Vec3[] first = {null};
            plan(() -> anew[0] = Chest3D.anew);
            plan(() -> Minecraft.getInstance().gameMode.useItemOn(Minecraft.getInstance().player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(block), Direction.UP, block, false)));
            for (int k = 0; k < 30; k++) plan(() -> {
                if (screen() == null) return;
                ChestView view = screen().view();
                net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
                if (first[0] == null) first[0] = view.camPos;
                AABB cam = new AABB(view.camPos, view.camPos).inflate(0.15);
                Chest3D.LOGGER.info("[demo] {}: the camera {}, {} about, {} down; anew {}, in its way {}, in a block {}, the block {} high", kind[0], off(view, view.camPos), Math.round(view.yaw), Math.round(view.pitch),
                        Chest3D.anew - anew[0], view.blocked(level), !level.noCollision(cam), level.getBlockState(block).getCollisionShape(level, block).max(Direction.Axis.Y));
            });
            Demo.wait(30);
            Demo.plan.add(() -> Demo.pointAtGui(4, 4));
            Demo.wait(20);
            Demo.shot(kind[0]);
            plan(() -> Demo.check(screen() != null && Chest3D.anew == anew[0] && screen().view().camPos.equals(first[0]), kind[0] + ": "
                    + (screen() == null ? "shown in " + Minecraft.getInstance().screen : "the camera at its place from the first, gone to another " + (Chest3D.anew - anew[0]) + " times: first " + off(screen().view(), first[0])
                    + ", now " + off(screen().view(), screen().view().camPos))));
            Demo.closeChest();
        }
    }

    private static boolean onScreen(ChestView view, Vec3 p) {
        double[] at = view.toGui(p, screen().width, screen().height);
        return at != null && at[0] > 0 && at[0] < screen().width && at[1] > 0 && at[1] < screen().height - ChestViewScreen.PANEL_SHUT;
    }

    // ---- with Punchy!

    /**
     * With Punchy! there (its jar put into run-demo/mods by hand): a real click on a chest with something in the hand that Punchy! plays a use of. What
     * it plays is heard by its API; a shot of every tick after the click, and after the chest is shut.
     */
    private static void punchy(int x) {
        if (!Demo.wanted("punchy") || !Platform.isLoaded("punchy")) return;
        BlockPos chest = Demo.storage(x, "chest[facing=south]", SOME);
        List<String> played = new ArrayList<>();
        Demo.plan.add(() -> {
            try {
                Class<?> api = Class.forName("punchy.api.PunchyApi");
                Chest3D.LOGGER.info("[demo] punchy's API {}, asked: {}", api.getMethod("version").invoke(null), api.getMethod("registrations", String.class).invoke(null, Rummage.MODID));
                for (java.lang.reflect.Method on : api.getMethods()) if (on.getName().equals("onMoment")) {
                    Chest3D.LOGGER.info("[demo] {}", on);
                    Class<?> listener = on.getParameterTypes()[2];
                    on.invoke(null, Rummage.MODID + "_demo", "", java.lang.reflect.Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (self, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) return method.getName().equals("hashCode") ? (Object) 1 : method.getName().equals("equals") ? (Object) (self == args[0]) : "demo";
                        Class<?> moment = method.getParameterTypes()[0];
                        Chest3D.LOGGER.info("[demo] punchy's moment {}: from {}, to be canceled {}, canceled {}; the screen {}, looking at {}", moment.getMethod("name").invoke(args[0]), moment.getMethod("source").invoke(args[0]),
                                moment.getMethod("cancelable").invoke(args[0]), moment.getMethod("canceled").invoke(args[0]), Minecraft.getInstance().screen, Minecraft.getInstance().hitResult == null ? null : Minecraft.getInstance().hitResult.getType());
                        return null;
                    }));
                }
                for (java.lang.reflect.Method on : api.getMethods()) if (on.getName().equals("onClip")) {
                    Class<?> listener = on.getParameterTypes()[1];
                    on.invoke(null, Rummage.MODID + "_demo", java.lang.reflect.Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (self, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) return method.getName().equals("hashCode") ? (Object) 1 : method.getName().equals("equals") ? (Object) (self == args[0]) : "demo";
                        Class<?> event = method.getParameterTypes()[0];
                        String what = event.getMethod("phase").invoke(args[0]) + " " + event.getMethod("clip").invoke(args[0]) + " (" + event.getMethod("reason").invoke(args[0]) + ")";
                        Chest3D.LOGGER.info("[demo] punchy: {}", what);
                        if (what.startsWith("start")) played.add(what);
                        return null;
                    }));
                }
            } catch (ReflectiveOperationException e) {
                Demo.check(false, "punchy: " + e);
            }
        });
        Minecraft mc = Minecraft.getInstance();
        for (String item : new String[]{"flint_and_steel", "bow", "water_bucket", "shield"}) {
            String name = "punchy_" + item;
            Demo.cmd("item replace entity @p weapon.mainhand with " + item);
            for (boolean atChest : new boolean[]{false, true}) { // in the air first, for it to be seen that there is something to play
                Demo.cmd("tp @p " + (x + 0.5) + " -60 -5.5 180 " + (atChest ? 35 : -40));
                Demo.wait(40);
                Demo.plan.add(() -> {
                    played.clear();
                    Chest3D.LOGGER.info("[demo] {}: the click {}", name, mc.hitResult == null ? null : mc.hitResult.getType());
                    net.minecraft.client.KeyMapping.set(Platform.keyOf(mc.options.keyUse), true);
                    net.minecraft.client.KeyMapping.click(Platform.keyOf(mc.options.keyUse));
                });
                for (int k = 0; k < 12; k++) {
                    Demo.shot(name + (atChest ? "_" : "_air_") + String.format("%02d", k));
                    if (k == 2) Demo.plan.add(() -> net.minecraft.client.KeyMapping.set(Platform.keyOf(mc.options.keyUse), false));
                }
                Demo.wait(20);
                if (!atChest) {
                    Demo.plan.add(() -> Chest3D.LOGGER.info("[demo] {} in the air: {}", name, played));
                    continue;
                }
                Demo.shot(name + "_open");
                plan(() -> {
                    Demo.check(screen() != null, name + ": the chest is open");
                    Demo.check(played.isEmpty(), name + ": nothing played by the click on the chest: " + played);
                    mc.player.closeContainer();
                });
                for (int k = 0; k < 14; k++) Demo.shot(name + "_shut_" + String.format("%02d", k));
                Demo.wait(20);
            }
        }
        Demo.cmd("item replace entity @p weapon.mainhand with air");
    }

    // ---- half of a double chest gone

    private static void halves(String name, int x, boolean right) {
        if (!Demo.wanted(name)) return;
        BlockPos chest = Demo.storage(x, "chest[facing=south,type=right]", SOME), left = right ? chest : chest.east();
        String both = (x + 1) + " -60 -5.5 180 40", one = (left.getX() + 0.5) + " -60 -5.5 180 40";
        int own = right ? 0 : 27; // the slots of the half that stays
        Vec3[][] lay = {null};
        Demo.open(both, chest);
        Demo.wait(30);
        Demo.sleep();
        plan(() -> { // as if they had been carried there: of the half that stays, one far over in the other, one over the middle, one in between
            ChestView view = screen().view();
            double to = right ? 1 : -1;
            int b = right ? 0 : 1;
            view.pile.bodies[own].moveTo(view.at(view.blocks[b], to * 1.1, 0.1, view.floor + 0.2));
            view.pile.bodies[own + 1].moveTo(view.at(view.blocks[b], to * 0.5, 0.25, view.floor + 0.2));
            view.pile.bodies[own + 3].moveTo(view.at(view.blocks[b], to * 0.8, 0.3, view.floor + 0.2));
            view.pile.world.wakeAll();
        });
        Demo.wait(30);
        Demo.sleep();
        Demo.shot(name + "_before");
        plan(() -> lay[0] = Demo.places(screen().view()));
        Demo.closeChest();
        Demo.cmd("setblock " + (right ? x + 1 : x) + " -60 -8 air");
        Demo.wait(10);
        Demo.open(one, left);
        Demo.wait(30);
        Demo.sleep();
        Demo.shot(name);
        Vec3[][] alone = {null};
        plan(() -> {
            ChestView view = screen().view();
            inside(view, 13, name + ": the half that is left");
            Vec3[] was = new Vec3[27];
            for (int i = 4; i < 27; i++) if (lay[0][own + i] != null && view.interior().deflate(0.1, -1, 0).contains(lay[0][own + i])) was[i] = lay[0][own + i]; // (one lying half over there has to go)
            asTheyLay(view, was, name, 3);
            alone[0] = Demo.places(view);
        });
        Demo.closeChest();
        // another half put to it again, with things of its own
        Demo.cmd("setblock " + (right ? x + 1 : x) + " -60 -8 chest[facing=south,type=" + (right ? "left" : "right") + "]" + Demo.items(0, 1, new Object[]{Items.EMERALD, 3, Items.COAL, 9}));
        Demo.wait(10);
        Demo.open(both, left);
        Demo.wait(30);
        Demo.sleep();
        Demo.shot(name + "_put_back");
        plan(() -> {
            ChestView view = screen().view();
            inside(view, 15, name + ": with another half again");
            Vec3[] was = new Vec3[54];
            System.arraycopy(alone[0], 0, was, own, 27);
            asTheyLay(view, was, name + ", with another half again", 4); // (what leant on the wall that is gone falls over)
        });
        Demo.closeChest();
    }

    // ---- a stack dealt out

    /**
     * A stack dealt out over the floor in rows with the button held, as a player does it: the mouse goes on by a few pixels, several times a
     * frame. {@code button} 2, in creative mode: every slot gets a whole stack.
     */
    private static void deal(String name, int x, String blocks, Item item, int button) {
        if (!Demo.wanted(name)) return;
        BlockPos at = Demo.storage(x, blocks, new Object[0]);
        boolean two = blocks.contains("type=right");
        Demo.cmd("gamemode " + (button == 2 ? "creative" : "survival") + " @p");
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString();
        Demo.cmd("item replace entity @p hotbar.0 with " + id + (item == Items.BOW ? "" : " 64"));
        Demo.open((x + (two ? 1 : 0.5)) + " -60 -5.5 180 40", at);
        Demo.wait(25);
        List<double[]> way = new ArrayList<>();
        plan(() -> {
            ChestViewScreen screen = screen();
            ChestView view = screen.view();
            int slot = view.slots + 27;
            screen.clicked(screen.getMenu().getSlot(slot), slot, 0, ClickType.PICKUP);
            double[] last = null;
            int rows = two ? 4 : 3;
            for (int r = 0; r < rows; r++) { // there and back, over the whole floor
                for (int side = 0; side < 2; side++) {
                    boolean far = side == 0 == (r % 2 == 1);
                    Vec3 end = view.at(view.blocks[far ? view.blocks.length - 1 : 0], far ? 0.33 : -0.33, -0.3 + 0.6 * r / (rows - 1), view.floor);
                    double[] to = view.toGui(end, screen.width, screen.height);
                    if (last != null) for (double way0 = Math.hypot(to[0] - last[0], to[1] - last[1]), s = 3; s < way0; s += 3)
                        way.add(new double[]{last[0] + (to[0] - last[0]) * s / way0, last[1] + (to[1] - last[1]) * s / way0});
                    way.add(to);
                    last = to;
                }
            }
            Demo.pointAtGui(way.get(0)[0], way.get(0)[1]);
        });
        Demo.wait(10);
        plan(() -> screen().mouseClicked(way.get(0)[0], way.get(0)[1], button));
        int[] n = {0};
        Demo.until(() -> {
            for (int i = 0; i < 2 && n[0] < way.size(); i++, n[0]++) {
                double[] p = way.get(n[0]);
                Demo.pointAtGui(p[0], p[1]);
                screen().mouseDragged(p[0], p[1], button, 3, 0);
            }
            return n[0] >= way.size();
        }, 1000);
        plan(() -> {
            double[] p = way.get(way.size() - 1);
            screen().mouseReleased(p[0], p[1], button);
        });
        Demo.wait(5);
        plan(() -> {
            Minecraft mc = Minecraft.getInstance(); // what is left in the hand, back
            if (!screen().getMenu().getCarried().isEmpty()) screen().clicked(screen().getMenu().getSlot(screen().view().slots + 27), screen().view().slots + 27, 0, ClickType.PICKUP);
            Demo.pointAtGui(4, 4);
        });
        Demo.wait(30);
        Demo.rest();
        Demo.shot(name);
        plan(() -> {
            ChestView view = screen().view();
            int filled = 0;
            for (int i = 0; i < view.slots; i++) if (!screen().getMenu().getSlot(i).getItem().isEmpty()) filled++;
            Demo.check(filled >= (two ? 14 : 9), name + ": dealt to " + filled + " slots"); // (a redstone block takes a third of a block)
            inside(view, filled, name);
        });
        Demo.closeChest();
        Demo.cmd("gamemode creative @p");
        Demo.cmd("clear @p");
    }

    // ---- a shulker box taken elsewhere

    /** Broken by the player, picked up and put down at another place, its items lie in it as they did; each of two that hold the same keeps its own way. */
    private static void boxMoved(String name, int x) {
        if (!Demo.wanted(name)) return;
        BlockPos a = Demo.storage(x, "pink_shulker_box[facing=up]", SOME), b = a.east(3);
        Demo.cmd("fill " + (x + 2) + " -60 -10 " + (x + 6) + " -57 -5 air");
        Demo.cmd("clear @p");
        Demo.cmd("kill @e[type=item]");
        Vec3[][] lay = {null};
        boxOpened(name + "_first", a, null, lay, true);
        boxTaken(a, b);
        boxOpened(name + "_there", b, lay, lay, true); // it is laid out anew there
        boxTaken(b, a);
        boxOpened(name + "_back", a, lay, lay, false);
        // opened from the east, where it has come to: as it was seen from the south
        boxTaken(a, b);
        turned(lay, true);
        east = true;
        boxOpened(name + "_turned", b, lay, lay, false);
        east = false;
        // put down at the very place it was broken at: as it was seen last there too; and then it stands, and its items lie as they lie, from whichever side it is opened
        boxTaken(b, b);
        turned(lay, false);
        boxOpened(name + "_same_place", b, lay, lay, false);
        east = true;
        boxOpened(name + "_stands", b, lay, lay, false);
        east = false;
        boxTaken(b, a);
        turned(lay, false);
        boxOpened(name + "_turned_back", a, lay, lay, false);
        // another with the same in it, beside it: it is not this one's way it goes by, nor this one by the other's
        String same = "setblock " + b.getX() + " -60 -8 pink_shulker_box[facing=up]" + Demo.items(0, 1, SOME);
        Demo.cmd(same);
        Vec3[][] twin = {null};
        boxOpened(name + "_twin", b, null, twin, true);
        boxOpened(name + "_still", a, lay, lay, false);
        boxOpened(name + "_twin_still", b, twin, twin, false);
        // this one gone for good, the other put down in its place: that goes by its own way
        Demo.cmd("setblock " + a.getX() + " -60 -8 air");
        boxTaken(b, a);
        boxOpened(name + "_twin_in_its_place", a, twin, twin, false);
    }

    /** What lay so seen from the south, lying so seen from the east ({@code east}), or the other way about. */
    private static void turned(Vec3[][] lay, boolean east) {
        Demo.plan.add(() -> lay[0] = java.util.Arrays.stream(lay[0]).map(p -> p == null ? null : east ? new Vec3(p.z, p.y, 1 - p.x) : new Vec3(1 - p.z, p.y, p.x)).toArray(Vec3[]::new));
    }

    /** Opens the box: its items as they lay from its block's corner ({@code was}; null: not known); {@code anew}: then laid out otherwise. What they lie like goes to {@code now}. */
    private static void boxOpened(String name, BlockPos box, Vec3[][] was, Vec3[][] now, boolean anew) {
        Demo.open(east ? (box.getX() + 3) + " -60 -7.5 90 40" : (box.getX() + 0.5) + " -60 -5.5 180 40", box);
        Demo.wait(30);
        Demo.sleep();
        Demo.shot(name);
        Vec3 corner = Vec3.atLowerCornerOf(box);
        plan(() -> {
            ChestView view = screen().view();
            inside(view, 13, name);
            if (was == null) return;
            Vec3[] there = new Vec3[was[0].length];
            for (int i = 0; i < there.length; i++) if (was[0][i] != null) there[i] = was[0][i].add(corner);
            asTheyLay(view, there, name, 0);
        });
        if (anew) plan(() -> tossed(5));
        Demo.wait(30);
        Demo.sleep();
        plan(() -> {
            now[0] = Demo.places(screen().view());
            for (int i = 0; i < now[0].length; i++) if (now[0][i] != null) now[0][i] = now[0][i].subtract(corner);
        });
        Demo.closeChest();
    }

    /** The items come down in a heap, each where the one {@code by} places on lay. */
    private static void tossed(int by) {
        Pile pile = screen().view().pile;
        List<Vec3> places = new ArrayList<>();
        for (Pile.Body b : pile.bodies) if (b != null) places.add(b.pos);
        java.util.Collections.rotate(places, by);
        for (Pile.Body b : pile.bodies) if (b != null) b.moveTo(places.remove(0).add(0, 0.25, 0));
        pile.world.wakeAll();
    }

    /** A heap shut in and opened again, and that ten times with a heap of its own: nothing in it has moved. */
    private static void heaps(String name, int x, String block) {
        if (!Demo.wanted(name)) return;
        BlockPos at = Demo.storage(x, block, SOME);
        Vec3[][] lay = {null};
        for (int k = 0; k <= 10; k++) {
            int n = k;
            Demo.open((x + 0.5) + " -60 -5.5 180 40", at);
            Demo.wait(8);
            plan(() -> awake(name + "_" + n + " opened"));
            Demo.wait(4);
            Demo.sleep();
            plan(() -> {
                if (lay[0] != null) asTheyLay(screen().view(), lay[0], name + "_" + n, 0);
                tossed(1 + n % 6);
            });
            Demo.wait(10);
            Demo.sleep();
            plan(() -> {
                lay[0] = Demo.places(screen().view());
                Demo.check(past(screen().view()) < 0.03, name + "_" + n + ": tossed, " + Math.round(past(screen().view()) * 1000) + " mm past a wall at most");
                awake(name + "_" + n + " before it is shut");
            });
            Demo.closeChest();
        }
    }

    /** Put down on a heap as high as the walls, beside one of them: it comes to lie in the chest, not half over the wall. */
    private static void rim(String name, int x, String block) {
        if (!Demo.wanted(name)) return;
        Object[] heap = new Object[54];
        for (int i = 0; i < 54; i += 2) {
            heap[i] = i < 52 ? Items.COBBLESTONE : Items.IRON_SWORD;
            heap[i + 1] = i < 52 ? 64 : 1;
        }
        BlockPos at = Demo.storage(x, block, heap);
        Demo.open((x + 0.5) + " -60 -5.5 180 40", at);
        Demo.wait(40);
        Demo.sleep();
        Demo.shot(name);
        double wall = 0.5 - 1 / 16.0 - 0.02;
        double[][] points = {{0, -wall}, {wall, 0}, {-wall, 0.1}, {0.1, wall}, {0.25, -wall}, {-wall, -0.25}, {wall, 0.25}, {-0.3, wall}};
        for (int k = 0; k < points.length; k++) {
            double[] p = points[k];
            int n = k;
            double[] gui = new double[2];
            Runnable aim = () -> {
                ChestView view = screen().view();
                for (double in = 1; in > 0; in -= 0.05) { // as near the wall as the mouse is in the chest yet
                    double[] g = view.toGui(view.at(at, p[0] * in, p[1] * in, view.interior().maxY - at.getY() + 0.03), screen().width, screen().height);
                    gui[0] = g[0];
                    gui[1] = g[1];
                    ChestView.Kind kind = view.target(g[0], g[1], screen().width, screen().height, true).kind();
                    if (kind == ChestView.Kind.ONTO || kind == ChestView.Kind.FLOOR) break;
                }
                Demo.pointAtGui(gui[0], gui[1]);
            };
            plan(() -> Demo.take(screen(), Items.IRON_SWORD));
            Demo.wait(10);
            plan(aim);
            Demo.wait(15);
            Demo.shot(name + "_" + n + "_held");
            plan(() -> {
                aim.run(); // the heap gives way under the hand
                Chest3D.LOGGER.info("[demo] {}_{}: a click on {}, {} mm past a wall", name, n, screen().view().target(gui[0], gui[1], screen().width, screen().height, true).kind(),
                        Math.round(past(screen().view(), screen().view().pile.held) * 1000));
                screen().mouseClicked(gui[0], gui[1], 0);
                screen().mouseReleased(gui[0], gui[1], 0);
            });
            Demo.wait(20);
            Demo.sleep();
            Demo.shot(name + "_" + n);
            plan(() -> {
                Demo.check(screen().getMenu().getCarried().isEmpty(), name + "_" + n + ": put down");
                inside(screen().view(), 27, name + "_" + n);
            });
        }
        Demo.closeChest();
    }

    /** Swords stood against the walls, as a player had left them: opened again and again they stay as they are. */
    private static void swords(String name, int x) {
        if (!Demo.wanted(name)) return;
        double[][] poses = {{0.8671, 0.2839, 0.2418, 0.4815, -0.4423, 0.3088, 0.6907}, {0.8494, 0.2755, 0.3587, 0.3261, -0.5912, 0.3873, 0.6278},
                {0.4709, 0.2721, 0.1516, 0.4856, -0.2228, 0.0561, 0.8435}, {0.4664, 0.2720, 0.1693, 0.4624, -0.0420, 0.1534, 0.8723}};
        BlockPos box = Demo.storage(x, "pink_shulker_box[facing=up]", new Object[]{Items.DIAMOND_SWORD, 1, Items.DIAMOND_SWORD, 1, Items.DIAMOND_SWORD, 1, Items.DIAMOND_SWORD, 1});
        Vec3[][] lay = {null};
        for (int k = 0; k < 4; k++) {
            int n = k;
            Demo.open((x + 0.5) + " -60 -5.5 180 40", box);
            Demo.wait(12);
            Demo.sleep();
            plan(() -> {
                Pile pile = screen().view().pile;
                if (lay[0] != null) asTheyLay(screen().view(), lay[0], name + "_" + n, 0);
                else for (int i = 0; i < poses.length; i++) {
                    double[] p = poses[i];
                    pile.bodies[i].rigid.rot.set(p[3], p[4], p[5], p[6]).normalize();
                    pile.bodies[i].moveTo(Vec3.atLowerCornerOf(box).add(p[0], p[1], p[2]));
                    pile.world.wakeAll();
                }
            });
            Demo.wait(10);
            Demo.sleep();
            Demo.shot(name + "_" + n);
            plan(() -> {
                lay[0] = Demo.places(screen().view());
                Demo.check(past(screen().view()) < 0.03, name + "_" + n + ": " + Math.round(past(screen().view()) * 1000) + " mm past a wall at most");
            });
            Demo.closeChest();
        }
    }

    /** Into the log: what of it is not at rest. */
    private static void awake(String when) {
        ChestView view = screen() == null ? null : screen().view();
        StringBuilder s = new StringBuilder();
        for (int i = 0; view != null && i < view.slots; i++) if (view.pile.bodies[i] != null && !view.pile.bodies[i].rigid.asleep) s.append(' ').append(i).append(':').append(view.pile.bodies[i].item);
        Chest3D.LOGGER.info("[demo] {}: as it was left {}, awake{}", when, view == null ? "-" : view.pile.asLeft, s);
    }

    /** The boxes are opened from the east, not from the south. */
    private static boolean east;

    /** As a player does it: broken, picked up, put down. */
    private static void boxTaken(BlockPos from, BlockPos to) {
        Minecraft mc = Minecraft.getInstance();
        Demo.cmd("gamemode survival @p");
        Demo.cmd("tp @p " + (from.getX() + 0.5) + " -60 -6.5 180 40");
        Demo.wait(5);
        Demo.cmd("setblock " + from.getX() + " " + from.getY() + " " + from.getZ() + " air destroy"); // with its contents, as broken by hand
        Demo.cmd("tp @e[type=item] @p");
        Demo.wait(30);
        Demo.cmd("gamemode creative @p");
        Demo.cmd("tp @p " + (to.getX() + 0.5) + " -60 -5.5 180 40");
        Demo.wait(10);
        plan(() -> {
            int slot = -1;
            for (int i = 0; i < 9; i++) if (net.minecraft.world.level.block.Block.byItem(mc.player.getInventory().getItem(i).getItem()) instanceof net.minecraft.world.level.block.ShulkerBoxBlock) slot = i;
            Demo.check(slot == 0, "box_moved: the box broken is in the player's hand (slot " + slot + ")");
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(to.below()).add(0, 0.5, 0), Direction.UP, to.below(), false));
        });
        Demo.wait(10);
        Demo.cmd("clear @p");
    }

    // ---- what is in it heard of late

    /** The screen opens, and the server's word of what is in the storage comes a frame after it: the items lie still there, as they were left, and none falls over. */
    private static void late(String name, int x, String block) {
        if (!Demo.wanted(name)) return;
        BlockPos at = Demo.storage(x, block, SOME);
        for (int k = 0; k < 2; k++) {
            Demo.open((x + 0.5) + " -60 -5.5 180 40", at);
            Demo.wait(30);
            Demo.sleep();
            if (k == 0) Demo.closeChest();
        }
        plan(() -> {
            Minecraft mc = Minecraft.getInstance();
            ChestViewScreen open = screen();
            List<ItemStack> items = new ArrayList<>();
            open.getMenu().slots.forEach(s -> items.add(s.getItem().copy()));
            Vec3[] was = Demo.places(open.view());
            open.getMenu().initializeContents(0, java.util.Collections.nCopies(items.size(), ItemStack.EMPTY), ItemStack.EMPTY); // as it is before that word
            ChestView view = ChestView.create(mc.level, at, open.getMenu(), mc.player.getEyePosition());
            ChestViewScreen screen = new ChestViewScreen(open.getMenu(), mc.player.getInventory(), open.getTitle(), view, null);
            view.pile.asked = view.pile.answered = true;
            view.pile.sync(view, screen);
            open.getMenu().initializeContents(1, items, ItemStack.EMPTY);
            view.pile.sync(view, screen);
            int still = 0;
            for (Pile.Body b : view.pile.bodies) if (b != null && b.rigid.asleep) still++;
            Demo.check(still == 13, name + ": " + still + " of 13 items lie still");
            asTheyLay(view, was, name, 0);
        });
        Demo.closeChest();
    }

    // ---- the mouse over a shulker box

    /** Where the mouse is over its walls, the teeth on them and the lid held up over it: where the hand goes, and what is in it. */
    private static void boxMouse(int x) {
        String name = "box_mouse";
        if (!Demo.wanted(name)) return;
        BlockPos box = Demo.storage(x, "pink_shulker_box[facing=up]", new Object[]{Items.DIAMOND, 12, Items.IRON_SWORD, 1, Items.APPLE, 5});
        Demo.open((x + 0.5) + " -60 -5.5 180 40", box);
        Demo.wait(30);
        for (boolean carrying : new boolean[]{false, true}) {
            String at = name + (carrying ? "_carrying" : "");
            if (carrying) plan(() -> Demo.take(screen(), Items.IRON_SWORD));
            plan(() -> map(at, carrying));
            // the inside of each wall, low and up at its tooth, and the tooth's top
            double wall = 0.5 - 1 / 16.0;
            double[][] points = {{0, -wall, 5}, {0, -wall, 7.5}, {0.2, -wall, 7.8}, {-0.1, -0.47, 8}, {wall, 0, 3}, {wall, 0, 6}, {wall, 0.1, 7.5}, {0.47, 0, 8}, {-wall, 0, 6}, {-0.47, 0.05, 8},
                    {0.35, -wall, 3.5}, {0.35, -0.47, 4}, {-0.47, -0.35, 4}, {wall, -0.35, 3.5}};
            for (int k = 0; k < points.length; k++) {
                double[] p = points[k];
                int n = k;
                plan(() -> point(screen().view().at(box, p[0], p[1], p[2] / 16)));
                Demo.wait(10);
                if (k < 4 || k == 6) Demo.shot(at + "_" + n);
                plan(() -> {
                    ChestView view = screen().view();
                    double[] gui = view.toGui(view.at(box, p[0], p[1], p[2] / 16), screen().width, screen().height);
                    ChestView.Kind kind = view.target(gui[0], gui[1], screen().width, screen().height, carrying).kind();
                    Vec3 hand = view.reaching(), held = view.carriedPos;
                    boolean in = kind == ChestView.Kind.FLOOR || kind == ChestView.Kind.BODY || kind == ChestView.Kind.ONTO;
                    AABB room = view.interior().inflate(0.02).expandTowards(0, 0.3, 0);
                    Demo.check(in && hand != null && room.contains(hand) && (!carrying || held != null && room.contains(held)), at + ": the mouse at the wall, " + where(p) + ": " + kind
                            + ", the hand " + (hand == null ? "nowhere" : room.contains(hand) ? "in the box" : "at " + off(view, hand)) + (carrying ? ", the item " + (held == null ? "nowhere" : room.contains(held) ? "in the box" : "at " + off(view, held)) : ""));
                });
            }
            if (carrying) for (double[] p : new double[][]{{0.1, -0.47, 8}, {-0.15, wall + 1 / 16.0, 7}, {0.47, 0, 8}, {-0.1, -wall, 7}}) { // put down by a click there, it is in the box
                plan(() -> point(screen().view().at(box, p[0], p[1], p[2] / 16)));
                Demo.wait(10);
                plan(() -> {
                    double[] gui = screen().view().toGui(screen().view().at(box, p[0], p[1], p[2] / 16), screen().width, screen().height);
                    screen().mouseClicked(gui[0], gui[1], 0);
                    screen().mouseReleased(gui[0], gui[1], 0);
                });
                Demo.wait(30);
                plan(() -> {
                    Demo.check(screen().getMenu().getCarried().isEmpty(), at + ": a click at the wall, " + where(p) + ", puts it down");
                    inside(screen().view(), 3, at + ": put down there");
                    Demo.take(screen(), Items.IRON_SWORD);
                });
                Demo.wait(5);
            }
            // from the lid down to the ground before it, straight
            for (int k = 0; k < 16; k++) {
                int n = k;
                double[] gui = new double[2];
                plan(() -> {
                    double[] top = screen().view().toGui(screen().view().at(box, 0, 0.5, 2.2), screen().width, screen().height), low = screen().view().toGui(screen().view().at(box, 0, 0.5, 0), screen().width, screen().height);
                    double y = Math.max(8, top[1]) + (low[1] + 20 - Math.max(8, top[1])) * n / 15;
                    Demo.pointAtGui(gui[0] = top[0], gui[1] = y);
                });
                Demo.wait(10);
                plan(() -> {
                    Chest3D.LOGGER.info("[demo] {} sweep {}: mouse {} {}, {}, hand {}, item {}", at, n, Math.round(gui[0]), Math.round(gui[1]),
                            screen().view().target(gui[0], gui[1], screen().width, screen().height, carrying).kind(), off(screen().view(), screen().view().reaching()), off(screen().view(), screen().view().carriedPos));
                });
                Demo.shot(at + "_sweep_" + n);
            }
        }
        Demo.closeChest();
    }

    private static String where(double[] p) {
        return p[0] + " right, " + Math.round(p[1] * 100) / 100.0 + " to the front, " + p[2] + " px up";
    }

    /** From the box's middle: right, to the front, up. */
    private static String off(ChestView view, Vec3 p) {
        if (p == null) return "-";
        Vec3 r = p.subtract(view.at(view.blocks[0], 0, 0, 0)), right = view.at(view.blocks[0], 1, 0, 0).subtract(view.at(view.blocks[0], 0, 0, 0)), front = view.at(view.blocks[0], 0, 1, 0).subtract(view.at(view.blocks[0], 0, 0, 0));
        return String.format(java.util.Locale.ROOT, "(%.2f %.2f %.2f)", r.dot(right), r.dot(front), r.y);
    }

    private static void point(Vec3 p) {
        double[] at = screen().view().toGui(p, screen().width, screen().height);
        Demo.pointAtGui(at[0], at[1]);
    }

    /** What the mouse finds all over the screen, a letter for every few pixels, into the log. */
    private static void map(String name, boolean carrying) {
        ChestViewScreen screen = screen();
        StringBuilder all = new StringBuilder();
        for (int y = 2; y < screen.height - ChestViewScreen.PANEL_SHUT; y += 5) {
            all.append('\n');
            for (int x = screen.width / 5; x < screen.width * 4 / 5; x += 3)
                all.append(switch (screen.view().target(x, y, screen.width, screen.height, carrying).kind()) {
                    case BODY -> 'B';
                    case ONTO -> 'o';
                    case FLOOR -> '.';
                    case CHEST -> '#';
                    case WORLD -> ' ';
                    case NONE -> '-';
                });
        }
        Chest3D.LOGGER.info("[demo] map {}:{}", name, all);
    }

    private static void plan(Runnable r) {
        Demo.plan.add(() -> {
            if (screen() == null && Minecraft.getInstance().player.containerMenu != Minecraft.getInstance().player.inventoryMenu) Demo.check(false, "no 3D view");
            else r.run();
        });
    }
}
