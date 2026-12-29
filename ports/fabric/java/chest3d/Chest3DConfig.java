package chest3d;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;

/** Client settings (config/hollowchests-client.properties, read at the game's start): Fabric has no configuration of its own. */
public final class Chest3DConfig {
    private static final List<Value<?>> ALL = new ArrayList<>();

    /** A setting, its type as NeoForge's: {@code get} and {@code set}. */
    public static final class Value<T> {
        private final String name, comment;
        private final T normal;
        private final Function<String, T> parse;
        private T value;

        private Value(String name, String comment, T normal, Function<String, T> parse) {
            this.name = name;
            this.comment = comment;
            this.normal = value = normal;
            this.parse = parse;
            ALL.add(this);
        }

        public T get() {
            return value;
        }

        public T getDefault() {
            return normal;
        }

        /** Until the game is quit. */
        public void set(T to) {
            value = to;
        }

        /** Into the file too, the rest of it as it stands there. */
        public void save() {
            try {
                Files.writeString(file(), Files.readString(file()).replaceAll("(?m)^" + name + "=.*$", name + "=" + value));
            } catch (IOException e) {
                Chest3D.LOGGER.warn("Could not write {}", file(), e);
            }
        }

        private void read(String written) {
            try {
                value = written == null ? normal : parse.apply(written.trim());
            } catch (IllegalArgumentException e) {
                value = normal;
            }
        }
    }

    public static final Value<Boolean> ENABLED = flag("enabled", true, "Open chests in the world instead of the chest screen.");
    public static final Value<Boolean> PHYSICS = flag("physics", true, "Items lie loose in an open chest: the carried item pushes them, a quick swing throws it.\n"
            + "Off: each item lies in its slot's place.");
    public static final Value<Boolean> HAND = flag("hand", true, "Show the player's arms in an open chest. Off: items and a held light move on their own.");
    public static final Value<Boolean> STRAIGHTEN = flag("straightenTaken", false, "An item taken into the hand turns to the nearest straight pose: flat, on its side or on its end, square to the chest.\n"
            + "Off: it is held as it lay, and turned from there; a tap of the turn key straightens it.");
    public static final Value<Boolean> GLOW = flag("glow", true, "Items that give light (a torch, glowstone, a sea lantern) light up the open chest around them, as a light in the hand does.");
    public static final Value<Boolean> BARREL_LID = flag("barrelLid", true, "A barrel's lid swings open on its hinge, lifted by the hand. Off: the barrel opens without its lid, as before.");
    public static final Value<Boolean> LOOK_IN = flag("lookIn", true, "Look into storages with something on them too (experimental): under a chest, a slab or stairs the camera leans in at the front;\n"
            + "a barrel with its lid blocked opens at a side, as a cupboard. Off: their usual screen.");
    public static final Value<Boolean> DEEP_FLOOR = flag("deepFloor", true, "A storage the camera leans into has a lower floor (experimental): more room for its items. Off: its floor is where it always is.");
    public static final Value<Boolean> DEEP_EVERYWHERE = flag("deepFloorEverywhere", false, "Every chest and barrel has the lower floor, not only under a block: more room for its items, seen from a little farther.");
    public static final Value<Double> CAMERA = size("cameraDistance", 1, 0.7, 1.5, "How far the camera is from an open chest (0.7 to 1.5). 1: the whole chest just fits in the screen.\n"
            + "Nearer than that the items are larger, and the camera moves a little after the mouse to have the edges in sight.\n"
            + "Under a block it is where there is room for it.");
    public static final Value<Double> CAMERA_DOUBLE = size("cameraDistanceDouble", 0.7, 0.7, 1.5, "The same for a double chest (0.7 to 1.5). That is wide: with all of it in the screen its items are small.");
    public static final Value<Boolean> HINTS = flag("hints", true, "Show the keys of an open chest at the bottom left, for the first 30 seconds of looking into chests.\n"
            + "The mod turns this off itself then: turn it on to see them again.");
    public static final Value<Double> ITEM_SCALE = size("itemScale", 1.5, 0.5, 2.5, "The size of the items in an open chest (0.5 to 2.5).\n"
            + "Larger items find less room on the floor and pile up on each other: the chest looks fuller.\n"
            + "Without physics items keep to their slots' places, and are no larger than 1 there.");
    public static final Value<Double> TOOL_SCALE = size("toolScale", 1, 0.5, 2, "The size of tools and weapons, as a part of the item size (0.5 to 2).");
    public static final Value<Double> ARMOR_SCALE = size("armorScale", 1, 0.5, 2, "The size of armor and shields, as a part of the item size (0.5 to 2).");
    public static final Value<Double> BLOCK_SCALE = size("blockScale", 1, 0.5, 2, "The size of blocks, as a part of the item size (0.5 to 2).");
    public static final Value<Boolean> CHESTS = flag("chests", true, "Open chests and trapped chests in the world. Off: their usual screen.");
    public static final Value<Boolean> ENDER_CHESTS = flag("enderChests", true, "Open ender chests in the world. Off: their usual screen.");
    public static final Value<Boolean> BARRELS = flag("barrels", true, "Open barrels in the world. Off: their usual screen.");
    public static final Value<Boolean> SHULKER_BOXES = flag("shulkerBoxes", true, "Open shulker boxes in the world. Off: their usual screen.");
    public static final Value<Boolean> OTHER_MODS = flag("otherMods", true, "Open other mods' chests and barrels in the world. Off: their usual screen.");
    public static final Value<String> EXCLUDED = new Value<>("excluded", "Blocks that keep their usual screen, by id or by mod, comma separated: e.g. lootr, quark:oak_chest.", "", s -> s);

    private Chest3DConfig() {}

    private static Value<Boolean> flag(String name, boolean normal, String comment) {
        return new Value<>(name, comment, normal, Boolean::parseBoolean);
    }

    private static Value<Double> size(String name, double normal, double least, double most, String comment) {
        return new Value<>(name, comment, normal, s -> {
            double d = Double.parseDouble(s);
            return d >= least && d <= most ? d : normal;
        });
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve(Rummage.MODID + "-client.properties");
    }

    /** Reads the file, and writes it anew: with what it did not have yet. */
    static void load() {
        Path file = file();
        Properties written = new Properties();
        if (Files.exists(file)) {
            try (Reader in = Files.newBufferedReader(file)) {
                written.load(in);
            } catch (IOException | IllegalArgumentException e) {
                Chest3D.LOGGER.warn("Could not read {}, it is left as it is", file, e);
                return;
            }
        }
        for (Value<?> v : ALL) v.read(written.getProperty(v.name));
        try (Writer out = Files.newBufferedWriter(file)) {
            for (Value<?> v : ALL) out.write("# " + v.comment.replace("\n", "\n# ") + "\n" + v.name + "=" + v.value + "\n\n");
        } catch (IOException e) {
            Chest3D.LOGGER.warn("Could not write {}", file, e);
        }
    }
}
