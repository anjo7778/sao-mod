package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.anjo7778.sao.simulation.LimbBends;
import dev.anjo7778.sao.simulation.LimbMesh;
import dev.anjo7778.sao.simulation.LimbMesh.Vertex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;

/** Deform baked skin and clothing cuboids using their exact native UVs.
 * Shared models are re-bound each setupAnim; unsupported geometry/armor stays rigid. */
public final class ArticulatedRig {
    private record Geometry(List<Vertex> vertices,float joint,float wrist,float[] heights,int[] ring){}
    private static final class Active{
        final Geometry mesh;final float bend,wrist;
        boolean drawn,attached;
        Active(Geometry mesh,float bend,float wrist){this.mesh=mesh;this.bend=bend;this.wrist=wrist;}
    }
    private static final Map<ModelPart,Geometry> CACHE=new WeakHashMap<>();
    private static final Map<ModelPart,Active> ACTIVE=new WeakHashMap<>();
    private ArticulatedRig(){}
    public static void clear(PlayerModel<?> m){
        for(var p:new ModelPart[]{m.rightArm,m.leftArm,m.rightLeg,m.leftLeg,m.rightSleeve,m.leftSleeve,m.rightPants,m.leftPants})ACTIVE.remove(p);
    }
    public static void straight(PlayerModel<?> m,HumanoidArm arm){
        boolean right=arm==HumanoidArm.RIGHT;
        ACTIVE.remove(right?m.rightArm:m.leftArm);ACTIVE.remove(right?m.rightSleeve:m.leftSleeve);
    }
    public static void bind(PlayerModel<?> model,LivingEntity actor,LimbBends.Frame f){
        clear(model);
        // The first-person menu hand and existing armor models still use their own render paths.
        var c=Minecraft.getInstance();
        if(actor==c.player&&c.options.getCameraType().isFirstPerson())return;
        if(actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()){
            bind(model.rightArm,model.rightSleeve,true,f.rightElbow(),f.rightWrist());
            bind(model.leftArm,model.leftSleeve,true,f.leftElbow(),f.leftWrist());
        }
        if(actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&actor.getItemBySlot(EquipmentSlot.FEET).isEmpty()){
            bind(model.rightLeg,model.rightPants,false,f.rightKnee(),0);
            bind(model.leftLeg,model.leftPants,false,f.leftKnee(),0);
        }
    }
    private static void bind(ModelPart base,ModelPart outer,boolean arm,float bend,float wrist){
        Geometry g=geometry(base,arm),o=geometry(outer,arm);
        if(g==null||o==null)return;
        ACTIVE.put(base,new Active(g,bend,wrist));ACTIVE.put(outer,new Active(o,bend,wrist));
    }
    static List<Vertex> reliefSource(ModelPart part){var a=ACTIVE.get(part);return a==null?null:a.mesh.vertices();}
    static Vertex reliefVertex(ModelPart part,int index){
        var a=ACTIVE.get(part);if(a==null)return null;
        var source=a.mesh.vertices().get(index);
        return LimbMesh.transform(source.y(),a.mesh.joint(),a.bend,a.mesh.wrist(),a.wrist).apply(ContourRig.vertex(part,source));
    }
    static Vertex attachment(ModelPart part,Vertex vertex){
        var a=ACTIVE.get(part);var shaped=ContourRig.vertex(part,vertex);
        if(a==null)return shaped;
        return LimbMesh.transform(vertex.y(),a.mesh.joint(),a.bend,a.mesh.wrist(),a.wrist).apply(shaped);
    }
    public static boolean rendered(ModelPart part){var a=ACTIVE.get(part);return a!=null&&a.drawn;}
    public static boolean handAttached(ModelPart part){var a=ACTIVE.get(part);return a!=null&&a.attached;}
    public static float flexion(ModelPart part){var a=ACTIVE.get(part);return a==null?0:a.bend;}
    private static Geometry geometry(ModelPart part,boolean arm){
        if(CACHE.containsKey(part))return CACHE.get(part);
        Geometry result=null;
        try{
            var collector=new Capture();int[] cubes={0};
            part.visit(new PoseStack(),(pose,path,index,cube)->{
                cubes[0]++;
                cube.compile(new PoseStack().last(),collector,0,0,0xffffffff);
            });
            if(cubes[0]==1&&collector.vertices.size()==24){
                float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY;
                for(var p:collector.vertices){min=Math.min(min,p.y());max=Math.max(max,p.y());}
                if(max-min>=11.9f&&max-min<=13.1f){
                    float joint=(min+max)/2,wrist=joint+4;
                    var mesh=arm?LimbMesh.split(collector.vertices,joint-1,joint,joint+1,wrist-.75f,wrist,wrist+.75f)
                        :LimbMesh.split(collector.vertices,joint-1,joint,joint+1);
                    var heights=new ArrayList<Float>();
                    int[] ring=new int[mesh.size()];
                    for(int i=0;i<mesh.size();i++){
                        float y=mesh.get(i).y();int k=heights.indexOf(y);
                        if(k<0){k=heights.size();heights.add(y);}
                        ring[i]=k;
                    }
                    float[] values=new float[heights.size()];
                    for(int i=0;i<values.length;i++)values[i]=heights.get(i);
                    result=new Geometry(mesh,joint,wrist,values,ring);
                }
            }
        }catch(IllegalArgumentException ignored){/* Nonstandard baked model; keep its normal rendering. */}
        CACHE.put(part,result);return result;
    }
    /** Called instead of rigid part emission, after the exact vanilla skin consumer has been selected. */
    public static boolean render(ModelPart part,PoseStack pose,VertexConsumer out,int light,int overlay,int color){
        var a=ACTIVE.get(part);
        if(a==null||!part.visible||part.skipDraw)return false;
        pose.pushPose();
        try{
            part.translateAndRotate(pose);
            var transform=pose.last();
            var transforms=new LimbMesh.Transform[a.mesh.heights().length];
            for(int i=0;i<transforms.length;i++)transforms[i]=LimbMesh.transform(a.mesh.heights()[i],a.mesh.joint(),a.bend,a.mesh.wrist(),a.wrist);
            var source=ContourRig.articulatedSkin(part,a.mesh.vertices());
            for(int i=0;i<source.size();i++){
                var v=transforms[a.mesh.ring()[i]].apply(source.get(i));
                out.addVertex(transform,v.x()/16f,v.y()/16f,v.z()/16f).setColor(color).setUv(v.u(),v.v())
                    .setOverlay(overlay).setLight(light).setNormal(transform,v.nx(),v.ny(),v.nz());
            }
        }finally{pose.popPose();}
        a.drawn=true;ContourRig.noteSkin(part);return true;
    }
    /** Same exact distal transform as mesh deformation. Applied after native shoulder transform. */
    public static void hand(PlayerModel<?> model,HumanoidArm hand,PoseStack pose){
        var a=ACTIVE.get(hand==HumanoidArm.RIGHT?model.rightArm:model.leftArm);
        if(a==null)return;
        pivot(pose,a.mesh.joint(),a.bend);
        pivot(pose,a.mesh.wrist(),a.wrist);
        a.attached=true;
    }
    private static void pivot(PoseStack pose,float y,float rotation){
        pose.translate(0,y/16f,0);pose.mulPose(Axis.XP.rotation(rotation));pose.translate(0,-y/16f,0);
    }
    /** Capture native Cube.compile output once, not reconstructed skin coordinates. */
    private static final class Capture implements VertexConsumer {
        final List<Vertex> vertices=new ArrayList<>();
        float x,y,z,u,v;
        @Override public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer setUv(float u,float v){this.u=u;this.v=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setUv2(int u,int v){return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){
            vertices.add(new Vertex(this.x*16,this.y*16,this.z*16,u,v,x,y,z));return this;
        }
    }
}
