package chest3d;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client settings (config/hollowchests-client.toml). */
public final class Chest3DConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Open chests in the world instead of the chest screen.")
            .define("enabled", true);
    public static final ForgeConfigSpec.BooleanValue PHYSICS = BUILDER
            .comment("Items lie loose in an open chest: the carried item pushes them, a quick swing throws it.",
                    "Off: each item lies in its slot's place.")
            .define("physics", true);
    public static final ForgeConfigSpec.BooleanValue HAND = BUILDER
            .comment("Show the player's arms in an open chest. Off: items and a held light move on their own.")
            .define("hand", true);
    public static final ForgeConfigSpec.BooleanValue STRAIGHTEN = BUILDER
            .comment("An item taken into the hand turns to the nearest straight pose: flat, on its side or on its end, square to the chest.",
                    "Off: it is held as it lay, and turned from there; a tap of the turn key straightens it.")
            .define("straightenTaken", false);
    public static final ForgeConfigSpec.BooleanValue GLOW = BUILDER
            .comment("Items that give light (a torch, glowstone, a sea lantern) light up the open chest around them, as a light in the hand does.")
            .define("glow", true);
    public static final ForgeConfigSpec.BooleanValue BARREL_LID = BUILDER
            .comment("A barrel's lid swings open on its hinge, lifted by the hand. Off: the barrel opens without its lid, as before.")
            .define("barrelLid", true);
    public static final ForgeConfigSpec.BooleanValue LOOK_IN = BUILDER
            .comment("Look into storages with something on them too (experimental): under a chest, a slab or stairs the camera leans in at the front;",
                    "a barrel with its lid blocked opens at a side, as a cupboard. Off: their usual screen.")
            .define("lookIn", true);
    public static final ForgeConfigSpec.BooleanValue DEEP_FLOOR = BUILDER
            .comment("A storage the camera leans into has a lower floor (experimental): more room for its items. Off: its floor is where it always is.")
            .define("deepFloor", true);
    public static final ForgeConfigSpec.BooleanValue DEEP_EVERYWHERE = BUILDER
            .comment("Every chest and barrel has the lower floor, not only under a block: more room for its items, seen from a little farther.")
            .define("deepFloorEverywhere", false);
    public static final ForgeConfigSpec.DoubleValue CAMERA = BUILDER
            .comment("How far the camera is from an open chest. 1: the whole chest just fits in the screen.",
                    "Nearer than that the items are larger, and the camera moves a little after the mouse to have the edges in sight.",
                    "Under a block it is where there is room for it.")
            .defineInRange("cameraDistance", 1.0, 0.7, 1.5);
    public static final ForgeConfigSpec.DoubleValue CAMERA_DOUBLE = BUILDER
            .comment("The same for a double chest. That is wide: with all of it in the screen its items are small.")
            .defineInRange("cameraDistanceDouble", 0.7, 0.7, 1.5);
    public static final ForgeConfigSpec.BooleanValue HINTS = BUILDER
            .comment("Show the keys of an open chest at the bottom left, for the first 30 seconds of looking into chests.",
                    "The mod turns this off itself then: turn it on to see them again.")
            .define("hints", true);
    public static final ForgeConfigSpec.DoubleValue ITEM_SCALE = BUILDER
            .comment("The size of the items in an open chest.",
                    "Larger items find less room on the floor and pile up on each other: the chest looks fuller.",
                    "Without physics items keep to their slots' places, and are no larger than 1 there.")
            .defineInRange("itemScale", 1.5, 0.5, 2.5);
    public static final ForgeConfigSpec.DoubleValue TOOL_SCALE = BUILDER
            .comment("The size of tools and weapons, as a part of the item size.")
            .defineInRange("toolScale", 1.0, 0.5, 2.0);
    public static final ForgeConfigSpec.DoubleValue ARMOR_SCALE = BUILDER
            .comment("The size of armor and shields, as a part of the item size.")
            .defineInRange("armorScale", 1.0, 0.5, 2.0);
    public static final ForgeConfigSpec.DoubleValue BLOCK_SCALE = BUILDER
            .comment("The size of blocks, as a part of the item size.")
            .defineInRange("blockScale", 1.0, 0.5, 2.0);

    public static final ForgeConfigSpec.BooleanValue CHESTS = BUILDER
            .comment("Open chests and trapped chests in the world. Off: their usual screen.")
            .define("chests", true);
    public static final ForgeConfigSpec.BooleanValue ENDER_CHESTS = BUILDER
            .comment("Open ender chests in the world. Off: their usual screen.")
            .define("enderChests", true);
    public static final ForgeConfigSpec.BooleanValue BARRELS = BUILDER
            .comment("Open barrels in the world. Off: their usual screen.")
            .define("barrels", true);
    public static final ForgeConfigSpec.BooleanValue SHULKER_BOXES = BUILDER
            .comment("Open shulker boxes in the world. Off: their usual screen.")
            .define("shulkerBoxes", true);
    public static final ForgeConfigSpec.BooleanValue OTHER_MODS = BUILDER
            .comment("Open other mods' chests and barrels in the world. Off: their usual screen.")
            .define("otherMods", true);
    public static final ForgeConfigSpec.ConfigValue<String> EXCLUDED = BUILDER
            .comment("Blocks that keep their usual screen, by id or by mod, comma separated: e.g. lootr, quark:oak_chest.")
            .define("excluded", "");

    static final ForgeConfigSpec SPEC = BUILDER.build();

    private Chest3DConfig() {}
}
