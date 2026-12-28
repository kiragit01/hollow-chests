package chest3d.mixin;

import chest3d.Hooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game has one action a key: ours for an open chest would take Tab from the list of players. The chest's screen asks them itself. */
@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
    @WrapOperation(method = "resetMapping", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object hollowchests$leave(Map<Object, Object> map, Object key, Object mapping, Operation<Object> put) {
        return Hooks.onScreen((KeyMapping) mapping) ? null : put.call(map, key, mapping);
    }
}
