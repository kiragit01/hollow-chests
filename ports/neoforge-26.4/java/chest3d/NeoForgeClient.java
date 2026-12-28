package chest3d;

import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** The client's side, for NeoForge: {@link Chest3D} and {@link Onlooker} bound to its events; the camera, the hands and the rest by the mixins both loaders share. */
@Mod(value = Rummage.MODID, dist = Dist.CLIENT)
public final class NeoForgeClient {
    public NeoForgeClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Chest3DConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener(EventPriority.LOWEST, NeoForgeClient::wrapModels); // over what other mods put there
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.registerCategory(Platform.KEYS);
            for (var key : Chest3D.KEYS) e.register(key);
        });
        modBus.addListener((RegisterClientPayloadHandlersEvent e) -> e.register(NeoForgeMod.ShownPayload.TYPE, (p, context) -> Onlooker.hear(p.shown())));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getLevel().isClientSide()) Chest3D.used(e.getPos());
        });
        NeoForge.EVENT_BUS.addListener((SubmitCustomGeometryEvent e) -> ModStorages.drawBaked(e.getPoseStack(), e.getSubmitNodeCollector(), e.getLevelRenderState().cameraRenderState));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> ModStorages.keepShut());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> Chest3D.tick());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.KeyPressed.Pre e) -> { // after a recipe viewer's search, typed into
            if (Chest3D.keyIn(e.getScreen(), e.getKeyEvent().key(), e.getKeyEvent().keycode(), e.getKeyEvent().modifiers())) e.setCanceled(true);
        });
        if (Boolean.getBoolean("chest3d.demo")) Demo.start();
    }

    /** An open barrel is drawn hollow by its renderer: its block models are to draw nothing then. So a chest's a mod has made blocks. */
    private static void wrapModels(ModelEvent.ModifyBakingResult event) {
        // other mods' too, see ModStorages
        for (Block block : BuiltInRegistries.BLOCK) if (ChestView.hideable(block)) for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            event.getBakingResult().blockStateModels().computeIfPresent(state, (s, model) -> new BarrelModel(model));
        }
    }

    /** A barrel's block model: nothing where the barrel is open in the world. */
    private static final class BarrelModel extends DelegateBlockStateModel {
        BarrelModel(BlockStateModel original) {
            super(original);
        }

        @Override
        public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
            if (!ChestView.hides(pos)) super.collectParts(level, pos, state, random, parts);
        }
    }
}
