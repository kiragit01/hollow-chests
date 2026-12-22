package chest3d;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/** A barrel's block model, or a chest's that a mod has the level draw: nothing where it is open in the world, its renderer draws it hollow then. */
final class BarrelModel extends ForwardingBakedModel {
    private BarrelModel(BakedModel original) {
        wrapped = original;
    }

    static void register() {
        ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register(ModelModifier.WRAP_LAST_PHASE, (model, context) ->
                model != null && context.topLevelId() != null && ChestView.hideable(BuiltInRegistries.BLOCK.get(context.topLevelId().id()))
                        && !context.topLevelId().variant().equals("inventory") ? new BarrelModel(model) : model));
    }

    @Override
    public boolean isVanillaAdapter() {
        return false; // it is asked by the block's place
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context) {
        if (!ChestView.hides(pos)) super.emitBlockQuads(level, state, pos, random, context);
    }
}
