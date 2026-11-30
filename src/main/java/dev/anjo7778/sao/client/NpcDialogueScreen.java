package dev.anjo7778.sao.client;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.network.NpcDialogueNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

/** Native dialogue for an actual nearby NPC and a server-authored reply. The world keeps running. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class NpcDialogueScreen extends Screen {
    private static Object lastConnection,lastLevel;
    private final NpcDialogueNetwork.Snapshot snapshot;
    private final List<Line> lines=new ArrayList<>();
    private int x,y,w,h,bodyX,bodyY,bodyW,bodyH,scroll,maximum;
    private boolean wide;
    private Button close,up,down;
    private record Line(FormattedCharSequence text,int offset){}
    public NpcDialogueScreen(NpcDialogueNetwork.Snapshot snapshot){super(Component.literal(snapshot.name()+" / "+snapshot.section()));this.snapshot=snapshot;}
    @SubscribeEvent public static void receive(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();
        if(lastConnection!=c.getConnection()||lastLevel!=c.level){
            lastConnection=c.getConnection();lastLevel=c.level;NpcDialogueNetwork.clearClient();return;
        }
        var reply=NpcDialogueNetwork.takeClient();
        if(reply==null||c.player==null||c.level==null||!reply.owner().equals(c.player.getUUID()))return;
        var entity=c.level.getEntity(reply.entityId());
        if(!(entity instanceof CityNpc npc)||!npc.getUUID().equals(reply.npc())||!npc.isAlive()||npc.distanceToSqr(c.player)>144)return;
        if(c.screen==null||c.screen instanceof NpcDialogueScreen)c.setScreen(new NpcDialogueScreen(reply));
    }
    @Override protected void init(){
        wide=width>=560&&height>=300;
        boolean conversation=snapshot.section().equals("Conversation");
        w=Math.min(wide?(conversation?560:620):420,width-16);
        int desired=wide?(conversation?264:316):252;
        if(conversation&&!wide){
            int content=0;for(String line:snapshot.lines())content+=font.split(Component.literal(line),w-58).size()*(font.lineHeight+4)+9;
            desired=Math.max(160,Math.min(224,content+110));
        }
        h=Math.min(desired,height-16);x=(width-w)/2;y=(height-h)/2;
        bodyX=x+(wide?172:14);bodyY=y+65;bodyW=w-(wide?190:28);bodyH=h-110;
        close=addRenderableWidget(AincradUi.primary(x+w-100,y+h-32,86,22,Component.literal("Continue"),b->onClose()));
        close.setTooltip(Tooltip.create(Component.literal("Close this conversation and return to the world. Escape also closes.")));
        up=addRenderableWidget(AincradUi.button(bodyX+bodyW-18,bodyY,18,18,Component.literal("^"),b->scroll(-42)));
        down=addRenderableWidget(AincradUi.button(bodyX+bodyW-18,bodyY+bodyH-18,18,18,Component.literal("v"),b->scroll(42)));
        up.setTooltip(Tooltip.create(Component.literal("Scroll up. Mouse wheel or Page Up.")));
        down.setTooltip(Tooltip.create(Component.literal("Scroll down. Mouse wheel or Page Down.")));
        lines.clear();int offset=0;
        for(String paragraph:snapshot.lines()){
            for(var line:font.split(Component.literal(paragraph),bodyW-30)){lines.add(new Line(line,offset));offset+=font.lineHeight+4;}
            offset+=9;
        }
        maximum=Math.max(0,offset-9-bodyH);scroll=Math.min(scroll,maximum);updateScroll();
    }
    private void updateScroll(){up.visible=down.visible=maximum>0;up.active=scroll>0;down.active=scroll<maximum;}
    private void scroll(int delta){scroll=Math.max(0,Math.min(maximum,scroll+delta));updateScroll();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(minecraft==null||minecraft.player==null||minecraft.level==null){onClose();return;}
        var entity=minecraft.level.getEntity(snapshot.entityId());
        if(!(entity instanceof CityNpc npc)||!npc.getUUID().equals(snapshot.npc())||!npc.isAlive()
            ||!minecraft.player.isAlive()||npc.distanceToSqr(minecraft.player)>144)onClose();
    }
    @Override public void renderBackground(GuiGraphics g,int mouseX,int mouseY,float partial){}
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        AincradUi.backdrop(g,width,height);AincradUi.panel(g,x,y,w,h);
        AincradUi.kicker(g,font,snapshot.section(),x+14,y+11,w-28);
        AincradUi.title(g,font,snapshot.name(),x+14,y+28,w-28);
        AincradUi.rule(g,x+14,y+52,w-28);
        if(wide){
            int px=x+14,py=y+65,pw=143,ph=bodyH;
            AincradUi.surface(g,px,py,pw,ph);
            AincradUi.center(g,font,snapshot.role(),px+6,py+11,pw-12,AincradUi.ACCENT);
            AincradUi.center(g,font,"Level "+snapshot.level(),px+6,py+27,pw-12,AincradUi.MUTED);
            var entity=minecraft.level==null?null:minecraft.level.getEntity(snapshot.entityId());
            if(entity instanceof CityNpc npc&&npc.getUUID().equals(snapshot.npc())){
                int modelY=py+43,modelH=ph-49;
                g.fill(px+26,py+ph-9,px+pw-26,py+ph-7,0xff51616c);
                AincradUi.portrait(g,npc,px+3,modelY,pw-6,modelH);
            }
        }
        g.enableScissor(bodyX,bodyY,bodyX+bodyW-24,bodyY+bodyH);
        try{for(var line:lines){int ly=bodyY+line.offset()-scroll;if(ly>=bodyY&&ly+font.lineHeight<=bodyY+bodyH)g.drawString(font,line.text(),bodyX,ly,AincradUi.TEXT,false);}}
        finally{g.disableScissor();}
        if(maximum>0){
            int trackH=bodyH-44,thumb=Math.max(10,trackH*bodyH/(maximum+bodyH));
            int thumbY=bodyY+22+(trackH-thumb)*scroll/maximum;
            g.fill(bodyX+bodyW-11,bodyY+22,bodyX+bodyW-9,bodyY+bodyH-22,AincradUi.LINE);
            g.fill(bodyX+bodyW-12,thumbY,bodyX+bodyW-8,thumbY+thumb,AincradUi.ACCENT);
        }
        AincradUi.rule(g,x+14,y+h-43,w-28);
        AincradUi.text(g,font,wide?"Shift + right-click a resident to inspect their profile.":snapshot.role()+"  /  Lv. "+snapshot.level(),
            x+14,y+h-25,AincradUi.MUTED,w-126);
        super.render(g,mouseX,mouseY,partial);
    }
    @Override public boolean mouseScrolled(double mouseX,double mouseY,double horizontal,double vertical){
        if(vertical!=0){scroll((int)-Math.signum(vertical)*26);return true;}return super.mouseScrolled(mouseX,mouseY,horizontal,vertical);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==GLFW.GLFW_KEY_PAGE_UP){scroll(-bodyH);return true;}
        if(key==GLFW.GLFW_KEY_PAGE_DOWN){scroll(bodyH);return true;}
        if(key==GLFW.GLFW_KEY_HOME){scroll(-maximum);return true;}
        if(key==GLFW.GLFW_KEY_END){scroll(maximum);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public Component getNarrationMessage(){return Component.literal(snapshot.name()+", "+snapshot.role()+", level "+snapshot.level()+". "+String.join(". ",snapshot.lines()));}
    NpcDialogueNetwork.Snapshot snapshot(){return snapshot;}
    Button closeButton(){return close;}
    int scrollMaximum(){return maximum;}
    int textX(){return bodyX;} int textY(){return bodyY;} int textWidth(){return bodyW-24;} int textHeight(){return bodyH;}
}
