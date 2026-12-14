package chest3d.mixin;

import chest3d.Hooks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double hollowchests$fov(double fov, Camera camera, float partialTick, boolean useFovSetting) {
        float k = useFovSetting ? Hooks.blend() : 0;
        return k <= 0 ? fov : Hooks.fov((float) fov, k);
    }
}
