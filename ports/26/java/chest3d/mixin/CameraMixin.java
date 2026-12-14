package chest3d.mixin;

import chest3d.Hooks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The last of all: other mods with a camera of their own are done by then. */
@Mixin(value = Camera.class, priority = 2000)
abstract class CameraMixin {
    @Shadow private Vec3 position;
    @Shadow private float yRot;
    @Shadow private float xRot;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void hollowchests$toChest(CallbackInfo ci) {
        float k = Hooks.blend();
        if (k <= 0) return;
        setRotation(Hooks.yaw(yRot, k), Hooks.pitch(xRot, k));
        setPosition(Hooks.position(position, k));
    }

    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float hollowchests$fov(float fov) {
        float k = Hooks.blend();
        return k <= 0 ? fov : Hooks.fov(fov, k);
    }
}
