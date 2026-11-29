package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.diagnostics.LocalActionTrace;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.network.CombatNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import dev.anjo7778.sao.simulation.SwordActions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Provisional mouse chord + downward movement. Vanilla input remains intact outside Aincrad. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class AincradMenuControls {
    private static final KeyMapping MENU=new KeyMapping("key.sao.menu",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_M,"key.categories.sao");
    private static final KeyMapping GUARD=nativeKey("key.sao.guard",GLFW.GLFW_KEY_G);
    private static final KeyMapping DODGE=nativeKey("key.sao.dodge",GLFW.GLFW_KEY_V);
    private static final KeyMapping SKILL=new KeyMapping("key.sao.sword_skill",InputConstants.Type.KEYSYM,CombatBackend.epicFightLoaded()?GLFW.GLFW_KEY_X:GLFW.GLFW_KEY_R,"key.categories.sao");
    private static final KeyMapping CYCLE_SKILL=new KeyMapping("key.sao.cycle_sword_skill",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_B,"key.categories.sao");
    private static final KeyMapping LEGACY_CYCLE=new KeyMapping("key.sao.legacy_cycle_skill",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_UNKNOWN,"key.categories.sao");
    private static ClientLevel lastLevel;
    private static int ticks,armedAt,lastCombat=-10000;
    private static boolean armed,latched,rawSkill,rawCycle,rawMenu;
    private static boolean skillDown,fallbackSkill;
    private static double startX,startY;
    private static float startPitch;
    private AincradMenuControls(){}
    private static KeyMapping nativeKey(String name,int key){return CombatBackend.epicFightLoaded()?null:new KeyMapping(name,InputConstants.Type.KEYSYM,key,"key.categories.sao");}
    private static boolean consume(KeyMapping key){if(key==null)return false;boolean pressed=false;while(key.consumeClick())pressed=true;return pressed;}
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(MENU);event.register(SKILL);event.register(CYCLE_SKILL);event.register(LEGACY_CYCLE);if(!CombatBackend.epicFightLoaded()){event.register(GUARD);event.register(DODGE);}}
    }
    private static boolean allowed(Minecraft c){
        var s=ProfileNetwork.clientSnapshot();
        return c.player!=null&&c.level!=null&&s!=null&&s.available()&&s.owner().equals(c.player.getUUID());
    }
    private static void notice(Minecraft c,String key,Object... args){
        if(c.player!=null)c.player.displayClientMessage(Component.translatable("message.sao.control."+key,args),true);
    }
    private static void unavailable(Minecraft c){
        var s=ProfileNetwork.clientSnapshot();
        if(s==null||!s.owner().equals(c.player.getUUID())){
            notice(c,"connecting");ProfileNetwork.request();
        }else notice(c,"world");
    }
    private static boolean chord(Minecraft c){
        long window=c.getWindow().getWindow();
        return GLFW.glfwGetMouseButton(window,GLFW.GLFW_MOUSE_BUTTON_LEFT)==GLFW.GLFW_PRESS
            &&GLFW.glfwGetMouseButton(window,GLFW.GLFW_MOUSE_BUTTON_RIGHT)==GLFW.GLFW_PRESS;
    }
    private static void open(Minecraft c,long id){
        latched=true;armed=false;
        c.setScreen(new AincradMenu());
        LocalTestCapture.openedMenu(id);
        ProfileNetwork.request();
    }
    public static String skillKeyLabel(){return SKILL.getTranslatedKeyMessage().getString();}
    public static String skillHint(){
        return hasTestShortcut()&&!SKILL.matches(GLFW.GLFW_KEY_X,0)?"X / "+skillKeyLabel():skillKeyLabel();
    }
    public static boolean hasTestShortcut(){
        var c=Minecraft.getInstance();var profile=ProfileNetwork.clientSnapshot();
        return c.player!=null&&c.player.isCreative()&&CombatBackend.epicFightLoaded()
            &&profile!=null&&profile.owner().equals(c.player.getUUID())&&profile.swordTest();
    }
    private static boolean configuredSkill(int key,int scan){
        return SKILL.matches(key,scan)&&SKILL.getKeyModifier().isActive(SKILL.getKeyConflictContext());
    }
    /** At KeyboardHandler entry, before a screen or another handler may
     * consume the key. Observe only the skill binding and documented shortcut.
     * No chat, typed characters, unrelated GUI or desktop keys are recorded. */
    public static void earlySkillKey(long window,int key,int scan,int action){
        var c=Minecraft.getInstance();
        if(c.player==null||c.level==null||c.getWindow().getWindow()!=window||action!=GLFW.GLFW_PRESS)return;
        if(c.screen!=null&&!(c.screen instanceof AincradMenu))return;
        boolean configured=configuredSkill(key,scan);
        boolean documented=key==(CombatBackend.epicFightLoaded()?GLFW.GLFW_KEY_X:GLFW.GLFW_KEY_R);
        boolean fallback=key==GLFW.GLFW_KEY_X&&hasTestShortcut()&&!configured;
        if(!configured&&!fallback&&!documented)return;
        if(c.screen instanceof AincradMenu){
            skillDown=true;
            long id=LocalTestCapture.action("skill",SKILL.getName());
            LocalTestCapture.rejected(id,"menu_open");
            notice(c,"skill_close_menu");
            return;
        }
        if(configured||fallback){rawSkill=true;fallbackSkill|=fallback;}
        else{
            long id=LocalTestCapture.action("skill",SKILL.getName());
            LocalTestCapture.rejected(id,"binding_mismatch");
            notice(c,"skill_binding",skillKeyLabel());
        }
    }
    /** Poll only the actual configured key in the focused game window as
     * fallback if the platform or another mod swallows the callback. */
    private static boolean configuredDown(Minecraft c){
        if(!c.isWindowActive())return false;
        var key=SKILL.getKey();
        return key.getType()==InputConstants.Type.KEYSYM&&key.getValue()>=GLFW.GLFW_KEY_SPACE
            &&key.getValue()<=GLFW.GLFW_KEY_LAST&&SKILL.getKeyModifier().isActive(SKILL.getKeyConflictContext())
            &&GLFW.glfwGetKey(c.getWindow().getWindow(),key.getValue())==GLFW.GLFW_PRESS;
    }
    private static boolean testXDown(Minecraft c){
        return c.isWindowActive()&&hasTestShortcut()
            &&GLFW.glfwGetKey(c.getWindow().getWindow(),GLFW.GLFW_KEY_X)==GLFW.GLFW_PRESS;
    }
    @SubscribeEvent public static void rawKey(InputEvent.Key event){
        var c=Minecraft.getInstance();
        if(c.screen!=null||c.player==null||event.getAction()!=GLFW.GLFW_PRESS)return;
        if(configuredSkill(event.getKey(),event.getScanCode()))rawSkill=true;
        if(event.getKey()==GLFW.GLFW_KEY_X&&hasTestShortcut()){rawSkill=true;fallbackSkill|=!configuredSkill(event.getKey(),event.getScanCode());}
        if(CYCLE_SKILL.matches(event.getKey(),event.getScanCode()))rawCycle=true;
        if(MENU.matches(event.getKey(),event.getScanCode()))rawMenu=true;
    }
    @SubscribeEvent public static void interaction(InputEvent.InteractionKeyMappingTriggered event){
        var c=Minecraft.getInstance();
        if(!CombatBackend.epicFightLoaded()&&c.screen==null&&allowed(c)&&MenuPreferences.mode.gesture()&&!combatBlocked(c)&&chord(c)&&(event.isAttack()||event.isUseItem())){
            event.setCanceled(true);event.setSwingHand(false);
        }else if(c.screen==null&&event.isAttack()&&c.hitResult instanceof net.minecraft.world.phys.EntityHitResult)lastCombat=ticks;
    }
    private static boolean combatBlocked(Minecraft c){
        return MenuPreferences.combatGuard&&c.player!=null&&(ticks-lastCombat<60||c.player.isUsingItem());
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        MenuPreferences.load();var c=Minecraft.getInstance();ticks++;
        if(c.level!=lastLevel){
            lastLevel=c.level;ProfileNetwork.clearClient();CombatNetwork.clear();armed=false;latched=false;
            ticks=0;lastCombat=-10000;rawSkill=rawCycle=rawMenu=false;skillDown=false;fallbackSkill=false;
        }
        boolean guard=consume(GUARD),dodge=consume(DODGE),queuedSkill=consume(SKILL),book=consume(CYCLE_SKILL)|rawCycle,cycle=consume(LEGACY_CYCLE);
        boolean configured=c.player!=null&&configuredDown(c),testX=c.player!=null&&testXDown(c);
        boolean down=configured||testX;
        boolean skill=rawSkill||down&&!skillDown||queuedSkill&&SKILL.getKey().getType()==InputConstants.Type.MOUSE;
        boolean fallback=fallbackSkill||testX&&!configured;
        skillDown=down;fallbackSkill=false;
        boolean menuKey=rawMenu;rawSkill=rawCycle=rawMenu=false;
        if(c.player==null||c.level==null||c.getConnection()==null)return;
        if(skill&&c.screen instanceof AincradMenu){
            long id=LocalTestCapture.action("skill",SKILL.getName());
            LocalTestCapture.rejected(id,"menu_open");
            notice(c,"skill_close_menu");skill=false;
        }
        if(c.player.hurtTime>0)lastCombat=ticks;
        if(ticks%80==0||ticks==1||ProfileNetwork.clientSnapshot()==null&&ticks%20==0)ProfileNetwork.request();
        boolean pressed=consume(MENU)|menuKey;
        if(c.screen==null&&pressed){
            long id=LocalTestCapture.action("menu",MENU.getName());
            if(!allowed(c)){LocalTestCapture.rejected(id,"profile_unavailable");unavailable(c);}
            else if(!CombatBackend.epicFightLoaded()&&!MenuPreferences.mode.key()){LocalTestCapture.rejected(id,"gesture_only");notice(c,"gesture_only");}
            else if(combatBlocked(c)){LocalTestCapture.rejected(id,"menu_locked");notice(c,"menu_locked");}
            else {open(c,id);return;}
        }
        if(c.screen==null&&book&&!SkillWheelControls.held()){
            if(allowed(c)&&c.getSingleplayerServer()!=null)c.setScreen(new SkillFavoritesScreen(null));else unavailable(c);
            return;
        }
        if(c.screen==null&&!SkillWheelControls.held()&&(cycle||guard||dodge||skill)){
            // Server owns mode, mastery, equipped weapon, timing and target.
            // Do not drop a real key press because a snapshot is briefly stale.
            long id=LocalTestCapture.action(cycle?"cycle":guard?"guard":dodge?"dodge":"skill",
                (cycle?LEGACY_CYCLE:guard?GUARD:dodge?DODGE:SKILL).getName());
            if(!allowed(c)){LocalTestCapture.rejected(id,"profile_unavailable");unavailable(c);}
            else if(c.player.isSpectator()||c.player.isPassenger()){LocalTestCapture.rejected(id,"spectator_or_passenger");notice(c,"survival");}
            else if(cycle)CombatNetwork.intent(3,0,id);
            else if(guard){CombatNetwork.intent(0,0,id);lastCombat=ticks;}
            else if(dodge){
                int direction=c.options.keyLeft.isDown()?1:c.options.keyRight.isDown()?2:c.options.keyUp.isDown()?3:0;
                CombatNetwork.intent(1,direction,id);lastCombat=ticks;
            }else if(skill){
                LocalActionTrace.note(id,"client",fallback?"test_x_shortcut":"skill_key_detected");
                CombatNetwork.intent(4,0,id);lastCombat=ticks;
            }
        }
        if(SkillWheelControls.held()){armed=false;return;}
        boolean both=chord(c);
        if(!both){armed=false;latched=false;}
        if(c.screen!=null){armed=false;if(both)latched=true;return;}
        if(!allowed(c)||combatBlocked(c)){armed=false;return;}
        if(CombatBackend.epicFightLoaded()||!MenuPreferences.mode.gesture()||!both||latched){armed=false;return;}
        if(!armed){
            armed=true;armedAt=ticks;startX=c.mouseHandler.xpos();startY=c.mouseHandler.ypos();startPitch=c.player.getXRot();return;
        }
        if(ticks-armedAt>20){armed=false;latched=true;return;}
        double dx=c.mouseHandler.xpos()-startX,dy=c.mouseHandler.ypos()-startY;
        if(dy>=MenuPreferences.sensitivity.pixels&&Math.abs(dx)<=dy*.8||c.player.getXRot()-startPitch>=MenuPreferences.sensitivity.pitch&&Math.abs(dx)<=65)open(c,LocalTestCapture.action("menu","sao.menu.gesture"));
    }
}
