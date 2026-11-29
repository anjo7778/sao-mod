package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.SkillFavorites;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Local singleplayer per-world sword favorites; no authority over gameplay. */
public final class SkillFavoritesStore {
    private static Path active;
    private static SkillFavorites current=SkillFavorites.DEFAULT;
    private SkillFavoritesStore(){}
    private static Path path(Minecraft c){return c.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
        .resolve("sao-avatar").resolve(c.player.getUUID()+".sword-favorites");}
    static void sync(Minecraft c){
        if(!HdAvatarSkins.allowed(c)){active=null;current=SkillFavorites.DEFAULT;return;}
        Path next=path(c);if(next.equals(active))return;
        active=next;current=SkillFavorites.DEFAULT;
        if(!Files.isRegularFile(next))return;
        try(var in=Files.newInputStream(next)){
            byte[] bytes=in.readNBytes(801);
            if(bytes.length>800)throw new IOException("Favorites too large");
            current=SkillFavorites.decode(new String(bytes,StandardCharsets.UTF_8));
        }catch(Exception ex){LogUtils.getLogger().warn("Invalid sword favorites; using defaults",ex);}
    }
    static SkillFavorites current(){return current;}
    static void save(Minecraft c,SkillFavorites value)throws IOException{
        if(!HdAvatarSkins.allowed(c))throw new IOException("No active Aincrad adventure");
        sync(c);Path target=path(c);Files.createDirectories(target.getParent());
        Path tmp=Files.createTempFile(target.getParent(),"favorites-",".tmp");
        try{
            Files.writeString(tmp,value.encode(),StandardCharsets.UTF_8);
            try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
            current=value;active=target;
        }finally{Files.deleteIfExists(tmp);}
    }
}
