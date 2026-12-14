package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** What the game's versions have differently, for Minecraft 1.20.1. */
final class Mc {
    private Mc() {}

    static ResourceLocation id(String path) {
        return new ResourceLocation(Rummage.MODID, path);
    }

    static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, int a, float u, float v, int overlay, int light,
                       float nx, float ny, float nz) {
        // all at once: one by one, the game's own wrapper for a sprite's texture coordinates forgets them
        Vector3f at = pose.pose().transformPosition(x, y, z, new Vector3f()), normal = pose.normal().transform(nx, ny, nz, new Vector3f());
        vc.vertex(at.x, at.y, at.z, r / 255f, g / 255f, b / 255f, a / 255f, u, v, overlay, light, normal.x, normal.y, normal.z);
    }

    /** A vertex of the End portal's picture: a place and nothing else. */
    static void portalVertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z) {
        vc.vertex(pose.pose(), x, y, z).endVertex();
    }

    /** Turns what faces +z to the camera. */
    static Quaternionf facingCamera() {
        return new Quaternionf(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation()).rotateY((float) Math.PI);
    }

    static float partialTick() {
        return Minecraft.getInstance().getFrameTime();
    }

    /** What a look from here to there meets. */
    static ClipContext sight(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, Minecraft.getInstance().player);
    }

    /** Whether the two stack: the same item with the same data. */
    static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameTags(a, b);
    }

    static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file.toFile());
    }

    static void write(CompoundTag tag, Path file) throws IOException {
        NbtIo.writeCompressed(tag, file.toFile());
    }

    static void writeStacks(FriendlyByteBuf b, List<ItemStack> stacks) {
        b.writeCollection(stacks, FriendlyByteBuf::writeItem);
    }

    static List<ItemStack> readStacks(FriendlyByteBuf b) {
        return b.readCollection(ArrayList::new, FriendlyByteBuf::readItem);
    }

    /** The stack as it looks from outside: the item, how many, and only what is drawn of its data. */
    static ItemStack outside(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(stack.getItem(), stack.getCount());
        CompoundTag tag = stack.getTag();
        if (tag == null) return s;
        if (tag.contains("CustomModelData", Tag.TAG_ANY_NUMERIC)) s.getOrCreateTag().put("CustomModelData", tag.get("CustomModelData").copy());
        if (tag.contains("Trim", Tag.TAG_COMPOUND)) s.getOrCreateTag().put("Trim", tag.getCompound("Trim").copy());
        if (tag.contains("SkullOwner")) s.getOrCreateTag().put("SkullOwner", tag.get("SkullOwner").copy());
        if (stack.getItem() instanceof DyeableLeatherItem dyed && dyed.hasCustomColor(stack)) dyed.setColor(s, dyed.getColor(stack));
        CompoundTag block = tag.getCompound("BlockEntityTag"), shown = new CompoundTag(); // a banner's and a shield's
        for (String key : new String[]{"Patterns", "Base"}) if (block.contains(key)) shown.put(key, block.get(key).copy());
        if (!shown.isEmpty()) s.getOrCreateTag().put("BlockEntityTag", shown);
        if (stack.getItem() instanceof PotionItem || stack.getItem() instanceof TippedArrowItem) {
            s.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, PotionUtils.getColor(stack)); // its color alone
        }
        if (stack.isEnchanted() && !s.hasFoil()) { // an enchantment of no name: the glint, and not whose
            net.minecraft.nbt.ListTag none = new net.minecraft.nbt.ListTag();
            none.add(new CompoundTag());
            s.getOrCreateTag().put("Enchantments", none);
        }
        return s;
    }

    static boolean isArmor(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.ARMOR;
    }

    /** The worn model's layers: the material with its dye, trim, glint. */
    static void drawWorn(HumanoidModel<LivingEntity> model, ArmorItem armor, ItemStack s, EquipmentSlot slot, PoseStack ps, MultiBufferSource buffers, int light) {
        boolean inner = slot == EquipmentSlot.LEGS;
        if (armor instanceof DyeableLeatherItem dyed) {
            int color = dyed.getColor(s);
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, null), (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, "overlay"), 1, 1, 1);
        } else {
            layer(model, ps, buffers, light, Platform.armorTexture(s, armor, slot, null), 1, 1, 1);
        }
        ArmorTrim.getTrim(Minecraft.getInstance().level.registryAccess(), s).ifPresent(trim -> {
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                    .getSprite(inner ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial()));
            model.renderToBuffer(ps, sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet())), light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        });
        if (s.hasFoil()) model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
    }

    private static void layer(HumanoidModel<LivingEntity> model, PoseStack ps, MultiBufferSource buffers, int light, ResourceLocation texture, float r, float g, float b) {
        model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY, r, g, b, 1);
    }

    // ---- for the demo

    static void connect(String address) {
        ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(address), new ServerData("demo", address, false), false);
    }

    /** The world of this name; a new flat one if there is none. */
    static void openWorld(String name, LevelSettings settings, WorldOptions options) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().loadLevel(new TitleScreen(), name);
        else mc.createWorldOpenFlows().createFreshLevel(name, settings, options,
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    /** An item in a block's data. */
    static String stackNbt(int slot, String item, int count) {
        return "{Slot:" + slot + "b,id:\"" + item + "\",Count:" + count + "b}";
    }
}
