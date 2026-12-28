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
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/** The client's side, for Forge: {@link Chest3D} and {@link Onlooker} bound to its events. */
final class ForgeClient {
    /** The right arm pointing at what the player does in the chest. */
    private static final HumanoidModel.ArmPose POSE = HumanoidModel.ArmPose.create("HOLLOWCHESTS_RUMMAGE", false, ForgeClient::pose);

    private ForgeClient() {}

    /** Here, not in {@link Platform}: a server loads that one, and the player's class is the client's. */
    static LivingEntity player() {
        return Minecraft.getInstance().player;
    }

    static void start(IEventBus modBus) {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, Chest3DConfig.SPEC);
        modBus.addListener(ForgeClient::registerRenderers);
        modBus.addListener(ForgeClient::wrapModels); // over what other mods put there: see the order in mods.toml
        modBus.addListener((RegisterKeyMappingsEvent e) -> { for (var key : Chest3D.KEYS) e.register(key); });
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getLevel().isClientSide()) Chest3D.used(e.getPos());
        });
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Opening e) -> e.setNewScreen(Chest3D.opening(e.getNewScreen())));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.KeyPressed.Pre e) -> { // after a recipe viewer's search, typed into
            if (Chest3D.keyIn(e.getScreen(), e.getKeyCode(), e.getScanCode(), e.getModifiers())) e.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles e) -> {
            float k = Chest3D.blend();
            if (k <= 0) return;
            e.setYaw(Chest3D.yaw(e.getYaw(), k));
            e.setPitch(Chest3D.pitch(e.getPitch(), k));
            // the event's angles turn the picture, but not the camera's own vectors, which the mouse is followed by
            Camera camera = e.getCamera();
            camera.setRotation(e.getYaw(), e.getPitch());
            camera.setPosition(Chest3D.position(camera.getPosition(), k));
        });
        MinecraftForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            float k = Chest3D.blend();
            if (k > 0 && e.usedConfiguredFov()) e.setFOV(Chest3D.fov((float) e.getFOV(), k));
        });
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)
                ModStorages.drawBaked(e.getPoseStack(), Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera().getPosition());
        });
        MinecraftForge.EVENT_BUS.addListener((RenderHandEvent e) -> e.setCanceled(ChestView.current != null));
        MinecraftForge.EVENT_BUS.addListener((RenderHighlightEvent.Block e) -> e.setCanceled(ChestView.current != null));
        MinecraftForge.EVENT_BUS.addListener((RenderGuiEvent.Pre e) -> e.setCanceled(ChestView.current != null));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.START) ModStorages.keepShut();
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) Chest3D.tick();
        });
        MinecraftForge.EVENT_BUS.addListener((RenderPlayerEvent.Pre e) -> {
            if (!Onlooker.leans(e.getEntity())) return;
            e.getRenderer().getModel().rightArmPose = POSE;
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
