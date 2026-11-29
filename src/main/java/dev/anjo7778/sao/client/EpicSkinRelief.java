package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Part;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Uv;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Vector3f;
import org.joml.Vector4f;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.client.model.VertexBuilder;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.util.*;

/** Bind against Epic Fight's actual overlay mesh triangles, UVs and joint
 * weights. No approximated vanilla bone positions or duplicate skin skeleton. */
public final class EpicSkinRelief {
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    private record BoundPart(List<VertexBuilder> source,List<SkinReliefRenderer.Bound> near,List<SkinReliefRenderer.Bound> far){}
    private static final Map<SkinnedMesh,EnumMap<Part,BoundPart>> CACHE=new WeakHashMap<>();
    private static long generation=-1;
    private static final Map<SkinnedMesh,List<Front>> FRONTS=new WeakHashMap<>();
    private record Front(boolean jacket,List<VertexBuilder> source,List<SkinReliefRenderer.Bound> bound){}
    private static long contourTriangles;
    public static long contourTriangles(){return contourTriangles;}
    private EpicSkinRelief(){}
    private static String name(Part p){return switch(p){
        case HAT->"hat";case JACKET->"jacket";case RIGHT_SLEEVE->"rightSleeve";case LEFT_SLEEVE->"leftSleeve";
        case RIGHT_PANTS->"rightPants";case LEFT_PANTS->"leftPants";
    };}
    private static boolean clear(AbstractClientPlayer actor,Part part){return switch(part){
        case HAT->actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        case JACKET,RIGHT_SLEEVE,LEFT_SLEEVE->actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        case RIGHT_PANTS,LEFT_PANTS->actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&actor.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    };}
    private static Uv uv(SkinnedMesh mesh,VertexBuilder vertex){
        float[] uv=mesh.uvs();return new Uv(uv[vertex.uv*2],uv[vertex.uv*2+1]);
    }
    private static BoundPart bind(SkinnedMesh mesh,Part part){
        if(!mesh.hasPart(name(part)))return new BoundPart(List.of(),List.of(),List.of());
        var vertices=mesh.getPart(name(part)).getVertices();
        List<SkinReliefRenderer.Source> source=new ArrayList<>();
        for(int i=0;i+2<vertices.size();i+=3)source.add(new SkinReliefRenderer.Source(
            uv(mesh,vertices.get(i)),uv(mesh,vertices.get(i+1)),uv(mesh,vertices.get(i+2))));
        return new BoundPart(List.copyOf(vertices),SkinReliefRenderer.bind(part,source,true),SkinReliefRenderer.bind(part,source,false));
    }
    private static List<Front> frontBindings(SkinnedMesh mesh){
        List<Front> result=new ArrayList<>();
        for(boolean jacket:new boolean[]{false,true}){
            String part=jacket?"jacket":"torso";if(!mesh.hasPart(part))continue;
            var vertices=mesh.getPart(part).getVertices();List<SkinReliefRenderer.Source> source=new ArrayList<>();
            for(int i=0;i+2<vertices.size();i+=3)source.add(new SkinReliefRenderer.Source(uv(mesh,vertices.get(i)),uv(mesh,vertices.get(i+1)),uv(mesh,vertices.get(i+2))));
            result.add(new Front(jacket,List.copyOf(vertices),SkinReliefRenderer.bindPatches(dev.anjo7778.sao.simulation.SkinReliefMesh.torsoGrid(jacket),source)));
        }return List.copyOf(result);
    }
    private static void renderContour(AbstractClientPlayer actor,SkinnedMesh mesh,OpenMatrix4f[] transforms,OpenMatrix4f[] normals,PoseStack pose,MultiBufferSource buffers,int light){
        var consumer=SkinReliefRenderer.consumer(buffers);
        Vector3f[] p={new Vector3f(),new Vector3f(),new Vector3f()},n={new Vector3f(),new Vector3f(),new Vector3f()};
        var scratch=new Vector4f();
        for(var front:FRONTS.computeIfAbsent(mesh,EpicSkinRelief::frontBindings)){
            if(mesh.getPart(front.jacket?"jacket":"torso").isHidden())continue;
            for(var entry:front.bound){
                int idx=entry.triangle()*3;
                for(int j=0;j<3;j++){
                    var v=front.source.get(idx+j);mesh.getVertexPosition(v.position,scratch,transforms);
                    p[j].set(scratch.x,scratch.y,scratch.z);mesh.getVertexNormal(v.position,v.normal,n[j],normals);
                }
                contourTriangles+=SkinReliefRenderer.drawEpicContour(front.jacket,pose,consumer,light,entry.triangles(),p[0],p[1],p[2],n[0],n[1],n[2]);
            }
        }
    }
    public static void render(AbstractClientPlayer actor,Armature armature,OpenMatrix4f[] poses,PoseStack pose,MultiBufferSource buffers,int light){
        if(!SkinReliefRenderer.appearanceAllowed(actor)||poses==null)return;
        try{
            if(generation!=SkinReliefRenderer.generation()){generation=SkinReliefRenderer.generation();CACHE.clear();}
            SkinnedMesh mesh=(actor.getSkin().model()==PlayerSkin.Model.SLIM?Meshes.ALEX:Meshes.BIPED).get();
            var parts=CACHE.computeIfAbsent(mesh,m->new EnumMap<>(Part.class));
            boolean near=SkinReliefRenderer.near(actor);
            OpenMatrix4f[] transforms=null,normals=null;
            boolean contour=near&&clear(actor,Part.JACKET)&&AvatarLooks.current().studio().shape().enabled();
            if(contour){
                transforms=new OpenMatrix4f[poses.length];normals=new OpenMatrix4f[poses.length];
                for(int i=0;i<poses.length;i++){
                    var joint=armature.searchJointById(i);if(joint==null||poses[i]==null)return;
                    transforms[i]=new OpenMatrix4f(poses[i]).mulBack(joint.getToOrigin());normals[i]=transforms[i].removeTranslation();
                }
                renderContour(actor,mesh,transforms,normals,pose,buffers,light);
            }
            if(!SkinReliefRenderer.allowed(actor))return;
            for(Part part:Part.values()){
                // Do not lay the old flat jacket relief over the deformed front.
                // Other parts and ordinary profiles retain the existing relief.
                if(contour&&part==Part.JACKET)continue;
                if(!SkinReliefRenderer.has(part)||!clear(actor,part)||!mesh.hasPart(name(part))||mesh.getPart(name(part)).isHidden())continue;
                BoundPart bound=parts.computeIfAbsent(part,p->bind(mesh,p));
                var list=near?bound.near:bound.far;if(list.isEmpty())continue;
                if(transforms==null){
                    transforms=new OpenMatrix4f[poses.length];normals=new OpenMatrix4f[poses.length];
                    for(int i=0;i<poses.length;i++){
                        var joint=armature.searchJointById(i);
                        if(joint==null||poses[i]==null)return;
                        transforms[i]=new OpenMatrix4f(poses[i]).mulBack(joint.getToOrigin());
                        normals[i]=transforms[i].removeTranslation();
                    }
                }
                int before=SkinReliefRenderer.submitted();
                var consumer=SkinReliefRenderer.consumer(buffers);
                Vector3f[] p={new Vector3f(),new Vector3f(),new Vector3f()},n={new Vector3f(),new Vector3f(),new Vector3f()};
                var scratch=new Vector4f();
                for(var entry:list){
                    int idx=entry.triangle()*3;
                    for(int j=0;j<3;j++){
                        var v=bound.source.get(idx+j);mesh.getVertexPosition(v.position,scratch,transforms);
                        p[j].set(scratch.x,scratch.y,scratch.z);mesh.getVertexNormal(v.position,v.normal,n[j],normals);
                    }
                    SkinReliefRenderer.draw(part,pose,consumer,light,entry.triangles(),p[0],p[1],p[2],n[0],n[1],n[2]);
                }
                if(SkinReliefRenderer.submitted()>before)SkinReliefRenderer.noteEpic(part);
            }
        }catch(RuntimeException|LinkageError e){
            // Do not destroy the HD texture or original skin renderer if an
            // optional renderer asset is incompatible. Stop retrying this generation.
            LOG.warn("Epic Fight relief disabled for current texture",e);
            failedGeneration=SkinReliefRenderer.generation();
        }
    }
    private static long failedGeneration=-2;
    public static boolean failed(){return failedGeneration==SkinReliefRenderer.generation();}
}
