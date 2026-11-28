package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.anjo7778.sao.client.HumanoidMotionRenderer;
import dev.anjo7778.sao.client.SwordPoseRenderer;
import dev.anjo7778.sao.simulation.WeaponRules;
import dev.anjo7778.sao.world.WeaponItems;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replace only the supported sword's first-person swing/equip transform.
 * Native baked item rendering, textures, menu free-hand gestures and other items are preserved. */
@Mixin(ItemInHandRenderer.class)
public abstract class FirstPersonSwordMixin {
    @Shadow public abstract void renderItem(LivingEntity actor,ItemStack item,ItemDisplayContext context,
        boolean leftHand,PoseStack pose,MultiBufferSource buffers,int light);

    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void sao$nativeSword(AbstractClientPlayer player,float partial,float pitch,InteractionHand hand,
        float vanillaSwing,ItemStack item,float equip,PoseStack pose,MultiBufferSource buffers,int light,CallbackInfo ci){
        if(hand!=InteractionHand.MAIN_HAND||!HumanoidMotionRenderer.enabled(player)||player.isUsingItem()
            ||player.isInvisible()||!ItemStack.matches(item,player.getMainHandItem())
            ||WeaponItems.classify(item)!=WeaponRules.Family.SWORD
            ||WeaponItems.resolve(item,player.getOffhandItem()).style()!=WeaponRules.Style.SINGLE)return;
        var base=HumanoidMotionRenderer.sample(player,partial);
        var action=SwordPoseRenderer.frame(player,partial);
        boolean left=player.getMainArm()==HumanoidArm.LEFT;
        float side=left?-1:1;
        float weight=action==null?0:action.weight();
        float sweep=action==null?0:action.y()*weight;
        float raise=action==null?0:Math.max(-1.2f,Math.min(2.0f,-action.x()-.43f))*weight;
        float roll=action==null?0:action.z()*weight;
        pose.pushPose();
        try{
            pose.translate(side*(.53-.17*sweep),-.49-base.bob()*.015+.12*raise,-.76-.09*weight);
            pose.mulPose(Axis.YP.rotationDegrees(side*(38+33*sweep)));
            pose.mulPose(Axis.XP.rotationDegrees(-6-24*raise));
            pose.mulPose(Axis.ZP.rotationDegrees(side*(6+24*roll+base.body().z()*12)));
            renderItem(player,item,left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                left,pose,buffers,light);
        }finally{pose.popPose();}
        ci.cancel();
    }
}
