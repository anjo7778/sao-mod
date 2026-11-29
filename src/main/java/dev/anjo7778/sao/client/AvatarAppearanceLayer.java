package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Part;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Native rig attachment adapter, including the standard inventory renderer.
 * Epic Fight's independently animated rig has its own layer adapter. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class AvatarAppearanceLayer extends RenderLayer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
    public AvatarAppearanceLayer(PlayerRenderer parent){super(parent);}
    @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers e){
        for(var skin:e.getSkins()){
            PlayerRenderer r=e.getSkin(skin);
            if(r!=null)r.addLayer(new AvatarAppearanceLayer(r));
        }
    }
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,AbstractClientPlayer actor,
            float swing,float amount,float partial,float age,float yaw,float pitch){
        if(AvatarGeometry.insideEpicLayers())return;
        var model=getParentModel();
        if(SkinReliefRenderer.allowed(actor)){
            if(actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty())
                SkinReliefRenderer.nativePart(actor,Part.HAT,model.hat,pose,buffers,light);
            if(actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()){
                SkinReliefRenderer.nativePart(actor,Part.JACKET,model.jacket,pose,buffers,light);
                SkinReliefRenderer.nativePart(actor,Part.RIGHT_SLEEVE,model.rightSleeve,pose,buffers,light);
                SkinReliefRenderer.nativePart(actor,Part.LEFT_SLEEVE,model.leftSleeve,pose,buffers,light);
            }
            if(actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&actor.getItemBySlot(EquipmentSlot.FEET).isEmpty()){
                SkinReliefRenderer.nativePart(actor,Part.RIGHT_PANTS,model.rightPants,pose,buffers,light);
                SkinReliefRenderer.nativePart(actor,Part.LEFT_PANTS,model.leftPants,pose,buffers,light);
            }
        }
        var a=AvatarLooks.forActor(actor);
        if(!a.hasGeometry())return;
        boolean drawn=false;
        var bodyMatrix=AvatarGeometry.partMatrix(pose,model.body);
        pose.pushPose();
        try{model.head.translateAndRotate(pose);drawn|=AvatarGeometry.renderHead(actor,a,pose,buffers,light,bodyMatrix,partial);}
        finally{pose.popPose();}
        pose.pushPose();
        try{model.body.translateAndRotate(pose);drawn|=AvatarGeometry.renderBody(actor,a,pose,buffers,light,partial);}
        finally{pose.popPose();}
        boolean slim=actor.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        drawn|=AvatarGeometry.renderLimb(actor,a,model.rightArm,true,true,slim,pose,buffers,light);
        drawn|=AvatarGeometry.renderLimb(actor,a,model.leftArm,true,false,slim,pose,buffers,light);
        drawn|=AvatarGeometry.renderLimb(actor,a,model.rightLeg,false,true,slim,pose,buffers,light);
        drawn|=AvatarGeometry.renderLimb(actor,a,model.leftLeg,false,false,slim,pose,buffers,light);
        if(drawn)AvatarGeometry.noteNative();
    }
}
