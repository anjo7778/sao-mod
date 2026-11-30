package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.SkinReliefMesh;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Part;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Uv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3f;
import org.joml.Vector4f;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.client.model.VertexBuilder;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.util.*;

/** NPC-only relief follows Epic Fight's real weighted triangles. Image decoding
 * is shared with the bounded NPC cache; binding also runs on ticks, never renders. */
final class EpicNpcSkinRelief {
    private static final int MAX_CACHE=12,MAX_PART_TRIANGLES=2048;
    private record BoundPart(List<VertexBuilder> source,List<SkinReliefRenderer.Bound> faces){}
    private record Prepared(SkinnedMesh mesh,Map<Part,BoundPart> parts){}
    private record Request(SkinnedMesh mesh,Map<Part,List<SkinReliefMesh.Patch>> masks){}
    private static final Map<ResourceLocation,Prepared> CACHE=new LinkedHashMap<>(16,.75f,true);
    private static final Map<ResourceLocation,Request> PENDING=new LinkedHashMap<>();
    private static long generation=-1,lastBuild=Long.MIN_VALUE;
    private EpicNpcSkinRelief(){}

    private static String name(Part p){return switch(p){
        case HAT->"hat";case JACKET->"jacket";case RIGHT_SLEEVE->"rightSleeve";case LEFT_SLEEVE->"leftSleeve";
        case RIGHT_PANTS->"rightPants";case LEFT_PANTS->"leftPants";
    };}
    private static boolean covered(CityNpc actor,Part part){return switch(part){
        case HAT->!actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        case JACKET,RIGHT_SLEEVE,LEFT_SLEEVE->!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        case RIGHT_PANTS,LEFT_PANTS->!actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()||!actor.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    };}
    private static Uv uv(SkinnedMesh mesh,VertexBuilder vertex){
        float[] uv=mesh.uvs();return new Uv(uv[vertex.uv*2],uv[vertex.uv*2+1]);
    }
    private static BoundPart bind(SkinnedMesh mesh,Part part,List<SkinReliefMesh.Patch> masks){
        if(masks==null||masks.isEmpty()||!mesh.hasPart(name(part)))return new BoundPart(List.of(),List.of());
        var vertices=mesh.getPart(name(part)).getVertices();
        List<SkinReliefRenderer.Bound> faces=new ArrayList<>();int count=0;
        for(int i=0;i+2<vertices.size();i+=3){
            var triangles=SkinReliefMesh.bind(masks,uv(mesh,vertices.get(i)),uv(mesh,vertices.get(i+1)),uv(mesh,vertices.get(i+2)));
            count+=triangles.size();
            if(count>MAX_PART_TRIANGLES)return new BoundPart(List.of(),List.of());
            if(!triangles.isEmpty())faces.add(new SkinReliefRenderer.Bound(i/3,triangles));
        }
        return new BoundPart(List.copyOf(vertices),List.copyOf(faces));
    }
    private static void refresh(){
        if(generation!=NpcSkinCatalog.generation()){
            generation=NpcSkinCatalog.generation();CACHE.clear();PENDING.clear();lastBuild=Long.MIN_VALUE;
        }
    }
    static void tick(ClientTickEvent.Post event){
        refresh();
        if(Minecraft.getInstance().level==null){CACHE.clear();PENDING.clear();lastBuild=Long.MIN_VALUE;return;}
        long now=System.nanoTime();
        if(PENDING.isEmpty()||(lastBuild!=Long.MIN_VALUE&&now-lastBuild<100_000_000L))return;
        var iterator=PENDING.entrySet().iterator();var next=iterator.next();
        var texture=next.getKey();var request=next.getValue();iterator.remove();lastBuild=now;
        var parts=new EnumMap<Part,BoundPart>(Part.class);
        try{
            for(var part:Part.values())parts.put(part,bind(request.mesh(),part,request.masks().get(part)));
        }catch(RuntimeException|LinkageError ex){
            parts.clear();LogUtils.getLogger().warn("Unsupported native NPC relief mesh for {}",texture,ex);
        }
        CACHE.put(texture,new Prepared(request.mesh(),Map.copyOf(parts)));
        while(CACHE.size()>MAX_CACHE)CACHE.remove(CACHE.keySet().iterator().next());
    }
    static void render(CityNpc actor,PlayerModel<CityNpc> model,SkinnedMesh mesh,Armature armature,
            OpenMatrix4f[] poses,PoseStack pose,MultiBufferSource buffers,int light){
        var camera=Minecraft.getInstance().getCameraEntity();
        if(actor.isInvisible()||camera==null||actor.distanceToSqr(camera)>12*12||actor.appearance().relief().pixels<=0||poses==null)return;
        var texture=NpcSkinCatalog.skin(actor.getUUID());if(texture==null)return;
        refresh();
        var prepared=CACHE.get(texture);
        if(prepared==null||prepared.mesh()!=mesh){
            var masks=NpcReliefLayer.masks(texture,model);
            if(masks!=null&&PENDING.size()<MAX_CACHE)PENDING.put(texture,new Request(mesh,masks));
            return;
        }
        if(prepared.parts().isEmpty())return;
        try{
            draw(actor,mesh,armature,poses,pose,buffers,light,texture,prepared);
        }catch(RuntimeException|LinkageError ex){
            // Preserve the ordinary skin/armor when an optional resource mesh is
            // incompatible, and avoid retrying the failed binding every frame.
            CACHE.put(texture,new Prepared(mesh,Map.of()));PENDING.remove(texture);
            LogUtils.getLogger().warn("Native NPC relief disabled for current mesh {}",texture,ex);
        }
    }
    private static void draw(CityNpc actor,SkinnedMesh mesh,Armature armature,OpenMatrix4f[] poses,
            PoseStack pose,MultiBufferSource buffers,int light,ResourceLocation texture,Prepared prepared){
        OpenMatrix4f[] transforms=null,normals=null;
        int before=SkinReliefRenderer.submitted();
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        Vector3f[] p={new Vector3f(),new Vector3f(),new Vector3f()},n={new Vector3f(),new Vector3f(),new Vector3f()};
        var scratch=new Vector4f();float depth=actor.appearance().relief().pixels/16f;
        for(var part:Part.values()){
            var bound=prepared.parts().get(part);
            if(bound==null||bound.faces().isEmpty()||covered(actor,part)||!mesh.hasPart(name(part))||mesh.getPart(name(part)).isHidden())continue;
            if(transforms==null){
                transforms=new OpenMatrix4f[poses.length];normals=new OpenMatrix4f[poses.length];
                for(int i=0;i<poses.length;i++){
                    var joint=armature.searchJointById(i);if(joint==null||poses[i]==null)return;
                    transforms[i]=new OpenMatrix4f(poses[i]).mulBack(joint.getToOrigin());
                    normals[i]=transforms[i].removeTranslation();
                }
            }
            for(var face:bound.faces()){
                int base=face.triangle()*3;
                for(int j=0;j<3;j++){
                    var vertex=bound.source().get(base+j);
                    mesh.getVertexPosition(vertex.position,scratch,transforms);
                    p[j].set(scratch.x,scratch.y,scratch.z);
                    mesh.getVertexNormal(vertex.position,vertex.normal,n[j],normals);
                }
                SkinReliefRenderer.drawDepth(pose,out,light,face.triangles(),p[0],p[1],p[2],n[0],n[1],n[2],depth);
            }
        }
        if(SkinReliefRenderer.submitted()>before)NpcReliefLayer.submitted();
    }
}
