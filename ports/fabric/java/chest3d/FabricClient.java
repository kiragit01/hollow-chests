package chest3d;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The client's side, for Fabric: {@link Chest3D} and {@link Onlooker} bound to its events; what it has no event for is in the mixins. */
public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Chest3DConfig.load();
        KeyBindingHelper.registerKeyBinding(Chest3D.TURN);
        KeyBindingHelper.registerKeyBinding(Chest3D.SORT);
        BlockEntityRenderers.register(BlockEntityType.CHEST, ChestViewRenderer::new);
        BlockEntityRenderers.register(BlockEntityType.TRAPPED_CHEST, ChestViewRenderer::new);
        BlockEntityRenderers.register(BlockEntityType.ENDER_CHEST, ChestViewRenderer::new);
        BlockEntityRenderers.register(BlockEntityType.BARREL, BarrelViewRenderer::new);
        BlockEntityRenderers.register(BlockEntityType.SHULKER_BOX, ShulkerViewRenderer::new);
        BarrelModel.register();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) Chest3D.used(hit.getBlockPos());
            return InteractionResult.PASS;
        });
        WorldRenderEvents.BLOCK_OUTLINE.register((context, outline) -> ChestView.current == null);
        WorldRenderEvents.AFTER_ENTITIES.register(context -> ModStorages.drawBaked(context.matrixStack(), context.consumers(), context.camera().getPosition()));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> ModStorages.keepShut());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Onlooker.tick());
        FabricMod.hearShown();
        if (Boolean.getBoolean("chest3d.demo")) Demo.start();
    }
}
