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
            case FAVORITES->{if(c.screen instanceof SkillFavoritesScreen)advance(c);}
            case FIELD->{
                var s=ProfileNetwork.clientSnapshot();
                if(c.screen==null&&s!=null&&s.floor()==1&&c.level.dimension().equals(Level.OVERWORLD)
                    &&!CityPlan.inside(1,p.getBlockX(),p.getBlockZ())&&RegionalSettlements.at(1,p.getBlockX(),p.getBlockZ())==null)advance(c);
            }
            default->{}
        }
    }
    private static String hint(Minecraft c,AdventureGuideProgress p){
        return switch(p){
            case MOVE->c.options.keyUp.getTranslatedKeyMessage().getString()+" / "+c.options.keyLeft.getTranslatedKeyMessage().getString()+" / "+c.options.keyDown.getTranslatedKeyMessage().getString()+" / "+c.options.keyRight.getTranslatedKeyMessage().getString()+" · walk 4 blocks";
            case EQUIP->"Select a starter weapon in your hotbar.";
            case MENU->"Open the Aincrad menu (default M).";
            case FAVORITES->"Open sword favorites (default B). Wheel: "+SkillWheelControls.binding();
            case FIELD->"Follow a town road toward the fields. Prepare before leaving.";
            default->"Train, explore, and improve your mastery.";
        };
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event){
        var c=Minecraft.getInstance();
        if(c.player==null||c.screen!=null||c.options.hideGui||step==null||!HdAvatarSkins.allowed(c)
            ||(!step.active()&&!(step==AdventureGuideProgress.COMPLETE&&completionTicks>0)))return;
        GuiGraphics g=event.getGuiGraphics();int w=Math.min(210,g.guiWidth()-16),x=g.guiWidth()-w-8,y=36;
        g.fill(x,y,x+w,y+39,0xe6edf4f5);g.fill(x,y,x+2,y+39,0xffd3a42f);
        g.drawString(c.font,AincradType.fit(c.font,step.active()?"BEGINNER GUIDE "+(step.ordinal()+1)+"/5":"BEGINNER GUIDE COMPLETE",w-12),x+6,y+5,0xff34454d,false);
        g.drawString(c.font,AincradType.fit(c.font,step.title,w-12),x+6,y+16,0xff34454d,false);
        g.drawString(c.font,AincradType.fit(c.font,hint(c,step),w-12),x+6,y+27,0xff64747b,false);
    }
}
