package chest3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.phys.Vec3;

/** What the mixins call: they are in a package of their own. For both loaders. */
public final class Hooks {
    /** The demo is to be played with nobody's mouse but its own. */
    public static final boolean DEMO = Boolean.getBoolean("chest3d.demo");

    private Hooks() {}

    public static Screen opening(Screen screen) {
        return screen == null ? null : Chest3D.opening(screen);
    }

    /** A chest is shown: no HUD, no hand, no block outline. */
    public static boolean showing() {
        return ChestView.current != null;
    }

    public static float blend() {
        return Chest3D.blend();
    }

    public static float yaw(float own, float k) {
        return Chest3D.yaw(own, k);
    }

    public static float pitch(float own, float k) {
        return Chest3D.pitch(own, k);
    }

    public static Vec3 position(Vec3 own, float k) {
        return Chest3D.position(own, k);
    }

    public static float fov(float own, float k) {
        return Chest3D.fov(own, k);
    }

    /** The mouse has gone so far (window pixels), and an open chest has it hidden to turn an item by it. */
    public static boolean turned(double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof ChestViewScreen screen) || !screen.hasMouse()) return false;
        screen.mouseMovedBy(MouseHandler.getScaledXPos(mc.getWindow(), x), MouseHandler.getScaledYPos(mc.getWindow(), y));
        return true;
    }

    /** The game's block entity renderers with this mod's in their places. */
    public static Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> renderers(Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> own, BlockEntityRendererProvider.Context context) {
        Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> all = new HashMap<>(own);
        for (BlockEntityType<?> chest : List.of(BlockEntityTypes.CHEST, BlockEntityTypes.TRAPPED_CHEST, BlockEntityTypes.ENDER_CHEST)) all.put(chest, new ChestViewRenderer<>(context));
        all.put(BlockEntityTypes.BARREL, new BarrelViewRenderer(context));
        all.put(BlockEntityTypes.SHULKER_BOX, new ShulkerViewRenderer(context));
        return Map.copyOf(all);
    }

    /** The player drawn so, if at an open chest: to be drawn leaning over it. */
    private static LivingEntity leaning(HumanoidRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        return state instanceof AvatarRenderState player && mc.level != null && mc.level.getEntity(player.id) instanceof LivingEntity entity && Onlooker.leans(entity) ? entity : null;
    }

    public static boolean leans(HumanoidRenderState state) {
        return leaning(state) != null;
    }

    public static boolean pose(HumanoidModel<?> model, HumanoidRenderState state) {
        LivingEntity entity = leaning(state);
        if (entity != null) Onlooker.pose(model, entity);
        return entity != null;
    }
}
