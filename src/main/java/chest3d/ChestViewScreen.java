package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The chest menu shown in the world: the chest's items lie in the chest, the player's inventory is a drawer at the
 * bottom (the hotbar, the rest sliding up when the mouse comes near).
 * All clicking (pick up, split, drag over slots, shift, number keys, throwing out) is the vanilla screen's, which runs
 * unseen far off screen: it gets the mouse moved onto the hidden slot that is under the real mouse (see {@link #remap}).
 * One click differs: an item put on top of another kind goes into a slot of its own and lies there, not swapped.
 * With physics a quick swing while carrying throws the item instead ({@link ChestView#throwCarried}).
 */
final class ChestViewScreen extends VanillaScreen {
    private static final int HIDDEN = -10000, OFF_GUI = -20000;
    private static final int SLOT = 18, PAD = 5, GAP = 4, MARGIN = 4;
    static final int PANEL_W = 9 * SLOT + 2 * PAD, PANEL_SHUT = SLOT + 2 * PAD;
    private static final int PANEL_OPEN = 4 * SLOT + GAP + 2 * PAD;
    /** Dragging a stack over the floor deals it out to one more slot every so far (blocks). */
    private static final double SPREAD_STEP = 0.08;

    private final ChestView view;
    /** The game's own screen of the menu, which this one came up in place of: {@link Chest3D#PLAIN}. */
    private final Screen plain;
    private final int chestSlots;
    /** 0: the hotbar only, 1: the whole inventory. */
    private float drawer;
    private long lastFrame = Util.getMillis();
    private boolean pickedThisPress;
    /** Where on the floor the drag in progress last took a slot in. */
    private Vec3 lastSpread;
    /** The last click that took an item out of the chest: its slot, when, where on the screen. For the double click. */
    private int pickedSlot;
    private long pickedAt;
    private double pickedX, pickedY;
    /** This press is the second click of a double click. */
    private boolean again;
    /**
     * The turn key is held: the mouse turns the carried item, which stays where the mouse was then ({@link #turnX},
     * {@link #turnY}: the mouse for everything else meanwhile). {@link #lastX}, {@link #lastY}: where the mouse is.
     * {@link #grabbed}: the mouse is hidden and the game's meanwhile, {@link #turnedBy}: how far it has gone.
     * {@link #settleUntil}: the key is let go and the mouse sent back, but the game has not heard of it there yet.
     */
    private boolean turning, grabbed, skipMove;
    private double turnX, turnY, lastX, lastY, turnedBy;
    private long settleUntil;
    private static final long SETTLE_MS = 200;
    private static final double SETTLE_NEAR = 12, TAP = 3;
    /** How long the keys have been shown in this game, of so long (seconds). */
    static float hinted;
    static final float HINTS_FOR = 30;
    /** For the demo: how many of the drawer's slots the last frame drew with a dragged stack's share. */
    int previewed;

    /** {@code menu}: the storage's slots first, then the player's 27 and the hotbar's 9, as the vanilla chest and shulker box menus are. */
    ChestViewScreen(AbstractContainerMenu menu, Inventory inventory, Component title, ChestView view, Screen plain) {
        super(menu, inventory, title, 114 + (menu.slots.size() - 36) / 9 * 18); // the vanilla box, for its "clicked outside" test
        this.view = view;
        this.plain = plain;
        this.chestSlots = menu.slots.size() - 36;
    }

    @Override
    protected void init() {
        super.init();
        leftPos = HIDDEN;
        topPos = HIDDEN;
    }

    // ---- the drawer

    private int panelX() {
        return (width - PANEL_W) / 2;
    }

    private int panelBottom() {
        return height - MARGIN;
    }

    private int panelTop() {
        return panelBottom() - Math.round(Mth.lerp(drawer, PANEL_SHUT, PANEL_OPEN));
    }

    /** Top left of a player inventory slot's box in the drawer (menu index past the chest's). */
    int[] slotBox(int index) {
        int k = index - chestSlots, hotbarY = panelBottom() - PAD - SLOT;
        return new int[]{panelX() + PAD + k % 9 * SLOT, k < 27 ? hotbarY - GAP - (3 - k / 9) * SLOT : hotbarY};
    }

    private boolean overPanel(double mouseX, double mouseY) {
        return mouseX >= panelX() && mouseX < panelX() + PANEL_W && mouseY >= panelTop() && mouseY < panelBottom();
    }

    // ---- the mouse, for the vanilla screen

    private double[] hidden(int index) {
        Slot s = menu.getSlot(index);
        return new double[]{leftPos + s.x + 8, topPos + s.y + 8};
    }

    private double[] remap(double mouseX, double mouseY) {
        for (int i = chestSlots; i < menu.slots.size(); i++) {
            int[] b = slotBox(i);
            if (b[1] >= panelTop() && mouseX >= b[0] && mouseX < b[0] + SLOT && mouseY >= b[1] && mouseY < b[1] + SLOT) return hidden(i);
        }
        double[] inside = {leftPos + 1, topPos + 1}; // on the vanilla GUI but on no slot: nothing happens
        if (overPanel(mouseX, mouseY)) return inside;
        ChestView.Target t = view.target(mouseX, mouseY, width, height, !menu.getCarried().isEmpty());
        return switch (t.kind()) {
            case BODY -> hidden(t.slot());
            case ONTO, FLOOR -> t.slot() >= 0 ? hidden(t.slot()) : inside;
            case CHEST, NONE -> inside;
            case WORLD -> new double[]{OFF_GUI, OFF_GUI}; // off the vanilla GUI: a click throws the carried item out
        };
    }

    /**
     * What a slot shows: its stack, or while a stack is dragged over slots with the button held, what the slot would
     * get (as the vanilla screen previews it; here a single slot too, the item lies down at once).
     */
    ItemStack shown(Slot slot) {
        ItemStack carried = menu.getCarried();
        if (!dealtTo(slot) || carried.isEmpty()) return slot.getItem();
        int max = Math.min(carried.getMaxStackSize(), slot.getMaxStackSize(carried));
        int dealt = share(carried);
        return carried.copyWithCount(Math.min(dealt + slot.getItem().getCount(), max));
    }

    /** The carried stack as it shows: less what a drag in progress has dealt out. */
    ItemStack shownCarried() {
        ItemStack carried = menu.getCarried();
        return dealing() > 0 && !carried.isEmpty() ? carried.copyWithCount(remainder()) : carried;
    }

    /** How many of the chest's slots are taken, as shown: with what a drag in progress has dealt out. */
    int used() {
        int used = 0;
        for (int i = 0; i < chestSlots; i++) if (!shown(menu.getSlot(i)).isEmpty()) used++;
        return used;
    }

    private static boolean takes(ChestView.Target t) {
        return (t.kind() == ChestView.Kind.FLOOR || t.kind() == ChestView.Kind.ONTO) && t.slot() >= 0;
    }

    /** A click on the floor or on top of an item puts the carried one into the nearest empty slot: it is to appear where it was put. */
    private void noteDrop(double mouseX, double mouseY) {
        if (overPanel(mouseX, mouseY) || menu.getCarried().isEmpty()) return;
        ChestView.Target t = view.target(mouseX, mouseY, width, height, true);
        if (takes(t)) view.expectDrop(t.slot(), null);
    }

    // ---- turning the carried item

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Ctrl+F: what is typed then is looked for, till Esc (Enter: the typing ends, what is found stays shown). The keys by
        // the game's names: their numbers are others in Minecraft 26.
        if (searching) {
            switch (keyCode) {
                case InputConstants.KEY_ESCAPE -> {
                    searching = false;
                    view.search = "";
                }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> searching = false;
                case InputConstants.KEY_BACKSPACE -> {
                    if (!view.search.isEmpty()) view.search = view.search.substring(0, view.search.length() - 1);
                }
                default -> {}
            }
            return true; // the rest are letters: no key's own deed
        }
        if (Chest3D.pressed(Chest3D.SEARCH, keyCode, scanCode, modifiers)) {
            searching = true;
            ownLetter = (modifiers & InputConstants.MOD_CONTROL) == 0; // with Ctrl no letter comes
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE && !view.search.isEmpty()) { // what was found is let go first, then the chest
            view.search = "";
            return true;
        }
        if (Chest3D.pressed(Chest3D.SORT, keyCode, scanCode, modifiers) && !turning) {
            view.pile.sort(view);
            return true;
        }
        if (Chest3D.pressed(Chest3D.PLAIN, keyCode, scanCode, modifiers)) { // the menu stays open, with what is in the hand
            if (!Chest3D.pressedAnew()) return true;
            view.lidStays = true;
            Minecraft.getInstance().setScreen(plain);
            return true;
        }
        if (!Chest3D.pressed(Chest3D.TURN, keyCode, scanCode, modifiers)) return super.keyPressed(keyCode, scanCode, modifiers);
        if (!turning && view.carriedPos != null) {
            turning = true;
            turnedBy = 0;
            settleUntil = 0;
            turnX = lastX;
            turnY = lastY;
            // The mouse is the game's while it turns the item: hidden, and never at the screen's edge. (Not in a window
            // without the focus: the demo's, with somebody else at the machine.)
            if (grabbed = minecraft.isWindowActive()) {
                Mc.hideMouse();
                skipMove = true; // the hidden mouse is counted from where it is first heard of
            }
        }
        return true;
    }

    /** Whether what is typed is looked for (Ctrl+F). */
    private boolean searching;
    /** Till the next frame: the letter of the key that began the search comes after it (without Ctrl), not typed for it. */
    private boolean ownLetter;

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (!searching) return super.charTyped(c, modifiers);
        if (ownLetter) ownLetter = false;
        else if (c >= ' ' && c != 127 && view.search.length() < 40) view.search += c;
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!turning || !Mc.matches(Chest3D.TURN, keyCode, scanCode)) return super.keyReleased(keyCode, scanCode, modifiers);
        endTurn();
        return true;
    }

    /** The turn key is let go (or the screen closed with it held, or its release went to another window). */
    private void endTurn() {
        turning = false;
        if (turnedBy < TAP && !menu.getCarried().isEmpty()) view.straightenHeld(); // a tap of the key
        view.steady();
        lastX = turnX;
        lastY = turnY;
        if (!grabbed) return;
        grabbed = skipMove = false;
        // The mouse back to where the item is held. Until the game hears of it there, it counts as being there: where
        // the hidden mouse went is nowhere for the item to jump to (the inventory, say), and no swing that throws it.
        Window window = minecraft.getWindow();
        Mc.showMouse(turnX * window.getScreenWidth() / width, turnY * window.getScreenHeight() / height);
        settleUntil = Util.getMillis() + SETTLE_MS;
    }

    /** The mouse is not where it counts as being: the turn key is held, or was a moment ago. */
    private boolean frozen() {
        return turning || Util.getMillis() < settleUntil;
    }

    /** The mouse is hidden, and all its ways are the carried item's turns. */
    boolean hasMouse() {
        return turning && grabbed;
    }

    /** For a game that tells of the hidden mouse only how far it went (GUI pixels). */
    void mouseMovedBy(double x, double y) {
        skipMove = false;
        mouseMoved(lastX + x, lastY + y);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (turning) {
            if (!skipMove) {
                turnedBy += Math.abs(mouseX - lastX) + Math.abs(mouseY - lastY);
                view.turnHeld(mouseX - lastX, mouseY - lastY, 0);
            }
            skipMove = false;
        } else if (settleUntil != 0) {
            // heard of where the item is held (or not in time): from here on the mouse is the mouse again
            if (Math.hypot(mouseX - turnX, mouseY - turnY) < SETTLE_NEAR || Util.getMillis() >= settleUntil) settleUntil = 0;
            else return;
        }
        lastX = mouseX;
        lastY = mouseY;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (view.pile.flying != null) return true; // a thrown item is still in the air
        if (frozen()) {
            mouseX = turnX;
            mouseY = turnY;
        }
        boolean empty = menu.getCarried().isEmpty();
        long now = Util.getMillis();
        // The second click of a double click finds the item in the hand and the floor under the mouse. The vanilla
        // screen gathers all of the kind only if it gets the slot of the first click again: the one the item came from.
        again = !empty && button == 0 && now - pickedAt < 250 && Math.hypot(mouseX - pickedX, mouseY - pickedY) < 4;
        if (!again) {
            if (!empty && !overPanel(mouseX, mouseY) && view.handFast()) {
                view.throwCarried();
                return true;
            }
            noteDrop(mouseX, mouseY);
        }
        lastSpread = null;
        ChestView.Target t = empty && button == 0 && !overPanel(mouseX, mouseY) ? view.target(mouseX, mouseY, width, height, false) : ChestView.Target.NONE;
        double[] p = again ? hidden(pickedSlot) : remap(mouseX, mouseY);
        boolean handled = super.mouseClicked(p[0], p[1], button);
        pickedThisPress = empty && !menu.getCarried().isEmpty();
        pickedAt = 0;
        if (pickedThisPress && t.kind() == ChestView.Kind.BODY) {
            pickedSlot = t.slot();
            pickedAt = now;
            pickedX = mouseX;
            pickedY = mouseY;
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (turning) {
            view.turnHeld(0, 0, scrollY);
            return true;
        }
        if (!overPanel(mouseX, mouseY) && view.pile.flying == null && view.raise(scrollY)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (view.pile.flying != null) return true;
        if (frozen()) {
            mouseX = turnX;
            mouseY = turnY;
        }
        if (again) {
            again = false;
            double[] p = hidden(pickedSlot);
            return super.mouseReleased(p[0], p[1], button);
        }
        // picked up, swung, let go: thrown
        if (pickedThisPress && !menu.getCarried().isEmpty() && !overPanel(mouseX, mouseY) && view.handFast()) {
            pickedThisPress = false;
            view.throwCarried();
            return true;
        }
        pickedThisPress = false;
        noteDrop(mouseX, mouseY);
        double[] p = remap(mouseX, mouseY);
        return super.mouseReleased(p[0], p[1], button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (view.pile.flying != null || again || frozen()) return true; // a double click deals nothing out
        double[] p = remap(mouseX, mouseY);
        ChestView.Target t = overPanel(mouseX, mouseY) || menu.getCarried().isEmpty() ? ChestView.Target.NONE
                : view.target(mouseX, mouseY, width, height, true);
        boolean floor = takes(t);
        // The floor gives the nearest empty slot, and the item put down may be pushed from under the mouse at once:
        // without a step every mouse event would take one more slot in.
        if (floor && lastSpread != null && t.point().distanceTo(lastSpread) < SPREAD_STEP) p = new double[]{leftPos + 1, topPos + 1};
        // The first slot of a drag takes the item as it is held, where it is held: a click with a shake of the mouse is a
        // drag over one slot, and the item put down so lay flat under the mouse all at once.
        else if (floor) view.expectDrop(t.slot(), taken() == 0 && view.pile.held != null && !view.pile.parked ? null : t.point().add(0, 0.06, 0));
        int before = taken();
        boolean handled = super.mouseDragged(p[0], p[1], button, dragX, dragY);
        if (floor && taken() > before) lastSpread = t.point();
        return handled;
    }

    /** Every click goes through here: the pile shows what a click moved without the hand, see {@link Pile#moved}. */
    @Override
    protected void clicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type) {
        ItemStack[] before = new ItemStack[chestSlots];
        for (int i = 0; i < chestSlots; i++) before[i] = menu.getSlot(i).getItem().copy();
        super.clicked(slot, slotId, mouseButton, type);
        view.pile.moved(view, type, before);
    }

    /** For the view: a thrown item landed, into this slot. */
    void place(int slot) {
        clicked(menu.getSlot(slot), slot, 0, ClickType.PICKUP);
    }

    /** For the view: a thrown item left the chest, into the world. */
    void throwOut() {
        clicked(null, -999, 0, ClickType.PICKUP);
    }

    // ---- drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ownLetter = false;
        if (turning && grabbed && Mc.released(Platform.keyOf(Chest3D.TURN))) endTurn();
        if (frozen()) {
            mouseX = (int) turnX;
            mouseY = (int) turnY;
        } else {
            lastX = mouseX;
            lastY = mouseY;
        }
        long now = Util.getMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        // opens from the strip it is now, and stays open while the mouse is on it: the chest above it stays reachable
        boolean near = mouseX >= panelX() - 6 && mouseX < panelX() + PANEL_W + 6 && mouseY >= panelTop() - 6;
        drawer += ((near ? 1 : 0) - drawer) * (1 - (float) Math.exp(-dt * 14));

        view.frame(mouseX, mouseY, width, height, overPanel(mouseX, mouseY), this);
        if (ChestView.iconShot) return;
        double[] p = remap(mouseX, mouseY);
        // The vanilla screen draws the carried stack at its mouse, which is far off screen. It is drawn in the world,
        // or below as the cursor's sprite, over the inventory panel.
        super.render(graphics, (int) p[0], (int) p[1], partialTick);
        ItemStack carried = shownCarried();
        Slot pointed = pointedSlot();
        if (pointed != null && pointed.index >= chestSlots) {
            int[] b = slotBox(pointed.index);
            graphics.fill(b[0] + 1, b[1] + 1, b[0] + SLOT - 1, b[1] + SLOT - 1, 0x50FFFFFF);
        }
        if (!carried.isEmpty() && view.carriedPos == null && view.pile.flying == null) {
            drawCarried(graphics, carried, mouseX - 8, mouseY - 8);
        }
        if (view.blend() > 0.95f && view.lid() > 0.8f) drawTooltip(graphics, mouseX, mouseY); // not of what is still under the lid
        // The title, and how many of the slots are taken: lying loose, the items do not show how much room is left.
        int alpha = (int) (view.blend() * 200) + 30, used = used();
        graphics.drawString(font, title, 10, 10, alpha << 24 | 0xFFFFFF, true);
        Component count = used < chestSlots ? Component.literal(used + " / " + chestSlots) : Component.translatable(Chest3D.MODID + ".full", used, chestSlots);
        graphics.drawString(font, count, 10, 22, alpha << 24 | (used < chestSlots ? 0xB0B0B0 : 0xFF6050), true);
        if (searching || !view.search.isEmpty()) {
            int found = 0;
            for (int i = 0; i < chestSlots; i++) if (view.found(menu.getSlot(i).getItem())) found++;
            Component line = Component.translatable(Chest3D.MODID + ".search", view.search + (searching && Util.getMillis() / 500 % 2 == 0 ? "_" : " "));
            graphics.drawString(font, line, 10, 34, alpha << 24 | 0xFFE080, true);
            if (!view.search.isEmpty()) graphics.drawString(font, Component.literal("" + found), 16 + font.width(line), 34, alpha << 24 | (found > 0 ? 0xB0B0B0 : 0xFF6050), true);
        }
        if (Chest3DConfig.HINTS.get()) drawHints(graphics, dt);
    }

    /** The keys, at the bottom left: till they have been seen for a while, see {@link Chest3DConfig#HINTS}. */
    private void drawHints(GuiGraphics graphics, float dt) {
        hinted += dt;
        if (hinted >= HINTS_FOR) {
            hinted = 0;
            Chest3DConfig.HINTS.set(false);
            Chest3DConfig.HINTS.save();
            return;
        }
        int y = height - 18, color = (int) (view.blend() * Math.min(1, HINTS_FOR - hinted) * 220) + 8 << 24 | 0xD0D0D0; // fading out at the end
        for (KeyMapping key : new KeyMapping[]{Chest3D.TURN, Chest3D.PLAIN, Chest3D.SORT, Chest3D.SEARCH}) {
            if (key.isUnbound()) continue;
            graphics.drawString(font, Component.translatable(key.getName() + ".hint", keyName(key)), 10, y, color, true);
            y -= 12;
        }
    }

    private static String keyName(KeyMapping mapping) {
        var key = Platform.keyOf(mapping);
        return latin(Platform.nameOf(mapping).getString(), key.getDisplayName().getString(), key.getName());
    }

    /**
     * A key's {@code name} (with Ctrl, as may be) with the Latin letter on it: the game names it {@code key} by the layout the
     * keyboard is in now, a Russian one's for G. Layouts of Latin letters keep theirs: not all have them at the same keys.
     * {@code id}: the game's own for the key, by the US layout.
     */
    static String latin(String name, String key, String id) {
        int at = name.lastIndexOf(key);
        if (at < 0 || key.length() != 1 || !Character.isLetter(key.charAt(0)) || Character.UnicodeScript.of(key.charAt(0)) == Character.UnicodeScript.LATIN) return name;
        String us = id.substring(id.lastIndexOf("keyboard.") + 9), on = switch (us) {
            case "left.bracket" -> "[";
            case "right.bracket" -> "]";
            case "semicolon" -> ";";
            case "apostrophe" -> "'";
            case "comma" -> ",";
            case "period" -> ".";
            case "grave.accent" -> "`";
            default -> us.length() == 1 ? us.toUpperCase(java.util.Locale.ROOT) : key;
        };
        return name.substring(0, at) + on + name.substring(at + 1);
    }

    @Override
    protected void drawPanel(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = panelX(), top = panelTop(), bottom = panelBottom();
        graphics.fill(x, top, x + PANEL_W, bottom, 0xB0101010);
        graphics.renderOutline(x, top, PANEL_W, bottom - top, 0x30FFFFFF);
        graphics.enableScissor(x, top + 1, x + PANEL_W, bottom);
        previewed = 0;
        for (int i = chestSlots; i < menu.slots.size(); i++) {
            int[] b = slotBox(i);
            graphics.fill(b[0] + 1, b[1] + 1, b[0] + SLOT - 1, b[1] + SLOT - 1, 0x22FFFFFF);
            ItemStack s = shown(menu.getSlot(i));
            if (s != menu.getSlot(i).getItem()) previewed++;
            if (!s.isEmpty()) {
                graphics.renderItem(s, b[0] + 1, b[1] + 1, i);
                graphics.renderItemDecorations(font, s, b[0] + 1, b[1] + 1);
            }
        }
        graphics.disableScissor();
    }

    @Override
    public void removed() {
        if (turning) endTurn(); // the mouse is not left hidden
        super.removed();
        view.close();
    }

    ChestView view() {
        return view;
    }
}
