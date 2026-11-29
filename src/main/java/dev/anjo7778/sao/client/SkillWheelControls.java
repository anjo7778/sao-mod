package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

/** F10 default for the G502 sniper key. Capture only owned input edges and
 * mouse motion; never release the grabbed cursor or move the player's aim. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class SkillWheelControls {
    private static final KeyMapping MODIFIER=new KeyMapping("key.sao.skill_wheel",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F10,"key.categories.sao");
    private static final SkillWheelGesture GESTURE=new SkillWheelGesture();
    private static InputConstants.Key captured;
    private static double dx,dy;
    private static int swallowed;
    private SkillWheelControls(){}
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys{
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(MODIFIER);}
    }
    public static boolean held(){return GESTURE.held();}
    static boolean visible(){return GESTURE.visible();}
    static boolean focusActive(){var c=Minecraft.getInstance();return GESTURE.visible()&&valid(c)&&!c.options.hideGui;}
    static int selectedSlot(){return GESTURE.selected();}
    static String binding(){return MODIFIER.getTranslatedKeyMessage().getString();}
    private static boolean valid(Minecraft c){
        var p=c.player;var profile=ProfileNetwork.clientSnapshot();var combat=CombatNetwork.snapshot();
        return p!=null&&c.level!=null&&c.getConnection()!=null&&c.getSingleplayerServer()!=null&&p.isAlive()&&!p.isSpectator()
            &&!p.isPassenger()&&c.screen==null&&c.isWindowActive()&&c.mouseHandler.isMouseGrabbed()
            &&profile!=null&&profile.available()&&profile.owner().equals(p.getUUID())
            &&combat!=null&&combat.available()&&combat.owner().equals(p.getUUID());
    }
    static boolean learned(Skill skill){
        var profile=ProfileNetwork.clientSnapshot();var p=Minecraft.getInstance().player;
        return skill!=null&&profile!=null&&p!=null&&profile.owner().equals(p.getUUID())&&profile.available()
            &&profile.effectiveSwordRank(skill)>0&&(!CombatBackend.epicFightLoaded()||EpicSkillLedger.supported(skill));
    }
    private static boolean conflict(Minecraft c,InputConstants.Key key){
        if(key.getType()==InputConstants.Type.KEYSYM&&(key.getValue()==GLFW.GLFW_KEY_ESCAPE
            ||key.getValue()>=GLFW.GLFW_KEY_0&&key.getValue()<=GLFW.GLFW_KEY_9))return true;
        if(key.getType()==InputConstants.Type.MOUSE&&key.getValue()<=GLFW.GLFW_MOUSE_BUTTON_MIDDLE)return true;
        for(var mapping:c.options.keyMappings)
            if(mapping!=MODIFIER&&mapping.getKey().equals(key))return true;
        return false;
    }
    private static boolean physicalDown(Minecraft c,InputConstants.Key key){
        long w=c.getWindow().getWindow();
        if(key.getType()==InputConstants.Type.MOUSE)return key.getValue()>=0&&key.getValue()<=GLFW.GLFW_MOUSE_BUTTON_LAST&&GLFW.glfwGetMouseButton(w,key.getValue())==GLFW.GLFW_PRESS;
        return key.getType()==InputConstants.Type.KEYSYM&&key.getValue()>=GLFW.GLFW_KEY_SPACE&&key.getValue()<=GLFW.GLFW_KEY_LAST
            &&GLFW.glfwGetKey(w,key.getValue())==GLFW.GLFW_PRESS;
    }
    private static void cancel(){GESTURE.cancel();dx=dy=0;}
    private static boolean begin(Minecraft c,InputConstants.Key key){
        if(!valid(c)||!MODIFIER.getKeyModifier().isActive(MODIFIER.getKeyConflictContext()))return false;
        if(conflict(c,key)){c.player.displayClientMessage(Component.literal("Skill wheel binding conflicts with another control. Choose a free input."),true);return false;}
        captured=key;dx=dy=0;GESTURE.press();return true;
    }
    private static void cast(int slot){
        if(slot<0)return;
        var c=Minecraft.getInstance();if(!valid(c))return;
        Skill skill=SkillFavoritesStore.current().skill(slot);
        if(skill==null)return;
        // A learned/rank snapshot can be stale (e.g. the just-completed kill unlocked a skill).
        // Do not veto a stored favorite locally. The server validates the actual rank and costs.
        long id=LocalTestCapture.action("skill",MODIFIER.getName(),skill);
        CombatNetwork.cast(skill,id);
    }
    private static boolean modifier(Minecraft c,InputConstants.Key key,int action){
        if(captured!=null&&captured.equals(key)){
            if(action==GLFW.GLFW_RELEASE){
                if(valid(c)&&GESTURE.held())cast(GESTURE.release());else cancel();
                captured=null;dx=dy=0;
            }
            return true;
        }
        return action==GLFW.GLFW_PRESS&&!MODIFIER.isUnbound()&&MODIFIER.getKey().equals(key)&&begin(c,key);
    }
    public static boolean keyboard(long window,int key,int scan,int action){
        var c=Minecraft.getInstance();if(c.getWindow().getWindow()!=window)return false;
        if(key==GLFW.GLFW_KEY_UNKNOWN)return false;
        if(modifier(c,InputConstants.getKey(key,scan),action))return true;
        if(key==GLFW.GLFW_KEY_ESCAPE&&GESTURE.held()&&action==GLFW.GLFW_PRESS){cancel();return true;}
        int slot=key-GLFW.GLFW_KEY_1;
        if(slot<0||slot>=8)return false;
        int bit=1<<slot;
        if(action==GLFW.GLFW_RELEASE&&(swallowed&bit)!=0){swallowed&=~bit;GESTURE.numberReleased(slot);return true;}
        if(action==GLFW.GLFW_REPEAT&&(swallowed&bit)!=0)return true;
        if(!GESTURE.held()||!valid(c))return false;
        if(action==GLFW.GLFW_PRESS){swallowed|=bit;cast(GESTURE.numberPressed(slot));return true;}
        return false;
    }
    public static boolean mouse(long window,int button,int action){
        var c=Minecraft.getInstance();if(c.getWindow().getWindow()!=window)return false;
        return modifier(c,InputConstants.Type.MOUSE.getOrCreate(button),action);
    }
    public static boolean motion(double x,double y){
        if(!GESTURE.capturingPointer())return false;
        var c=Minecraft.getInstance();if(!valid(c)){cancel();return false;}
        if(Double.isFinite(x)&&Double.isFinite(y)){
            dx+=x;dy+=y;double length=Math.hypot(dx,dy);
            if(length>120){dx*=120/length;dy*=120/length;}
            GESTURE.point(dx,dy,22);
        }
        return true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();SkillFavoritesStore.sync(c);
        if(captured!=null&&(!valid(c)||!physicalDown(c,captured))){
            cancel();
            if(!physicalDown(c,captured))captured=null;
        }
        if(!c.isWindowActive()||c.screen!=null){cancel();swallowed=0;}
        GESTURE.tick();
        while(MODIFIER.consumeClick()){}
    }
    static String label(Skill skill){return skill==null?"Empty":Component.translatable("skill.sao."+skill.name().toLowerCase(java.util.Locale.ROOT)).getString();}
    private static long openedAt,selectedAt,renderedFrames;
    private static int priorSelection=-2;
    private static long chatSuppressed;
    static long chatSuppressedFrames(){return chatSuppressed;}
    private static int renderedSlot=-1;
    static long renderedFrames(){return renderedFrames;}
    static int renderedSlot(){return renderedSlot;}
    // Rendering only: keep messages/history, options and other mods intact.
    // Suppress overlapping vanilla layers ONLY while our valid wheel is visible.
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void focusLayers(RenderGuiLayerEvent.Pre event){
        if(!focusActive())return;
        var n=event.getName();
        if(n.equals(VanillaGuiLayers.CHAT))chatSuppressed++;
        if(n.equals(VanillaGuiLayers.CHAT)||n.equals(VanillaGuiLayers.OVERLAY_MESSAGE)
            ||n.equals(VanillaGuiLayers.HOTBAR)||n.equals(VanillaGuiLayers.SELECTED_ITEM_NAME)
            ||n.equals(VanillaGuiLayers.CROSSHAIR))event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void render(RenderGuiEvent.Post event){
        var c=Minecraft.getInstance();
        if(!valid(c)||c.options.hideGui){openedAt=0;return;}
        var g=event.getGuiGraphics();var favorites=SkillFavoritesStore.current();
        if(!GESTURE.visible()){
            openedAt=0;priorSelection=-2;
            if(MenuPreferences.hud&&MenuPreferences.skillHud&&AincradHud.active()&&!GESTURE.held())SkillWheelRenderer.hud(g,favorites);
            return;
        }
        long now=System.nanoTime();if(openedAt==0)openedAt=now;
        float t=Math.min(1,(now-openedAt)/125_000_000f),opening=1-(1-t)*(1-t)*(1-t);
        int selected=GESTURE.selected();
        if(priorSelection!=selected){priorSelection=selected;selectedAt=now;}
        float q=Math.min(1,(now-selectedAt)/95_000_000f),selection=1-(1-q)*(1-q);
        float fade=.72f+.28f*opening;
        var layout=SkillWheelLayout.of(g.guiWidth(),g.guiHeight());
        var profile=ProfileNetwork.clientSnapshot();
        g.pose().pushPose();
        try{
            g.pose().translate(0,0,400);
            // Keep the battlefield visible. Very light focus tint, no opaque modal panel.
            g.fill(0,0,g.guiWidth(),g.guiHeight(),0x1609141f);
            SkillWheelRenderer.draw(g,layout.cx(),layout.cy(),layout.radius(),favorites,selected,false,fade,opening,selection);
            SkillWheelRenderer.focusPanel(g,layout,favorites,selected,binding(),profile!=null&&profile.swordTest(),fade);
        }finally{g.pose().popPose();}
        renderedSlot=GESTURE.selected();renderedFrames++;
    }
}
