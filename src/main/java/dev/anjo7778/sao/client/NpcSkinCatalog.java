package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.NpcAvatarDefaults;
import dev.anjo7778.sao.simulation.SkinPngRules;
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
    record Entry(ResourceLocation texture,SkinReliefRenderer.Prepared relief){}
    private record Catalog(Map<UUID,Entry> exact,Map<Integer,Entry> pool){}
    private static volatile Catalog valid=new Catalog(Map.of(),Map.of());
    private static volatile long generation;
    static long generation(){return generation;}
    private NpcSkinCatalog(){}
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)resources->{
            var exact=new HashMap<UUID,Entry>();var pool=new HashMap<Integer,Entry>();
            var entries=resources.listResources("textures/npc",id->id.getNamespace().equals("sao")&&id.getPath().endsWith(".png"));
            int inspected=0;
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
                        if(face&&torso){var entry=new Entry(e.getKey(),SkinReliefRenderer.prepareNpc(img));
                            if(key.startsWith("pool/"))pool.put(Integer.parseInt(key.substring(5)),entry);
                            else exact.put(UUID.fromString(key),entry);}
                    }
                }catch(Exception ex){LogUtils.getLogger().warn("Invalid local NPC skin {}",e.getKey(),ex);}
            }
            valid=new Catalog(Map.copyOf(exact),Map.copyOf(pool));generation++;
        });
    }
    static Entry entry(UUID id){
        var current=valid;var exact=current.exact().get(id);if(exact!=null)return exact;
        return current.pool().get(NpcAvatarDefaults.skinSlot(id));
    }
    static ResourceLocation skin(UUID id){var e=entry(id);return e==null?null:e.texture();}
}
