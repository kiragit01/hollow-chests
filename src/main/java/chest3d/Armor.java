package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/** Armor in a chest: it lies as the model it is worn with. */
final class Armor {
    /** Outer: helmet, chestplate, boots; inner: leggings. */
    @Nullable private static HumanoidModel<LivingEntity> outer, inner;

    private Armor() {}

    /** By the chest renderer, whenever it is made. */
    static void bake(BlockEntityRendererProvider.Context context) {
        outer = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        inner = new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
        // a model is a child's until its renderer says otherwise: drawn half size, drawn toward its feet
        outer.young = inner.young = false;
    }

    /** Where the armor is worn; null when it is not plain humanoid armor (an animal's, or with a model of the mod's own). */
    @Nullable
    static EquipmentSlot slot(ItemStack s) {
        return s.getItem() instanceof ArmorItem armor && model(s, armor.getEquipmentSlot()) != null ? armor.getEquipmentSlot() : null;
    }

    @Nullable
    private static HumanoidModel<LivingEntity> model(ItemStack s, EquipmentSlot slot) {
        if (!Mc.isArmor(slot) || outer == null || inner == null || Minecraft.getInstance().player == null) return null;
        HumanoidModel<LivingEntity> model = slot == EquipmentSlot.LEGS ? inner : outer;
        // shortcut: armor with a model of its mod's own (posed by its wearer) lies as its item sprite; pose such models when they matter.
        return Platform.wornWith(model, s, slot) ? model : null;
    }

    /** Armor as it is worn (material layers, dye, trim, glint), lying on its back, the piece's middle at the origin. */
    static void draw(PoseStack ps, MultiBufferSource buffers, int light, ItemStack s, EquipmentSlot slot, float size) {
        HumanoidModel<LivingEntity> model = model(s, slot);
        if (model == null || !(s.getItem() instanceof ArmorItem armor)) return;
        model.setAllVisible(false);
        switch (slot) {
            case HEAD -> model.head.visible = model.hat.visible = true;
            case CHEST -> model.body.visible = model.rightArm.visible = model.leftArm.visible = true;
            case LEGS -> model.body.visible = model.rightLeg.visible = model.leftLeg.visible = true;
            default -> model.rightLeg.visible = model.leftLeg.visible = true;
        }
        lay(ps, slot, size);
        Mc.drawWorn(model, armor, s, slot, ps, buffers, light);
    }

    /** The worn model on its back, the piece's middle at the origin. */
    private static void lay(PoseStack ps, EquipmentSlot slot, float size) {
        float middle = switch (slot) { // of the piece, in model pixels down from the neck
            case HEAD -> -4;
            case CHEST -> 6;
            case LEGS -> 16;
            default -> 21;
        };
        ps.mulPose(Axis.XP.rotationDegrees(90)); // the model's front (-z) up
        ps.scale(-size, -size, size); // model space is y down
        ps.translate(0, -middle / 16, 0);
    }
}
