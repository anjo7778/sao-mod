package dev.anjo7778.sao.client.mixin;

import dev.anjo7778.sao.client.RpgCameraControls;
import dev.anjo7778.sao.simulation.CameraProfile;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only modify vanilla rear camera distance. Retain vanilla obstruction rays and
 * immediate inward collision response. No effect on Epic Fight, first person or front view. */
@Mixin(Camera.class)
public abstract class RpgCameraMixin {
    @Shadow private Entity entity;
    @Unique private float sao$previous=-1;
    @Unique private long sao$last;
    @Unique private Entity sao$owner;
    @Inject(method="setup",at=@At("HEAD"))
    private void sao$reset(BlockGetter level,Entity actor,boolean detached,boolean reverse,float partial,CallbackInfo ci){
        if(actor!=sao$owner||!detached||reverse||!RpgCameraControls.nativeActive(actor)){
            sao$previous=-1;sao$last=0;sao$owner=actor;
        }
    }
    @ModifyArg(method="setup",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"),index=0)
    private float sao$distance(float vanilla){return RpgCameraControls.nativeActive(entity)?RpgCameraControls.distance():vanilla;}
    @Inject(method="getMaxZoom",at=@At("RETURN"),cancellable=true)
    private void sao$recover(float requested,CallbackInfoReturnable<Float> cir){
        if(!RpgCameraControls.nativeActive(entity))return;
        long now=System.nanoTime();
        float safe=CameraProfile.recover(sao$previous,cir.getReturnValueF(),sao$last==0?0:(now-sao$last)/1e9);
        sao$previous=safe;sao$last=now;cir.setReturnValue(safe);
    }
}
