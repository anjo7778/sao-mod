package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Part;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import dev.anjo7778.sao.entity.SaoEntities;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Uses local vanilla player skins; no account lookup or network skin download. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class CityNpcRenderer extends HumanoidMobRenderer<CityNpc,PlayerModel<CityNpc>> {
    private static java.util.UUID watchedCosmetic;
    private static long watchedFrames,watchedOpen,watchedHalf,watchedClosed,watchedSpeech;
    static long watchedSpeech(){return watchedSpeech;}
    static long watchedOpen(){return watchedOpen;}
    static long watchedHalf(){return watchedHalf;}
    static long watchedClosed(){return watchedClosed;}
    private final PlayerModel<CityNpc> wide,slim;
    static void watchCosmetic(java.util.UUID id){watchedCosmetic=id;watchedFrames=0;watchedOpen=watchedHalf=watchedClosed=watchedSpeech=0;}
    static long watchedFrames(){return watchedFrames;}
    public CityNpcRenderer(EntityRendererProvider.Context c){
        super(c,new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER),false),.5f);
        wide=getModel();slim=new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER_SLIM),true);
        addLayer(new CosmeticLayer(this));
    }
    @Override public void render(CityNpc npc,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var entry=NpcSkinCatalog.entry(npc.getUUID());var previous=model;
        // The arm UV layout must remain correct even when distant detail is off.
        model=entry!=null&&entry.slim()?slim:wide;
        try{super.render(npc,yaw,partial,pose,buffers,light);}finally{model=previous;}
    }
    /** Same authored head/body attachments as the player, following actual NPC poses. */
    private static final class CosmeticLayer extends RenderLayer<CityNpc,PlayerModel<CityNpc>> {
        CosmeticLayer(CityNpcRenderer parent){super(parent);}
        @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,CityNpc actor,
            float swing,float amount,float partial,float age,float yaw,float pitch){
            var camera=Minecraft.getInstance().getCameraEntity();
            if(actor.isInvisible()||camera==null||actor.distanceToSqr(camera)>24*24)return;
            var a=NpcSkinCatalog.appearance(actor);var model=getParentModel();
            if(actor.distanceToSqr(camera)<=9*9){
                var entry=NpcSkinCatalog.entry(actor.getUUID());
                if(entry!=null){
                    if(actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty())
                        SkinReliefRenderer.npcPart(actor,Part.HAT,model.hat,pose,buffers,light,entry,a.relief());
                    if(actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()){
                        SkinReliefRenderer.npcPart(actor,Part.JACKET,model.jacket,pose,buffers,light,entry,a.relief());
                        SkinReliefRenderer.npcPart(actor,Part.RIGHT_SLEEVE,model.rightSleeve,pose,buffers,light,entry,a.relief());
                        SkinReliefRenderer.npcPart(actor,Part.LEFT_SLEEVE,model.leftSleeve,pose,buffers,light,entry,a.relief());
                    }
                    if(actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&actor.getItemBySlot(EquipmentSlot.FEET).isEmpty()){
                        SkinReliefRenderer.npcPart(actor,Part.RIGHT_PANTS,model.rightPants,pose,buffers,light,entry,a.relief());
                        SkinReliefRenderer.npcPart(actor,Part.LEFT_PANTS,model.leftPants,pose,buffers,light,entry,a.relief());
                    }
                }
            }
            if(!a.hasGeometry())return;
            boolean drawn=false;
            var bodyMatrix=AvatarGeometry.partMatrix(pose,model.body);
            pose.pushPose();
            try{model.head.translateAndRotate(pose);drawn|=AvatarGeometry.renderHead(actor,a,pose,buffers,light,bodyMatrix,partial);}
            finally{pose.popPose();}
            pose.pushPose();
            try{model.body.translateAndRotate(pose);drawn|=AvatarGeometry.renderBody(actor,a,pose,buffers,light,partial);}
            finally{pose.popPose();}
            boolean narrow=NpcSkinCatalog.entry(actor.getUUID())!=null&&NpcSkinCatalog.entry(actor.getUUID()).slim();
            drawn|=AvatarGeometry.renderLimb(actor,a,model.rightArm,true,true,narrow,pose,buffers,light);
            drawn|=AvatarGeometry.renderLimb(actor,a,model.leftArm,true,false,narrow,pose,buffers,light);
            drawn|=AvatarGeometry.renderLimb(actor,a,model.rightLeg,false,true,narrow,pose,buffers,light);
            drawn|=AvatarGeometry.renderLimb(actor,a,model.leftLeg,false,false,narrow,pose,buffers,light);
            if(drawn&&watchedCosmetic!=null&&watchedCosmetic.equals(actor.getUUID()))watchedFrames++;
        }
    }
    @Override public ResourceLocation getTextureLocation(CityNpc npc){
        var entry=NpcSkinCatalog.entry(npc.getUUID());
        if(entry!=null){
            var selected=NpcFaceTextures.texture(npc,entry);
            if(watchedCosmetic!=null&&watchedCosmetic.equals(npc.getUUID())){
                if(NpcFaceTextures.speaking(npc,selected))watchedSpeech++;
                var phase=NpcFaceTextures.observed(npc,selected);
                if(phase!=null)switch(phase){case OPEN->watchedOpen++;case HALF->watchedHalf++;case CLOSED->watchedClosed++;}
            }
            return selected;
        }
        var texture=DefaultPlayerSkin.get(npc.getUUID()).texture();
        return ResourceLocation.fromNamespaceAndPath(texture.getNamespace(),texture.getPath().replace("/slim/","/wide/"));
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(SaoEntities.CITY_NPC.get(),CityNpcRenderer::new);
    }
}
