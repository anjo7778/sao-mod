package dev.anjo7778.sao.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.util.regex.Pattern;

/** Explicit, one-time Studio launch request. Writes only local game framebuffer
 * samples and a process-session marker. No desktop, microphone, network or
 * arbitrary file path supplied by the request. Bounded clips, no always-on video. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class LocalTestCapture {
    private static final Pattern ID=Pattern.compile("[a-f0-9]{32}");
    private static final int MAX_CLIPS=6,MAX_FRAMES=40;
    private static final long MAX_BYTES=64L*1024*1024;
    private static final KeyMapping CAPTURE=new KeyMapping("key.sao.test_capture",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F9,"key.categories.sao");
    private static boolean checked,clips,failed;
    private static String session;
    private static Path directory,clip;
    private static FileChannel channel;
    private static FileLock lock;
    private static int serial,frames,remaining,ticks;
    private static long bytes;
    private LocalTestCapture(){}
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys{
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(CAPTURE);}
    }
    private static Path safe(Path root,Path child)throws java.io.IOException{
        root=root.toAbsolutePath().normalize();child=child.toAbsolutePath().normalize();
        if(!child.startsWith(root)||Files.isSymbolicLink(root))throw new java.io.IOException("Unsafe local capture path");
        Path cursor=root;
        for(Path part:root.relativize(child)){
            cursor=cursor.resolve(part);
            if(Files.isSymbolicLink(cursor))throw new java.io.IOException("Linked local capture path");
            if(Files.exists(cursor,LinkOption.NOFOLLOW_LINKS)&&!cursor.toRealPath().startsWith(root.toRealPath()))
                throw new java.io.IOException("Redirected local capture path");
        }
        return child;
    }
    private static void status(String state)throws java.io.IOException{
        if(directory==null)return;
        var j=new JsonObject();j.addProperty("schema",1);j.addProperty("session",session);
        j.addProperty("pid",ProcessHandle.current().pid());j.addProperty("state",state);
        j.addProperty("clips",clips);j.addProperty("captured_clips",serial);
        Path path=safe(directory,directory.resolve("status.json"));
        Path temp=Files.createTempFile(directory,"status-",".tmp");
        try{
            Files.writeString(temp,j.toString());
            try{Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
    private static void initialize(Minecraft c){
        if(checked)return;checked=true;
        try{
            Path root=c.gameDirectory.toPath().toAbsolutePath().normalize();
            Path request=safe(root,root.resolve("mts-local-capture/request.json"));
            if(!Files.isRegularFile(request,LinkOption.NOFOLLOW_LINKS)||Files.size(request)>4096)return;
            var data=JsonParser.parseString(Files.readString(request)).getAsJsonObject();
            if(data.get("schema").getAsInt()!=1)return;
            String id=data.get("session").getAsString();long expires=data.get("expires").getAsLong();
            long now=System.currentTimeMillis()/1000;
            if(!ID.matcher(id).matches()||expires<now||expires>now+600)return;
            Path dest=safe(root,root.resolve("mts-local-capture/sessions").resolve(id));
            // A session can never be reused by another game launch.
            if(Files.exists(dest))return;
            Files.createDirectories(dest.getParent());Files.createDirectory(dest);
            directory=dest;session=id;clips=data.get("clips").getAsBoolean();
            Path marker=safe(directory,directory.resolve("active.lock"));
            channel=FileChannel.open(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            channel.write(java.nio.ByteBuffer.wrap(new byte[]{0}));
            lock=channel.tryLock(0,1,false);
            if(lock==null)throw new java.io.IOException("Capture session lock unavailable");
            status("running");
            Files.deleteIfExists(request);
            Runtime.getRuntime().addShutdownHook(new Thread(()->{
                try{status("stopping");}catch(Exception ignored){}
                try{if(lock!=null)lock.release();}catch(Exception ignored){}
                try{if(channel!=null)channel.close();}catch(Exception ignored){}
            },"sao-local-capture-close"));
            LogUtils.getLogger().info("SAO_LOCAL_CAPTURE_SESSION {}",session);
        }catch(Exception e){failed=true;LogUtils.getLogger().warn("Local test capture unavailable",e);
            try{if(channel!=null)channel.close();}catch(Exception ignored){}
        }
    }
    public static void trigger(String kind){
        var c=Minecraft.getInstance();
        if(!checked||failed||!clips||directory==null||c.player==null||c.getSingleplayerServer()==null
            ||remaining>0||serial>=MAX_CLIPS||bytes>=MAX_BYTES)return;
        if(!kind.equals("menu")&&!kind.equals("skill")&&!kind.equals("manual"))return;
        try{
            clip=safe(directory,directory.resolve(String.format(java.util.Locale.ROOT,"clip-%02d-%s",serial+1,kind)));
            Files.createDirectory(clip);
            serial++;frames=0;remaining=kind.equals("menu")?10:MAX_FRAMES;ticks=0;
            c.player.displayClientMessage(Component.literal("[TEST] Capturing Minecraft clip "+serial+"/"+MAX_CLIPS),true);
        }catch(Exception e){failed=true;LogUtils.getLogger().warn("Could not start local test clip",e);}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();initialize(c);
        boolean pressed=false;while(CAPTURE.consumeClick())pressed=true;
        if(pressed&&c.screen==null)trigger("manual");
        if(remaining<=0||failed)return;
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen instanceof ChatScreen){remaining=0;return;}
        if(++ticks%4!=0)return; // five samples per simulated game second
        try(var original=Screenshot.takeScreenshot(c.getMainRenderTarget())){
            int w=Math.min(960,original.getWidth());
            int h=Math.max(1,Math.round(original.getHeight()*(w/(float)original.getWidth())));
            Path path=safe(directory,clip.resolve(String.format(java.util.Locale.ROOT,"frame-%03d.png",frames)));
            if(w<original.getWidth()){
                try(var image=new NativeImage(w,h,true)){
                    original.resizeSubRectTo(0,0,original.getWidth(),original.getHeight(),image);
                    image.writeToFile(path);
                }
            }else original.writeToFile(path);
            long length=Files.size(path);
            if(length>8*1024*1024||bytes+length>MAX_BYTES){Files.deleteIfExists(path);remaining=0;return;}
            bytes+=length;frames++;remaining--;
            if(remaining==0)LogUtils.getLogger().info("SAO_LOCAL_CAPTURE_CLIP {} frames={}",clip.getFileName(),frames);
        }catch(Exception ex){remaining=0;failed=true;LogUtils.getLogger().warn("Local test capture failed",ex);}
    }
}
