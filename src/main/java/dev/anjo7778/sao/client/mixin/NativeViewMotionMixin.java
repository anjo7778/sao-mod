package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.anjo7778.sao.client.HumanoidMotionRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Subtle view movement from the same gait controller. Does not alter aim,
 * world coordinates, FOV, collision or the user's view-bobbing setting. */
@Mixin(GameRenderer.class)
public abstract class NativeViewMotionMixin {
    @Inject(method="bobView",at=@At("HEAD"),cancellable=true)
    private void sao$nativeView(PoseStack pose,float partial,CallbackInfo ci){
        var c=Minecraft.getInstance();var player=c.player;
        if(player==null||c.getCameraEntity()!=player||!c.options.getCameraType().isFirstPerson()
            ||!HumanoidMotionRenderer.enabled(player))return;
        var base=HumanoidMotionRenderer.sample(player,partial);
        var mode=HumanoidMotionRenderer.mode(player);
        boolean moving=switch(mode){
            case WALK,RUN,STRAFE,BACKPEDAL,CROUCH_WALK->true;
            default->false;
        };
        if(moving){
            pose.translate(base.body().y()*.025,-base.bob()*.013,0);
            pose.mulPose(Axis.ZP.rotationDegrees(base.body().z()*2.0f));
            pose.mulPose(Axis.XP.rotationDegrees(base.body().y()*.85f));
        }
        ci.cancel();
    }
}
