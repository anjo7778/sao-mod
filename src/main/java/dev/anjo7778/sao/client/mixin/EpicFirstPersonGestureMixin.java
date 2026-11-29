package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.EpicMenuGesture;
import dev.anjo7778.sao.client.EpicContourMesh;
import net.minecraft.client.renderer.RenderType;
import yesman.epicfight.client.mesh.HumanoidMesh;
import yesman.epicfight.api.client.model.SkinnedMesh;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;

/** Epic Fight's POV path calculates its own matrices, not setArmaturePose. */
@Pseudo
@Mixin(targets="yesman.epicfight.client.renderer.FirstPersonRenderer",remap=false)
public abstract class EpicFirstPersonGestureMixin {
    @Redirect(method="render",at=@At(value="INVOKE",
        target="Lyesman/epicfight/client/mesh/HumanoidMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
        require=0,remap=false)
    private void sao$weightedPov(HumanoidMesh mesh,PoseStack stack,MultiBufferSource buffers,RenderType type,int light,float r,float g,float b,float alpha,int overlay,Armature armature,OpenMatrix4f[] poses,
            LocalPlayer actor,LocalPlayerPatch patch,LivingEntityRenderer<?,?> renderer,MultiBufferSource originalBuffer,PoseStack originalStack,int packedLight,float partial){
        if(!EpicContourMesh.draw(actor,mesh,stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses,true))
            mesh.draw(stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses);
    }
    @Redirect(method="render",at=@At(value="INVOKE",
        target="Lyesman/epicfight/api/client/model/SkinnedMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
        require=0,remap=false)
    private void sao$weightedPovBase(SkinnedMesh mesh,PoseStack stack,MultiBufferSource buffers,RenderType type,int light,float r,float g,float b,float alpha,int overlay,Armature armature,OpenMatrix4f[] poses,
            LocalPlayer actor,LocalPlayerPatch patch,LivingEntityRenderer<?,?> renderer,MultiBufferSource originalBuffer,PoseStack originalStack,int packedLight,float partial){
        if(!EpicContourMesh.draw(actor,mesh,stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses,true))
            mesh.draw(stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses);
    }
    @Redirect(method="render",at=@At(value="INVOKE",
        target="Lyesman/epicfight/api/model/Armature;getPoseAsTransformMatrix(Lyesman/epicfight/api/animation/Pose;Z)[Lyesman/epicfight/api/utils/math/OpenMatrix4f;"),
        require=0,remap=false)
    private OpenMatrix4f[] sao$gesture(Armature target,Pose original,boolean origin,LocalPlayer actor,
            LocalPlayerPatch patch,LivingEntityRenderer<?,?> renderer,MultiBufferSource buffer,PoseStack stack,int light,float partial){
        var pose=EpicMenuGesture.apply(actor,target,original,partial);
        var matrices=target.getPoseAsTransformMatrix(pose,origin);
        if(pose!=original)EpicMenuGesture.record(actor,target,matrices,true);
        return matrices;
    }
}
