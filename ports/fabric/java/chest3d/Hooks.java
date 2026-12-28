package chest3d;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What the mixins call: they are in a package of their own. */
public final class Hooks {
    private Hooks() {}

    /** A key of ours that is for an open chest only. By its name: {@link Chest3D} may not be there yet, and making it here would add to the keys gone over. */
    public static boolean onScreen(KeyMapping key) {
        return key.getName().startsWith("key.hollowchests.") && !key.getName().equals("key.hollowchests.plain_hold");
    }

    public static Screen opening(Screen screen) {
        return screen == null ? null : Chest3D.opening(screen);
    }

    /** A chest is shown: no HUD, no hand. */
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

    public static boolean leans(LivingEntity entity) {
        return Onlooker.leans(entity);
    }

    public static void pose(HumanoidModel<?> model, LivingEntity entity) {
        Onlooker.pose(model, entity);
    }
}
