package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.CameraProfile;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.file.*;
import java.util.Properties;
import java.io.IOException;

/** Native fallback preferences only. Epic Fight remains sole owner when present. */
public final class RpgCameraPreferences {
    private static boolean loaded;
    private static CameraProfile current=CameraProfile.DEFAULT;
    private RpgCameraPreferences(){}
    private static Path path(){return FMLPaths.CONFIGDIR.get().resolve("sao-camera.properties");}
    public static CameraProfile current(){return current;}
    static void load(){
        if(loaded)return;loaded=true;
        var p=new Properties();
        try{
            if(Files.isRegularFile(path()))try(var in=Files.newInputStream(path())){p.load(in);}
            current=new CameraProfile(CameraProfile.Mode.valueOf(p.getProperty("mode","VANILLA")),
                Integer.parseInt(p.getProperty("zoom","8")),0);
            if(current.mode()!=CameraProfile.Mode.VANILLA&&current.mode()!=CameraProfile.Mode.CENTER)current=CameraProfile.DEFAULT;
        }catch(Exception ex){current=CameraProfile.DEFAULT;LogUtils.getLogger().warn("Invalid native camera preferences",ex);}
    }
    static void save(CameraProfile p)throws IOException{
        if(p.mode()!=CameraProfile.Mode.VANILLA&&p.mode()!=CameraProfile.Mode.CENTER)
            throw new IllegalArgumentException("Native shoulder camera is not available yet");
        var props=new Properties();props.setProperty("mode",p.mode().name());props.setProperty("zoom",Integer.toString(p.zoom()));
        Path file=path();Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),"sao-camera-",".tmp");
        try{
            try(var out=Files.newOutputStream(tmp)){props.store(out,"SAO native camera preferences");}
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
            current=p;loaded=true;
        }finally{Files.deleteIfExists(tmp);}
    }
}
