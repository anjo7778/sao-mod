package dev.anjo7778.sao.client.mixin;

import dev.anjo7778.sao.client.SkillWheelControls;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Consume only wheel-owned motion, before it reaches vanilla/Epic Fight aim. */
@Mixin(value=MouseHandler.class,priority=1100)
public abstract class SkillWheelMouseMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Inject(method="onPress(JIII)V",at=@At("HEAD"),cancellable=true)
    private void sao$modifier(long window,int button,int action,int mods,CallbackInfo ci){
        if(SkillWheelControls.mouse(window,button,action)||dev.anjo7778.sao.client.NativeGuardControls.mouse(window,button,action))ci.cancel();
    }
    @Inject(method="onMove(JDD)V",at=@At("TAIL"))
    private void sao$rawMove(long window,double x,double y,CallbackInfo ci){
        if(SkillWheelControls.motion(accumulatedDX,accumulatedDY)){accumulatedDX=0;accumulatedDY=0;}
    }
}
