package chest3d;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (config/hollowchests-client.toml; in game: Mods, Hollow Chests, Config). */
public final class Chest3DConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Open chests in the world instead of the chest screen.")
            .define("enabled", true);
    public static final ModConfigSpec.BooleanValue PHYSICS = BUILDER
            .comment("Items lie loose in an open chest: the carried item pushes them, a quick swing throws it.",
                    "Off: each item lies in its slot's place.")
            .define("physics", true);
    public static final ModConfigSpec.BooleanValue HAND = BUILDER
            .comment("Show the player's arms in an open chest. Off: items and a held light move on their own.")
            .define("hand", true);
    public static final ModConfigSpec.BooleanValue STRAIGHTEN = BUILDER
            .comment("An item taken into the hand turns to the nearest straight pose: flat, on its side or on its end, square to the chest.",
                    "Turning it with the turn key starts from there. Off: it is held as it lay (a tap of the turn key straightens it).")
            .define("straighten", true);
    public static final ModConfigSpec.DoubleValue ITEM_SCALE = BUILDER
            .comment("The size of the items in an open chest.",
                    "Larger items find less room on the floor and pile up on each other: the chest looks fuller.",
                    "Without physics items keep to their slots' places, and are no larger than 1 there.")
            .defineInRange("itemScale", 1.5, 0.5, 2.5);
    public static final ModConfigSpec.DoubleValue TOOL_SCALE = BUILDER
            .comment("The size of tools and weapons, as a part of the item size.")
            .defineInRange("toolScale", 1.0, 0.5, 2.0);
    public static final ModConfigSpec.DoubleValue ARMOR_SCALE = BUILDER
            .comment("The size of armor and shields, as a part of the item size.")
            .defineInRange("armorScale", 1.0, 0.5, 2.0);
    public static final ModConfigSpec.DoubleValue BLOCK_SCALE = BUILDER
            .comment("The size of blocks, as a part of the item size.")
            .defineInRange("blockScale", 1.0, 0.5, 2.0);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Chest3DConfig() {}
}
