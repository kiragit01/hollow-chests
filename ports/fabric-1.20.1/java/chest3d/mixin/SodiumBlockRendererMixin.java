package chest3d.mixin;

import chest3d.BarrelModel;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderContext;
import me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sodium of this game version asks no model by its place (Indium, which does, is a mod of its own): an open barrel is left out here. */
@Pseudo
@Mixin(value = BlockRenderer.class, remap = false)
abstract class SodiumBlockRendererMixin {
    // not required: another Sodium may have it otherwise, and only an open barrel would look shut
    @Inject(method = "renderModel", at = @At("HEAD"), cancellable = true, require = 0)
    private void hollowchests$openBarrel(BlockRenderContext context, ChunkBuildBuffers buffers, CallbackInfo ci) {
        if (BarrelModel.hides(context.pos())) ci.cancel();
    }
}
