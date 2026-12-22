package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
 * with the teeth of its walls, and its lid lifted straight up by the player's hands, out of the way of the look inside.
 */
final class ShulkerViewRenderer extends ShulkerBoxRenderer {
    /** Pixels the lid is lifted by when all open, held up by the player's hands (see ChestView). */
    static final int LIFT = 22;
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
        // Shut by the hand a moment ago: the game's lid comes down only once the server tells, it is not to come up again.
        boolean shut = view == null && ChestView.justShut(pos);
        if (!shut && (view == null || view.storage != ChestView.Storage.SHULKER)) {
            super.render(box, partialTick, poseStack, buffers, light, overlay);
            return;
        }
        DyeColor color = box.getColor();
        Material material = color == null ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION : Sheets.SHULKER_TEXTURE_LOCATION.get(color.getId());
        VertexConsumer vc = material.buffer(buffers, RenderType::entityCutoutNoCull);
        if (shut) { // whole, as the game draws one standing up
            poseStack.pushPose();
            poseStack.translate(0.5f, 0.5f, 0.5f);
            poseStack.scale(1, -1, -1);
            poseStack.translate(0, -1, 0);
            lid.setPos(0, 24, 0);
            lid.yRot = 0;
            lid.render(poseStack, vc, light, overlay);
            base.render(poseStack, vc, light, overlay);
            poseStack.popPose();
            return;
        }
        // The base as the game's is: walls half as high as it, the middle half of each side standing up the other half
        // (its teeth, between the shut lid's), the rim on top of them from the lid's top.
        HollowChest.Face[] faces = HollowChest.faces(base.cubes.get(0), true);
        faces[1] = HollowChest.faces(lid.cubes.get(0), true)[1];
        java.util.function.Function<org.joml.Vector3f, Vec3> world = at -> new Vec3(pos.getX() + at.x / 16, pos.getY() + at.y / 16, pos.getZ() + at.z / 16);
        HollowChest.render(faces, 0, 0, 0, 16, 4, 16, view.storage.walls, view.storage.floorPx, true, poseStack.last(), vc, overlay, view, world);
        HollowChest.teeth(faces, 4, view.storage.rimPx, view.storage.walls, poseStack.last(), vc, overlay, view, world);

        // The lid: lifted straight up by the hand that opens it (ChestView#lid); from there on as the vanilla renderer draws
        // the model: upside down, its foot 24 px down.
        float open = view == ChestView.current ? view.lid() : view.baked ? view.blend() : box.getProgress(partialTick);
        poseStack.pushPose();
        poseStack.translate(0.5f, 0.5f + LIFT / 16f * open, 0.5f);
        poseStack.scale(1, -1, -1);
        poseStack.translate(0, -1, 0);
        lid.setPos(0, 24, 0);
        lid.yRot = 0;
        lid.render(poseStack, vc, view.lightAt(view.at(pos, 0, 0, (16 + LIFT * open) / 16.0), false), overlay);
        poseStack.popPose();
        if (open > 0) HollowChest.notches(HollowChest.faces(lid.cubes.get(0), true), LIFT * open, view.storage.walls, poseStack.last(), vc, overlay, view, world);

        view.renderContents(pos, poseStack, buffers);
    }
}
