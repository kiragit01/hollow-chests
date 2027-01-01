package chest3d;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.BooleanSupplier;

/**
 * Punchy! has hands of its own, not stopped by what stops the game's. It is asked by its API for other mods
 * (https://wiki.punchymod.com/punchy/api), by reflection: it need not be there.
 */
final class Punchy {
    private Punchy() {}

    static void ask() {
        if (!Platform.isLoaded("punchy")) return;
        try {
            Class<?> api = Class.forName("punchy.api.PunchyApi");
            // off at an open chest (its hands hidden alone, those at a clip with a model of its own were there still)
            api.getMethod("disable", String.class, BooleanSupplier.class).invoke(null, Rummage.MODID, (BooleanSupplier) () -> ChestView.current != null);
            // and no clip for the click that opens it: what is held is not used then, and the clip went on once the chest was shut
            for (Method filter : api.getMethods()) if (filter.getName().equals("filterAnimations")) {
                Class<?> type = filter.getParameterTypes()[1];
                filter.invoke(null, Rummage.MODID, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> Rummage.MODID;
                    default -> !Chest3D.opens();
                }));
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            Chest3D.LOGGER.warn("This version of Punchy cannot be kept off an open chest", e);
        }
    }
}
