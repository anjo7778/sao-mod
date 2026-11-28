package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.LevelResource;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import org.slf4j.Logger;

/** Local-world cosmetic state, independent of the HD image and progression.
 * No reads/writes in render callbacks and no network activity. */
public final class AvatarLooks {
    private static final Logger LOG=LogUtils.getLogger();
    private static Path active;
    private static AvatarAppearance current=AvatarAppearance.DEFAULT;
    private AvatarLooks(){}
    private static Path path(Minecraft c){return c.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
        .resolve("sao-avatar").resolve(c.player.getUUID()+".looks");}
    public static void sync(Minecraft c){
        if(!HdAvatarSkins.allowed(c)){active=null;current=AvatarAppearance.DEFAULT;return;}
        Path next=path(c);
        if(next.equals(active))return;
        active=next;current=AvatarAppearance.DEFAULT;
        if(!Files.isRegularFile(next))return;
        try(var in=Files.newInputStream(next)){
            byte[] bytes=in.readNBytes(4097);
            if(bytes.length>4096)throw new IOException("Cosmetic profile too large");
            var p=new Properties();p.load(new ByteArrayInputStream(bytes));
            if(!"1".equals(p.getProperty("schema")))throw new IOException("Unknown cosmetic schema");
            current=new AvatarAppearance(Body.valueOf(p.getProperty("body")),Hair.valueOf(p.getProperty("hair")),
                Ancestry.valueOf(p.getProperty("ancestry")),Outfit.valueOf(p.getProperty("outfit")),
                Tone.valueOf(p.getProperty("hairTone")),Tone.valueOf(p.getProperty("accessoryTone")),
                Relief.valueOf(p.getProperty("relief","NORMAL")));
        }catch(Exception e){LOG.warn("Invalid local cosmetic profile; using default geometry",e);}
    }
    public static AvatarAppearance current(){return current;}
    public static AvatarAppearance forActor(LivingEntity actor){
        var c=Minecraft.getInstance();
        return actor==c.player&&active!=null&&HdAvatarSkins.allowed(c)&&!actor.isSpectator()&&!actor.isInvisible()
            ?current:AvatarAppearance.DEFAULT;
    }
    public static void save(Minecraft c,AvatarAppearance appearance)throws IOException{
        if(!HdAvatarSkins.allowed(c))throw new IOException("Open an Aincrad singleplayer world first");
        sync(c);Path target=path(c);Files.createDirectories(target.getParent());
        var p=new Properties();
        p.setProperty("schema","1");p.setProperty("body",appearance.body().name());p.setProperty("hair",appearance.hair().name());
        p.setProperty("ancestry",appearance.ancestry().name());p.setProperty("outfit",appearance.outfit().name());
        p.setProperty("hairTone",appearance.hairTone().name());p.setProperty("accessoryTone",appearance.accessoryTone().name());
        p.setProperty("relief",appearance.relief().name());
        Path temp=Files.createTempFile(target.getParent(),"looks-",".tmp");
        try{
            try(var out=Files.newOutputStream(temp)){p.store(out,"SAO local cosmetics");}
            try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
            current=appearance;active=target;
        }finally{Files.deleteIfExists(temp);}
    }
    static void reload(Minecraft c){active=null;sync(c);}
}
