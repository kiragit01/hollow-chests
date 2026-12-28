package chest3d;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** What the mod needs of its loader, for NeoForge. The client's side. The ports bring a file of this name of their own. */
final class Platform {
    private Platform() {}

    static boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    /** {@code onScreen}: for an open chest, else for the game itself; {@code ctrl}: with Ctrl. */
    static KeyMapping key(String name, int code, boolean onScreen, boolean ctrl) {
        return new KeyMapping("key." + Rummage.MODID + "." + name, onScreen ? KeyConflictContext.GUI : KeyConflictContext.IN_GAME, ctrl ? KeyModifier.CONTROL : KeyModifier.NONE, InputConstants.Type.KEYSYM, code, "key.categories." + Rummage.MODID);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return mapping.getKey();
    }

    /** Whether what the key is to be pressed with, as set in Controls, was held ({@code modifiers}: the game's); a key by itself: whatever was. */
    static boolean with(KeyMapping mapping, int modifiers) {
        return switch (mapping.getKeyModifier()) {
            case CONTROL -> (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0; // (Cmd on a Mac)
            case SHIFT -> (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            case ALT -> (modifiers & GLFW.GLFW_MOD_ALT) != 0;
            case NONE -> true;
        };
    }

    static net.minecraft.network.chat.Component nameOf(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage();
    }

    // ---- drawing

    /** A block model's faces on one side. */
    static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random, @Nullable net.minecraft.core.BlockPos pos) {
        var level = Minecraft.getInstance().level;
        if (model instanceof NeoForgeClient.BarrelModel barrel) model = barrel.original(); // its own, not nothing while open
        ModelData data = pos == null || level == null ? ModelData.EMPTY : model.getModelData(level, pos, state, level.getModelData(pos));
        return model.getQuads(state, side, random, data, null);
    }

    /** Whether armor is worn with {@code model}, and not with one of its mod's own. */
    static boolean wornWith(HumanoidModel<LivingEntity> model, ItemStack s, EquipmentSlot slot) {
        return ClientHooks.getArmorModel(Minecraft.getInstance().player, s, slot, model) == model;
    }

    /** 0: the layer is not drawn. */
    static int armorTint(ItemStack s, ArmorItem armor, int layer) {
        IClientItemExtensions extensions = IClientItemExtensions.of(s);
        return extensions.getArmorLayerTintColor(s, Minecraft.getInstance().player, armor.getMaterial().value().layers().get(layer), layer, extensions.getDefaultDyeColor(s));
    }

    static ResourceLocation armorTexture(ItemStack s, ArmorItem armor, int layer, EquipmentSlot slot) {
        return ClientHooks.getArmorTexture(Minecraft.getInstance().player, s, armor.getMaterial().value().layers().get(layer), slot == EquipmentSlot.LEGS, slot);
    }

    // ---- the network

    /** Whether the server has the mod. */
    static boolean serverHears() {
        return Minecraft.getInstance().getConnection() != null && Minecraft.getInstance().getConnection().hasChannel(NeoForgeMod.ReportPayload.TYPE);
    }

    static void tellServer(Rummage.Report report) {
        PacketDistributor.sendToServer(new NeoForgeMod.ReportPayload(report));
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> before.run());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> after.run());
    }

    static void onFrame(Runnable before, Runnable after) {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> before.run());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> after.run());
    }
}
