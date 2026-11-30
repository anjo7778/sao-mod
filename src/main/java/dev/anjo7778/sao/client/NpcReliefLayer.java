package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.SkinReliefMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.io.ByteArrayInputStream;
import java.util.*;

@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
final class NpcReliefLayer extends RenderLayer<CityNpc,PlayerModel<CityNpc>> {
    private static final int MAX_CACHE=12;
    private record Prepared(Map<SkinReliefMesh.Part,SkinReliefRenderer.NpcSurface> surfaces,
                            Map<SkinReliefMesh.Part,List<SkinReliefMesh.Patch>> masks){}
    private static final Map<ResourceLocation,Prepared> CACHE=
        new LinkedHashMap<>(16,.75f,true);
    private static final Map<ResourceLocation,PlayerModel<CityNpc>> PENDING=new LinkedHashMap<>();
    private static long generation=-1, lastBuild=Long.MIN_VALUE;
    private static long submittedFrames,builds,maxBuildNanos;
    static int cacheSize(){return CACHE.size();}
    static int pendingSize(){return PENDING.size();}
    static long submittedFrames(){return submittedFrames;}
    static long builds(){return builds;}
    static long maxBuildNanos(){return maxBuildNanos;}
    static void submitted(){submittedFrames++;}
    /** Shared bounded masks for the optional native combat renderer. No image work in rendering. */
    static Map<SkinReliefMesh.Part,List<SkinReliefMesh.Patch>> masks(ResourceLocation texture,PlayerModel<CityNpc> model){
        var prepared=request(texture,model);
        return prepared==null?null:prepared.masks();
    }
    private static Prepared request(ResourceLocation texture,PlayerModel<CityNpc> model){
        refreshGeneration();
        var prepared=CACHE.get(texture);
        if(prepared==null&&PENDING.size()<MAX_CACHE)PENDING.putIfAbsent(texture,model);
        return prepared;
    }
    NpcReliefLayer(CityNpcRenderer parent){super(parent);}
    private static ModelPart part(PlayerModel<CityNpc> model,SkinReliefMesh.Part part){
        return switch(part){
            case HAT->model.hat;case JACKET->model.jacket;
            case RIGHT_SLEEVE->model.rightSleeve;case LEFT_SLEEVE->model.leftSleeve;
            case RIGHT_PANTS->model.rightPants;case LEFT_PANTS->model.leftPants;
        };
    }
    private static boolean covered(CityNpc actor,SkinReliefMesh.Part part){
        return switch(part){
            case HAT->!actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            case JACKET,RIGHT_SLEEVE,LEFT_SLEEVE->!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            case RIGHT_PANTS,LEFT_PANTS->!actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()||!actor.getItemBySlot(EquipmentSlot.FEET).isEmpty();
        };
    }
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,CityNpc actor,
            float swing,float amount,float partial,float age,float yaw,float pitch){
        var mc=Minecraft.getInstance();
        var camera=mc.getCameraEntity();
        refreshGeneration();
        if(actor.isInvisible()||camera==null||actor.distanceToSqr(camera)>12*12||actor.appearance().relief().pixels<=0)return;
        var texture=NpcSkinCatalog.skin(actor.getUUID());
        if(texture==null)return;
        var model=getParentModel();
        // Rendering only requests work. PNG I/O and mesh construction run on ticks.
        var prepared=request(texture,model);if(prepared==null)return;
        var mesh=prepared.surfaces();
        if(mesh.isEmpty())return;
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        boolean drawn=false;
        for(var p:SkinReliefMesh.Part.values()){
            var surface=mesh.get(p);
            if(surface!=null&&!surface.faces().isEmpty()&&!covered(actor,p)){
                SkinReliefRenderer.drawNpc(surface,part(model,p),pose,out,light,actor.appearance().relief().pixels/16f);
                drawn=true;
            }
        }
        if(drawn)submitted();
    }
    private static void refreshGeneration(){
        if(generation!=NpcSkinCatalog.generation()){
            CACHE.clear();PENDING.clear();generation=NpcSkinCatalog.generation();lastBuild=Long.MIN_VALUE;
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        refreshGeneration();
        var mc=Minecraft.getInstance();
        if(mc.level==null){CACHE.clear();PENDING.clear();return;}
        long now=System.nanoTime();
        if(PENDING.isEmpty()||(lastBuild!=Long.MIN_VALUE&&now-lastBuild<100_000_000L))return;
        var next=PENDING.entrySet().iterator();var request=next.next();
        var texture=request.getKey();var model=request.getValue();next.remove();lastBuild=now;
        if(!CACHE.containsKey(texture)){
            var result=new EnumMap<SkinReliefMesh.Part,SkinReliefRenderer.NpcSurface>(SkinReliefMesh.Part.class);
            var masks=new EnumMap<SkinReliefMesh.Part,List<SkinReliefMesh.Patch>>(SkinReliefMesh.Part.class);
            try(var in=mc.getResourceManager().open(texture)){
                byte[] bytes=in.readNBytes(SkinPngRules.NPC_MAX_BYTES+1);
                int size=SkinPngRules.npcDimension(bytes);
                if(size<=0)throw new java.io.IOException("Invalid NPC relief PNG");
                try(var image=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
                    if(image.getWidth()==size&&image.getHeight()==size){
                        var patches=SkinReliefMesh.build(size,NpcSkinCatalog.slim(texture),1,(x,y)->image.getPixelRGBA(x,y)>>>24);
                        for(var p:SkinReliefMesh.Part.values()){
                            var mask=List.copyOf(patches.get(p));masks.put(p,mask);
                            result.put(p,SkinReliefRenderer.npcSurface(part(model,p),mask));
                        }
                    }
                }
            }catch(Exception ex){result.clear();masks.clear();}
            CACHE.put(texture,new Prepared(Map.copyOf(result),Map.copyOf(masks)));builds++;maxBuildNanos=Math.max(maxBuildNanos,System.nanoTime()-now);
            while(CACHE.size()>MAX_CACHE)CACHE.remove(CACHE.keySet().iterator().next());
        }
    }
}
