package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.time.Month;
import java.time.MonthDay;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * The vanilla chest renderer, except for the chest open in the world: that one is drawn hollow ({@link HollowChest}),
 * with its contents, the hands and the hover glow. Drawn here so it all gets the chest's light and goes through the
 * block entity pass like the chest does (shader packs included).
 * shortcut: a mod that draws chests without their block entity renderer (baked chest models) hides all of this;
 * move the drawing to RenderLevelStageEvent if such a mod has to work.
 */
final class ChestViewRenderer<T extends BlockEntity & LidBlockEntity> extends ChestRenderer<T> {
    /** As the vanilla renderer has it: the chests are presents then. */
    private static final boolean CHRISTMAS = MonthDay.now().getMonth() == Month.DECEMBER && Math.abs(MonthDay.now().getDayOfMonth() - 25) <= 1;

    private final ModelPart lid, lock, bottom, leftLid, leftLock, leftBottom, rightLid, rightLock, rightBottom;

    ChestViewRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
        ModelPart single = context.bakeLayer(ModelLayers.CHEST), left = context.bakeLayer(ModelLayers.DOUBLE_CHEST_LEFT),
                right = context.bakeLayer(ModelLayers.DOUBLE_CHEST_RIGHT);
        lid = single.getChild("lid");
        lock = single.getChild("lock");
        bottom = single.getChild("bottom");
        leftLid = left.getChild("lid");
        leftLock = left.getChild("lock");
        leftBottom = left.getChild("bottom");
        rightLid = right.getChild("lid");
        rightLock = right.getChild("lock");
        rightBottom = right.getChild("bottom");
        // armor in a chest lies as the model it is worn with (ChestView.drawArmor)
        ChestView.armorOuter = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        ChestView.armorInner = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        // a model is a child's until its renderer says otherwise: drawn half size, drawn toward its feet
        ChestView.armorOuter.young = ChestView.armorInner.young = false;
    }

    @Override
    public void render(T chest, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        BlockPos pos = chest.getBlockPos();
        ChestView view = ChestView.at(pos);
        Level level = chest.getLevel();
        BlockState state = chest.getBlockState();
        if (view == null || level == null || !(state.getBlock() instanceof AbstractChestBlock<?> block)) {
            super.render(chest, partialTick, poseStack, buffers, light, overlay);
            return;
        }
        ChestType type = state.hasProperty(ChestBlock.TYPE) ? state.getValue(ChestBlock.TYPE) : ChestType.SINGLE;
        // as vanilla: the lid opens with the chest's openness, shared by both halves
        DoubleBlockCombiner.NeighborCombineResult<? extends ChestBlockEntity> both = block.combine(state, level, pos, true);
        float open = 1 - both.apply(ChestBlock.opennessCombiner(chest)).get(partialTick);
        open = 1 - open * open * open;

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.5F, 0.5F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-view.facing.toYRot()));
        poseStack.translate(-0.5F, -0.5F, -0.5F);
        ModelPart l = type == ChestType.LEFT ? leftLid : type == ChestType.RIGHT ? rightLid : lid;
        ModelPart k = type == ChestType.LEFT ? leftLock : type == ChestType.RIGHT ? rightLock : lock;
        ModelPart b = type == ChestType.LEFT ? leftBottom : type == ChestType.RIGHT ? rightBottom : bottom;
        l.xRot = -(open * ((float) Math.PI / 2));
        k.xRot = l.xRot;
        Material material = Sheets.chooseMaterial(chest, type, CHRISTMAS);
        VertexConsumer vc = material.buffer(buffers, RenderType::entityCutout);
        l.render(poseStack, vc, light, overlay);
        k.render(poseStack, vc, light, overlay);
        ModelPart.Cube cube = b.cubes.get(0);
        boolean ender = view.storage == ChestView.Storage.ENDER;
        HollowChest.render(HollowChest.faces(cube, false), cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ, view.storage.walls,
                view.storage.floorPx, !ender, poseStack.last(), material.buffer(buffers, RenderType::entityCutoutNoCull), overlay, view,
                at -> view.at(pos, at.x / 16 - 0.5, at.z / 16 - 0.5, at.y / 16));
        if (ender) {
            // An ender chest has no floor of its own: what is in it lies over the End. A shader pack draws nothing for
            // the game's portal shader: there the portal's stars are a plain dark picture, as Iris draws end portals.
            boolean pack = ShaderCompat.packInUse();
            PoseStack.Pose pose = poseStack.last();
            VertexConsumer portal = buffers.getBuffer(pack ? RenderType.entitySolid(TheEndPortalRenderer.END_PORTAL_LOCATION) : RenderType.endPortal());
            float x0 = (cube.minX + 1) / 16, x1 = (cube.maxX - 1) / 16, z0 = (cube.minZ + 1) / 16, z1 = (cube.maxZ - 1) / 16, y = (float) view.floor;
            float[][] corners = {{x0, z1}, {x1, z1}, {x1, z0}, {x0, z0}};
            for (float[] c : corners) {
                if (pack) Mc.vertex(portal, pose, c[0], y, c[1], 19, 38, 51, 255, c[0], c[1], overlay, LightTexture.FULL_BRIGHT, 0, 1, 0);
                else Mc.portalVertex(portal, pose, c[0], y, c[1]);
            }
        }
        poseStack.popPose();

        view.renderContents(pos, poseStack, buffers);
    }
}
