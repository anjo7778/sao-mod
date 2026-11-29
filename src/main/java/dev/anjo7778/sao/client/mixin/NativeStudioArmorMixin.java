package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.ContourRig;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The actual vanilla armor pass retains its material, trim and glint
 * consumers. Only the baked stock part's emitted vertices are fitted. */
@Mixin(HumanoidArmorLayer.class)
public abstract class NativeStudioArmorMixin {
    @Inject(method="renderArmorPiece",at=@At("HEAD"))
    private void sao$fit(PoseStack stack,MultiBufferSource buffers,LivingEntity actor,EquipmentSlot slot,int light,HumanoidModel<?> model,CallbackInfo ci){
        ContourRig.bindArmor(model,actor,slot);
    }
    @Inject(method="renderArmorPiece",at=@At("RETURN"))
    private void sao$clear(PoseStack stack,MultiBufferSource buffers,LivingEntity actor,EquipmentSlot slot,int light,HumanoidModel<?> model,CallbackInfo ci){
        ContourRig.clearArmor(model);
    }
}
