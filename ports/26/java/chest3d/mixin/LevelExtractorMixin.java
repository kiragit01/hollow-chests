package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
    @Inject(method = "extractBlockOutline", at = @At("RETURN"))
    private void hollowchests$noOutline(Camera camera, LevelRenderState state, CallbackInfo ci) {
        if (Hooks.showing()) state.blockOutlineRenderState = null;
    }
}
