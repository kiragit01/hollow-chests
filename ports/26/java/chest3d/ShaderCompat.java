package chest3d;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** Shader packs (Iris). Bound by reflection once: the mod is built and runs without Iris. */
final class ShaderCompat {
    private static final MethodHandle PACK_IN_USE = api("isShaderPackInUse");

    private ShaderCompat() {}

    /** Photon or BSL in use, for the light spot (the root's ShaderCompat): not looked at on 26, see SpotType there. */
    static boolean marksOnly() {
        return false;
    }

    static boolean packInUse() {
        try {
            return PACK_IN_USE != null && (boolean) PACK_IN_USE.invoke();
        } catch (Throwable t) {
            return false;
        }
    }

    /** The game itself keeps what is submitted until it is drawn: there is no marking it as an entity's. */
    static SubmitNodeCollector asEntities(SubmitNodeCollector given) {
        return given;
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
}
