package chest3d.mixin;

import chest3d.Hooks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** For the demo only, see {@link Hooks#DEMO}: with the focus the game would grab the mouse. */
@Mixin(Window.class)
abstract class DemoWindowMixin {
    @ModifyReturnValue(method = "isFocused", at = @At("RETURN"))
    private boolean hollowchests$unfocused(boolean focused) {
        return focused && !Hooks.DEMO;
    }
}
