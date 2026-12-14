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

    static final ForgeConfigSpec SPEC = BUILDER.build();

    private Chest3DConfig() {}
}
