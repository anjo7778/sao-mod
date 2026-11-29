package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.AvatarGeometry;
import dev.anjo7778.sao.client.AvatarLooks;
import dev.anjo7778.sao.client.EpicSkinRelief;
import dev.anjo7778.sao.client.EpicContourMesh;
import net.minecraft.client.renderer.RenderType;
import yesman.epicfight.api.client.model.SkinnedMesh;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/** Optional pinned Epic Fight renderer adapter. No second skeleton/attack owner.
 * Head/chest transforms follow the same matrix convention as Epic Fight's head
 * and cape layers. Missing hooks are caught by the real client acceptance gate. */
@Pseudo
@Mixin(targets="yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer",remap=false)
public abstract class EpicAvatarGeometryMixin {
    @Redirect(method="render(Lnet/minecraft/world/entity/LivingEntity;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
        at=@At(value="INVOKE",target="Lyesman/epicfight/api/client/model/SkinnedMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
        require=0,remap=false)
    private void sao$weightedSkin(SkinnedMesh mesh,PoseStack stack,MultiBufferSource buffers,RenderType type,int light,float r,float g,float b,float alpha,int overlay,Armature armature,OpenMatrix4f[] poses,
            LivingEntity actor,LivingEntityPatch<?> patch,LivingEntityRenderer<?,?> renderer,MultiBufferSource outer,PoseStack outerStack,int packedLight,float partial){
        if(actor instanceof AbstractClientPlayer player&&EpicContourMesh.draw(player,mesh,stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses,false))return;
        mesh.draw(stack,buffers,type,light,r,g,b,alpha,overlay,armature,poses);
    }
    @Inject(method="mulPoseStack",at=@At("TAIL"),remap=false,require=0)
    private void sao$scale(PoseStack pose,Armature armature,LivingEntity actor,LivingEntityPatch<?> patch,float partial,CallbackInfo ci){
        AvatarGeometry.scale(actor,pose);
    }
    @Inject(method="renderLayer",at=@At("HEAD"),remap=false,require=0)
    private void sao$begin(LivingEntityRenderer<?,?> renderer,LivingEntityPatch<?> patch,LivingEntity actor,OpenMatrix4f[] poses,
            MultiBufferSource buffers,PoseStack pose,int light,float partial,CallbackInfo ci){
        AvatarGeometry.beginEpicLayers();EpicContourMesh.beginLayers(actor,pose);
    }
    @Inject(method="renderLayer",at=@At("TAIL"),remap=false,require=0)
    private void sao$geometry(LivingEntityRenderer<?,?> renderer,LivingEntityPatch<?> patch,LivingEntity actor,OpenMatrix4f[] poses,
            MultiBufferSource buffers,PoseStack pose,int light,float partial,CallbackInfo ci){
        try{
            boolean weighted=EpicContourMesh.weightedLayers();
            if(!weighted&&actor instanceof AbstractClientPlayer player&&!EpicSkinRelief.failed())EpicSkinRelief.render(player,patch.getArmature(),poses,pose,buffers,light);
            var a=AvatarLooks.forActor(actor);
            if(!a.hasGeometry()||poses==null||poses.length<=9||poses[8]==null||poses[9]==null)return;
            boolean drawn=false;
            // Capture the same posed torso transform used by the attachment
            // renderer, before entering the separate head coordinate frame.
            org.joml.Matrix4f bodyMatrix;
            pose.pushPose();
            try{
                var matrix=new OpenMatrix4f();matrix.scale(new Vec3f(-1,-1,1)).mulFront(poses[8]);
                MathUtils.mulStack(pose,matrix);pose.translate(0,-.4,0);
                bodyMatrix=new org.joml.Matrix4f(pose.last().pose());
            }finally{pose.popPose();}
            pose.pushPose();
            try{
                var matrix=new OpenMatrix4f();
                matrix.scale(new Vec3f(-1,-1,1)).mulFront(poses[9]).translate(0,.02f,0);
                MathUtils.mulStack(pose,matrix);
                drawn|=AvatarGeometry.renderHead(actor,a,pose,buffers,light,bodyMatrix,partial);
            }finally{pose.popPose();}
            pose.pushPose();
            try{
                var matrix=new OpenMatrix4f();
                matrix.scale(new Vec3f(-1,-1,1)).mulFront(poses[8]);
                MathUtils.mulStack(pose,matrix);pose.translate(0,-.4,0);
                drawn|=AvatarGeometry.renderBody(actor,a,pose,buffers,light,partial);
            }finally{pose.popPose();}
            if(drawn)AvatarGeometry.noteEpic();
        }finally{EpicContourMesh.endLayers();AvatarGeometry.endEpicLayers();}
    }
}
