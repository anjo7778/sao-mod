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
    private static long watchedFrames;
    static void watchCosmetic(java.util.UUID id){watchedCosmetic=id;watchedFrames=0;}
    static long watchedFrames(){return watchedFrames;}
    public CityNpcRenderer(EntityRendererProvider.Context c){
        super(c,new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER),false),.5f);
        addLayer(new CosmeticLayer(this));
    }
    /** Same authored head/body attachments as the player, following actual NPC poses. */
    private static final class CosmeticLayer extends RenderLayer<CityNpc,PlayerModel<CityNpc>> {
        CosmeticLayer(CityNpcRenderer parent){super(parent);}
        @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,CityNpc actor,
            float swing,float amount,float partial,float age,float yaw,float pitch){
            var camera=Minecraft.getInstance().getCameraEntity();
            if(actor.isInvisible()||camera==null||actor.distanceToSqr(camera)>24*24)return;
            var a=actor.appearance();var model=getParentModel();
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
            if(drawn&&watchedCosmetic!=null&&watchedCosmetic.equals(actor.getUUID()))watchedFrames++;
        }
    }
    @Override public ResourceLocation getTextureLocation(CityNpc npc){
        var custom=NpcSkinCatalog.skin(npc.getUUID());if(custom!=null)return custom;
        var texture=DefaultPlayerSkin.get(npc.getUUID()).texture();
        return ResourceLocation.fromNamespaceAndPath(texture.getNamespace(),texture.getPath().replace("/slim/","/wide/"));
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(SaoEntities.CITY_NPC.get(),CityNpcRenderer::new);
    }
}
