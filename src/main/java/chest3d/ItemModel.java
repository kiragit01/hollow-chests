package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/**
 * The model an item lying in a chest is drawn with, as far as its box is measured by it ({@link Pile.Look}), whatever
 * the game's version has for it; see {@link Mc#model}. {@code solid}: a block's and not a sprite. {@code byCode}:
 * drawn by code, it has no faces. {@code pose}: how the item frame's display puts the model, corner at the origin.
 */
record ItemModel(boolean solid, boolean byCode, Consumer<PoseStack> pose, List<Face> faces) {
    /** {@code outer}: on the side of the model's block, where a neighbour would hide it. */
    record Face(Direction side, boolean outer, Vector3f[] corners, SpriteContents sprite) {}
}
