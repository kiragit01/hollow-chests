package chest3d;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The light spot under a shader pack (ChestView#drawGlow). A pack takes the game's emissive see-through kind for a light
 * of its own, bright and solid. So there it is drawn as the cracks on a block being broken are, through the pack's
 * program for marks on blocks (as Tremor's oil): Photon and BSL take that mark's texture alone, no colour of its
 * vertices, and blend it with what is under it as the game's cracks, twice the two. The spot is a texture of greys and
 * tints over a half grey: under its middle the floor is lit up a part, at its edge left as it is.
 */
final class SpotType extends RenderType {
    private SpotType() {
        super(null, null, null, 0, false, false, null, null);
    }

    /** How much the spot's middle adds to what is under it (1: twice as bright). */
    private static final float STRENGTH = 0.45f;
    @Nullable private static RenderType warm, red;

    /** The spot's kind under a pack: warm, or red (the chest full). */
    static RenderType of(boolean noRoom) {
        if (warm == null) {
            warm = make("spot_warm", 1, 0.92f, 0.75f);
            red = make("spot_red", 1, 0.3f, 0.2f);
        }
        return noRoom ? red : warm;
    }

    private static RenderType make(String name, float r, float g, float b) {
        int size = 64;
        NativeImage image = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double d = Math.hypot(x + 0.5 - size / 2.0, y + 0.5 - size / 2.0) / (size / 2.0);
                float k = (float) (d >= 1 ? 0 : (1 - d) * (1 - d)) * STRENGTH; // the soft fall of the game's spot
                image.setPixelRGBA(x, y, 0xFF000000 | grey(k * b) << 16 | grey(k * g) << 8 | grey(k * r)); // as ABGR
            }
        }
        ResourceLocation id = Stacks.id(name);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        return create(Rummage.MODID + "_" + name, DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 256, false, false, CompositeState.builder()
                .setShaderState(RENDERTYPE_CRUMBLING_SHADER)
                .setTextureState(new TextureStateShard(id, true, false))
                .setTransparencyState(CRUMBLING_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE)
                .setLayeringState(POLYGON_OFFSET_LAYERING)
                .createCompositeState(false));
    }

    /** The grey that, doubled times what is under it, adds {@code k} of it. */
    private static int grey(float k) {
        return Math.min(255, Math.round((1 + k) / 2 * 255));
    }
}
