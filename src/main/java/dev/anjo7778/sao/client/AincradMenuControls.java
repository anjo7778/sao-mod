package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.network.MasteryNetwork;
import dev.anjo7778.sao.network.ProfileNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Menu and mastery navigation. Epic Fight owns all battle-mode combat inputs. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class AincradMenuControls {
    private static final KeyMapping MENU=new KeyMapping("key.sao.menu",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_M,"key.categories.sao");
    private static final KeyMapping MASTERY=new KeyMapping("key.sao.weapon_mastery",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_B,"key.categories.sao");
    private static final KeyMapping DODGE=CombatBackend.epicFightLoaded()?null:
        new KeyMapping("key.sao.dodge",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"key.categories.sao");
    private static ClientLevel lastLevel;
    private static int ticks,armedAt,lastCombat=-10000;
    private static boolean armed,latched,rawMenu,rawMastery;
    private static double startX,startY;
    private static float startPitch;
    private AincradMenuControls(){}
    private static boolean consume(KeyMapping key){
        if(key==null)return false;boolean pressed=false;while(key.consumeClick())pressed=true;return pressed;
    }
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){
            event.register(MENU);event.register(MASTERY);if(DODGE!=null)event.register(DODGE);
        }
    }
    private static boolean allowed(Minecraft c){
        var s=ProfileNetwork.clientSnapshot();
        return c.player!=null&&c.level!=null&&s!=null&&s.available()&&s.owner().equals(c.player.getUUID());
    }
    private static void notice(Minecraft c,String key){
        if(c.player!=null)c.player.displayClientMessage(Component.translatable("message.sao.control."+key),true);
    }
    private static void unavailable(Minecraft c){
        var s=ProfileNetwork.clientSnapshot();
        if(s==null||!s.owner().equals(c.player.getUUID())){notice(c,"connecting");ProfileNetwork.request();}
        else notice(c,"world");
    }
    private static boolean chord(Minecraft c){
        long window=c.getWindow().getWindow();
        return GLFW.glfwGetMouseButton(window,GLFW.GLFW_MOUSE_BUTTON_LEFT)==GLFW.GLFW_PRESS
            &&GLFW.glfwGetMouseButton(window,GLFW.GLFW_MOUSE_BUTTON_RIGHT)==GLFW.GLFW_PRESS;
    }
    private static void open(Minecraft c,long id){
        latched=true;armed=false;c.setScreen(new AincradMenu());LocalTestCapture.openedMenu(id);ProfileNetwork.request();
    }
    // Inert compatibility entry points for the old diagnostic screens/mixin.
    // No X/R skill binding is registered or intercepted.
    public static String skillKeyLabel(){return MASTERY.getTranslatedKeyMessage().getString();}
    public static String skillHint(){return skillKeyLabel();}
    public static boolean hasTestShortcut(){return false;}
    public static void earlySkillKey(long window,int key,int scan,int action){}
    @SubscribeEvent public static void rawKey(InputEvent.Key event){
        var c=Minecraft.getInstance();
        if(c.screen!=null||c.player==null||event.getAction()!=GLFW.GLFW_PRESS)return;
        if(MENU.matches(event.getKey(),event.getScanCode()))rawMenu=true;
        if(MASTERY.matches(event.getKey(),event.getScanCode()))rawMastery=true;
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
            lastLevel=c.level;ProfileNetwork.clearClient();CombatNetwork.clear();MasteryNetwork.clearClient();
            armed=latched=rawMenu=rawMastery=false;ticks=0;lastCombat=-10000;
        }
        boolean dodge=consume(DODGE),mastery=consume(MASTERY)|rawMastery,pressed=consume(MENU)|rawMenu;
        rawMenu=rawMastery=false;
        if(c.player==null||c.level==null||c.getConnection()==null)return;
        if(c.player.hurtTime>0)lastCombat=ticks;
        if(ticks%80==0||ticks==1||ProfileNetwork.clientSnapshot()==null&&ticks%20==0)ProfileNetwork.request();
        if(c.screen==null&&(pressed||mastery)){
            if(!allowed(c)){unavailable(c);return;}
            if(combatBlocked(c)){notice(c,"menu_locked");return;}
            if(mastery){c.setScreen(new WeaponMasteryScreen(null));return;}
            if(!CombatBackend.epicFightLoaded()&&!MenuPreferences.mode.key()){notice(c,"gesture_only");return;}
            open(c,LocalTestCapture.action("menu",MENU.getName()));return;
        }
        if(c.screen==null&&dodge&&!NativeGuardControls.held()&&allowed(c)&&!c.player.isSpectator()&&!c.player.isPassenger()){
            int direction=c.options.keyLeft.isDown()?1:c.options.keyRight.isDown()?2:c.options.keyUp.isDown()?3:0;
            CombatNetwork.intent(1,direction,LocalTestCapture.action("dodge",DODGE.getName()));lastCombat=ticks;
        }
        if(NativeGuardControls.held()){armed=false;return;}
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
        if(dy>=MenuPreferences.sensitivity.pixels&&Math.abs(dx)<=dy*.8||c.player.getXRot()-startPitch>=MenuPreferences.sensitivity.pitch&&Math.abs(dx)<=65)
            open(c,LocalTestCapture.action("menu","sao.menu.gesture"));
    }
}
