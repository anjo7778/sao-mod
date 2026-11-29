package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.FloorLayout;
import dev.anjo7778.sao.simulation.RegionalSettlements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Standalone native sword fallback. Epic Fight uses its own combat input. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class NativeGuardControls {
    private static final KeyMapping KEY=new KeyMapping("key.sao.guard",InputConstants.Type.MOUSE,GLFW.GLFW_MOUSE_BUTTON_RIGHT,"key.categories.sao");
    private static InputConstants.Key capture;
    private static ClientLevel level;
    private static boolean guarding;
    private static int age;
    private NativeGuardControls(){}
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys{
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){if(!CombatBackend.epicFightLoaded())event.register(KEY);}
    }
    public static boolean held(){return guarding;}
    private static boolean eligible(Minecraft c){
        if(CombatBackend.epicFightLoaded()||SkillWheelControls.held()||c.screen!=null||!c.isWindowActive()||!c.mouseHandler.isMouseGrabbed())return false;
        var p=c.player;var profile=ProfileNetwork.clientSnapshot();var combat=CombatNetwork.snapshot();
        if(p==null||c.level==null||c.getConnection()==null||p.isShiftKeyDown()||p.isUsingItem()||p.isSpectator()||!p.isAlive()
            ||profile==null||!profile.available()||!profile.owner().equals(p.getUUID())
            ||combat==null||!combat.available()||!combat.owner().equals(p.getUUID())
            ||!dev.anjo7778.sao.world.SwordCombat.supports(p))return false;
        long floor=profile.floor();if(!FloorLayout.supported(floor))return false;
        boolean upper=c.level.dimension().equals(dev.anjo7778.sao.world.FloorTravel.UPPER);
        int x=upper?FloorLayout.local(p.getBlockX()):p.getBlockX(),z=upper?FloorLayout.local(p.getBlockZ()):p.getBlockZ();
        return !CityPlan.inside(floor,x,z)&&RegionalSettlements.at(floor,x,z)==null;
    }
    private static void end(Minecraft c){
        if(guarding&&c.getConnection()!=null&&c.level==level&&c.player!=null)
            CombatNetwork.intent(CombatNetwork.GUARD_RELEASE,0);
        guarding=false;
    }
    private static boolean edge(long window,InputConstants.Key key,int action){
        var c=Minecraft.getInstance();
        if(CombatBackend.epicFightLoaded()||c.getWindow().getWindow()!=window)return false;
        if(capture!=null&&capture.equals(key)){
            if(action==GLFW.GLFW_RELEASE){end(c);capture=null;}
            return true;
        }
        if(action!=GLFW.GLFW_PRESS||KEY.isUnbound()||!KEY.getKey().equals(key)
            ||!KEY.getKeyModifier().isActive(KEY.getKeyConflictContext())||!eligible(c))return false;
        capture=key;level=c.level;guarding=true;age=0;
        CombatNetwork.intent(CombatNetwork.GUARD_HOLD,0,LocalTestCapture.action("guard",KEY.getName()));return true;
    }
    public static boolean keyboard(long window,int key,int scan,int action){
        return key!=GLFW.GLFW_KEY_UNKNOWN&&edge(window,InputConstants.getKey(key,scan),action);
    }
    public static boolean mouse(long window,int button,int action){
        return edge(window,InputConstants.Type.MOUSE.getOrCreate(button),action);
    }
    private static boolean down(Minecraft c){
        if(capture==null||!c.isWindowActive())return false;
        long w=c.getWindow().getWindow();int key=capture.getValue();
        return capture.getType()==InputConstants.Type.MOUSE
            ?key>=0&&key<=GLFW.GLFW_MOUSE_BUTTON_LAST&&GLFW.glfwGetMouseButton(w,key)==GLFW.GLFW_PRESS
            :capture.getType()==InputConstants.Type.KEYSYM&&key>=GLFW.GLFW_KEY_SPACE&&key<=GLFW.GLFW_KEY_LAST&&GLFW.glfwGetKey(w,key)==GLFW.GLFW_PRESS;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(CombatBackend.epicFightLoaded())return;
        var c=Minecraft.getInstance();
        if(capture==null)return;
        if(c.level!=level||!eligible(c)||!down(c)){
            end(c);
            if(!down(c)||c.level!=level)capture=null;
            return;
        }
        if(guarding&&++age%3==0)CombatNetwork.intent(CombatNetwork.GUARD_HOLD,1);
    }
}
