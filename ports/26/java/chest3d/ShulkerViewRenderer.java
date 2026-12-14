package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.shulker.ShulkerModel;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.state.ShulkerBoxRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * The vanilla shulker box renderer, except for the box open in the world: its base is drawn hollow with its contents,
 * and its lid, which the game lifts straight up over the box, is swung back about the box's back edge like a chest's:
 * out of the way of the look inside.
 */
final class ShulkerViewRenderer extends ShulkerBoxRenderer {
    private final SpriteGetter sprites;
    private final ModelPart lid, base;

    ShulkerViewRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
        sprites = context.sprites();
        ModelPart root = ShulkerModel.createBoxLayer().bakeRoot(); // the game's own, see ChestViewRenderer
        lid = root.getChild("lid");
        base = root.getChild("base");
    }

    @Override
    public void submit(ShulkerBoxRenderState state, PoseStack ps, SubmitNodeCollector buffers, CameraRenderState camera) {
        BlockPos pos = state.blockPos;
        ChestView view = ChestView.at(pos);
        if (view == null || view.storage != ChestView.Storage.SHULKER) {
            super.submit(state, ps, buffers, camera);
            return;
        }
        SpriteId id = state.color == null ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION : Sheets.getShulkerBoxSprite(state.color);
        TextureAtlasSprite sprite = sprites.get(id);
        // The base's sides are whole in their lower half only: above it they are cut out between teeth, for the shut
        // lid's teeth to go between, and its top is no face at all. The walls take the lower half, the rim the lid's top.
        HollowChest.Face[] faces = HollowChest.faces(base.cubes.get(0), true);
        for (int side = 2; side < 6; side++) faces[side] = faces[side].lowerHalf();
        faces[1] = HollowChest.faces(lid.cubes.get(0), true)[1];
        Mc.draw(ps, buffers, id.renderType(RenderTypes::entityCutout), (pose, vc) -> HollowChest.render(faces, 0, 0, 0, 16, view.storage.rimPx, 16, view.storage.walls,
                view.storage.floorPx, true, pose, sprite.wrap(vc), OverlayTexture.NO_OVERLAY, view, at -> new Vec3(pos.getX() + at.x / 16, pos.getY() + at.y / 16, pos.getZ() + at.z / 16)));

        // The lid: shut it reaches 4 px down over the base. It comes up by those, and goes over backward about the
        // base's upper back edge. From there on as the vanilla renderer draws the model: upside down, its foot 24 px down.
        float open = state.progress, rim = view.storage.rimPx / 16f;
        ps.pushPose();
        ps.translate(0.5f, 0, 0.5f);
        ps.rotate(Axis.YP.rotationDegrees(-view.facing.toYRot()));
        ps.translate(0, rim, -0.5f);
        ps.rotate(Axis.XP.rotationDegrees(-90 * open));
        ps.translate(0, -rim + 4 / 16f * open, 0.5f);
        ps.translate(0, 0.5f, 0);
        ps.scale(1, -1, -1);
        ps.translate(0, -1, 0);
        buffers.submitModelPart(lid, ps, id.renderType(RenderTypes::entityCutout), view.lightAt(view.at(pos, 0, -0.5, rim + 0.5), false), OverlayTexture.NO_OVERLAY, sprite);
        ps.popPose();

        view.renderContents(pos, ps, buffers);
    }
}
