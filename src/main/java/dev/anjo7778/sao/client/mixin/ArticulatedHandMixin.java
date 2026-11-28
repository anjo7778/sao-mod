package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.ArticulatedRig;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Apply the distal wrist/forearm transform after the native wide/slim hand transform. */
@Mixin(PlayerModel.class)
public abstract class ArticulatedHandMixin {
    @Inject(method="translateToHand",at=@At("TAIL"))
    private void sao$hand(HumanoidArm arm,PoseStack pose,CallbackInfo ci){
        ArticulatedRig.hand((PlayerModel<?>)(Object)this,arm,pose);
    }
}
