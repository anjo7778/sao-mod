package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.NpcAvatarDefaults;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioMaterial;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import java.io.*;
import java.util.*;

/** User-supplied, wide-arm UV skins in local resource packs. No web queries,
 * no account lookups, and no file decoding on the render path. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class NpcSkinCatalog {
    record Entry(ResourceLocation texture,SkinReliefRenderer.Prepared relief,StudioAppearanceProject profile,StudioMaterial.Maps maps,int size,NpcMouthArt mouth,StudioFaceOverrides.Prepared eyes){
        boolean slim(){return profile!=null&&profile.slim();}
    }
    private record Catalog(Map<UUID,Entry> exact,Map<Integer,Entry> pool){}
    private static volatile Catalog valid=new Catalog(Map.of(),Map.of());
    private static volatile long generation;
    static long generation(){return generation;}
    private NpcSkinCatalog(){}
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)resources->{
            var exact=new HashMap<UUID,Entry>();var pool=new HashMap<Integer,Entry>();
            var entries=resources.listResources("textures/npc",id->id.getNamespace().equals("sao")&&id.getPath().endsWith(".png"));
            int inspected=0,advanced=0;
            for(var e:new TreeMap<ResourceLocation,net.minecraft.server.packs.resources.Resource>(entries).entrySet()){
                String key=e.getKey().getPath().substring("textures/npc/".length(),e.getKey().getPath().length()-4);
                if(!key.matches("pool/(0[0-9]|[12][0-9]|3[01])")&&!key.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))continue;
                if(++inspected>64)break;
                try(var in=e.getValue().open()){
                    byte[] bytes=in.readNBytes(SkinPngRules.NPC_MAX_BYTES+1);int size=SkinPngRules.npcDimension(bytes);
                    try(var img=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
                        if(img.getWidth()!=size||img.getHeight()!=size)continue;
                        int scale=size/64;boolean face=false,torso=false;
                        for(int y=8*scale;y<16*scale;y++)for(int x=8*scale;x<16*scale;x++)face|=(img.getPixelRGBA(x,y)>>>24)>=128;
                        for(int y=20*scale;y<32*scale;y++)for(int x=20*scale;x<28*scale;x++)torso|=(img.getPixelRGBA(x,y)>>>24)>=128;
                        if(face&&torso){
                            StudioAppearanceProject profile=null;StudioMaterial.Maps maps=null;StudioFaceOverrides.Prepared eyes=null;
                            if(advanced<32){
                                try{
                                    var loaded=readProfile(resources,e.getKey(),bytes);
                                    if(loaded!=null){
                                        maps=StudioMaps.prepare(img,loaded.maps(),128);
                                        eyes=StudioFaceOverrides.prepare(img,loaded.maps().eyes());
                                        // Retain only bounded parsed settings, not duplicate encoded image/map data.
                                        profile=new StudioAppearanceProject(new byte[0],loaded.slim(),loaded.relief(),loaded.studio(),loaded.hair(),StudioMaps.Asset.EMPTY);
                                        advanced++;
                                    }
                                }catch(Exception ex){LogUtils.getLogger().warn("Invalid NPC Studio companion {}; keeping the PNG",e.getKey(),ex);}
                            }
                            NpcMouthArt mouth=null;
                            if(profile!=null){
                                try{
                                    var path=e.getKey().getPath();var id=ResourceLocation.fromNamespaceAndPath(e.getKey().getNamespace(),path.substring(0,path.length()-4)+".speech.png");
                                    var resource=resources.getResource(id);
                                    if(resource.isPresent())try(var mouthStream=resource.get().open()){mouth=NpcMouthArt.read(img,mouthStream);}
                                }catch(Exception ex){LogUtils.getLogger().warn("Invalid NPC mouth variant {}; keeping neutral mouth",e.getKey(),ex);}
                            }
                            var entry=new Entry(e.getKey(),SkinReliefRenderer.prepareNpc(img,profile!=null&&profile.slim()),profile,maps,size,mouth,eyes);
                            if(key.startsWith("pool/"))pool.put(Integer.parseInt(key.substring(5)),entry);
                            else exact.put(UUID.fromString(key),entry);
                        }
                    }
                }catch(Exception ex){LogUtils.getLogger().warn("Invalid local NPC skin {}",e.getKey(),ex);}
            }
            valid=new Catalog(Map.copyOf(exact),Map.copyOf(pool));generation++;
        });
    }
    private static StudioAppearanceProject readProfile(ResourceManager resources,ResourceLocation png,byte[] bytes)throws IOException{
        var path=png.getPath();var id=ResourceLocation.fromNamespaceAndPath(png.getNamespace(),path.substring(0,path.length()-4)+".appearance.json");
        var resource=resources.getResource(id);if(resource.isEmpty())return null;
        try(var in=resource.get().open()){
            var profile=StudioAppearanceProject.read(in,16*1024*1024);
            if(!Arrays.equals(profile.png(),bytes))throw new IOException("NPC companion sourcePNG differs from the matching PNG");
            return profile;
        }
    }
    static boolean near(LivingEntity actor){
        var c=Minecraft.getInstance();var camera=c.getCameraEntity();
        return camera!=null&&actor.distanceToSqr(camera)<=9*9;
    }
    static AvatarAppearance appearance(dev.anjo7778.sao.entity.CityNpc npc){
        var original=npc.appearance();var e=entry(npc.getUUID());
        if(e==null||e.profile==null||!near(npc))return original;
        // Visual only; keep authoritative race, body, outfit, and palette
        // from the NPC. The imported hairstyle and advanced local effects
        // replace only their explicitly authored appearance choices.
        var appearance=original.withHair(e.profile.hair()).withRelief(e.profile.relief()).withStudio(e.profile.studio());
        return appearance.relief()==AvatarAppearance.Relief.ARTWORK?appearance.artwork():appearance;
    }
    static Entry entry(UUID id){
        var current=valid;var exact=current.exact().get(id);if(exact!=null)return exact;
        return current.pool().get(NpcAvatarDefaults.skinSlot(id));
    }
    static ResourceLocation skin(UUID id){var e=entry(id);return e==null?null:e.texture();}
}
