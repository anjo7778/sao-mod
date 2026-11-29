package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.AvatarAppearance.Relief;
import dev.anjo7778.sao.simulation.SkinReliefMesh;
import dev.anjo7778.sao.simulation.SkinReliefMesh.Part;
import dev.anjo7778.sao.simulation.StudioShape;
import dev.anjo7778.sao.simulation.StudioStyle.Shape;
import dev.anjo7778.sao.simulation.StudioSurface;
import dev.anjo7778.sao.simulation.StudioArmorTopology;
import dev.anjo7778.sao.simulation.StudioMaterial;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Vector3f;
import org.joml.Vector4f;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.client.model.VertexBuilder;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.EpicFightRenderTypes;
import yesman.epicfight.client.renderer.patched.layer.WearableItemLayer;
import java.util.function.Supplier;
import java.util.*;

/** Opt-in replacement of the original Epic Fight player skin draw, never the
 * armature, animation or hitbox. The pinned standard wide/slim meshes only.
 * Original posed triangles and bind-space skin weights are authoritative.
 * Original render type, vertex color, overlay and texture coordinates survive.
 * No modification of shared vertex arrays, GL state or other entity meshes. */
public final class EpicContourMesh {
    private static final String[] NAMES={"head","hat","torso","jacket","rightArm","rightSleeve","leftArm","leftSleeve","rightLeg","rightPants","leftLeg","leftPants"};
    private static final Map<SkinnedMesh,Plan> PLANS=new WeakHashMap<>();
    private static final Map<SkinnedMesh,EnumMap<Part,List<SkinReliefRenderer.Bound>>> RELIEF=new WeakHashMap<>();
    private static final List<StudioSurface.Triangle> ONE=StudioSurface.grid(1),TWO=StudioSurface.grid(2),FOUR=StudioSurface.grid(4);
    private static final int MAX_VERTICES=240000;
    private static long generation=-1,worldTriangles,povTriangles,shapedReliefTriangles;
    private static long failedGeneration=-2;
    private static PoseStack lastStack;
    private static AbstractClientPlayer lastActor;
    private static boolean weightedLayers,armorHookSeen,povLayerSeen,pendingPov,activePov;
    private static Fit pendingFit,activeFit;
    private static final Map<SkinnedMesh,List<StudioArmorTopology.Region>> ARMOR_TOPOLOGY=new WeakHashMap<>();
    private static final EnumMap<EquipmentSlot,Long> ARMOR_COUNTS=new EnumMap<>(EquipmentSlot.class);
    private static long povArmorTriangles,materialTriangles;
    public static long materialTriangles(){return materialTriangles;}
    public static long armorTriangles(EquipmentSlot slot){return ARMOR_COUNTS.getOrDefault(slot,0L);}
    public static long povArmorTriangles(){return povArmorTriangles;}
    private record Fit(boolean torso,boolean arms,boolean legs,Set<EquipmentSlot> slots){
        boolean allows(String part){return part.equals("torso")?torso:part.endsWith("Arm")?arms:part.endsWith("Leg")&&legs;}
    }
    private static Plan pendingArmorPlan,activeArmorPlan;
    private static Shape pendingArmorShape,activeArmorShape;
    private static PoseStack armorStack;
    private static long armorTriangles;
    public static long armorTriangles(){return armorTriangles;}
    public static void noteArmorHook(){armorHookSeen=true;}
    public static void beginLayers(net.minecraft.world.entity.LivingEntity actor,PoseStack stack){
        boolean matched=actor==lastActor&&stack==lastStack;
        weightedLayers=matched;activeArmorPlan=matched?pendingArmorPlan:null;
        activeArmorShape=matched?pendingArmorShape:null;armorStack=matched?stack:null;
        activeFit=matched?pendingFit:null;activePov=matched&&pendingPov;
        lastActor=null;lastStack=null;pendingArmorPlan=null;pendingArmorShape=null;pendingFit=null;pendingPov=false;
    }
    public static void beginPovLayers(net.minecraft.world.entity.LivingEntity actor,PoseStack stack){povLayerSeen=true;beginLayers(actor,stack);}
    public static void endLayers(){weightedLayers=false;activeArmorPlan=null;activeArmorShape=null;armorStack=null;activeFit=null;activePov=false;}
    private record Plan(Map<String,StudioSurface.Frame> frames){}
    private record Output(Vector3f position,Vector3f normal,float u,float v){}
    private record Source(Vector3f bind,Vector3f normal,Vector3f posed,Vector3f posedNormal,float[] matrix,float u,float v){}
    private EpicContourMesh(){}
    public static long worldTriangles(){return worldTriangles;}
    public static long povTriangles(){return povTriangles;}
    public static long shapedReliefTriangles(){return shapedReliefTriangles;}
    public static boolean weightedLayers(){return weightedLayers;}
    public static void layers(boolean on){weightedLayers=on;}
    public static boolean consume(AbstractClientPlayer actor,PoseStack stack){
        boolean hit=actor==lastActor&&stack==lastStack;lastActor=null;lastStack=null;return hit;
    }
    private static boolean skinPart(String name){
        for(String n:NAMES)if(n.equals(name))return true;return false;
    }
    private static String baseName(String n){return switch(n){
        case "hat"->"head";case "jacket"->"torso";case "rightSleeve"->"rightArm";case "leftSleeve"->"leftArm";
        case "rightPants"->"rightLeg";case "leftPants"->"leftLeg";default->n;
    };}
    private static Part overlay(String n){return switch(n){
        case "hat"->Part.HAT;case "jacket"->Part.JACKET;case "rightSleeve"->Part.RIGHT_SLEEVE;case "leftSleeve"->Part.LEFT_SLEEVE;
        case "rightPants"->Part.RIGHT_PANTS;case "leftPants"->Part.LEFT_PANTS;default->null;
    };}
    private static SkinnedMesh stockMesh(EquipmentSlot slot){
        return switch(slot){case CHEST->Meshes.CHESTPLATE.get();case LEGS->Meshes.LEGGINS.get();case FEET->Meshes.BOOTS.get();default->null;};
    }
    private static List<StudioArmorTopology.Region> topology(SkinnedMesh mesh,boolean boots){
        return ARMOR_TOPOLOGY.computeIfAbsent(mesh,key->{
            if(key.getPartEntry().size()!=1||!key.hasPart("noGroups"))throw new IllegalArgumentException("Unsupported stock armor groups");
            var part=key.getPart("noGroups");
            if(part.getVanillaPartTransform()!=null)throw new IllegalArgumentException("Unsupported armor transform");
            int[] indices=part.getVertices().stream().mapToInt(v->v.position).toArray();
            return StudioArmorTopology.classify(key.positions(),indices,boots);
        });
    }
    private static boolean supported(AbstractClientPlayer actor,EquipmentSlot slot,boolean pov){
        if(!armorHookSeen||pov&&(!povLayerSeen||slot!=EquipmentSlot.CHEST)||!StudioArmorFit.optedIn(actor)||!StudioArmorFit.stock(actor,slot))return false;
        var stock=stockMesh(slot);
        if(stock==null||WearableItemLayer.getCachedModel(actor.getItemBySlot(slot).getItem())!=stock)return false;
        try{
            if(slot==EquipmentSlot.CHEST){
                if(stock.getPartEntry().size()!=3)return false;
                for(String name:new String[]{"torso","rightArm","leftArm"})
                    if(!stock.hasPart(name)||stock.getPart(name).getVanillaPartTransform()!=null||stock.getPart(name).getVertices().size()%3!=0)return false;
            }else topology(stock,slot==EquipmentSlot.FEET);
            return true;
        }catch(RuntimeException ex){return false;}
    }
    private static Fit fitting(AbstractClientPlayer actor,boolean pov){
        EnumSet<EquipmentSlot> accepted=EnumSet.noneOf(EquipmentSlot.class);
        for(var slot:new EquipmentSlot[]{EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET})
            if(supported(actor,slot,pov))accepted.add(slot);
        boolean chest=actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()||accepted.contains(EquipmentSlot.CHEST);
        boolean legs=actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()||accepted.contains(EquipmentSlot.LEGS);
        boolean feet=actor.getItemBySlot(EquipmentSlot.FEET).isEmpty()||accepted.contains(EquipmentSlot.FEET);
        // A region deforms only if every piece covering it is supported.
        return new Fit(chest&&legs,chest,legs&&feet,Set.copyOf(accepted));
    }
    private static boolean clear(AbstractClientPlayer a,String name){
        String n=baseName(name);
        if(n.equals("head")||n.equals("hat"))return a.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        if(n.equals("torso"))return a.getItemBySlot(EquipmentSlot.CHEST).isEmpty()&&a.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
        if(n.endsWith("Arm"))return a.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        return a.getItemBySlot(EquipmentSlot.LEGS).isEmpty()&&a.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }
    private static Plan plan(SkinnedMesh mesh){
        Map<String,StudioSurface.Frame> frames=new HashMap<>();
        for(var entry:mesh.getPartEntry())if(!skinPart(entry.getKey()))throw new IllegalArgumentException("Nonstandard player mesh");
        for(String name:NAMES)if(!mesh.hasPart(name))throw new IllegalArgumentException("Incomplete standard skin mesh");
        float[] pos=mesh.positions();
        for(String name:new String[]{"head","torso","rightArm","leftArm","rightLeg","leftLeg"}){
            var vertices=mesh.getPart(name).getVertices();
            float minX=Float.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=-minX,maxY=-minX,maxZ=-minX;
            for(var v:vertices){
                int i=v.position*3;
                minX=Math.min(minX,pos[i]);maxX=Math.max(maxX,pos[i]);
                minY=Math.min(minY,pos[i+1]);maxY=Math.max(maxY,pos[i+1]);
                minZ=Math.min(minZ,pos[i+2]);maxZ=Math.max(maxZ,pos[i+2]);
            }
            float h=(maxY-minY)*16,w=(maxX-minX)*16,d=(maxZ-minZ)*16;
            if(name.equals("head")){
                if(h>=7.5f&&h<=8.5f&&w>=7.5f&&w<=8.5f&&d>=7.5f&&d<=8.5f){
                    frames.put(name,new StudioSurface.Frame((minX+maxX)/2,maxY,(minZ+maxZ)/2,-8,StudioShape.Kind.CROWN));
                    frames.put("hat",new StudioSurface.Frame((minX+maxX)/2,maxY,(minZ+maxZ)/2,-8,StudioShape.Kind.CROWN_HAT));
                }
                continue;
            }
            var kind=name.equals("torso")?StudioShape.Kind.TORSO:name.endsWith("Arm")?StudioShape.Kind.ARM:StudioShape.Kind.LEG;
            if(h<11.5f||h>12.5f||d<3.5f||d>4.5f||w<(kind==StudioShape.Kind.TORSO?7.5f:2.5f)||w>(kind==StudioShape.Kind.TORSO?8.5f:4.5f))
                throw new IllegalArgumentException("Unsupported bind-space proportions "+name+" "+w+"/"+h+"/"+d);
            frames.put(name,new StudioSurface.Frame((minX+maxX)/2,maxY,(minZ+maxZ)/2,kind==StudioShape.Kind.ARM?-2:0,kind));
        }
        return new Plan(Map.copyOf(frames));
    }
    private static OpenMatrix4f[] transforms(Armature armature,OpenMatrix4f[] poses){
        OpenMatrix4f[] result=new OpenMatrix4f[poses.length];
        for(int i=0;i<poses.length;i++){
            if(poses[i]==null)throw new IllegalArgumentException("Missing pose");
            result[i]=new OpenMatrix4f(poses[i]);
            if(armature!=null){var joint=armature.searchJointById(i);if(joint==null)throw new IllegalArgumentException("Missing joint");result[i].mulBack(joint.getToOrigin());}
        }
        return result;
    }
    private static Source source(SkinnedMesh mesh,VertexBuilder v,OpenMatrix4f[] poses,OpenMatrix4f[] normals,Map<Long,Source> cache){
        // Each index triplet may reuse a pose calculation within this draw.
        // Use a collision-free 21-bit triplet, otherwise reject nonstandard assets.
        if(v.position<0||v.position>=1<<21||v.normal<0||v.normal>=1<<21||v.uv<0||v.uv>=1<<21)throw new IllegalArgumentException("Skin index budget");
        long key=((long)v.position<<42)|((long)v.normal<<21)|v.uv;
        Source existing=cache.get(key);if(existing!=null)return existing;
        float[] p=mesh.positions(),n=mesh.normals(),uv=mesh.uvs(),w=mesh.weights();
        int i=v.position*3,j=v.normal*3;
        Vector3f bind=new Vector3f(p[i],p[i+1],p[i+2]),norm=new Vector3f(n[j],n[j+1],n[j+2]);
        Vector4f transformed=new Vector4f();Vector3f animatedNormal=new Vector3f();
        mesh.getVertexPosition(v.position,transformed,poses);
        mesh.getVertexNormal(v.position,v.normal,animatedNormal,normals);
        int count=mesh.affectingJointCounts()[v.position];int[] js=mesh.affectingJointIndices()[v.position],ws=mesh.affectingWeightIndices()[v.position];
        float[] mat=new float[9];
        for(int k=0;k<count;k++){
            var m=poses[js[k]];float f=w[ws[k]];
            mat[0]+=m.m00*f;mat[1]+=m.m10*f;mat[2]+=m.m20*f;
            mat[3]+=m.m01*f;mat[4]+=m.m11*f;mat[5]+=m.m21*f;
            mat[6]+=m.m02*f;mat[7]+=m.m12*f;mat[8]+=m.m22*f;
        }
        var result=new Source(bind,norm,new Vector3f(transformed.x,transformed.y,transformed.z),animatedNormal,mat,uv[v.uv*2],uv[v.uv*2+1]);
        cache.put(key,result);return result;
    }
    private static Vector3f mix(Vector3f a,Vector3f b,Vector3f c,float u,float v,float w){
        return new Vector3f(a).mul(u).fma(v,b).fma(w,c);
    }
    private static float mix(float a,float b,float c,float u,float v,float w){return a*u+b*v+c*w;}
    private static Vector3f rotate(Source a,Source b,Source c,float u,float v,float w,float x,float y,float z){
        float[] A=a.matrix,B=b.matrix,C=c.matrix;
        return new Vector3f(
            mix(A[0],B[0],C[0],u,v,w)*x+mix(A[1],B[1],C[1],u,v,w)*y+mix(A[2],B[2],C[2],u,v,w)*z,
            mix(A[3],B[3],C[3],u,v,w)*x+mix(A[4],B[4],C[4],u,v,w)*y+mix(A[5],B[5],C[5],u,v,w)*z,
            mix(A[6],B[6],C[6],u,v,w)*x+mix(A[7],B[7],C[7],u,v,w)*y+mix(A[8],B[8],C[8],u,v,w)*z);
    }
    private static Output point(Source a,Source b,Source c,float u,float v,float w,StudioSurface.Frame frame,Shape style,float height,float texU,float texV){
        Vector3f p=mix(a.posed,b.posed,c.posed,u,v,w),normal=mix(a.posedNormal,b.posedNormal,c.posedNormal,u,v,w);
        if(frame!=null){
            Vector3f bind=mix(a.bind,b.bind,c.bind,u,v,w);
            var delta=frame.delta(style,bind.x,bind.y,bind.z);
            p.add(rotate(a,b,c,u,v,w,delta.x(),delta.y(),delta.z()));
            Vector3f n=mix(a.normal,b.normal,c.normal,u,v,w);
            var corrected=frame.normal(style,bind.x,bind.y,bind.z,n.x,n.y,n.z);
            normal=rotate(a,b,c,u,v,w,corrected.nx(),corrected.ny(),corrected.nz());
        }
        if(normal.lengthSquared()>1e-10f)normal.normalize();
        else normal.set(0,1,0);
        p.fma(height,normal);
        if(!p.isFinite()||!normal.isFinite())throw new IllegalArgumentException("Nonfinite animated skin");
        return new Output(p,normal,texU,texV);
    }
    private static Output point(Source a,Source b,Source c,StudioSurface.Bary q,StudioSurface.Frame frame,Shape shape){
        return point(a,b,c,q.a(),q.b(),q.c(),frame,shape,0,
            mix(a.u,b.u,c.u,q.a(),q.b(),q.c()),mix(a.v,b.v,c.v,q.a(),q.b(),q.c()));
    }
    private static Output relief(Source a,Source b,Source c,SkinReliefMesh.Vertex q,StudioSurface.Frame frame,Shape shape,Part part,Relief relief){
        float h=SkinReliefMesh.reliefOffset(part,relief,q.height())/16f;
        return point(a,b,c,q.a(),q.b(),q.c(),frame,shape,h,q.u(),q.v());
    }
    private static void push(List<Output> out,Output a,Output b,Output c,boolean wall){
        if(out.size()+3>MAX_VERTICES)throw new IllegalArgumentException("Weighted appearance mesh budget");
        if(wall){
            Vector3f n=new Vector3f(b.position).sub(a.position).cross(new Vector3f(c.position).sub(a.position));
            if(n.lengthSquared()<1e-12f)return;
            n.normalize();a=new Output(a.position,n,a.u,a.v);b=new Output(b.position,n,b.u,b.v);c=new Output(c.position,n,c.u,c.v);
        }
        out.add(a);out.add(b);out.add(c);
    }
    /** Tangent axes from the actual posed surface and its original UVs.
     * Mirrored islands preserve handedness; relief walls keep geometric normals. */
    private static int pushMapped(List<Output> out,Output a,Output b,Output c,boolean wall,StudioMaterial.Maps maps,
            StudioMaterial.Settings settings,boolean slim,boolean preserveFace){
        if(wall||maps==null){push(out,a,b,c,wall);return 0;}
        float u1=b.u-a.u,v1=b.v-a.v,u2=c.u-a.u,v2=c.v-a.v,det=u1*v2-u2*v1;
        var rect=StudioMaterial.faceAt(slim,(a.u+b.u+c.u)/3,(a.v+b.v+c.v)/3);
        if(Math.abs(det)<1e-10f||rect==null||preserveFace&&rect.face()){push(out,a,b,c,false);return 0;}
        Vector3f e1=new Vector3f(b.position).sub(a.position),e2=new Vector3f(c.position).sub(a.position);
        Vector3f t=new Vector3f(e1).mul(v2).fma(-v1,e2).div(det);
        Vector3f bt=new Vector3f(e2).mul(u1).fma(-u2,e1).div(det);
        if(t.lengthSquared()<1e-10f||bt.lengthSquared()<1e-10f||!t.isFinite()||!bt.isFinite()){push(out,a,b,c,false);return 0;}
        Output A=mapped(a,t,bt,maps.at(settings,rect,a.u,a.v)),B=mapped(b,t,bt,maps.at(settings,rect,b.u,b.v)),C=mapped(c,t,bt,maps.at(settings,rect,c.u,c.v));
        push(out,A,B,C,false);return A!=a||B!=b||C!=c?1:0;
    }
    private static Output mapped(Output v,Vector3f tangent,Vector3f bitangent,StudioMaterial.Normal map){
        if(map.flat())return v;
        Vector3f n=v.normal,t=new Vector3f(tangent).fma(-tangent.dot(n),n);
        if(t.lengthSquared()<1e-10f)return v;t.normalize();
        Vector3f b=new Vector3f(n).cross(t);if(b.dot(bitangent)<0)b.negate();
        Vector3f result=new Vector3f(n).mul(map.z()).fma(map.x(),t).fma(map.y(),b);
        if(result.lengthSquared()<1e-10f||!result.isFinite())return v;
        return new Output(v.position,result.normalize(),v.u,v.v);
    }
    private static List<SkinReliefRenderer.Bound> bind(SkinnedMesh mesh,String name,Part part,boolean near){
        var vertices=mesh.getPart(name).getVertices();float[] uv=mesh.uvs();
        List<SkinReliefRenderer.Source> source=new ArrayList<>();
        for(int i=0;i+2<vertices.size();i+=3){
            var a=vertices.get(i);var b=vertices.get(i+1);var c=vertices.get(i+2);
            source.add(new SkinReliefRenderer.Source(new SkinReliefMesh.Uv(uv[a.uv*2],uv[a.uv*2+1]),
                new SkinReliefMesh.Uv(uv[b.uv*2],uv[b.uv*2+1]),new SkinReliefMesh.Uv(uv[c.uv*2],uv[c.uv*2+1])));
        }
        return SkinReliefRenderer.bind(part,source,near);
    }
    /** Called at the actual original skin draw site. A false result means
     * the caller must execute Epic Fight's unchanged renderer. Validation and
     * CPU mesh construction finish before any vertices are submitted. */
    public static boolean draw(AbstractClientPlayer actor,SkinnedMesh mesh,PoseStack stack,MultiBufferSource buffers,RenderType type,
            int light,float r,float g,float b,float alpha,int overlay,Armature armature,OpenMatrix4f[] poses,boolean pov){
        lastActor=null;lastStack=null;pendingArmorPlan=null;pendingArmorShape=null;pendingFit=null;pendingPov=false;
        if(actor==null||!SkinReliefRenderer.appearanceAllowed(actor)||poses==null||alpha<.99f)return false;
        var appearance=AvatarLooks.current();Shape shape=appearance.studio().shape();
        var settings=appearance.studio().surface();
        boolean slim=actor.getSkin().model()==PlayerSkin.Model.SLIM;
        var maps=settings.enabled()&&settings.strength()>0&&SkinReliefRenderer.near(actor)&&!StudioIrisMaterials.shaderMapped(net.minecraft.client.Minecraft.getInstance())?HdAvatarSkins.surfaceMaps():null;
        boolean preserveFace=appearance.studio().eyes().enabled();
        boolean art=appearance.relief()==Relief.ARTWORK;
        if((!shape.enabled()&&maps==null&&!art)||failedGeneration==SkinReliefRenderer.generation())return false;
        if(mesh!=(actor.getSkin().model()==PlayerSkin.Model.SLIM?Meshes.ALEX:Meshes.BIPED).get())return false;
        List<Output> output=new ArrayList<>();EnumSet<Part> completed=EnumSet.noneOf(Part.class);
        int shaped=0,reliefCount=0,mappedCount=0;Plan fitPlan=null;Fit fit=null;
        try{
            if(generation!=SkinReliefRenderer.generation()){generation=SkinReliefRenderer.generation();RELIEF.clear();}
            var plan=PLANS.computeIfAbsent(mesh,EpicContourMesh::plan);
            fit=fitting(actor,pov);if(!fit.slots().isEmpty())fitPlan=plan;
            OpenMatrix4f[] total=transforms(armature,poses),normals=new OpenMatrix4f[total.length];
            for(int i=0;i<total.length;i++)normals[i]=new OpenMatrix4f(total[i]).removeTranslation();
            Map<Long,Source> sources=new HashMap<>();
            var reliefCache=RELIEF.computeIfAbsent(mesh,k->new EnumMap<>(Part.class));
            for(String name:NAMES){
                var part=mesh.getPart(name);
                if(part.isHidden())continue;
                // First-person visibility is selected by Epic Fight before
                // this call; never reveal a hidden head, torso or legs.
                if(part.getVanillaPartTransform()!=null)throw new IllegalArgumentException("External part transform");
                String base=baseName(name);
                boolean crown=base.equals("head");
                var frame=crown?(art&&clear(actor,name)?plan.frames.get(name):null):shape.enabled()&&(clear(actor,name)||fit.allows(base))?plan.frames.get(base):null;
                Shape partShape=crown?dev.anjo7778.sao.simulation.StudioStyle.DEFAULT_SHAPE.toggle():shape;
                var partMaps=clear(actor,name)?maps:null;
                var grid=frame==null?(partMaps==null?ONE:TWO):frame.kind()==StudioShape.Kind.TORSO||frame.kind()==StudioShape.Kind.CROWN||frame.kind()==StudioShape.Kind.CROWN_HAT?FOUR:TWO;
                var vertices=part.getVertices();if(vertices.size()%3!=0)throw new IllegalArgumentException("Nontriangular source");
                for(int i=0;i<vertices.size();i+=3){
                    Source a=source(mesh,vertices.get(i),total,normals,sources),bb=source(mesh,vertices.get(i+1),total,normals,sources),c=source(mesh,vertices.get(i+2),total,normals,sources);
                    for(var tri:grid)mappedCount+=pushMapped(output,point(a,bb,c,tri.a(),frame,partShape),point(a,bb,c,tri.b(),frame,partShape),point(a,bb,c,tri.c(),frame,partShape),false,partMaps,settings,slim,preserveFace);
                    if(frame!=null)shaped+=grid.size();
                }
                Part layer=overlay(name);Relief style=appearance.relief();
                if(layer==null||style==Relief.OFF||!clear(actor,name)||!SkinReliefRenderer.has(layer))continue;
                var bound=reliefCache.computeIfAbsent(layer,k->bind(mesh,name,k,true));
                int before=output.size();
                for(var entry:bound){
                    int i=entry.triangle()*3;
                    Source a=source(mesh,vertices.get(i),total,normals,sources),bb=source(mesh,vertices.get(i+1),total,normals,sources),c=source(mesh,vertices.get(i+2),total,normals,sources);
                    for(var tri:entry.triangles()){
                        boolean wall=tri.a().height()!=1||tri.b().height()!=1||tri.c().height()!=1;
                        mappedCount+=pushMapped(output,relief(a,bb,c,tri.a(),frame,partShape,layer,style),relief(a,bb,c,tri.b(),frame,partShape,layer,style),relief(a,bb,c,tri.c(),frame,partShape,layer,style),wall,partMaps,settings,slim,preserveFace);
                    }
                }
                if(output.size()>before){completed.add(layer);reliefCount+=(output.size()-before)/3;}
            }
            if((shaped==0&&mappedCount==0)||output.isEmpty())return false;
        }catch(RuntimeException|LinkageError ex){
            failedGeneration=SkinReliefRenderer.generation();
            LogUtils.getLogger().warn("Weighted Studio mesh unavailable for current skin; retaining Epic Fight's original draw",ex);return false;
        }
        VertexConsumer out=buffers.getBuffer(EpicFightRenderTypes.getTriangulated(type));var matrix=stack.last();
        for(var v:output)out.addVertex(matrix,v.position.x,v.position.y,v.position.z).setColor(r,g,b,alpha)
            .setUv(v.u,v.v).setOverlay(overlay).setLight(light).setNormal(matrix,v.normal.x,v.normal.y,v.normal.z);
        for(Part part:completed)SkinReliefRenderer.noteEpic(part);
        shapedReliefTriangles+=reliefCount;materialTriangles+=mappedCount;
        if(pov)povTriangles+=shaped;else worldTriangles+=shaped;
        lastActor=actor;lastStack=stack;pendingArmorPlan=fitPlan;pendingArmorShape=fitPlan==null?null:shape;pendingFit=fit;pendingPov=pov;
        return true;
    }

    /** Render the observed stock chestplate with exactly the player's bind
     * frames, not the armor's enlarged bounds. The same path accepts the
     * original trim atlas wrapper and glint consumer, preserving their UVs. */
    public static boolean drawArmor(SkinnedMesh mesh,PoseStack stack,Supplier<VertexConsumer> consumer,int light,
            float r,float g,float b,float alpha,int overlay,Armature armature,OpenMatrix4f[] poses){
        noteArmorHook();
        if(activeArmorPlan==null||activeArmorShape==null||activeFit==null||armorStack!=stack||poses==null)return false;
        EquipmentSlot slot=mesh==Meshes.CHESTPLATE.get()?EquipmentSlot.CHEST:mesh==Meshes.LEGGINS.get()?EquipmentSlot.LEGS:mesh==Meshes.BOOTS.get()?EquipmentSlot.FEET:null;
        if(slot==null||!activeFit.slots().contains(slot))return false;
        List<Output> output=new ArrayList<>();int fitted=0;
        try{
            var total=transforms(armature,poses);var normals=new OpenMatrix4f[total.length];
            for(int i=0;i<total.length;i++)normals[i]=new OpenMatrix4f(total[i]).removeTranslation();
            Map<Long,Source> sources=new HashMap<>();
            for(var entry:mesh.getPartEntry()){
                var name=entry.getKey();var part=entry.getValue();
                if(part.isHidden())continue;
                if(part.getVanillaPartTransform()!=null)return false;
                var vertices=part.getVertices();if(vertices.size()%3!=0)return false;
                var regions=slot==EquipmentSlot.CHEST?null:topology(mesh,slot==EquipmentSlot.FEET);
                if(regions!=null&&regions.size()!=vertices.size()/3)return false;
                for(int i=0;i<vertices.size();i+=3){
                    String region=regions==null?name:switch(regions.get(i/3)){case TORSO->"torso";case RIGHT_LEG->"rightLeg";case LEFT_LEG->"leftLeg";};
                    if(!activeArmorPlan.frames.containsKey(region))return false;
                    var frame=activeFit.allows(region)?activeArmorPlan.frames.get(region):null;
                    var grid=frame==null?ONE:frame.kind()==StudioShape.Kind.TORSO?FOUR:TWO;
                    Source a=source(mesh,vertices.get(i),total,normals,sources),b0=source(mesh,vertices.get(i+1),total,normals,sources),c=source(mesh,vertices.get(i+2),total,normals,sources);
                    for(var tri:grid)push(output,point(a,b0,c,tri.a(),frame,activeArmorShape),point(a,b0,c,tri.b(),frame,activeArmorShape),
                        point(a,b0,c,tri.c(),frame,activeArmorShape),false);
                    if(frame!=null)fitted+=grid.size();
                }
            }
        }catch(RuntimeException|LinkageError ex){
            LogUtils.getLogger().warn("Stock armor fitting failed; retaining original armor",ex);return false;
        }
        if(output.isEmpty()||fitted==0)return false;
        var out=consumer.get();var matrix=stack.last();
        for(var v:output)out.addVertex(matrix,v.position.x,v.position.y,v.position.z).setColor(r,g,b,alpha)
            .setUv(v.u,v.v).setOverlay(overlay).setLight(light).setNormal(matrix,v.normal.x,v.normal.y,v.normal.z);
        armorTriangles+=fitted;ARMOR_COUNTS.merge(slot,(long)fitted,Long::sum);if(activePov)povArmorTriangles+=fitted;return true;
    }
}
