package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.HudLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import java.util.Locale;

/** Replaces only explicitly handled vanilla layers in an eligible survival view.
 * Vitals, target health, inventory and progression always use the live game state.
 */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class AincradHud {
    static final int GREEN=AincradUi.SUCCESS,YELLOW=AincradUi.ACCENT,RED=AincradUi.DANGER;
    private static Object priorPlayer,priorLevel;
    private static long seenXp=-1,seenLevel=-1,noticeUntil,lastFrame;
    private static String notice="";
    private static float hpTrail=1;
    private AincradHud(){}

    /** Shared geometry for real rendering and presentation verification. */
    record HudBounds(int x,int y,int width,int height){
        int right(){return x+width;}
        int bottom(){return y+height;}
        boolean overlaps(HudBounds other){
            return other!=null&&x<other.right()&&right()>other.x&&y<other.bottom()&&bottom()>other.y;
        }
    }
    static HudBounds healthBounds(int screenWidth){
        int w=AincradHealthGauge.width(screenWidth);
        return new HudBounds(9,8,w,AincradHealthGauge.height(w));
    }
    static HudBounds vitalsBounds(int screenWidth){
        HudBounds health=healthBounds(screenWidth);var p=Minecraft.getInstance().player;
        if(p==null)return health;
        int extra=0;
        if(p.getAbsorptionAmount()>0)extra+=17;
        if(p.getArmorValue()>0)extra+=17;
        var combat=dev.anjo7778.sao.network.CombatNetwork.snapshot();
        if(!dev.anjo7778.sao.compat.CombatBackend.epicFightLoaded()&&combat!=null&&combat.available()&&combat.owner().equals(p.getUUID())){
            extra+=17;
            var phase=dev.anjo7778.sao.simulation.SwordActions.Phase.values()[combat.phase()];
            if(phase!=dev.anjo7778.sao.simulation.SwordActions.Phase.IDLE){
                extra+=14;
                if(dev.anjo7778.sao.simulation.SwordActions.Move.values()[combat.move()].hits>1)extra+=14;
            }
            if(combat.combo()>0)extra+=14;
        }
        if(p.getFoodData().getFoodLevel()<20)extra+=17;
        if(p.getAirSupply()<p.getMaxAirSupply())extra+=17;
        if(System.nanoTime()<noticeUntil)extra+=16;
        return new HudBounds(health.x,health.y,health.width,health.height+(extra==0?0:4+extra));
    }
    static int rightDockTop(){
        return rightDockTop(Minecraft.getInstance().getWindow().getGuiScaledWidth());
    }
    static int rightDockTop(int screenWidth){
        var player=Minecraft.getInstance().player;
        // Vanilla effects occupy the top-right rows. Keep two boss-bar rows clear
        // on narrow viewports; wider viewports also separate them horizontally.
        int y=player!=null&&!player.getActiveEffects().isEmpty()?62:38;
        if(active()&&screenWidth-rightDockWidth(screenWidth)-9<healthBounds(screenWidth).right()+6)
            y=Math.max(y,vitalsBounds(screenWidth).bottom()+8);
        return y;
    }
    static int rightDockWidth(int screenWidth){
        int left=active()?healthBounds(screenWidth).right()+12:8;
        int preferred=switch(MenuPreferences.hudSize){case COMPACT->184;case STANDARD->208;case CLASSIC->228;};
        int minimum=Math.min(112,Math.max(1,screenWidth-18));
        // At a high GUI scale the guide otherwise reaches across the crosshair.
        // Keep the entire dock to the right of the center aiming area.
        int aimSafeWidth=Math.max(minimum,screenWidth/2-17);
        return Math.min(aimSafeWidth,Math.max(minimum,Math.min(preferred,screenWidth-left-9)));
    }
    static LivingEntity target(){
        var c=Minecraft.getInstance();
        if(c.hitResult instanceof EntityHitResult hit&&hit.getEntity() instanceof LivingEntity target
            &&(target instanceof Enemy||target instanceof CityNpc)&&target.isAlive())return target;
        return null;
    }
    static HudBounds targetBounds(int screenWidth){
        if(!active()||Minecraft.getInstance().screen!=null||target()==null)return null;
        int w=rightDockWidth(screenWidth);
        return new HudBounds(screenWidth-w-9,rightDockTop(screenWidth),w,48);
    }
    static HudBounds hotbarBounds(int width,int height){
        int step=Math.max(18,Math.min(22,(width-62)/9));
        return new HudBounds(width/2-step*9/2,height-30,step*9-1,28);
    }
    public static boolean active(){
        var c=Minecraft.getInstance();var p=c.player;var s=ProfileNetwork.clientSnapshot();
        return MenuPreferences.hud&&p!=null&&c.level!=null&&s!=null&&s.available()&&s.owner().equals(p.getUUID())
            &&!p.isCreative()&&!p.isSpectator()&&!p.isPassenger()&&!c.options.hideGui
            &&c.getCameraEntity()==p;
    }
    @SubscribeEvent public static void replace(RenderGuiLayerEvent.Pre e){
        if(!active())return;
        var n=e.getName();
        if(n.equals(VanillaGuiLayers.PLAYER_HEALTH)||n.equals(VanillaGuiLayers.ARMOR_LEVEL)
            ||n.equals(VanillaGuiLayers.FOOD_LEVEL)||n.equals(VanillaGuiLayers.AIR_LEVEL)
            ||n.equals(VanillaGuiLayers.EXPERIENCE_BAR)||n.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)
            ||n.equals(VanillaGuiLayers.HOTBAR))e.setCanceled(true);
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post e){
        if(!active())return;
        var c=Minecraft.getInstance();var p=c.player;var s=ProfileNetwork.clientSnapshot();var g=e.getGuiGraphics();
        int width=g.guiWidth(),height=g.guiHeight();long now=System.nanoTime();
        if(priorPlayer!=p||priorLevel!=c.level){
            priorPlayer=p;priorLevel=c.level;seenXp=s.xp();seenLevel=s.level();
            hpTrail=ratio(p.getHealth(),p.getMaxHealth());noticeUntil=0;lastFrame=now;
        }
        double dt=Math.min(.1,Math.max(0,(now-lastFrame)/1e9));lastFrame=now;
        float hp=ratio(p.getHealth(),p.getMaxHealth());
        hpTrail=hp>=hpTrail?hp:Math.max(hp,hpTrail-(float)(dt*.55));
        if(s.xp()>seenXp){
            if(s.level()>seenLevel)AincradSounds.play(AincradSounds.Cue.LEVEL_UP);
            notice=s.level()>seenLevel?"LEVEL UP / Lv. "+s.level():"+"+(s.xp()-seenXp)+" XP";
            noticeUntil=now+3_000_000_000L;
        }
        seenXp=s.xp();seenLevel=s.level();
        // Focused chat uses both the left message column and the bottom input
        // field. Every open screen therefore owns its entire presentation area.
        if(c.screen!=null)return;
        HudBounds health=healthBounds(width);
        String value=number(p.getHealth())+" / "+number(p.getMaxHealth());
        AincradHealthGauge.draw(g,health.x,health.y,health.width,s.name(),s.level(),value,hp,hpTrail,
            ratio(p.getAbsorptionAmount(),p.getMaxHealth()));
        int x=health.x,info=health.bottom()+4,w=HudLayout.statusWidth(health.width,MenuPreferences.hudSize);
        int rowStep=17;
        if(p.getAbsorptionAmount()>0){
            small(g,x,info,w,"SHIELD","+"+number(p.getAbsorptionAmount()),ratio(p.getAbsorptionAmount(),p.getMaxHealth()),AincradUi.ACCENT);info+=rowStep;
        }
        if(p.getArmorValue()>0){
            small(g,x,info,w,"ARMOR",Integer.toString(p.getArmorValue()),ratio(p.getArmorValue(),20),AincradUi.MUTED);info+=rowStep;
        }
        var combat=dev.anjo7778.sao.network.CombatNetwork.snapshot();
        if(!dev.anjo7778.sao.compat.CombatBackend.epicFightLoaded()&&combat!=null&&combat.available()
            &&combat.owner().equals(p.getUUID())){
            // Native Epic Fight supplies its own combat presentation. This remains
            // only for worlds running the existing fallback backend.
            small(g,x,info,w,"STA",combat.stamina()+"/100",ratio(combat.stamina(),100),combat.stamina()<24?RED:AincradUi.MUTED);info+=rowStep;
            var phase=dev.anjo7778.sao.simulation.SwordActions.Phase.values()[combat.phase()];
            var pose=dev.anjo7778.sao.simulation.SwordPose.kind(combat.pose());
            if(phase==dev.anjo7778.sao.simulation.SwordActions.Phase.WINDUP||phase==dev.anjo7778.sao.simulation.SwordActions.Phase.RECOVERY){
                var reaction=dev.anjo7778.sao.simulation.DefensiveMotion.decode(combat.reaction(),c.level.getGameTime());
                boolean stagger=phase==dev.anjo7778.sao.simulation.SwordActions.Phase.RECOVERY
                    &&reaction!=null&&reaction.reaction()==dev.anjo7778.sao.simulation.DefensiveMotion.Reaction.STAGGER;
                text(g,stagger?"STAGGER":(pose==null?"":pose.name().replace('_',' ')+" / ")+phase.name(),x+5,info+2,stagger?RED:AincradUi.MUTED,w-10);info+=14;
            }else if(phase!=dev.anjo7778.sao.simulation.SwordActions.Phase.IDLE){
                text(g,phase.name(),x+5,info+2,AincradUi.MUTED,w-10);info+=14;
            }
            var move=dev.anjo7778.sao.simulation.SwordActions.Move.values()[combat.move()];
            if(move.hits>1&&phase!=dev.anjo7778.sao.simulation.SwordActions.Phase.IDLE){
                text(g,"STRIKES "+combat.landedHits()+"/"+move.hits,x+5,info+2,AincradUi.MUTED,w-10);info+=14;
            }
            if(combat.combo()>0){text(g,"CHAIN "+combat.combo()+"/3",x+5,info+2,AincradUi.ACCENT,w-10);info+=14;}
        }
        int food=p.getFoodData().getFoodLevel();
        if(food<20){small(g,x,info,w,"FOOD",food+"/20",ratio(food,20),food<=6?RED:AincradUi.ACCENT);info+=rowStep;}
        if(p.getAirSupply()<p.getMaxAirSupply()){
            small(g,x,info,w,"AIR",Math.max(0,p.getAirSupply())+"/"+p.getMaxAirSupply(),ratio(p.getAirSupply(),p.getMaxAirSupply()),AincradUi.MUTED);info+=rowStep;
        }
        if(now<noticeUntil){
            int n=Math.min(w,c.font.width(notice)+14);
            g.fill(x,info,x+n,info+16,AincradUi.SURFACE);g.fill(x,info,x+2,info+16,AincradUi.ACCENT);
            text(g,notice,x+7,info+4,AincradUi.ACCENT,n-12);
        }
        hotbar(g,width,height,p,s);
        LivingEntity target=target();HudBounds targetCard=targetBounds(width);
        if(target!=null&&targetCard!=null)drawTarget(g,target,targetCard);
        // The narrow layout reserves its bottom corners for chat and Epic Fight.
        if(width>=420){
            long time=c.level.getDayTime()%24000;
            int minutes=(int)((time+6000)%24000*1440/24000);
            text(g,String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60),9,height-15,AincradUi.MUTED,40);
        }
    }
    private static void drawTarget(GuiGraphics g,LivingEntity target,HudBounds b){
        var font=Minecraft.getInstance().font;
        int color=target instanceof CityNpc npc?AincradMarkers.color(npc.displayOccupation()):AincradUi.DANGER;
        if(color==0)color=AincradUi.ACCENT;
        AincradUi.panel(g,b.x,b.y,b.width,b.height);
        g.fill(b.x,b.y+5,b.x+2,b.bottom()-5,color);
        text(g,target.getDisplayName().getString(),b.x+8,b.y+7,AincradUi.TEXT,b.width-16);
        String label="Hostile",detail=number(target.getHealth())+" / "+number(target.getMaxHealth());
        if(target instanceof CityNpc npc){
            var occupation=npc.displayOccupation();
            label=occupation==null?"Resident":occupation.name().toLowerCase(Locale.ROOT).replace('_',' ');
            if(npc.displayLevel()>0)detail="Lv. "+npc.displayLevel();
        }
        int detailW=Math.min(font.width(detail),b.width/2);
        text(g,label,b.x+8,b.y+22,color,b.width-detailW-26);
        AincradUi.right(g,font,detail,b.right()-8,b.y+22,AincradUi.MUTED,detailW);
        float health=ratio(target.getHealth(),target.getMaxHealth());
        AincradUi.meter(g,b.x+8,b.bottom()-10,b.width-16,4,health,healthColor(health));
    }
    private static void hotbar(GuiGraphics g,int w,int h,net.minecraft.client.player.LocalPlayer p,ProfileNetwork.Snapshot profile){
        var c=Minecraft.getInstance();HudBounds b=hotbarBounds(w,h);
        int step=(b.width+1)/9,x=b.x,y=b.y;
        g.fill(x-3,y-3,x+b.width+3,y+24,0xbd101a23);
        for(int i=0;i<9;i++){
            int sx=x+i*step;boolean selected=p.getInventory().selected==i;
            g.fill(sx,y,sx+step-1,y+23,selected?0xf0443b2e:0xe823303b);
            AincradUi.outline(g,sx,y,step-1,23,selected?AincradUi.ACCENT:0xff40515e);
            if(selected)g.fill(sx+2,y+21,sx+step-3,y+23,AincradUi.ACCENT);
            item(g,p.getInventory().getItem(i),sx+(step-16)/2,y+3);
        }
        var off=p.getOffhandItem();
        if(!off.isEmpty()){
            int ox=p.getMainArm()==HumanoidArm.RIGHT?x-25:x+step*9+4;
            g.fill(ox,y,ox+22,y+23,AincradUi.SURFACE);
            AincradUi.outline(g,ox,y,22,23,AincradUi.LINE);item(g,off,ox+3,y+3);
        }
        AincradUi.meter(g,x,y+26,b.width,2,profile.into()/(double)Math.max(1,profile.required()),AincradUi.ACCENT);
        if(c.options.attackIndicator().get()==AttackIndicatorStatus.HOTBAR){
            float charge=ratio(p.getAttackStrengthScale(0),1);
            if(charge<1)AincradUi.meter(g,x,y-7,b.width,2,charge,AincradUi.TEXT);
        }
    }
    private static void item(GuiGraphics g,ItemStack stack,int x,int y){
        if(stack.isEmpty())return;
        g.renderItem(stack,x,y);g.renderItemDecorations(Minecraft.getInstance().font,stack,x,y);
    }
    private static void small(GuiGraphics g,int x,int y,int w,String label,String value,float ratio,int color){
        g.fill(x,y,x+w,y+15,0xd91a2732);
        g.fill(x,y,x+2,y+15,color);
        text(g,label,x+6,y+4,AincradUi.MUTED,35);
        var font=Minecraft.getInstance().font;
        int valueW=Math.min(font.width(value),Math.max(24,w-54)),end=x+w-valueW-12,start=x+46;
        if(end>start)AincradUi.meter(g,start,y+7,end-start,3,ratio,color);
        AincradUi.right(g,font,value,x+w-6,y+4,AincradUi.TEXT,valueW);
    }
    static int healthColor(float hp){return hp<=.30f?RED:hp<=.50f?YELLOW:GREEN;}
    static float ratio(float a,float b){return Math.max(0,Math.min(1,a/Math.max(1,b)));}
    private static String number(float v){return v==Math.floor(v)?Integer.toString((int)v):String.format(Locale.ROOT,"%.1f",v);}
    private static void text(GuiGraphics g,String s,int x,int y,int color,int max){
        AincradUi.text(g,Minecraft.getInstance().font,s,x,y,color,max);
    }
}
