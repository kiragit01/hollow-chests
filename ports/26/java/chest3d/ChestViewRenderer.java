package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.MultiblockChestResources;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractEndPortalRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.LidBlockEntity;

/**
 * The vanilla chest renderer, except for the chest open in the world: that one is drawn hollow ({@link HollowChest}),
 * with its contents, the hands and the hover glow. Drawn here so it all gets the chest's light and goes through the
 * block entity pass like the chest does (shader packs included).
 */
final class ChestViewRenderer<T extends BlockEntity & LidBlockEntity> extends ChestRenderer<T> {
    private final SpriteGetter sprites;
    private final MultiblockChestResources<ModelPart> models;

    ChestViewRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
        sprites = context.sprites();
        // The game's own models, not the context's: with Entity Model Features and a pack that changes chests those have no boxes.
        models = new MultiblockChestResources<>(ChestModel.createSingleBodyLayer().bakeRoot(), ChestModel.createDoubleBodyLeftLayer().bakeRoot(),
                ChestModel.createDoubleBodyRightLayer().bakeRoot());
        Armor.bake(context);
    }

    @Override
    public void submit(ChestRenderState state, PoseStack ps, SubmitNodeCollector buffers, CameraRenderState camera) {
        BlockPos pos = state.blockPos;
        ChestView view = ChestView.at(pos);
        if (view == null) {
            // shut by the hand a moment ago: the game's lid comes down only once the server tells, it is not to come up again
            if (ChestView.justShut(pos)) state.open = 0;
            super.submit(state, ps, buffers, camera);
            return;
        }
        float open = 1 - state.open; // as vanilla
        open = view == ChestView.current && view.lifts ? view.lid() : view.baked ? view.blend() : 1 - open * open * open; // or as the hand lifts it (ChestView#lid)
        ModelPart model = models.select(state.type), lid = model.getChild("lid"), lock = model.getChild("lock");
        SpriteId id = Sheets.chooseSprite(state.material, state.type);
        TextureAtlasSprite sprite = sprites.get(id);

        ps.pushPose();
        ps.translate(0.5F, 0.5F, 0.5F);
        ps.rotate(Axis.YP.rotationDegrees(-view.facing.toYRot()));
        ps.translate(-0.5F, -0.5F, -0.5F);
        float turn = -(open * ((float) Math.PI / 2));
        for (ModelPart part : new ModelPart[]{lid, lock}) {
            ps.pushPose();
            ps.translate(part.x / 16, part.y / 16, part.z / 16);
            ps.rotate(Axis.XP.rotation(turn));
            ps.translate(-part.x / 16, -part.y / 16, -part.z / 16);
            buffers.submitModelPart(part, ps, id.renderType(RenderTypes::entityCutoutCull), state.lightCoords, OverlayTexture.NO_OVERLAY, sprite);
            ps.popPose();
        }
        ModelPart.Cube cube = model.getChild("bottom").cubes.get(0);
        boolean ender = view.storage == ChestView.Storage.ENDER;
        Mc.draw(ps, buffers, id.renderType(RenderTypes::entityCutout), (pose, vc) -> HollowChest.render(HollowChest.faces(cube, false), cube.minX, cube.minY, cube.minZ,
                cube.maxX, cube.maxY, cube.maxZ, view.storage.walls, (float) (view.floor * 16), !ender, pose, sprite.wrap(vc), OverlayTexture.NO_OVERLAY, view,
                at -> view.at(pos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16)));
        if (ender) {
            // An ender chest has no floor of its own: what is in it lies over the End. A shader pack draws nothing for
            // the game's portal shader: there the portal's stars are a plain dark picture, as Iris draws end portals.
            boolean pack = ShaderCompat.packInUse();
            float x0 = (cube.minX + 1) / 16, x1 = (cube.maxX - 1) / 16, z0 = (cube.minZ + 1) / 16, z1 = (cube.maxZ - 1) / 16, y = (float) view.floor;
            float[][] corners = {{x0, z1}, {x1, z1}, {x1, z0}, {x0, z0}};
            Mc.draw(ps, buffers, pack ? RenderTypes.entitySolid(AbstractEndPortalRenderer.END_PORTAL_LOCATION) : RenderTypes.endPortal(), (pose, vc) -> {
                for (float[] c : corners) {
                    if (pack) Mc.vertex(vc, pose, c[0], y, c[1], 19, 38, 51, 255, c[0], c[1], OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0, 1, 0);
                    else vc.addVertex(pose, c[0], y, c[1]);
                }
            });
        }
        ps.popPose();

        view.renderContents(pos, ps, buffers);
    }
}
