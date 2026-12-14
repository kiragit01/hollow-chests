package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Here and not in the game renderer: Iris draws the hands from a place of its own, by this method too. */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void hollowchests$noHands(CallbackInfo ci) {
        if (Hooks.showing()) ci.cancel();
    }
}
