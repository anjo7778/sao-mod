package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.SkinReliefMesh;
import dev.anjo7778.sao.simulation.AvatarAppearance.Relief;
import net.minecraft.resources.ResourceLocation;
import dev.anjo7778.sao.simulation.SkinReliefMesh.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import java.util.*;

/** UV relief is bound to the actual source triangles. Native and Epic Fight
 * share masks and geometry; no second skeleton or per-frame texture reads. */
public final class SkinReliefRenderer {
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    public record Source(Uv a,Uv b,Uv c){}
    public record Bound(int triangle,List<Triangle> triangles){}
    private record Sample(float x,float y,float z,float u,float v,float nx,float ny,float nz){}
    private record NativeSurface(List<Sample> vertices,boolean articulated,Object sourceKey,List<Bound> high,List<Bound> low){}
    public record Prepared(EnumMap<Part,List<Patch>> high,EnumMap<Part,List<Patch>> low){}
    private static Prepared active;
    private static long generation;
    private static final Map<ModelPart,NativeSurface> NATIVE=new WeakHashMap<>();
    private static int nativeFrames,epicFrames,submitted,connectedSubmitted,npcFrames;
    private static final Map<Prepared,Map<ModelPart,NativeSurface>> NPC_NATIVE=new IdentityHashMap<>();
    private static long npcGeneration=-1;
    public static int npcFrames(){return npcFrames;}
    private static final EnumSet<Part> EPIC_PARTS=EnumSet.noneOf(Part.class);
    private SkinReliefRenderer(){}
    public static Prepared prepare(NativeImage image,boolean slim){
        SkinReliefMesh.Alpha alpha=(x,y)->image.getPixelRGBA(x,y)>>>24;
        var medium=SkinReliefMesh.build(image.getWidth(),slim,2,alpha);
        var high=SkinReliefMesh.build(image.getWidth(),slim,4,alpha);
        // Per-part complexity fallback, not a global skin-resolution reduction.
        for(Part part:Part.values())if(high.get(part).size()>2048)high.put(part,medium.get(part));
        return new Prepared(high,SkinReliefMesh.build(image.getWidth(),slim,1,alpha));
    }
    public static Prepared prepareNpc(NativeImage image){return prepareNpc(image,false);}
    public static Prepared prepareNpc(NativeImage image,boolean slim){
        var low=SkinReliefMesh.build(image.getWidth(),slim,1,(x,y)->image.getPixelRGBA(x,y)>>>24);
        for(Part part:Part.values())if(low.get(part).size()>1024)low.put(part,List.of());
        return new Prepared(low,low);
    }
    public static void activate(Prepared p){active=p;generation++;NATIVE.clear();EPIC_PARTS.clear();}
    public static long generation(){return generation;}
    public static int nativeFrames(){return nativeFrames;}
    public static int epicFrames(){return epicFrames;}
    public static int submitted(){return submitted;}
    public static int connectedSubmitted(){return connectedSubmitted;}
    public static void noteEpic(Part part){epicFrames++;EPIC_PARTS.add(part);}
    public static Set<Part> epicParts(){return Set.copyOf(EPIC_PARTS);}
    public static boolean appearanceAllowed(LivingEntity actor){
        var c=Minecraft.getInstance();
        return active!=null&&HdAvatarSkins.texture()!=null&&actor==c.player&&HdAvatarSkins.allowed(c)
            &&!actor.isInvisible()&&!actor.isSpectator()
            &&(c.screen instanceof HdAvatarScreen||c.gameRenderer.getMainCamera().getPosition().distanceToSqr(actor.position())<=24*24);
    }
    public static boolean allowed(LivingEntity actor){return appearanceAllowed(actor)&&AvatarLooks.current().relief().pixels>0;}
    public static boolean near(LivingEntity actor){
        var c=Minecraft.getInstance();
        return c.screen instanceof HdAvatarScreen||c.gameRenderer.getMainCamera().getPosition().distanceToSqr(actor.position())<=9*9;
    }
    public static boolean has(Part part){return active!=null&&!active.high.get(part).isEmpty();}
    public static List<Bound> bind(Part part,List<Source> source,boolean near){
        if(active==null)return List.of();
        return bindPatches((near?active.high:active.low).get(part),source);
    }
    public static List<Bound> bindPatches(List<Patch> patches,List<Source> source){
        List<Bound> result=new ArrayList<>();int count=0;
        for(int i=0;i<source.size();i++){
            var t=source.get(i);var bound=SkinReliefMesh.bind(patches,t.a,t.b,t.c);
            if(!bound.isEmpty()){count+=bound.size();if(count>SkinReliefMesh.MAX_TRIANGLES)return List.of();result.add(new Bound(i,bound));}
        }
        return List.copyOf(result);
    }
    public static VertexConsumer consumer(MultiBufferSource buffers){return buffers.getBuffer(RenderType.entityCutoutNoCull(HdAvatarSkins.texture()));}
    /** Use the current animated triangle, interpolate its surface and normals,
     * and emit the cutout relief with the unmodified HD texture. */
    public static void draw(Part part,PoseStack pose,VertexConsumer out,int light,List<Triangle> faces,
            Vector3f p0,Vector3f p1,Vector3f p2,Vector3f n0,Vector3f n1,Vector3f n2){
        drawStyle(part,pose,out,light,faces,p0,p1,p2,n0,n1,n2,AvatarLooks.current().relief());
    }
    private static void drawStyle(Part part,PoseStack pose,VertexConsumer out,int light,List<Triangle> faces,
            Vector3f p0,Vector3f p1,Vector3f p2,Vector3f n0,Vector3f n1,Vector3f n2,Relief style){
        if(faces.isEmpty())return;
        float depth=style.pixels;
        boolean connected=style==dev.anjo7778.sao.simulation.AvatarAppearance.Relief.CONNECTED;
        Vector3f a=new Vector3f(),b=new Vector3f(),c=new Vector3f(),normal=new Vector3f(),scratch=new Vector3f();
        var matrix=pose.last();
        for(var face:faces){
            interpolate(part,connected,face.a(),p0,p1,p2,n0,n1,n2,depth,a,scratch);
            interpolate(part,connected,face.b(),p0,p1,p2,n0,n1,n2,depth,b,scratch);
            interpolate(part,connected,face.c(),p0,p1,p2,n0,n1,n2,depth,c,scratch);
            boolean front=face.a().height()==1&&face.b().height()==1&&face.c().height()==1;
            if(front){normal.set(n0).add(n1).add(n2);}
            else{normal.set(b).sub(a).cross(scratch.set(c).sub(a));}
            if(normal.lengthSquared()<1e-12f)continue;
            normal.normalize();
            if(front&&normal.dot(n0)<0)normal.negate();
            emit(matrix,out,face.a(),a,normal,light);
            emit(matrix,out,face.b(),b,normal,light);
            emit(matrix,out,face.c(),c,normal,light);
            // Entity cutout uses quads; a repeated final vertex is a degenerate
            // second triangle, preserving the first triangle's exact geometry.
            emit(matrix,out,face.c(),c,normal,light);submitted++;
            if(connected&&!front)connectedSubmitted++;
        }
    }
    /** Outward-only weighted front contour candidate; no duplicate skeleton.
     * Body/outer UVs are independent, and cutout alpha remains authoritative. */
    public static int drawEpicContour(boolean jacket,PoseStack pose,VertexConsumer out,int light,List<Triangle> faces,
            Vector3f p0,Vector3f p1,Vector3f p2,Vector3f n0,Vector3f n1,Vector3f n2){
        var shape=AvatarLooks.current().studio().shape();
        var matrix=pose.last();int count=0;
        Vector3f a=new Vector3f(),b=new Vector3f(),c=new Vector3f(),n=new Vector3f(),scratch=new Vector3f();
        for(var face:faces){
            float h0=dev.anjo7778.sao.simulation.StudioShape.epicChest(shape,jacket,face.a().u(),face.a().v());
            float h1=dev.anjo7778.sao.simulation.StudioShape.epicChest(shape,jacket,face.b().u(),face.b().v());
            float h2=dev.anjo7778.sao.simulation.StudioShape.epicChest(shape,jacket,face.c().u(),face.c().v());
            if(Math.max(h0,Math.max(h1,h2))<.002f)continue;
            float epsilon=.018f;
            epicPoint(face.a(),p0,p1,p2,n0,n1,n2,(h0+epsilon)/16f,a,scratch);
            epicPoint(face.b(),p0,p1,p2,n0,n1,n2,(h1+epsilon)/16f,b,scratch);
            epicPoint(face.c(),p0,p1,p2,n0,n1,n2,(h2+epsilon)/16f,c,scratch);
            n.set(b).sub(a).cross(scratch.set(c).sub(a));
            if(n.lengthSquared()<1e-12f)continue;
            n.normalize();if(n.dot(n0)<0)n.negate();
            emit(matrix,out,face.a(),a,n,light);emit(matrix,out,face.b(),b,n,light);
            emit(matrix,out,face.c(),c,n,light);emit(matrix,out,face.c(),c,n,light);count++;
        }
        return count;
    }
    private static void epicPoint(Vertex v,Vector3f p0,Vector3f p1,Vector3f p2,Vector3f n0,Vector3f n1,Vector3f n2,float depth,Vector3f dest,Vector3f n){
        dest.set(p0).mul(v.a()).fma(v.b(),p1).fma(v.c(),p2);
        n.set(n0).mul(v.a()).fma(v.b(),n1).fma(v.c(),n2);
        if(n.lengthSquared()>1e-10f)dest.fma(depth,n.normalize());
    }
    private static void interpolate(Part part,boolean connected,Vertex v,Vector3f p0,Vector3f p1,Vector3f p2,Vector3f n0,Vector3f n1,Vector3f n2,
            float depth,Vector3f dest,Vector3f n){
        dest.set(p0).mul(v.a()).fma(v.b(),p1).fma(v.c(),p2);
        n.set(n0).mul(v.a()).fma(v.b(),n1).fma(v.c(),n2);
        if(n.lengthSquared()>1e-10f)dest.fma(SkinReliefMesh.reliefOffset(part,connected,v.height(),depth)/16f,n.normalize());
    }
    private static void emit(PoseStack.Pose matrix,VertexConsumer out,Vertex v,Vector3f p,Vector3f n,int light){
        out.addVertex(matrix,p.x,p.y,p.z).setColor(0xffffffff).setUv(v.u(),v.v())
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix,n.x,n.y,n.z);
    }
    public static void nativePart(LivingEntity actor,Part part,ModelPart model,PoseStack pose,MultiBufferSource buffers,int light){
        if(!allowed(actor)||!has(part))return;
        renderNative(actor,part,model,pose,buffers,light,active,HdAvatarSkins.texture(),AvatarLooks.current().relief(),near(actor),NATIVE,false);
    }
    static void npcPart(LivingEntity actor,Part part,ModelPart model,PoseStack pose,MultiBufferSource buffers,int light,
            NpcSkinCatalog.Entry entry,Relief relief){
        if(entry==null||relief==Relief.OFF||actor.isInvisible())return;
        if(npcGeneration!=NpcSkinCatalog.generation()){npcGeneration=NpcSkinCatalog.generation();NPC_NATIVE.clear();}
        var prepared=entry.relief();
        if(prepared.low.get(part).isEmpty())return;
        var cache=NPC_NATIVE.computeIfAbsent(prepared,k->new WeakHashMap<>());
        // Compact solid seams on nearby custom NPC textures; distant NPCs
        // retain the ordinary skin and never allocate new GPU textures.
        renderNative(actor,part,model,pose,buffers,light,prepared,actor instanceof dev.anjo7778.sao.entity.CityNpc npcActor?NpcFaceTextures.texture(npcActor,entry):entry.texture(),relief==Relief.NORMAL?Relief.CONNECTED:relief,false,cache,true);
    }
    private static void renderNative(LivingEntity actor,Part part,ModelPart model,PoseStack pose,MultiBufferSource buffers,int light,
            Prepared prepared,ResourceLocation texture,Relief style,boolean high,Map<ModelPart,NativeSurface> cache,boolean npc){
        if(!model.visible||model.skipDraw)return;
        var rig=ArticulatedRig.reliefSource(model);
        boolean articulated=rig!=null;
        if(rig==null)rig=ContourRig.source(model);
        Object sourceKey=rig;
        NativeSurface surface=cache.get(model);
        if(surface==null||surface.articulated!=articulated||surface.sourceKey!=sourceKey){
            try{
                Collector collector=new Collector();
                if(rig!=null){for(var v:rig)collector.vertices.add(sample(v));}
                else model.visit(new PoseStack(),(matrix,path,index,cube)->cube.compile(new PoseStack().last(),collector,0,0,0xffffffff));
                List<Sample> samples=new ArrayList<>();
                for(int i=0;i+3<collector.vertices.size();i+=4){
                    var s=collector.vertices;
                    samples.add(s.get(i));samples.add(s.get(i+1));samples.add(s.get(i+2));
                    samples.add(s.get(i));samples.add(s.get(i+2));samples.add(s.get(i+3));
                }
                List<Source> source=new ArrayList<>();
                for(int i=0;i<samples.size();i+=3)source.add(new Source(uv(samples.get(i)),uv(samples.get(i+1)),uv(samples.get(i+2))));
                surface=new NativeSurface(List.copyOf(samples),articulated,sourceKey,npc?List.of():bindPatches(prepared.high.get(part),source),bindPatches(prepared.low.get(part),source));cache.put(model,surface);
            }catch(RuntimeException ex){LOG.warn("Unsupported native skin relief part {}",part,ex);cache.put(model,new NativeSurface(List.of(),articulated,sourceKey,List.of(),List.of()));return;}
        }
        var list=high?surface.high:surface.low;if(list.isEmpty())return;
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(texture));int before=submitted;
        pose.pushPose();
        try{
            model.translateAndRotate(pose);
            for(var bound:list){
                int i=bound.triangle*3;
                var a=surface.vertices.get(i);var b=surface.vertices.get(i+1);var c=surface.vertices.get(i+2);
                if(articulated){
                    int base=bound.triangle/2*4;boolean second=bound.triangle%2!=0;
                    a=sample(ArticulatedRig.reliefVertex(model,base));
                    b=sample(ArticulatedRig.reliefVertex(model,base+(second?2:1)));
                    c=sample(ArticulatedRig.reliefVertex(model,base+(second?3:2)));
                }
                drawStyle(part,pose,out,light,bound.triangles,pos(a),pos(b),pos(c),norm(a),norm(b),norm(c),style);
            }
        }finally{pose.popPose();}
        if(submitted>before){if(npc)npcFrames++;else nativeFrames++;}
    }
    private static Sample sample(dev.anjo7778.sao.simulation.LimbMesh.Vertex v){
        return new Sample(v.x()/16f,v.y()/16f,v.z()/16f,v.u(),v.v(),v.nx(),v.ny(),v.nz());
    }
    private static Uv uv(Sample s){return new Uv(s.u,s.v);}
    private static Vector3f pos(Sample s){return new Vector3f(s.x,s.y,s.z);}
    private static Vector3f norm(Sample s){return new Vector3f(s.nx,s.ny,s.nz);}
    private static final class Collector implements VertexConsumer {
        final List<Sample> vertices=new ArrayList<>();
        float x,y,z,u,v;
        @Override public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer setUv(float u,float v){this.u=u;this.v=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setUv2(int u,int v){return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){vertices.add(new Sample(this.x,this.y,this.z,u,v,x,y,z));return this;}
    }
}
