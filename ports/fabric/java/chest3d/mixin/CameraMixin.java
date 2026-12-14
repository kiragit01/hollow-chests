package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private Vec3 position;
    @Shadow private float yRot;
    @Shadow private float xRot;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void hollowchests$toChest(CallbackInfo ci) {
        float k = Hooks.blend();
        if (k <= 0) return;
        setRotation(Hooks.yaw(yRot, k), Hooks.pitch(xRot, k));
        setPosition(Hooks.position(position, k));
    }
}
