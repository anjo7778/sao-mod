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
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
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
    private static void disk(GuiGraphics g,int x,int y,int r,int color){
        for(int dy=-r;dy<=r;dy++){
            int half=(int)Math.sqrt(r*r-dy*dy);g.fill(x-half,y+dy,x+half+1,y+dy+1,color);
        }
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event){
        var c=Minecraft.getInstance();if(!GESTURE.visible()||!valid(c)||c.options.hideGui)return;
        var g=event.getGuiGraphics();var font=c.font;int cx=g.guiWidth()/2,cy=g.guiHeight()/2;
        int radius=Math.max(32,Math.min(68,Math.min(g.guiWidth()/4,g.guiHeight()/2-26)));
        var f=SkillFavoritesStore.current();
        disk(g,cx,cy,17,0xd9354651);
        g.drawCenteredString(font,"SKILL",cx,cy-4,0xffedf8fb);
        int r=Math.max(12,Math.min(24,(int)(radius*.34)));
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4;int x=cx+(int)Math.round(Math.sin(a)*radius),y=cy-(int)Math.round(Math.cos(a)*radius);
            var skill=f.skill(i);boolean ready=learned(skill);boolean selected=GESTURE.selected()==i;
            disk(g,x,y,r,selected?0xffe2a126:0xe6a4b8c0);disk(g,x,y,r-1,selected?0xfffce7b4:0xeaf2f8f8);
            String name=skill==null?"—":switch(skill){
                case HORIZONTAL_SQUARE->"H. Square";case VERTICAL_SQUARE->"V. Square";
                default->label(skill);
            };
            g.drawCenteredString(font,AincradType.fit(font,(i+1)+" "+name,2*r-4),x,y-8,ready?0xff34454d:0xff77838b);
            var snap=CombatNetwork.snapshot();
            String detail=skill==null?"—":!ready?"Lock":snap!=null&&snap.selectedSkill()==skill.ordinal()&&snap.skillCooldown()>0
                ?String.format(java.util.Locale.ROOT,"%.1fs",snap.skillCooldown()/20f):skill.move.cost+" STA";
            g.drawCenteredString(font,AincradType.fit(font,detail,2*r-4),x,y+2,0xff64747b);
        }
        int slot=GESTURE.selected();var skill=f.skill(slot);
        String text=slot<0?"Flick to select · center cancels":skill==null?"Empty / unavailable":label(skill)+" · release to cast";
        g.drawCenteredString(font,text,cx,Math.min(g.guiHeight()-12,cy+radius+r+8),0xffeef7fa);
    }
}
