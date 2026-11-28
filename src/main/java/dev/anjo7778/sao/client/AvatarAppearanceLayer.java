package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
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
        var a=AvatarLooks.forActor(actor);
        if(!a.hasGeometry())return;
        var model=getParentModel();boolean drawn=false;
        pose.pushPose();
        try{model.head.translateAndRotate(pose);drawn|=AvatarGeometry.renderHead(actor,a,pose,buffers,light);}
        finally{pose.popPose();}
        pose.pushPose();
        try{model.body.translateAndRotate(pose);drawn|=AvatarGeometry.renderBody(actor,a,pose,buffers,light,partial);}
        finally{pose.popPose();}
        if(drawn)AvatarGeometry.noteNative();
    }
}
