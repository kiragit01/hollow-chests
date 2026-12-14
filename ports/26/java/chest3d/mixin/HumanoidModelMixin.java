package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player at an open chest leans over it, the right arm to what they do there. */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin<T extends HumanoidRenderState> {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("HEAD"))
    private void hollowchests$lean(T state, CallbackInfo ci) {
        if (Hooks.leans(state)) state.isCrouching = true;
    }

    @Inject(method = "poseRightArm", at = @At("HEAD"), cancellable = true)
    private void hollowchests$reach(T state, CallbackInfo ci) {
        if (Hooks.pose((HumanoidModel<?>) (Object) this, state)) ci.cancel();
    }
}
