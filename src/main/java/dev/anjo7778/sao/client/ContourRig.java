package dev.anjo7778.sao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anjo7778.sao.simulation.LimbMesh.Vertex;
import dev.anjo7778.sao.simulation.StudioShape;
import dev.anjo7778.sao.simulation.StudioShape.Kind;
import dev.anjo7778.sao.simulation.StudioStyle.Shape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;

/** Native model part replacement uses the exact baked UVs and animated pose.
 * One cached closed geometry per part/style; ordinary and armored rigs retain
 * vanilla emission. Does not touch entity hitboxes, reach or server state. */
public final class ContourRig {
    private record Selection(Shape shape,Kind kind){}
    private record Cached(Selection selection,List<Vertex> mesh){}
    private record DetailCache(List<Vertex> original,Selection selection,NativeSurfaceDetail.Context context,List<Vertex> mapped){}
    private static final Map<ModelPart,NativeSurfaceDetail.Context> SURFACE=new WeakHashMap<>();
    private static final Map<ModelPart,DetailCache> DETAIL=new WeakHashMap<>();
    private static final Set<ModelPart> NPC=Collections.newSetFromMap(new WeakHashMap<>());
    private static long surfaceFrames,npcFrames;
    public static long surfaceFrames(){return surfaceFrames;}
    public static long npcFrames(){return npcFrames;}
    private static final Map<ModelPart,List<Vertex>> RAW=new WeakHashMap<>();
    private static final Map<ModelPart,Cached> CACHE=new WeakHashMap<>();
    private static final Map<ModelPart,Selection> ACTIVE=new WeakHashMap<>();
    private static long frames,armorFrames;
    private static final Set<ModelPart> ARMOR=Collections.newSetFromMap(new WeakHashMap<>());
    public static long armorFrames(){return armorFrames;}
    private ContourRig(){}
    public static long frames(){return frames;}
    public static void bind(PlayerModel<?> model,LivingEntity actor){
        var all=new ModelPart[]{model.head,model.hat,model.body,model.jacket,model.rightArm,model.leftArm,model.rightSleeve,model.leftSleeve,
                model.rightLeg,model.leftLeg,model.rightPants,model.leftPants};
        for(var part:all){ACTIVE.remove(part);SURFACE.remove(part);NPC.remove(part);}
        var c=Minecraft.getInstance();if(actor.isInvisible()||actor.isSpectator())return;
        boolean npc=actor instanceof dev.anjo7778.sao.entity.CityNpc;
        NpcSkinCatalog.Entry entry=npc?NpcSkinCatalog.entry(actor.getUUID()):null;
        if(npc){
            if(entry==null||entry.profile()==null||!NpcSkinCatalog.near(actor))return;
        }else if(actor!=c.player||!HdAvatarSkins.allowed(c)||HdAvatarSkins.baseTexture()==null)return;
        var appearance=AvatarLooks.forActor(actor);var style=appearance.studio().shape();
        var maps=npc?entry.maps():HdAvatarSkins.surfaceMaps();var settings=appearance.studio().surface();
        boolean slim=npc?entry.slim():HdAvatarSkins.model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        NativeSurfaceDetail.Context detail=settings.enabled()&&settings.strength()>0&&maps!=null&&(npc||!StudioIrisMaterials.shaderMapped(c))
            ?new NativeSurfaceDetail.Context(maps,settings,slim,appearance.studio().eyes().enabled()):null;
        boolean art=appearance.relief()==dev.anjo7778.sao.simulation.AvatarAppearance.Relief.ARTWORK;
        if(!style.enabled()&&detail==null&&!art)return;
        if(!npc&&c.screen==null&&c.options.getCameraType().isFirstPerson())return;
        if(npc)Collections.addAll(NPC,all);
        // Stock armor uses the same deformation. With unsupported equipment,
        // leave its covered region rigid; leggings also cover lower torso.
        boolean nativeFit=!dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(actor)||c.screen instanceof HdAvatarScreen;
        boolean chest=actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()||nativeFit&&StudioArmorFit.region(actor,EquipmentSlot.CHEST);
        boolean legs=actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty()||nativeFit&&StudioArmorFit.region(actor,EquipmentSlot.LEGS);
        boolean feet=actor.getItemBySlot(EquipmentSlot.FEET).isEmpty()||nativeFit&&StudioArmorFit.region(actor,EquipmentSlot.FEET);
        if(style.enabled()||detail!=null){
            if(chest&&legs)skin(style,Kind.TORSO,detail,model.body,model.jacket);
            if(chest)skin(style,Kind.ARM,detail,model.rightArm,model.rightSleeve,model.leftArm,model.leftSleeve);
            if(legs&&feet)skin(style,Kind.LEG,detail,model.rightLeg,model.rightPants,model.leftLeg,model.leftPants);
        }
        if(actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty()){
            if(art){
                var crown=dev.anjo7778.sao.simulation.StudioStyle.DEFAULT_SHAPE.toggle();
                skin(crown,Kind.CROWN,detail,model.head);
                skin(crown,Kind.CROWN_HAT,detail,model.hat);
            }
            else if(detail!=null)skin(dev.anjo7778.sao.simulation.StudioStyle.DEFAULT_SHAPE,Kind.CROWN,detail,model.head,model.hat);
        }
    }
    public static void clearArmor(HumanoidModel<?> model){
        for(var part:new ModelPart[]{model.body,model.head,model.hat,model.rightArm,model.leftArm,model.rightLeg,model.leftLeg}){
            if(ARMOR.remove(part))ACTIVE.remove(part);
        }
    }
    public static void bindArmor(HumanoidModel<?> model,LivingEntity actor,EquipmentSlot slot){
        clearArmor(model);
        var c=Minecraft.getInstance();
        // Epic Fight may call this native layer to inspect a bake. Do not
        // replace the armor source geometry during that offscreen bake.
        if(AvatarGeometry.insideEpicLayers()||!StudioArmorFit.optedIn(actor)||!StudioArmorFit.stock(actor,slot)
            ||dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(actor)&&!(c.screen instanceof HdAvatarScreen))return;
        var shape=AvatarLooks.current().studio().shape();
        boolean chest=StudioArmorFit.region(actor,EquipmentSlot.CHEST),legs=StudioArmorFit.region(actor,EquipmentSlot.LEGS),
            feet=StudioArmorFit.region(actor,EquipmentSlot.FEET);
        if((slot==EquipmentSlot.CHEST||slot==EquipmentSlot.LEGS)&&chest&&legs)armor(shape,Kind.TORSO,model.body);
        if(slot==EquipmentSlot.CHEST&&chest)armor(shape,Kind.ARM,model.rightArm,model.leftArm);
        if((slot==EquipmentSlot.LEGS||slot==EquipmentSlot.FEET)&&legs&&feet)armor(shape,Kind.LEG,model.rightLeg,model.leftLeg);
    }
    private static void skin(Shape s,Kind k,NativeSurfaceDetail.Context detail,ModelPart... parts){
        set(s,k,parts);if(detail!=null)for(var part:parts)SURFACE.put(part,detail);
    }
    private static void armor(Shape s,Kind k,ModelPart... parts){set(s,k,parts);Collections.addAll(ARMOR,parts);}
    private static void set(Shape s,Kind k,ModelPart... parts){var a=new Selection(s,k);for(var part:parts)ACTIVE.put(part,a);}
    static Vertex vertex(ModelPart part,Vertex v){var s=ACTIVE.get(part);return s==null?v:StudioShape.deform(v,s.shape,s.kind);}
    static List<Vertex> source(ModelPart part){
        var s=ACTIVE.get(part);if(s==null)return null;
        var cached=CACHE.get(part);if(cached!=null&&cached.selection.equals(s))return cached.mesh;
        if(!RAW.containsKey(part)){
            List<Vertex> raw=null;
            try{
                var collector=new Capture();int[] cubes={0};
                part.visit(new PoseStack(),(p,path,index,cube)->{cubes[0]++;cube.compile(new PoseStack().last(),collector,0,0,0xffffffff);});
                if(cubes[0]==1&&collector.vertices.size()==24)raw=StudioShape.tessellate(collector.vertices,s.kind==Kind.TORSO||s.kind==Kind.CROWN||s.kind==Kind.CROWN_HAT?.5f:1f);
            }catch(RuntimeException ignored){/* unknown rig: retain original */}
            RAW.put(part,raw);
        }
        var raw=RAW.get(part);if(raw==null)return null;
        var mesh=raw.stream().map(v->StudioShape.deform(v,s.shape,s.kind)).toList();
        CACHE.put(part,new Cached(s,mesh));return mesh;
    }
    private static List<Vertex> detail(ModelPart part,List<Vertex> original,boolean articulate){
        var context=SURFACE.get(part);var selection=ACTIVE.get(part);
        if(context==null&&(!articulate||selection==null))return original;
        var cached=DETAIL.get(part);
        if(cached!=null&&cached.original==original&&Objects.equals(cached.selection,selection)&&Objects.equals(cached.context,context))return cached.mapped;
        var shaped=articulate&&selection!=null?original.stream().map(v->StudioShape.deform(v,selection.shape,selection.kind)).toList():original;
        var mapped=NativeSurfaceDetail.apply(shaped,context);
        DETAIL.put(part,new DetailCache(original,selection,context,mapped));return mapped;
    }
    static List<Vertex> articulatedSkin(ModelPart part,List<Vertex> source){return detail(part,source,true);}
    static void noteSkin(ModelPart part){if(SURFACE.containsKey(part))surfaceFrames++;if(NPC.contains(part)&&ACTIVE.containsKey(part))npcFrames++;}
    public static boolean render(ModelPart part,PoseStack pose,VertexConsumer out,int light,int overlay,int color){
        if(!part.visible||part.skipDraw)return false;
        var source=source(part);if(source==null)return false;
        var mesh=detail(part,source,false);
        pose.pushPose();
        try{
            part.translateAndRotate(pose);var matrix=pose.last();
            for(var v:mesh)out.addVertex(matrix,v.x()/16f,v.y()/16f,v.z()/16f).setColor(color).setUv(v.u(),v.v())
                .setOverlay(overlay).setLight(light).setNormal(matrix,v.nx(),v.ny(),v.nz());
        }finally{pose.popPose();}
        frames++;if(ARMOR.contains(part))armorFrames++;else noteSkin(part);return true;
    }
    private static final class Capture implements VertexConsumer {
        final List<Vertex> vertices=new ArrayList<>();
        float x,y,z,u,v;
        @Override public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer setUv(float u,float v){this.u=u;this.v=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setUv2(int u,int v){return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){vertices.add(new Vertex(this.x*16,this.y*16,this.z*16,u,v,x,y,z));return this;}
    }
}
