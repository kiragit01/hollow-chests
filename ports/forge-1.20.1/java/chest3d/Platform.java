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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** What the mod needs of its loader, for Forge on Minecraft 1.20.1. All of it the client's but {@link #hears} and {@link #tell}. */
final class Platform {
    private Platform() {}

    static boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    static KeyMapping turnKey() {
        return new KeyMapping("key." + Rummage.MODID + ".turn", KeyConflictContext.GUI, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories." + Rummage.MODID);
    }

    static InputConstants.Key keyOf(KeyMapping mapping) {
        return mapping.getKey();
    }

    // ---- drawing

    static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random) {
        return model.getQuads(state, side, random, ModelData.EMPTY, null);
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

    static boolean hears(ServerPlayer player) {
        return ForgeMod.CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void tell(ServerPlayer player, Rummage.Shown shown) {
        ForgeMod.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), shown);
    }

    // ---- for the demo

    static void onTick(Runnable before, Runnable after) {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> (e.phase == TickEvent.Phase.START ? before : after).run());
    }

    static void onFrame(Runnable before, Runnable after) {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent e) -> (e.phase == TickEvent.Phase.START ? before : after).run());
    }
}
