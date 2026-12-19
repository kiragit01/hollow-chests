package chest3d;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * Shader packs (Iris, and Oculus, which keeps Iris's classes). A pack smooths the picture over several frames (TAA)
 * and leaves out of that only what it knows to move: entities and the hand. The chest is a block entity, so what moves
 * in it (items, the arms) would smear behind itself. {@link #asEntities} hands the pack that drawing as an entity's.
 * Bound by reflection once: the mod is built and runs without Iris; anything missing leaves the drawing as it was.
 */
final class ShaderCompat {
    private static final MethodHandle PACK_IN_USE = api("isShaderPackInUse"), SHADOW_PASS = api("isRenderingShadowPass");
    private static final MethodHandle AS_ENTITY = asEntity();
    private static final MethodHandle PACK_NAME = packName();

    private ShaderCompat() {}

    /**
     * The buffers to draw moving things with from a block entity renderer, given that renderer's own buffers: under a
     * pack the level's, with every render type marked as an entity's; else (and for the pack's shadow pass, which has
     * buffers and a camera of its own) the given ones.
     */
    static boolean packInUse() {
        return call(PACK_IN_USE);
    }

    /**
     * Whether the pack in use is Photon or BSL: they draw the game's emissive see-through kind bright and solid, and its
     * light spot is drawn there as the marks on a block are ({@link SpotType}). Other packs draw it as the game does.
     */
    static boolean marksOnly() {
        if (PACK_NAME == null || !call(PACK_IN_USE)) return false;
        try {
            String name = String.valueOf(PACK_NAME.invoke()).toLowerCase(java.util.Locale.ROOT);
            return name.contains("photon") || name.contains("bsl");
        } catch (Throwable t) {
            return false;
        }
    }

    static MultiBufferSource asEntities(MultiBufferSource given) {
        if (AS_ENTITY == null || !call(PACK_IN_USE) || call(SHADOW_PASS)) return given;
        MultiBufferSource level = Minecraft.getInstance().renderBuffers().bufferSource();
        return type -> {
            try {
                return level.getBuffer((RenderType) AS_ENTITY.invoke(type));
            } catch (Throwable t) {
                return given.getBuffer(type);
            }
        };
    }

    private static boolean call(MethodHandle handle) {
        try {
            return handle != null && (boolean) handle.invoke();
        } catch (Throwable t) {
            return false;
        }
    }

    /** {@code IrisApi.getInstance().<name>()} with the instance bound, or null without Iris. */
    private static MethodHandle api(String name) {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().findVirtual(api, name, MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable t) {
            return null;
        }
    }

    /** {@code Iris.getCurrentPackName()}, or null without Iris. */
    private static MethodHandle packName() {
        for (String iris : new String[]{"net.irisshaders.iris.Iris", "net.coderbot.iris.Iris"}) {
            try {
                return MethodHandles.publicLookup().findStatic(Class.forName(iris), "getCurrentPackName", MethodType.methodType(String.class));
            } catch (Throwable t) {
                // the next, or none
            }
        }
        return null;
    }

    /** Iris's own marking of an entity's render types (as its entity render dispatcher mixin does), or null. */
    private static MethodHandle asEntity() {
        try {
            Class<?> wrapped = Class.forName("net.irisshaders.iris.layer.OuterWrappedRenderType");
            Object shard = Class.forName("net.irisshaders.iris.layer.EntityRenderStateShard").getField("INSTANCE").get(null);
            MethodHandle wrap = MethodHandles.publicLookup().findStatic(wrapped, "wrapExactlyOnce",
                    MethodType.methodType(wrapped, String.class, RenderType.class, RenderStateShard.class));
            return MethodHandles.insertArguments(MethodHandles.insertArguments(wrap, 2, shard), 0, "iris:entity");
        } catch (Throwable t) {
            return null;
        }
    }
}
