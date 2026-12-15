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
 * with the teeth of its walls, and its lid comes up turning, as the game's does, only higher: out of the way of the look inside.
 */
final class ShulkerViewRenderer extends ShulkerBoxRenderer {
    /** How the lid opens. shortcut: one of these stays once chosen; the others go then. */
    enum Lid {
        BACK(0), UP(20), HIGH(44), HOLD(4);
        /** Pixels it comes up by. */
        final int rise;
        Lid(int rise) { this.rise = rise; }
    }
    static Lid LID = Lid.valueOf(System.getProperty("chest3d.shulker.lid", "HOLD"));
    /** HOLD: degrees the lid held up is tipped back, about its bottom back edge: upright over the back wall, its inside to the camera. */
    static final float TIP = 90;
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
        // The base as the game's is: walls half as high as it, the middle half of each side standing up the other half
        // (its teeth, between the shut lid's), the rim on top of them from the lid's top.
        HollowChest.Face[] faces = HollowChest.faces(base.cubes.get(0), true);
        faces[1] = HollowChest.faces(lid.cubes.get(0), true)[1];
        java.util.function.Function<org.joml.Vector3f, Vec3> world = at -> new Vec3(pos.getX() + at.x / 16, pos.getY() + at.y / 16, pos.getZ() + at.z / 16);
        HollowChest.render(faces, 0, 0, 0, 16, 4, 16, view.storage.walls, view.storage.floorPx, true, poseStack.last(), vc, overlay, view, world);
        HollowChest.teeth(faces, 4, view.storage.rimPx, view.storage.walls, poseStack.last(), vc, overlay, view, world);

        float open = box.getProgress(partialTick), rim = view.storage.rimPx / 16f;
        poseStack.pushPose();
        if (LID == Lid.BACK) {
            // shut it reaches 4 px down over the base: it comes up by those, and goes over backward about the base's
            // upper back edge. From there on as the vanilla renderer draws the model: upside down, its foot 24 px down.
            poseStack.translate(0.5f, 0, 0.5f);
            poseStack.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
            poseStack.translate(0, rim, -0.5f);
            poseStack.mulPose(Axis.XP.rotationDegrees(-90 * open));
            poseStack.translate(0, -rim + 4 / 16f * open, 0.5f);
            poseStack.translate(0, 0.5f, 0);
            lid.yRot = 0;
        } else if (LID == Lid.HOLD) {
            // lifted by the player's hands at its sides, as far as the camera has come in: up, and tipped back over the box's back
            open = view == ChestView.current ? view.blend() : open;
            poseStack.translate(0.5f, 0, 0.5f);
            poseStack.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
            poseStack.translate(0, (4 + LID.rise * open) / 16f, -0.5f);
            poseStack.mulPose(Axis.XP.rotationDegrees(-TIP * open));
            poseStack.translate(0, -4 / 16f + 0.5f, 0.5f);
            lid.yRot = 0;
        } else {
            // as the game opens it, turning as it comes up; only higher up, out of the camera's way
            poseStack.translate(0.5f, 0.5f, 0.5f);
            lid.yRot = 1.5f * (float) Math.PI * open;
        }
        poseStack.scale(1, -1, -1);
        poseStack.translate(0, -1, 0);
        float up = 1 - (1 - open) * (1 - open) * (1 - open); // up early, out of the way of the camera coming in
        lid.setPos(0, 24 - (LID == Lid.BACK || LID == Lid.HOLD ? 0 : LID.rise) * up, 0);
        lid.render(poseStack, vc, view.lightAt(view.at(pos, 0, 0, rim + LID.rise / 16.0 * open), false), overlay);
        lid.yRot = 0;
        poseStack.popPose();

        view.renderContents(pos, poseStack, buffers);
    }
}
