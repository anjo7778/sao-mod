package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.AdventureGuideProgress;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.RegionalSettlements;
import dev.anjo7778.sao.world.WeaponItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Nonblocking, save-scoped, observed actions. No forced movement or tutorial rewards. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class AdventureGuide {
    private static Path active;
    private static AdventureGuideProgress step;
    private static Vec3 origin;
    private static int completionTicks;
    private AdventureGuide(){}
    private static Path path(Minecraft c){return c.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
        .resolve("sao-avatar").resolve(c.player.getUUID()+".guide");}
    private static void sync(Minecraft c){
        if(!HdAvatarSkins.allowed(c)){active=null;step=null;origin=null;return;}
        Path next=path(c);if(next.equals(active))return;
        active=next;step=null;origin=null;
        if(!Files.isRegularFile(next))return;
        try(var in=Files.newInputStream(next)){
            byte[] bytes=in.readNBytes(65);
            if(bytes.length>64)throw new IOException("Guide state too large");
            step=AdventureGuideProgress.valueOf(new String(bytes,StandardCharsets.UTF_8).strip());
        }catch(Exception ex){LogUtils.getLogger().warn("Invalid local guide; not forcing a replay",ex);}
    }
    private static void save(Minecraft c,AdventureGuideProgress value){
        if(!HdAvatarSkins.allowed(c))return;
        sync(c);
        try{
            Files.createDirectories(active.getParent());Path tmp=Files.createTempFile(active.getParent(),"guide-",".tmp");
            try{
                Files.writeString(tmp,value.name(),StandardCharsets.UTF_8);
                try{Files.move(tmp,active,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException ex){Files.move(tmp,active,StandardCopyOption.REPLACE_EXISTING);}
                step=value;origin=null;
            }finally{Files.deleteIfExists(tmp);}
        }catch(IOException ex){LogUtils.getLogger().warn("Could not persist guide",ex);}
    }
    public static void start(Minecraft c){sync(c);if(step==null)save(c,AdventureGuideProgress.MOVE);}
    static void replay(Minecraft c){save(c,AdventureGuideProgress.MOVE);}
    static void dismiss(Minecraft c){save(c,AdventureGuideProgress.SKIPPED);}
    static AdventureGuideProgress progress(){return step;}
    private static void advance(Minecraft c){
        if(step==null||!step.active())return;
        save(c,step.next());if(step==AdventureGuideProgress.COMPLETE)completionTicks=100;
        AincradSounds.play(AincradSounds.Cue.CONFIRM);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();sync(c);
        if(completionTicks>0)completionTicks--;
        if(step==null||!step.active()||c.player==null||c.player.isSpectator()||!c.player.isAlive())return;
        var p=c.player;
        switch(step){
            case MOVE->{if(c.screen!=null)return;if(origin==null)origin=p.position();else if(p.position().subtract(origin).horizontalDistance()>=4)advance(c);}
            case EQUIP->{if(c.screen==null&&WeaponItems.classify(p.getMainHandItem())!=null)advance(c);}
            case MENU->{if(c.screen instanceof AincradMenu menu&&!menu.summoning())advance(c);}
            case FAVORITES->{if(c.screen instanceof WeaponMasteryScreen)advance(c);}
            case FIELD->{
                var s=ProfileNetwork.clientSnapshot();
                if(c.screen==null&&s!=null&&s.floor()==1&&c.level.dimension().equals(Level.OVERWORLD)
                    &&!CityPlan.inside(1,p.getBlockX(),p.getBlockZ())&&RegionalSettlements.at(1,p.getBlockX(),p.getBlockZ())==null)advance(c);
            }
            default->{}
        }
    }
    private static String hint(Minecraft c,AdventureGuideProgress p,int width){
        return switch(p){
            case MOVE->{
                String keys=c.options.keyUp.getTranslatedKeyMessage().getString()+" / "+c.options.keyLeft.getTranslatedKeyMessage().getString()+" / "+c.options.keyDown.getTranslatedKeyMessage().getString()+" / "+c.options.keyRight.getTranslatedKeyMessage().getString();
                yield width<180?"Walk 4 blocks.\n"+keys:"Walk 4 blocks: "+keys+".";
            }
            case EQUIP->"Select a weapon in your hotbar.";
            case MENU->"Open your menu with M (default).";
            case FAVORITES->"Open Mastery with B (default).";
            case FIELD->"Follow a road beyond the town.";
            default->"Your adventure is just beginning.";
        };
    }
    private static boolean visible(){
        var c=Minecraft.getInstance();
        return c.player!=null&&c.screen==null&&!c.options.hideGui&&step!=null&&HdAvatarSkins.allowed(c)
            &&(step.active()||step==AdventureGuideProgress.COMPLETE&&completionTicks>0);
    }
    private static String displayTitle(){
        return switch(step){
            case MOVE->"Find your footing";case EQUIP->"Equip a weapon";case MENU->"Your SAO menu";
            case FAVORITES->"Weapon mastery";case FIELD->"Beyond the town";default->"Ready for Aincrad";
        };
    }
    /** Uses the same right dock as the real target card. No reserved space is
     * inferred from a fake target or a developer-only tutorial state. */
    static AincradHud.HudBounds bounds(int screenWidth,int screenHeight){
        if(!visible())return null;
        var target=AincradHud.targetBounds(screenWidth);
        int y=target==null?AincradHud.rightDockTop(screenWidth):target.bottom()+7;
        int w=AincradHud.rightDockWidth(screenWidth),available=screenHeight-y-48;
        if(w<90||available<60)return null;
        var c=Minecraft.getInstance();
        int lines=Math.min(3,c.font.split(net.minecraft.network.chat.Component.literal(hint(c,step,w)),w-16).size());
        lines=Math.min(lines,Math.max(1,(available-48)/12));
        var proposed=new AincradHud.HudBounds(screenWidth-w-9,y,w,48+lines*12);
        // Optional guidance yields to an actually submitted NPC review. Its
        // saved step continues unchanged and reappears when the review clears.
        return AincradWorldMenu.overlaps(proposed)?null:proposed;
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event){
        GuiGraphics g=event.getGuiGraphics();var b=bounds(g.guiWidth(),g.guiHeight());
        if(b==null)return;
        var c=Minecraft.getInstance();
        int x=b.x(),y=b.y(),w=b.width(),h=b.height();
        AincradUi.panel(g,x,y,w,h);
        String label=step.active()?(w<150?"GUIDE":"BEGINNER GUIDE"):"GUIDE COMPLETE";
        AincradUi.kicker(g,c.font,label,x+8,y+8,w-16-(step.active()?28:0));
        if(step.active())AincradUi.right(g,c.font,(step.ordinal()+1)+" / 5",x+w-8,y+8,AincradUi.ACCENT,28);
        AincradUi.text(g,c.font,displayTitle(),x+8,y+23,AincradUi.TEXT,w-16);
        int lines=(h-48)/12;
        AincradUi.wrap(g,c.font,hint(c,step,w),x+8,y+38,w-16,AincradUi.MUTED,lines);
        int gap=3,part=(w-16-gap*4)/5,done=step.active()?step.ordinal():5;
        for(int i=0;i<5;i++){
            int px=x+8+i*(part+gap);
            g.fill(px,y+h-6,px+part,y+h-4,i<done?AincradUi.SUCCESS:i==done?AincradUi.ACCENT:AincradUi.LINE);
        }
    }
}
