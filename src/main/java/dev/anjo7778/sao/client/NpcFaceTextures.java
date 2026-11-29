package dev.anjo7778.sao.client;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioBlinkClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.util.*;

/** Tick-side shared nearest-skin cache; no file decoding or uploads while rendering. */
final class NpcFaceTextures {
    static final long MAX_RGBA_BYTES=36L*1024*1024;
    static final int MAX_PROFILES=8;
    private static final Map<ResourceLocation,Variants> cache=new HashMap<>();
    private static final Set<ResourceLocation> unavailable=new HashSet<>();
    private static ClientLevel world;
    private static long generation=-1,serial,rgbaBytes;
    private static int scan;
    private record Request(NpcSkinCatalog.Entry entry,double distance){}
    private record Variants(ResourceLocation open,ResourceLocation half,ResourceLocation closed,ResourceLocation speak,long bytes){
        ResourceLocation choose(CityNpc actor,ResourceLocation base){
            if(closed!=null)switch(StudioBlinkClock.phase(actor.getUUID(),actor.tickCount)){
                case HALF:return half;
                case CLOSED:return closed;
                default:break;
            }
            if(speak!=null&&actor.speakingMouthOpen())return speak;
            return open==null?base:open;
        }
    }
    private NpcFaceTextures(){}
    static long rgbaBytes(){return rgbaBytes;}
    static int profiles(){return cache.size();}
    private static Variants current(CityNpc actor,NpcSkinCatalog.Entry entry){
        return NpcSkinCatalog.near(actor)&&generation==NpcSkinCatalog.generation()&&world==Minecraft.getInstance().level?cache.get(entry.texture()):null;
    }
    static ResourceLocation texture(CityNpc actor,NpcSkinCatalog.Entry entry){
        var v=current(actor,entry);return v==null?entry.texture():v.choose(actor,entry.texture());
    }
    static StudioBlinkClock.Phase observed(CityNpc actor,ResourceLocation selected){
        var e=NpcSkinCatalog.entry(actor.getUUID());if(e==null)return null;
        var v=current(actor,e);if(v==null||v.closed==null)return null;
        return v.closed.equals(selected)?StudioBlinkClock.Phase.CLOSED:v.half.equals(selected)?StudioBlinkClock.Phase.HALF:StudioBlinkClock.Phase.OPEN;
    }
    static boolean speaking(CityNpc actor,ResourceLocation selected){
        var e=NpcSkinCatalog.entry(actor.getUUID());var v=e==null?null:current(actor,e);
        return v!=null&&v.speak!=null&&v.speak.equals(selected);
    }
    static boolean speechReady(CityNpc actor){var e=NpcSkinCatalog.entry(actor.getUUID());var v=e==null?null:current(actor,e);return v!=null&&v.speak!=null;}
    static boolean ready(CityNpc npc){
        var e=NpcSkinCatalog.entry(npc.getUUID());var v=e==null?null:current(npc,e);return v!=null&&v.closed!=null;
    }
    private static boolean eligible(NpcSkinCatalog.Entry e){
        return e!=null&&e.profile()!=null&&(e.profile().studio().eyes().enabled()||e.profile().studio().grade().enabled()||e.mouth()!=null);
    }
    static void sync(Minecraft c){
        if(world!=c.level||generation!=NpcSkinCatalog.generation()){
            clear(c);world=c.level;generation=NpcSkinCatalog.generation();scan=0;
        }
        if(c.level==null||c.player==null||c.getCameraEntity()==null||scan++%5!=0)return;
        var camera=c.getCameraEntity();Map<ResourceLocation,Request> nearest=new HashMap<>();
        for(var entity:c.level.entitiesForRendering()){
            if(!(entity instanceof CityNpc npc)||npc.isInvisible()||!npc.isAlive()||!NpcSkinCatalog.near(npc))continue;
            var e=NpcSkinCatalog.entry(npc.getUUID());
            if(!eligible(e)||unavailable.contains(e.texture()))continue;
            nearest.merge(e.texture(),new Request(e,npc.distanceToSqr(camera)),(a,b)->a.distance<=b.distance?a:b);
        }
        var sorted=nearest.values().stream().sorted(Comparator.comparingDouble(Request::distance)
            .thenComparing(r->r.entry.texture().toString())).toList();
        Set<ResourceLocation> wanted=new LinkedHashSet<>();long reserved=0;
        for(var request:sorted){
            if(wanted.size()>=MAX_PROFILES)break;
            var e=request.entry;var old=cache.get(e.texture());var style=e.profile().studio();
            long worst=4L*e.size()*e.size()*((style.eyes().enabled()?2:0)+(style.grade().enabled()?1:0)+(e.mouth()!=null?1:0));
            long cost=old==null?worst:old.bytes;
            if(reserved+cost>MAX_RGBA_BYTES)continue;
            reserved+=cost;wanted.add(e.texture());
        }
        var iterator=cache.entrySet().iterator();
        while(iterator.hasNext()){
            var e=iterator.next();if(!wanted.contains(e.getKey())){release(c,e.getValue());iterator.remove();}
        }
        // Prepare at most one distinct skin every five ticks.
        for(var key:wanted){
            if(cache.containsKey(key))continue;
            try{
                var v=build(c,nearest.get(key).entry);
                if(v.bytes==0){unavailable.add(key);break;}
                if(rgbaBytes+v.bytes>MAX_RGBA_BYTES){releaseUncounted(c,v);break;}
                cache.put(key,v);rgbaBytes+=v.bytes;
            }catch(Exception ex){unavailable.add(key);LogUtils.getLogger().warn("NPC face texture unavailable: {}",key,ex);}
            break;
        }
    }
    private static Variants build(Minecraft c,NpcSkinCatalog.Entry e)throws IOException{
        var resource=c.getResourceManager().getResource(e.texture()).orElseThrow(()->new IOException("NPC source missing"));
        byte[] bytes;try(var stream=resource.open()){bytes=stream.readNBytes(SkinPngRules.NPC_MAX_BYTES+1);}
        int size=SkinPngRules.npcDimension(bytes);
        if(size!=e.size())throw new IOException("NPC image changed");
        var style=e.profile().studio();var grade=style.grade();
        ResourceLocation open=null,half=null,closed=null,speak=null;boolean success=false;
        try(var source=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
            if(source.getWidth()!=size||source.getHeight()!=size)throw new IOException("Invalid NPC image");
            var plan=StudioFacePaint.calibrate(source,style.eyes());
            if(grade.enabled())open=upload(c,StudioFacePaint.paint(source,grade,plan,0));
            var authored=style.eyes().enabled()?e.eyes():null;
            if(plan.blink()||authored!=null){
                half=upload(c,StudioFacePaint.paint(source,grade,plan,.55f,authored));
                closed=upload(c,StudioFacePaint.paint(source,grade,plan,1,authored));
            }
            if(e.mouth()!=null){
                NativeImage speaking=StudioFacePaint.paint(source,grade,plan,0);
                try{e.mouth().paint(speaking,grade);}
                catch(RuntimeException|Error ex){speaking.close();throw ex;}
                speak=upload(c,speaking);
            }
            long count=(open!=null?1:0)+(half!=null?1:0)+(closed!=null?1:0)+(speak!=null?1:0);
            success=true;return new Variants(open,half,closed,speak,count*4L*size*size);
        }finally{if(!success){drop(c,open);drop(c,half);drop(c,closed);drop(c,speak);}}
    }
    private static ResourceLocation upload(Minecraft c,NativeImage image){
        DynamicTexture tex=null;boolean success=false;
        try{
            tex=new DynamicTexture(image);image=null;
            var id=ResourceLocation.fromNamespaceAndPath("sao","avatar/npc-face/"+(++serial));
            c.getTextureManager().register(id,tex);success=true;return id;
        }finally{if(!success&&tex!=null)tex.close();if(image!=null)image.close();}
    }
    private static void drop(Minecraft c,ResourceLocation id){if(id!=null)c.getTextureManager().release(id);}
    private static void releaseUncounted(Minecraft c,Variants v){drop(c,v.open);drop(c,v.half);drop(c,v.closed);drop(c,v.speak);}
    private static void release(Minecraft c,Variants v){releaseUncounted(c,v);rgbaBytes-=v.bytes;}
    private static void clear(Minecraft c){
        for(var v:cache.values())releaseUncounted(c,v);
        cache.clear();unavailable.clear();rgbaBytes=0;
    }
}
