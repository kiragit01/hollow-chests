package chest3d;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;

/** The client's side, for Fabric: {@link Chest3D} and {@link Onlooker} bound to its events; the camera, the hands and the rest by the mixins both loaders share. */
public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Chest3DConfig.load();
        for (var key : Chest3D.KEYS) KeyMappingHelper.registerKeyMapping(key);
        BarrelModel.register();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) Chest3D.used(hit.getBlockPos());
            return InteractionResult.PASS;
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> ModStorages.drawBaked(context.poseStack(), context.submitNodeCollector(), context.levelState().cameraRenderState));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> ModStorages.keepShut());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Chest3D.tick());
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> ScreenKeyboardEvents.allowKeyPress(screen).register((s, e) -> !Chest3D.keyIn(s, e.key(), e.keycode(), e.modifiers())));
        FabricMod.hearShown();
        if (Boolean.getBoolean("chest3d.demo")) Demo.start();
    }
}
