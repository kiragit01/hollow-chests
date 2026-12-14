package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The barrel open in the world, drawn hollow with its contents. A barrel is a block model, part of the level's
 * drawing: while it is open its model draws nothing ({@link Model}), and this draws it instead, without the side it is
 * open at: its lid's when it lies on its side, else the upper one.
 * Other barrels are not touched.
 */
final class BarrelViewRenderer implements BlockEntityRenderer<BarrelBlockEntity> {
    BarrelViewRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BarrelBlockEntity barrel, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = barrel.getBlockPos();
        ChestView view = ChestView.at(pos);
        if (view == null || view.storage != ChestView.Storage.BARREL) return;
        BlockState state = barrel.getBlockState();
        // The hollow box is open at its top: one open at its front is that box lying on its back.
        Quaternionf turn = view.open().getRotation();
        HollowChest.Face[] faces = HollowChest.faces(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, new Quaternionf(turn).conjugate());
        // shortcut: a resource pack's barrel that is not a plain cube is not drawn while open, only its contents; draw its own quads then.
        if (faces != null) {
            poseStack.pushPose();
            poseStack.rotateAround(turn, 0.5f, 0.5f, 0.5f);
            HollowChest.render(faces, 0, 0, 0, 16, 16, 16, view.storage.walls, view.side ? view.storage.walls : view.storage.floorPx, true, poseStack.last(),
                    buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)), overlay, view, at -> {
                        Vector3f in = turn.transform(new Vector3f(at).sub(8, 8, 8)).add(8, 8, 8);
                        return new Vec3(pos.getX() + in.x / 16, pos.getY() + in.y / 16, pos.getZ() + in.z / 16);
                    });
            poseStack.popPose();
        }
        view.renderContents(pos, poseStack, buffers);
    }

    /** A barrel's block model: nothing where the barrel is open in the world. */
    static final class Model extends BakedModelWrapper<BakedModel> {
        private static final ModelProperty<Boolean> OPEN = new ModelProperty<>();

        Model(BakedModel original) {
            super(original);
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            data = super.getModelData(level, pos, state, data);
            return ChestView.hides(pos) ? data.derive().with(OPEN, true).build() : data;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
            return Boolean.TRUE.equals(data.get(OPEN)) ? List.of() : super.getQuads(state, side, random, data, type);
        }
    }
}
