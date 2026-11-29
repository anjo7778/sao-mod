package dev.anjo7778.sao.client;

import com.google.gson.JsonObject;
import dev.anjo7778.sao.diagnostics.LocalActionTrace;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.simulation.PostRenderCaptureWindow;
import dev.anjo7778.sao.simulation.LocalCaptureBudget;
import dev.anjo7778.sao.compat.CombatBackend;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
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
    private static final int MAX_CLIPS=LocalCaptureBudget.MAX_CLIPS;
    private static final long MAX_BYTES=LocalCaptureBudget.MAX_BYTES;
    private static final KeyMapping CAPTURE=new KeyMapping("key.sao.test_capture",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F9,"key.categories.sao");
    private static boolean checked,clips,failed;
    private static String session;
    private static Path directory,clip;
    private static FileChannel channel;
    private static FileLock lock;
    private static int serial;
    private static PostRenderCaptureWindow window;
    private static long bytes,menuId,clipBytes,clipBudget,clipAction;
    private static int clipWidth,clipHeight,requestedFrames;
    private static boolean menuVisible,menuGesture;
    private static final Map<Long,Set<Integer>> observed=new HashMap<>();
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
            LocalActionTrace.activate(safe(directory,directory.resolve("actions.jsonl")));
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
    /** Semantic gameplay bindings, not a general keyboard listener. */
    public static long action(String kind,String binding,Skill explicit){
        var c=Minecraft.getInstance();
        if(failed||directory==null||c.player==null||c.getSingleplayerServer()==null)return 0;
        var snap=CombatNetwork.snapshot();
        Skill selected=explicit!=null?explicit:snap==null?null:Skill.fromIndex(snap.selectedSkill());
        boolean combat=kind.equals("skill")||kind.equals("cycle")||kind.equals("select")||kind.equals("guard")||kind.equals("dodge");
        long id=LocalActionTrace.begin(kind,binding,combat?selected:null,combat&&snap!=null?snap.stamina():-1,combat&&snap!=null?snap.skillCooldown():-1);
        if(kind.equals("skill")||kind.equals("menu")||kind.equals("guard")||kind.equals("dodge")||kind.equals("manual"))
            trigger(kind,id,selected);
        return id;
    }
    public static long action(String kind,String binding){return action(kind,binding,null);}
    public static void rejected(long id,String reason){LocalActionTrace.note(id,"client","rejected_"+reason);}
    public static void openedMenu(long id){
        if(id==0)return;menuId=id;menuVisible=false;menuGesture=false;
        LocalActionTrace.note(id,"client","menu_opened");
    }
    public static void revealedMenu(){
        if(menuId>0&&!menuVisible){menuVisible=true;LocalActionTrace.note(menuId,"visual","menu_rendered");}
    }
    public static void gestureRendered(){
        if(menuId>0&&!menuGesture){menuGesture=true;LocalActionTrace.note(menuId,"visual","menu_gesture_rendered");}
    }
    private static void trigger(String kind,long id,Skill selected){
        var c=Minecraft.getInstance();
        if(!checked||failed||!clips||directory==null||c.player==null||c.getSingleplayerServer()==null)return;
        if(!Set.of("menu","skill","manual","guard","dodge").contains(kind))return;
        int requested=LocalCaptureBudget.frames(kind,selected);
        if(bytes>=MAX_BYTES||!capturing()&&serial>=MAX_CLIPS){
            LocalActionTrace.note(id,"capture","quota_reached");return;
        }
        if(capturing()){
            window.extend(requested);
            requestedFrames=Math.min(PostRenderCaptureWindow.MAX_FRAMES,Math.max(requestedFrames,window.frames()+requested));
            clipAction=id;
            LocalActionTrace.clip(id,clip.getFileName().toString());return;
        }
        try{
            clip=safe(directory,directory.resolve(String.format(java.util.Locale.ROOT,"clip-%02d-%s",serial+1,kind)));
            Files.createDirectory(clip);
            clipBudget=LocalCaptureBudget.share(bytes,serial);clipBytes=0;
            clipWidth=clipHeight=0;clipAction=id;requestedFrames=requested;
            serial++;window=new PostRenderCaptureWindow(requested);
            LocalActionTrace.clip(id,clip.getFileName().toString());
        }catch(Exception e){failed=true;LogUtils.getLogger().warn("Could not start local test clip",e);}
    }
    private static void observe(Minecraft c){
        if(!LocalActionTrace.enabled()||c.player==null||c.getSingleplayerServer()==null){observed.clear();return;}
        if(menuId>0&&!(c.screen instanceof AincradMenu)){
            LocalActionTrace.note(menuId,"outcome",menuVisible?"menu_closed":"menu_closed_before_reveal");
            menuId=0;
        }
        if(!CombatBackend.epicFightLoaded())return;
        var requests=LocalActionTrace.visualRequests();
        observed.keySet().retainAll(requests.keySet());
        for(var entry:requests.entrySet()){
            long id=entry.getKey();Skill skill=entry.getValue();
            var seen=observed.computeIfAbsent(id,k->new HashSet<>());
            for(int strike=0;strike<skill.move.hits;strike++)
                if(!seen.contains(strike)&&LocalEpicActionObservation.playing(c,skill,strike)){
                    seen.add(strike);
                    LocalActionTrace.note(id,"visual","client_animation_observed",skill,strike+1,-1);
                }
        }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();initialize(c);
        boolean pressed=false;while(CAPTURE.consumeClick())pressed=true;
        if(pressed&&c.screen==null)action("manual","key.sao.test_capture");
        observe(c);
        if(!capturing()||failed)return;
        if(!safeView(c)){finishClip();return;}
        window.tick();
        if(!window.active())finishClip();
    }
    private static boolean capturing(){return window!=null&&window.active();}
    private static boolean safeView(Minecraft c){
        return c.player!=null&&c.level!=null&&c.getSingleplayerServer()!=null&&c.getOverlay()==null
            &&(c.screen==null||c.screen instanceof AincradMenu);
    }
    private static void finishClip(){
        if(window==null)return;
        window.close();
        LogUtils.getLogger().info("SAO_LOCAL_CAPTURE_CLIP {} frames={} source=post_render width={} bytes={} budget={}",
            clip.getFileName(),window.frames(),clipWidth,clipBytes,clipBudget);
        window=null;
    }
    /** Only a newly completed Minecraft frame may be recorded. Keep the same
     * 5 game-fps maximum, 40-frame/8s window and file naming for Studio. */
    @SubscribeEvent public static void renderedFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        if(!capturing()||failed)return;
        var c=Minecraft.getInstance();
        if(!safeView(c)){finishClip();return;}
        if(!window.ready())return;
        try(var original=Screenshot.takeScreenshot(c.getMainRenderTarget())){
            Path path=safe(directory,clip.resolve(String.format(java.util.Locale.ROOT,"frame-%03d.png",window.frames())));
            long length;
            if(clipWidth==0){
                // Pick the highest feasible resolution using the actual
                // first PNG size. Keep every later frame at that resolution.
                int w=Math.min(960,original.getWidth());
                long target=LocalCaptureBudget.firstFrameTarget(clipBudget,requestedFrames);
                for(;;){
                    int h=Math.max(1,Math.round(original.getHeight()*(w/(float)original.getWidth())));
                    length=writeFrame(original,path,w,h);
                    int smaller=LocalCaptureBudget.smaller(w);
                    if(length<=target||smaller==w){clipWidth=w;clipHeight=h;break;}
                    w=smaller;
                }
            }else{
                double aspect=original.getWidth()/(double)original.getHeight();
                if(Math.abs(aspect/(clipWidth/(double)clipHeight)-1)>.03){
                    LocalActionTrace.note(clipAction,"capture","window_aspect_changed");finishClip();return;
                }
                length=writeFrame(original,path,clipWidth,clipHeight);
            }
            if(length>8*1024*1024||bytes+length>MAX_BYTES||clipBytes+length>clipBudget){
                Files.deleteIfExists(path);
                LocalActionTrace.note(clipAction,"capture","clip_budget_reached");
                finishClip();return;
            }
            bytes+=length;clipBytes+=length;window.captured();
            if(!window.active())finishClip();
        }catch(Exception ex){finishClip();failed=true;LogUtils.getLogger().warn("Local test capture failed",ex);}
    }
    private static long writeFrame(NativeImage original,Path path,int w,int h)throws java.io.IOException{
        if(w!=original.getWidth()||h!=original.getHeight()){
            try(var image=new NativeImage(w,h,true)){
                original.resizeSubRectTo(0,0,original.getWidth(),original.getHeight(),image);
                image.writeToFile(path);
            }
        }else original.writeToFile(path);
        return Files.size(path);
    }
}
