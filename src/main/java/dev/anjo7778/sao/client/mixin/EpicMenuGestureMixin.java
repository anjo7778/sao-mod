package dev.anjo7778.sao.client.mixin;

import dev.anjo7778.sao.client.EpicMenuGesture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Apply before the actual skinned mesh and all equipment layers render. */
@Pseudo
@Mixin(targets="yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer",remap=false)
public abstract class EpicMenuGestureMixin {
    @Redirect(method="setArmaturePose",at=@At(value="INVOKE",
        target="Lyesman/epicfight/api/model/Armature;setPose(Lyesman/epicfight/api/animation/Pose;)V"),
        require=0,remap=false)
    private void sao$gesture(Armature target,Pose original,LivingEntityPatch<?> patch,Armature armature,float partial){
        var actor=patch.getOriginal();
        var pose=EpicMenuGesture.apply(actor,target,original,partial);
        target.setPose(pose);
        if(pose!=original)EpicMenuGesture.record(actor,target,target.getPoseMatrices(),false);
    }
}
