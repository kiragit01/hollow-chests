package chest3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/** Armor in a chest: it lies as the model it is worn with. */
final class Armor {
    @Nullable private static ArmorModelSet<HumanoidModel<HumanoidRenderState>> models;
    /** A wearer who stands still. */
    private static final HumanoidRenderState STILL = new HumanoidRenderState();

    private Armor() {}

    /** By the chest renderer, whenever it is made. */
    static void bake(BlockEntityRendererProvider.Context context) {
        models = ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.entityModelSet(), Still::new);
    }

    /** Its parts where they are made, whatever the wearer does. */
    private static final class Still extends HumanoidModel<HumanoidRenderState> {
        Still(net.minecraft.client.model.geom.ModelPart root) {
            super(root);
        }

        @Override
        public void setupAnim(HumanoidRenderState state) {
            resetPose();
        }
    }

    /** Where the armor is worn; null when it is not plain humanoid armor (an animal's, wings, a head). */
    @Nullable
    static EquipmentSlot slot(ItemStack s) {
        Equippable worn = s.get(DataComponents.EQUIPPABLE);
        if (worn == null || models == null || worn.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR || worn.assetId().isEmpty()) return null;
        return Mc.equipment().get(worn.assetId().get()).getLayers(layers(worn.slot())).isEmpty() ? null : worn.slot();
    }

    private static EquipmentClientInfo.LayerType layers(EquipmentSlot slot) {
        return slot == EquipmentSlot.LEGS ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS : EquipmentClientInfo.LayerType.HUMANOID;
    }

    /** Armor as it is worn (material layers, dye, trim, glint), lying on its back, the piece's middle at the origin. */
    static void draw(PoseStack ps, SubmitNodeCollector buffers, int light, ItemStack s, EquipmentSlot slot, float size) {
        Equippable worn = s.get(DataComponents.EQUIPPABLE);
        if (worn == null || models == null || worn.assetId().isEmpty()) return;
        float middle = switch (slot) { // of the piece, in model pixels down from the neck
            case HEAD -> -4;
            case CHEST -> 6;
            case LEGS -> 16;
            default -> 21;
        };
        ps.rotate(Axis.XP.rotationDegrees(90)); // the model's front (-z) up
        ps.scale(-size, -size, size); // model space is y down
        ps.translate(0, -middle / 16, 0);
        Mc.equipmentRenderer().renderLayers(layers(slot), worn.assetId().get(), models.get(slot), STILL, s, ps, buffers, light, 0);
    }
}
