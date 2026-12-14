package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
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
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** What the game's versions have differently, for Minecraft 1.21.1. The ports (ports/) bring a file of this name of their own. */
final class Mc {
    private Mc() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Rummage.MODID, path);
    }

    static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, int a, float u, float v, int overlay, int light,
                       float nx, float ny, float nz) {
        // all at once: one by one, the game's own wrapper for a sprite's texture coordinates forgets them (NeoForge has that mended)
        Vector3f at = pose.pose().transformPosition(x, y, z, new Vector3f()), normal = pose.transformNormal(nx, ny, nz, new Vector3f());
        vc.addVertex(at.x, at.y, at.z, a << 24 | r << 16 | g << 8 | b, u, v, overlay, light, normal.x, normal.y, normal.z);
    }

    /** A vertex of the End portal's picture: a place and nothing else. */
    static void portalVertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z) {
        vc.addVertex(pose, x, y, z);
    }

    /** Turns what faces +z to the camera. */
    static Quaternionf facingCamera() {
        return Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
    }

    static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    /** What a look from here to there meets. */
    static ClipContext sight(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty());
    }

    /** Whether the two stack: the same item with the same data. */
    static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
    }

    static void write(CompoundTag tag, Path file) throws IOException {
        NbtIo.writeCompressed(tag, file);
    }

    static void writeStacks(FriendlyByteBuf b, List<ItemStack> stacks) {
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode((RegistryFriendlyByteBuf) b, stacks);
    }

    static List<ItemStack> readStacks(FriendlyByteBuf b) {
        return ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode((RegistryFriendlyByteBuf) b);
    }

    /** The stack as it looks from outside: the item, how many, and only those of its components that are drawn. */
    static ItemStack outside(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(stack.getItem(), stack.getCount());
        for (DataComponentType<?> drawn : List.of(DataComponents.DYED_COLOR, DataComponents.TRIM, DataComponents.CUSTOM_MODEL_DATA, DataComponents.BANNER_PATTERNS,
                DataComponents.BASE_COLOR, DataComponents.PROFILE, DataComponents.UNBREAKABLE)) copy(drawn, stack, s);
        if (stack.hasFoil()) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null) s.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(potion.getColor()), List.of())); // its color alone
        return s;
    }

    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        to.set(type, from.get(type));
    }

    static boolean isArmor(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    /** The worn model's layers: materials with their dyes, trim, glint. */
    static void drawWorn(HumanoidModel<LivingEntity> model, ArmorItem armor, ItemStack s, EquipmentSlot slot, PoseStack ps, MultiBufferSource buffers, int light) {
        boolean inner = slot == EquipmentSlot.LEGS;
        for (int i = 0; i < armor.getMaterial().value().layers().size(); i++) {
            int color = Platform.armorTint(s, armor, i);
            if (color == 0) continue;
            model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorCutoutNoCull(Platform.armorTexture(s, armor, i, slot))), light, OverlayTexture.NO_OVERLAY, color);
        }
        ArmorTrim trim = s.get(DataComponents.TRIM);
        if (trim != null) {
            TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET)
                    .getSprite(inner ? trim.innerTexture(armor.getMaterial()) : trim.outerTexture(armor.getMaterial()));
            model.renderToBuffer(ps, sprite.wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal()))), light,
                    OverlayTexture.NO_OVERLAY);
        }
        if (s.hasFoil()) model.renderToBuffer(ps, buffers.getBuffer(RenderType.armorEntityGlint()), light, OverlayTexture.NO_OVERLAY);
    }

    // ---- for the demo

    static void connect(String address) {
        ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(address), new ServerData("demo", address, ServerData.Type.OTHER), false, null);
    }

    /** The world of this name; a new flat one if there is none. */
    static void openWorld(String name, LevelSettings settings, WorldOptions options) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().openWorld(name, () -> mc.setScreen(new TitleScreen()));
        else mc.createWorldOpenFlows().createFreshLevel(name, settings, options,
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** An item in a block's data. */
    static String stackNbt(int slot, String item, int count) {
        return "{Slot:" + slot + "b,id:\"" + item + "\",count:" + count + "}";
    }
}
