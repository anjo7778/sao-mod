package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anjo7778.sao.client.EpicContourMesh;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.api.client.model.Mesh;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.EpicFightRenderTypes;

/** The pinned stock chestplate, including glint and trim, follows the same
 * weighted draw as the player. Unknown armor or absent hook keeps fallback. */
@Pseudo
@Mixin(targets="yesman.epicfight.client.renderer.patched.layer.WearableItemLayer",remap=false)
public abstract class EpicStudioArmorMixin {
    @Redirect(method={"renderArmor","renderGlint"},at=@At(value="INVOKE",
        target="Lyesman/epicfight/api/client/model/SkinnedMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
        require=0,remap=false)
    private void sao$fitArmor(SkinnedMesh mesh,PoseStack stack,MultiBufferSource buffers,RenderType type,int light,float r,float g,float b,float a,int overlay,Armature armature,OpenMatrix4f[] poses){
        if(!EpicContourMesh.drawArmor(mesh,stack,()->buffers.getBuffer(EpicFightRenderTypes.getTriangulated(type)),light,r,g,b,a,overlay,armature,poses))
            mesh.draw(stack,buffers,type,light,r,g,b,a,overlay,armature,poses);
    }
    @Redirect(method="renderTrim",at=@At(value="INVOKE",
        target="Lyesman/epicfight/api/client/model/SkinnedMesh;drawPosed(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lyesman/epicfight/api/client/model/Mesh$DrawingFunction;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
        require=0,remap=false)
    private void sao$fitTrim(SkinnedMesh mesh,PoseStack stack,VertexConsumer out,Mesh.DrawingFunction function,int light,float r,float g,float b,float a,int overlay,Armature armature,OpenMatrix4f[] poses){
        if(function!=Mesh.DrawingFunction.NEW_ENTITY||!EpicContourMesh.drawArmor(mesh,stack,()->out,light,r,g,b,a,overlay,armature,poses))
            mesh.drawPosed(stack,out,function,light,r,g,b,a,overlay,armature,poses);
    }
}
