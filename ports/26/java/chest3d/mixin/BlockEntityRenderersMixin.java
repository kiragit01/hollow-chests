package chest3d.mixin;

import chest3d.Hooks;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Map;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game's own renderers are in a registry by now, which takes no other in their place. */
@Mixin(BlockEntityRenderers.class)
abstract class BlockEntityRenderersMixin {
    @ModifyReturnValue(method = "createEntityRenderers", at = @At("RETURN"))
    private static Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> hollowchests$inTheirPlace(Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> own,
                                                                                              BlockEntityRendererProvider.Context context) {
        return Hooks.renderers(own, context);
    }
}
