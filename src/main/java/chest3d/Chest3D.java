package chest3d;

import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * The client's side: a vanilla chest menu opened from a chest, an ender chest, a barrel or a shulker box is shown in the
 * world instead of its GUI. The server sees the usual menu and clicks, so a vanilla server works.
 * With the mod on the server too, players see each other at it: {@link Rummage}, {@link Onlooker}.
 */
@Mod(value = Chest3D.MODID, dist = Dist.CLIENT)
public final class Chest3D {
    public static final String MODID = "hollowchests";
    public static final Logger LOGGER = LogUtils.getLogger();
    /** Held in an open chest, the mouse turns the carried item. */
    static final KeyMapping TURN = new KeyMapping("key." + MODID + ".turn", KeyConflictContext.GUI, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R,
            "key.categories." + MODID);

    /** The block the local player last used: the menu that opens next belongs to it. */
    private static BlockPos lastUsed;
    private static long lastUsedAt;

    public Chest3D(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Chest3DConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(Chest3D::registerRenderers);
        modBus.addListener(Chest3D::wrapModels);
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(TURN));
        NeoForge.EVENT_BUS.addListener(Chest3D::onUseBlock);
        NeoForge.EVENT_BUS.addListener(Chest3D::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(Chest3D::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(Chest3D::onFov);
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> e.setCanceled(ChestView.current != null));
        NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block e) -> e.setCanceled(ChestView.current != null));
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> e.setCanceled(ChestView.current != null));
        Onlooker.register();
        if (Boolean.getBoolean("chest3d.demo")) Demo.start();
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BlockEntityType.CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.TRAPPED_CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.ENDER_CHEST, ChestViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.BARREL, BarrelViewRenderer::new);
        event.registerBlockEntityRenderer(BlockEntityType.SHULKER_BOX, ShulkerViewRenderer::new);
    }

    private static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            lastUsed = event.getPos();
            lastUsedAt = Util.getMillis();
        }
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos pos = lastUsed;
        lastUsed = null;
        // Sneaking (with an empty hand, or the chest would not open) keeps the plain GUI.
        if (!(event.getNewScreen() instanceof AbstractContainerScreen<?> screen) || !(screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen)
                || pos == null || Util.getMillis() - lastUsedAt > 2000 || !Chest3DConfig.ENABLED.get()
                || mc.level == null || mc.player == null || mc.player.isShiftKeyDown()) return;
        ChestView view = ChestView.create(mc.level, pos, screen.getMenu(), mc.player.getEyePosition());
        if (view == null) return; // not a storage shown in the world, or no free place to look at it from
        ChestView.show(view);
        event.setNewScreen(new ChestViewScreen(screen.getMenu(), mc.player.getInventory(), screen.getTitle(), view));
    }

    /** An open barrel is drawn hollow by its renderer: its block models are to draw nothing then. */
    private static void wrapModels(ModelEvent.ModifyBakingResult event) {
        for (BlockState state : Blocks.BARREL.getStateDefinition().getPossibleStates()) {
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (location, model) -> new BarrelViewRenderer.Model(model));
        }
    }

    private static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ChestView view = ChestView.current;
        float k = view == null ? 0 : view.blend();
        if (k <= 0 || ChestView.iconShot) return;
        event.setYaw(event.getYaw() + Mth.wrapDegrees(view.yaw - event.getYaw()) * k);
        event.setPitch(Mth.lerp(k, event.getPitch(), view.pitch));
    }

    private static void onFov(ViewportEvent.ComputeFov event) {
        ChestView view = ChestView.current;
        float k = view == null ? 0 : view.blend();
        if (k <= 0 || ChestView.iconShot || !event.usedConfiguredFov()) return;
        // NeoForge has no camera position event; the camera is set up by now, and the frustum and level are not drawn yet.
        Camera camera = event.getCamera();
        camera.setPosition(camera.getPosition().lerp(view.camPos, k));
        view.fov = (float) Mth.lerp(k, event.getFOV(), view.fovTarget);
        event.setFOV(view.fov);
    }
}
