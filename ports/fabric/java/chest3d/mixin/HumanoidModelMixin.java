package chest3d.mixin;

import chest3d.Hooks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player at an open chest leans over it, the right arm to what they do there. */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin<T extends LivingEntity> {
    @Shadow public boolean crouching;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void hollowchests$lean(T entity, float limbSwing, float limbSwingAmount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayer && Hooks.leans(entity)) crouching = true;
    }

    @Inject(method = "poseRightArm", at = @At("HEAD"), cancellable = true)
    private void hollowchests$reach(T entity, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer) || !Hooks.leans(entity)) return;
        Hooks.pose((HumanoidModel<?>) (Object) this, entity);
        ci.cancel();
    }
}
