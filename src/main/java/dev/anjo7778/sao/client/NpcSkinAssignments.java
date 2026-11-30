package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import java.nio.file.*;
import java.io.*;
import java.util.*;

@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
final class NpcSkinAssignments {
    private static final int LIMIT=100_000;
    private static final Map<UUID,ResourceLocation> assignments=new HashMap<>();
    private static Path file;
    private static boolean dirty, writable;
    private static int ticks;
    private NpcSkinAssignments(){}
    static ResourceLocation get(UUID id){return assignments.get(id);}
    static void remember(UUID id,ResourceLocation skin){
        if(file==null||!writable||skin==null||assignments.size()>=LIMIT)return;
        if(assignments.putIfAbsent(id,skin)==null)dirty=true;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        flush();assignments.clear();file=null;dirty=false;writable=false;ticks=0;
    }
    @SubscribeEvent public static void stopping(GameShuttingDownEvent event){flush();}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        Path next=mc.getSingleplayerServer()==null?null:mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("sao-avatar").resolve("npc-skins.properties");
        if(!Objects.equals(file,next)){
            flush();assignments.clear();file=next;dirty=false;writable=true;ticks=0;
            if(file!=null&&Files.exists(file)){
                try{
                    if(Files.size(file)>16L*1024*1024)throw new IOException("Oversized NPC skin assignments");
                    Properties p=new Properties();
                    try(var in=Files.newInputStream(file)){p.load(in);}
                    if(p.size()>LIMIT)throw new IOException("Too many NPC skin assignments");
                    for(String key:p.stringPropertyNames()){
                        UUID id=UUID.fromString(key);
                        var skin=ResourceLocation.tryParse(p.getProperty(key));
                        if(skin==null||!skin.getNamespace().equals("sao")||!skin.getPath().startsWith("textures/npc/")||!skin.getPath().endsWith(".png"))throw new IOException("Invalid NPC skin assignment");
                        assignments.put(id,skin);
                    }
                }catch(Exception ex){assignments.clear();writable=false;LogUtils.getLogger().warn("NPC skin assignments unreadable; retaining original file",ex);}
            }
        }
        if(++ticks>=100){ticks=0;flush();}
    }
    private static void flush(){
        if(!dirty||!writable||file==null)return;
        Path tmp=null;
        try{
            Files.createDirectories(file.getParent());
            tmp=Files.createTempFile(file.getParent(),"npc-skins-",".tmp");
            Properties p=new Properties();assignments.forEach((id,skin)->p.setProperty(id.toString(),skin.toString()));
            try(var out=Files.newOutputStream(tmp)){p.store(out,"SAO NPC skin identities");}
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
            dirty=false;
        }catch(IOException ex){LogUtils.getLogger().warn("Could not save NPC skin assignments",ex);}
        finally{if(tmp!=null)try{Files.deleteIfExists(tmp);}catch(IOException ignored){}}
    }
}
