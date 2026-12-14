package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.ShulkerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The vanilla shulker box renderer, except for the box open in the world: its base is drawn hollow with its contents,
 * and its lid, which the game lifts straight up over the box, is swung back about the box's back edge like a chest's:
 * out of the way of the look inside.
 */
final class ShulkerViewRenderer extends ShulkerBoxRenderer {
    private final ModelPart lid, base;

    ShulkerViewRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
        ModelPart root = ShulkerModel.createBodyLayer().bakeRoot(); // the game's own, see ChestViewRenderer
        lid = root.getChild("lid");
        base = root.getChild("base");
    }

    @Override
    public void render(ShulkerBoxBlockEntity box, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = box.getBlockPos();
        ChestView view = ChestView.at(pos);
        if (view == null || view.storage != ChestView.Storage.SHULKER) {
            super.render(box, partialTick, poseStack, buffers, light, overlay);
            return;
        }
        DyeColor color = box.getColor();
        Material material = color == null ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION : Sheets.SHULKER_TEXTURE_LOCATION.get(color.getId());
        VertexConsumer vc = material.buffer(buffers, RenderType::entityCutoutNoCull);
        // The base's sides are whole in their lower half only: above it they are cut out between teeth, for the shut
        // lid's teeth to go between, and its top is no face at all. The walls take the lower half, the rim the lid's top.
        HollowChest.Face[] faces = HollowChest.faces(base.cubes.get(0), true);
        for (int side = 2; side < 6; side++) faces[side] = faces[side].lowerHalf();
        faces[1] = HollowChest.faces(lid.cubes.get(0), true)[1];
        HollowChest.render(faces, 0, 0, 0, 16, view.storage.rimPx, 16, view.storage.walls, view.storage.floorPx, true,
                poseStack.last(), vc, overlay, view, at -> new Vec3(pos.getX() + at.x / 16, pos.getY() + at.y / 16, pos.getZ() + at.z / 16));

        // The lid: shut it reaches 4 px down over the base. It comes up by those, and goes over backward about the
        // base's upper back edge. From there on as the vanilla renderer draws the model: upside down, its foot 24 px down.
        float open = box.getProgress(partialTick), rim = view.storage.rimPx / 16f;
        poseStack.pushPose();
        poseStack.translate(0.5f, 0, 0.5f);
        poseStack.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
        poseStack.translate(0, rim, -0.5f);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90 * open));
        poseStack.translate(0, -rim + 4 / 16f * open, 0.5f);
        poseStack.translate(0, 0.5f, 0);
        poseStack.scale(1, -1, -1);
        poseStack.translate(0, -1, 0);
        lid.setPos(0, 24, 0);
        lid.yRot = 0;
        lid.render(poseStack, vc, view.lightAt(view.at(pos, 0, -0.5, rim + 0.5), false), overlay);
        poseStack.popPose();

        view.renderContents(pos, poseStack, buffers);
    }
}
