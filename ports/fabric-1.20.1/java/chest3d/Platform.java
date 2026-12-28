package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

/** What the mod needs of its loader, for Fabric on Minecraft 1.20.1. */
final class Platform {
    private Platform() {}

    static boolean isLoaded(String mod) {
        return FabricLoader.getInstance().isModLoaded(mod);
    }

    static KeyMapping key(String name, int code, boolean onScreen, boolean ctrl) {
        return new KeyMapping("key." + Rummage.MODID + "." + name, InputConstants.Type.KEYSYM, code, "key.categories." + Rummage.MODID);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return KeyBindingHelper.getBoundKeyOf(mapping);
    }

    /**
     * Whether Ctrl was held, for a key that needs it ({@code modifiers}: the game's).
     * shortcut: the game has no keys with Ctrl here, so the ones that come with it need it only as long as they are the
     * default ones, and a key of the player's own is pressed by itself; a setting for it if somebody wants Ctrl with theirs.
     */
    static boolean with(KeyMapping mapping, int modifiers) {
        return !withCtrl(mapping) || (modifiers & InputConstants.MOD_CONTROL) != 0;
    }

    private static boolean withCtrl(KeyMapping mapping) {
        return (mapping == Chest3D.SORT || mapping == Chest3D.SEARCH) && mapping.isDefault();
    }

    static net.minecraft.network.chat.Component nameOf(KeyMapping mapping) {
        return withCtrl(mapping) ? net.minecraft.network.chat.Component.literal("Ctrl + ").append(mapping.getTranslatedKeyMessage()) : mapping.getTranslatedKeyMessage();
    }

    // ---- drawing

    static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random, @Nullable net.minecraft.core.BlockPos pos) {
        return model.getQuads(state, side, random);
    }

    // shortcut: armor drawn by a renderer of its mod's own (ArmorRenderer) lies as its material's plain layers; ask the registry when that shows.
    static boolean wornWith(HumanoidModel<LivingEntity> model, ItemStack s, EquipmentSlot slot) {
        return true;
    }

    /** {@code layer}: null, or the "overlay" that dyed armor has over it. */
    static ResourceLocation armorTexture(ItemStack s, ArmorItem armor, EquipmentSlot slot, @Nullable String layer) {
        return new ResourceLocation("textures/models/armor/" + armor.getMaterial().getName() + "_layer_" + (slot == EquipmentSlot.LEGS ? 2 : 1)
                + (layer == null ? "" : "_" + layer) + ".png");
    }

    // ---- the network

    static boolean serverHears() {
        return ClientPlayNetworking.canSend(FabricMod.REPORT);
    }

    static void tellServer(Rummage.Report report) {
        FriendlyByteBuf b = PacketByteBufs.create();
        report.write(b);
        ClientPlayNetworking.send(FabricMod.REPORT, b);
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        ClientTickEvents.START_CLIENT_TICK.register(mc -> before.run());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> after.run());
    }

    static void onFrame(Runnable before, Runnable after) {
        WorldRenderEvents.START.register(context -> before.run());
        WorldRenderEvents.LAST.register(context -> after.run());
    }
}
