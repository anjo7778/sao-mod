package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.entity.CityNpc;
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

/** Uses the local NPC library with vanilla fallback; no account skin requests. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class CityNpcRenderer extends HumanoidMobRenderer<CityNpc,PlayerModel<CityNpc>> {
    private static java.util.UUID watchedCosmetic;
    private static long watchedFrames;
    static void watchCosmetic(java.util.UUID id){watchedCosmetic=id;watchedFrames=0;}
    static long watchedFrames(){return watchedFrames;}
    static void cosmeticSubmitted(CityNpc actor){if(watchedCosmetic!=null&&watchedCosmetic.equals(actor.getUUID()))watchedFrames++;}
    private final PlayerModel<CityNpc> classicModel;
    private final PlayerModel<CityNpc> slimModel;
    public CityNpcRenderer(EntityRendererProvider.Context c){
        super(c,new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER),false),.5f);
        classicModel=this.model;
        slimModel=new PlayerModel<>(c.bakeLayer(ModelLayers.PLAYER_SLIM),true);
        addLayer(new CosmeticLayer(this));
        addLayer(new NpcReliefLayer(this));
        addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,
            new net.minecraft.client.model.HumanoidModel<CityNpc>(c.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
            new net.minecraft.client.model.HumanoidModel<CityNpc>(c.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),c.getModelManager()));
    }
    @Override public void render(CityNpc npc,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var previous=this.model;
        this.model=modelFor(npc);
        try{super.render(npc,yaw,partial,pose,buffers,light);}
        finally{this.model=previous;}
    }
    /** Resolve the actor's rig without depending on the renderer's transient current model. */
    PlayerModel<CityNpc> modelFor(CityNpc npc){
        return NpcSkinCatalog.slim(getTextureLocation(npc))?slimModel:classicModel;
    }
    /** Same authored head/body attachments as the player, following actual NPC poses. */
    static final class CosmeticLayer extends RenderLayer<CityNpc,PlayerModel<CityNpc>> {
        CosmeticLayer(CityNpcRenderer parent){super(parent);}
        @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,CityNpc actor,
            float swing,float amount,float partial,float age,float yaw,float pitch){
            var camera=Minecraft.getInstance().getCameraEntity();
            if(actor.isInvisible()||camera==null||actor.distanceToSqr(camera)>24*24)return;
            var a=actor.appearance();
            if(!a.hasGeometry())return;
            var model=getParentModel();boolean drawn=false;
            pose.pushPose();
            try{model.head.translateAndRotate(pose);drawn|=AvatarGeometry.renderHead(actor,a,pose,buffers,light);}
            finally{pose.popPose();}
            pose.pushPose();
            try{model.body.translateAndRotate(pose);drawn|=AvatarGeometry.renderBody(actor,a,pose,buffers,light,partial);}
            finally{pose.popPose();}
            if(drawn)cosmeticSubmitted(actor);
        }
    }
    @Override protected boolean shouldShowName(CityNpc npc){
        return !AincradUi.inPortrait(npc)&&super.shouldShowName(npc);
    }
    @Override public ResourceLocation getTextureLocation(CityNpc npc){
        var custom=NpcSkinCatalog.skin(npc.getUUID());if(custom!=null)return custom;
        var texture=DefaultPlayerSkin.get(npc.getUUID()).texture();
        return ResourceLocation.fromNamespaceAndPath(texture.getNamespace(),texture.getPath().replace("/slim/","/wide/"));
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(SaoEntities.CITY_NPC.get(),CityNpcRenderer::new);
        if(dev.anjo7778.sao.compat.CombatBackend.epicFightLoaded())EpicCityNpcRenderer.init();
    }
}
