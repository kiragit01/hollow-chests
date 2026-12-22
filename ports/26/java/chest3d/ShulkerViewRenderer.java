package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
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
 * with the teeth of its walls, and its lid lifted straight up by the player's hands, out of the way of the look inside.
 */
final class ShulkerViewRenderer extends ShulkerBoxRenderer {
    /** Pixels the lid is lifted by when all open, held up by the player's hands (see ChestView). */
    static final int LIFT = 22;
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
            // shut by the hand a moment ago: the game's lid comes down only once the server tells, it is not to come up again
            if (view == null && ChestView.justShut(pos)) state.progress = 0;
            super.submit(state, ps, buffers, camera);
            return;
        }
        SpriteId id = state.color == null ? Sheets.DEFAULT_SHULKER_TEXTURE_LOCATION : Sheets.getShulkerBoxSprite(state.color);
        TextureAtlasSprite sprite = sprites.get(id);
        // The base as the game's is: walls half as high as it, the middle half of each side standing up the other half
        // (its teeth, between the shut lid's), the rim on top of them from the lid's top.
        HollowChest.Face[] faces = HollowChest.faces(base.cubes.get(0), true);
        faces[1] = HollowChest.faces(lid.cubes.get(0), true)[1];
        java.util.function.Function<org.joml.Vector3f, Vec3> world = at -> new Vec3(pos.getX() + at.x / 16, pos.getY() + at.y / 16, pos.getZ() + at.z / 16);
        Mc.draw(ps, buffers, id.renderType(RenderTypes::entityCutout), (pose, vc) -> {
            HollowChest.render(faces, 0, 0, 0, 16, 4, 16, view.storage.walls, view.storage.floorPx, true, pose, sprite.wrap(vc), OverlayTexture.NO_OVERLAY, view, world);
            HollowChest.teeth(faces, 4, view.storage.rimPx, view.storage.walls, pose, sprite.wrap(vc), OverlayTexture.NO_OVERLAY, view, world);
        });

        // The lid: lifted straight up by the hands, as far as the camera has come in; from there on as the vanilla
        // renderer draws the model: upside down, its foot 24 px down.
        float open = view == ChestView.current ? view.lid() : view.baked ? view.blend() : state.progress; // lifted by the hand that opens it (ChestView#lid)
        ps.pushPose();
        ps.translate(0.5f, 0.5f + ShulkerViewRenderer.LIFT / 16f * open, 0.5f);
        ps.scale(1, -1, -1);
        ps.translate(0, -1, 0);
        buffers.submitModelPart(lid, ps, id.renderType(RenderTypes::entityCutout), view.lightAt(view.at(pos, 0, 0, (16 + LIFT * open) / 16.0), false), OverlayTexture.NO_OVERLAY, sprite);
        ps.popPose();
        if (open > 0) Mc.draw(ps, buffers, id.renderType(RenderTypes::entityCutout), (pose, vc) -> HollowChest.notches(HollowChest.faces(lid.cubes.get(0), true), LIFT * open, view.storage.walls, pose,
                sprite.wrap(vc), OverlayTexture.NO_OVERLAY, view, world));

        view.renderContents(pos, ps, buffers);
    }
}
