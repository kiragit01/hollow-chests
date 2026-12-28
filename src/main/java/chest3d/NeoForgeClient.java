package chest3d;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** The client's side, for NeoForge: {@link Chest3D} and {@link Onlooker} bound to its events. */
@Mod(value = Rummage.MODID, dist = Dist.CLIENT)
public final class NeoForgeClient {
    /** The right arm pointing at what the player does in the chest. Public, as the class: the game's enum takes it from here (META-INF/enumextensions.json). */
    public static final EnumProxy<HumanoidModel.ArmPose> POSE = new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) NeoForgeClient::pose);

    public NeoForgeClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Chest3DConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(NeoForgeClient::registerRenderers);
        modBus.addListener(EventPriority.LOWEST, NeoForgeClient::wrapModels); // over what other mods put there
        modBus.addListener((RegisterKeyMappingsEvent e) -> { for (var key : Chest3D.KEYS) e.register(key); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getLevel().isClientSide()) Chest3D.used(e.getPos());
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Opening e) -> e.setNewScreen(Chest3D.opening(e.getNewScreen())));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.KeyPressed.Pre e) -> { // after a recipe viewer's search, typed into
            if (Chest3D.keyIn(e.getScreen(), e.getKeyCode(), e.getScanCode(), e.getModifiers())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            float k = Chest3D.blend();
            if (k <= 0 || !e.usedConfiguredFov()) return;
            // NeoForge has no camera position event; the camera is set up by now, and the frustum and level are not drawn yet.
            // The angles here too, and not by their event: a mod with a camera of its own (Punchy Moves) turns it after that.
            Camera camera = e.getCamera();
            camera.setRotation(Chest3D.yaw(camera.getYRot(), k), Chest3D.pitch(camera.getXRot(), k), camera.getRoll());
            camera.setPosition(Chest3D.position(camera.getPosition(), k));
            e.setFOV(Chest3D.fov((float) e.getFOV(), k));
        });
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)
                ModStorages.drawBaked(e.getPoseStack(), Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera().getPosition());
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> e.setCanceled(ChestView.current != null));
        NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block e) -> e.setCanceled(ChestView.current != null));
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> e.setCanceled(ChestView.current != null));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> ModStorages.keepShut());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> Chest3D.tick());
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Pre e) -> {
            if (!Onlooker.leans(e.getEntity())) return;
            e.getRenderer().getModel().rightArmPose = POSE.getValue();
            e.getRenderer().getModel().crouching = true; // leaning over it
        });
        if (Boolean.getBoolean("chest3d.demo")) Demo.start();
    }

    private static void pose(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        if (arm == HumanoidArm.RIGHT && Onlooker.leans(entity)) Onlooker.pose(model, entity);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BlockEntityType.CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.TRAPPED_CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.ENDER_CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.BARREL, BarrelViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.SHULKER_BOX, ShulkerViewRenderer::new);
    }

    /** An open barrel is drawn hollow by its renderer: its block models are to draw nothing then. So a chest's a mod has made blocks. */
    private static void wrapModels(ModelEvent.ModifyBakingResult event) {
        // other mods' too, see ModStorages
        for (Block block : BuiltInRegistries.BLOCK) if (ChestView.hideable(block)) for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new BarrelModel(model));
        }
    }

    /** A barrel's block model: nothing where the barrel is open in the world. */
    static final class BarrelModel extends BakedModelWrapper<BakedModel> {
        private static final ModelProperty<Boolean> OPEN = new ModelProperty<>();

        BarrelModel(BakedModel original) {
            super(original);
        }

        /** The model under this one: what the barrel is drawn with, also while it is open. */
        BakedModel original() {
            return originalModel;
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
