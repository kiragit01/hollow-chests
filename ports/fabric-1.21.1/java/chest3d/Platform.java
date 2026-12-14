package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

/** What the mod needs of its loader, for Fabric on Minecraft 1.21.1. */
final class Platform {
    private static final int LEATHER = 0xFFA06540;

    private Platform() {}

    static boolean isLoaded(String mod) {
        return FabricLoader.getInstance().isModLoaded(mod);
    }

    static KeyMapping turnKey() {
        return new KeyMapping("key." + Rummage.MODID + ".turn", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories." + Rummage.MODID);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return KeyBindingHelper.getBoundKeyOf(mapping);
    }

    // ---- drawing

    static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random) {
        return model.getQuads(state, side, random);
    }

    // shortcut: armor drawn by a renderer of its mod's own (ArmorRenderer) lies as its material's plain layers; ask the registry when that shows.
    static boolean wornWith(HumanoidModel<LivingEntity> model, ItemStack s, EquipmentSlot slot) {
        return true;
    }

    /** 0: the layer is not drawn. */
    static int armorTint(ItemStack s, ArmorItem armor, int layer) {
        return armor.getMaterial().value().layers().get(layer).dyeable() ? FastColor.ARGB32.opaque(DyedItemColor.getOrDefault(s, LEATHER)) : -1;
    }

    static ResourceLocation armorTexture(ItemStack s, ArmorItem armor, int layer, EquipmentSlot slot) {
        return armor.getMaterial().value().layers().get(layer).texture(slot == EquipmentSlot.LEGS);
    }

    // ---- the network

    static boolean serverHears() {
        return ClientPlayNetworking.canSend(FabricMod.ReportPayload.TYPE);
    }

    static void tellServer(Rummage.Report report) {
        ClientPlayNetworking.send(new FabricMod.ReportPayload(report));
    }

    static boolean hears(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, FabricMod.ShownPayload.TYPE);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        ServerPlayNetworking.send(player, new FabricMod.ShownPayload(shown));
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
