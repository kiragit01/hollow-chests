package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void hollowchests$turn(long window, double x, double y, double byX, double byY, CallbackInfo ci) {
        if (Hooks.DEMO || Hooks.turned(byX, byY)) ci.cancel();
    }

    @Inject(method = {"onButton", "onScroll"}, at = @At("HEAD"), cancellable = true)
    private void hollowchests$deaf(CallbackInfo ci) {
        if (Hooks.DEMO) ci.cancel();
    }
}
