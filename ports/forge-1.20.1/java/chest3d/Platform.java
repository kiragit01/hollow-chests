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
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import org.lwjgl.glfw.GLFW;

/** What the mod needs of its loader, for Forge on Minecraft 1.20.1. The client's side. */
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

    static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random, @Nullable net.minecraft.core.BlockPos pos) {
        var level = Minecraft.getInstance().level;
        if (model instanceof ForgeClient.BarrelModel barrel) model = barrel.original(); // its own, not nothing while open
        ModelData known = pos == null || level == null ? null : level.getModelDataManager().getAt(pos);
        ModelData data = pos == null || level == null ? ModelData.EMPTY : model.getModelData(level, pos, state, known == null ? ModelData.EMPTY : known);
        return model.getQuads(state, side, random, data, null);
    }

    /** Whether armor is worn with {@code model}, and not with one of its mod's own. */
    static boolean wornWith(HumanoidModel<LivingEntity> model, ItemStack s, EquipmentSlot slot) {
        return ForgeHooksClient.getArmorModel(ForgeClient.player(), s, slot, model) == model;
    }

    /** {@code layer}: null, or the "overlay" that dyed armor has over it. */
    static ResourceLocation armorTexture(ItemStack s, ArmorItem armor, EquipmentSlot slot, @Nullable String layer) {
        ResourceLocation material = new ResourceLocation(armor.getMaterial().getName()); // a mod's with its namespace
        String plain = material.getNamespace() + ":textures/models/armor/" + material.getPath() + "_layer_" + (slot == EquipmentSlot.LEGS ? 2 : 1)
                + (layer == null ? "" : "_" + layer) + ".png";
        return new ResourceLocation(ForgeHooksClient.getArmorTexture(ForgeClient.player(), s, plain, slot, layer));
    }

    // ---- the network

    /** Whether the server has the mod. */
    static boolean serverHears() {
        return Minecraft.getInstance().getConnection() != null && ForgeMod.CHANNEL.isRemotePresent(Minecraft.getInstance().getConnection().getConnection());
    }

    static void tellServer(Rummage.Report report) {
        ForgeMod.CHANNEL.sendToServer(report);
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> (e.phase == TickEvent.Phase.START ? before : after).run());
    }

    static void onFrame(Runnable before, Runnable after) {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent e) -> (e.phase == TickEvent.Phase.START ? before : after).run());
    }
}
