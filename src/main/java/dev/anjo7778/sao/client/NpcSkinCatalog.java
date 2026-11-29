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
    private record Catalog(Map<UUID,ResourceLocation> exact,Map<Integer,ResourceLocation> pool,Map<String,ResourceLocation> roles){}
    private static volatile Catalog valid=new Catalog(Map.of(),Map.of(),Map.of());
    private NpcSkinCatalog(){}
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener)resources->{
            var exact=new HashMap<UUID,ResourceLocation>();var pool=new HashMap<Integer,ResourceLocation>();var roles=new HashMap<String,ResourceLocation>();
            var entries=resources.listResources("textures/npc",id->id.getNamespace().equals("sao")&&id.getPath().endsWith(".png"));
            int inspected=0;
            for(var e:new TreeMap<ResourceLocation,net.minecraft.server.packs.resources.Resource>(entries).entrySet()){
                String key=e.getKey().getPath().substring("textures/npc/".length(),e.getKey().getPath().length()-4);
                if(!key.matches("roles/(resident|innkeeper|merchant|guild_clerk|blacksmith|healer|quest_clerk|adventurer)/(0[0-9]|1[0-5])")&&!key.matches("pool/(0[0-9]|[12][0-9]|3[01])")&&!key.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))continue;
                if(++inspected>192)break;
                try(var in=e.getValue().open()){
                    byte[] bytes=in.readNBytes(SkinPngRules.NPC_MAX_BYTES+1);int size=SkinPngRules.npcDimension(bytes);
                    if(size<=0)continue;
                    try(var img=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
                        if(img.getWidth()!=size||img.getHeight()!=size)continue;
                        int scale=size/64;boolean face=false,torso=false;
                        for(int y=8*scale;y<16*scale;y++)for(int x=8*scale;x<16*scale;x++)face|=(img.getPixelRGBA(x,y)>>>24)>=128;
                        for(int y=20*scale;y<32*scale;y++)for(int x=20*scale;x<28*scale;x++)torso|=(img.getPixelRGBA(x,y)>>>24)>=128;
                        if(face&&torso){if(key.startsWith("pool/"))pool.put(Integer.parseInt(key.substring(5)),e.getKey());
                            else if(key.startsWith("roles/"))roles.put(key,e.getKey());
                            else exact.put(UUID.fromString(key),e.getKey());}
                    }
                }catch(Exception ex){LogUtils.getLogger().warn("Invalid local NPC skin {}",e.getKey(),ex);}
            }
            valid=new Catalog(Map.copyOf(exact),Map.copyOf(pool),Map.copyOf(roles));
        });
    }
    static ResourceLocation skin(UUID id,dev.anjo7778.sao.simulation.NpcRoster.Occupation role){
        var current=valid;var exact=current.exact().get(id);if(exact!=null)return exact;
        int slot=NpcAvatarDefaults.skinSlot(id);
        // Preserve existing generic assignments when a pack adds role assets.
        var generic=current.pool().get(slot);if(generic!=null)return generic;
        String prefix="roles/"+role.name().toLowerCase(Locale.ROOT)+"/";
        return current.roles().get(prefix+String.format(Locale.ROOT,"%02d",slot%16));
    }
}
