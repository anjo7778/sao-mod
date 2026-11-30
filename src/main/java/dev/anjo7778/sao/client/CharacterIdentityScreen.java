package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CharacterIdentity;
import dev.anjo7778.sao.simulation.CharacterIdentity.Starter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Optional identity creation for existing and future worlds. No item grants. */
public final class CharacterIdentityScreen extends Screen {
    private final Screen parent;
    private EditBox name;
    private Button confirm,cycle;
    private Starter starter=Starter.SWORD;
    private String typed="",status="Choose your character identity.";
    private boolean requested,confirmed,waiting,starting,eligible,claimed;
    private int waitTicks,px,py,pw,ph,nameY,weaponY,statusY,footerY;
    private ProfileNetwork.IdentitySnapshot beforeStart;
    public CharacterIdentityScreen(Screen parent){super(Component.literal("Aincrad | Character identity"));this.parent=parent;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override protected void init(){
        pw=Math.max(180,Math.min(width-20,380));ph=Math.min(height-16,228);px=(width-pw)/2;py=(height-ph)/2;
        int x=px+14,w=pw-28;nameY=py+61;weaponY=py+112;footerY=py+ph-34;statusY=footerY-21;
        if(name!=null)typed=name.getValue();
        name=new EditBox(font,x+8,nameY+7,w-16,16,Component.literal("Character name"));
        name.setMaxLength(48);name.setBordered(false);name.setTextColor(AincradUi.TEXT);name.setTextColorUneditable(AincradUi.MUTED);
        name.setValue(typed.isEmpty()&&!requested&&minecraft.player!=null?minecraft.player.getName().getString():typed);
        addRenderableWidget(name);
        cycle=addRenderableWidget(AincradUi.tab(x,weaponY,w,25,Component.literal(starter.label),b->{
            starter=Starter.values()[(starter.ordinal()+1)%Starter.values().length];b.setMessage(Component.literal(starter.label));
        },true));
        cycle.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Choose your preferred starting weapon. This does not set a permanent class.")));
        int half=(w-6)/2;
        addRenderableWidget(AincradUi.button(x,footerY,half,23,Component.literal("Back"),b->onClose()));
        confirm=addRenderableWidget(AincradUi.primary(x+half+6,footerY,w-half-6,23,Component.literal("Confirm identity"),b->confirm()));
        setControls();
        if(!requested){requested=true;ProfileNetwork.requestIdentity();}
    }
    private void setControls(){
        if(name!=null){name.setEditable(!confirmed&&!waiting);cycle.active=!confirmed&&!waiting;
            confirm.active=!waiting&&(!confirmed||eligible&&!claimed);
            confirm.setMessage(Component.literal(confirmed?"Link Start":"Confirm identity"));}
    }
    private void confirm(){
        if(confirmed){
            if(!eligible||claimed)return;
            beforeStart=ProfileNetwork.identitySnapshot();starting=true;waiting=true;waitTicks=0;status="Entering Aincrad...";setControls();ProfileNetwork.beginAdventure();return;
        }
        try{
            var proposed=new CharacterIdentity(name.getValue(),starter);
            ProfileNetwork.confirmIdentity(proposed);waiting=true;waitTicks=0;status="Confirming with world...";setControls();
        }catch(IllegalArgumentException ex){status=ex.getMessage();}
    }
    @Override public void tick(){
        if(minecraft==null||!HdAvatarSkins.allowed(minecraft)){onClose();return;}
        var s=ProfileNetwork.identitySnapshot();
        if(s!=null&&s.owner().equals(minecraft.player.getUUID())){
            eligible=s.onboarding();claimed=s.claimed();
            if(s.confirmed()&&!confirmed){
                confirmed=true;waiting=false;typed=s.name();name.setValue(typed);
                starter=Starter.byId(s.starter());cycle.setMessage(Component.literal(starter.label));
                status=eligible&&!claimed?"Identity saved. Ready to Link Start.":claimed?"Adventure already started.":"Identity saved. No items granted.";
            }
            if(starting&&s!=beforeStart&&claimed){starting=false;waiting=false; minecraft.setScreen(new LinkStartScreen());return;}
            if(starting&&s!=beforeStart&&("NO_SPACE".equals(s.result())||"INELIGIBLE".equals(s.result())||"IDENTITY_REQUIRED".equals(s.result()))){
                starting=false;waiting=false;status="NO_SPACE".equals(s.result())?"Free 4–5 inventory slots and retry.":"Return to the safe capital in survival.";
            }
            setControls();
        }
        if(waiting&&++waitTicks>=100){waiting=false;starting=false;status="No confirmation received; try again.";setControls();ProfileNetwork.requestIdentity();}
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        int x=px+14,w=pw-28;
        AincradUi.backdrop(g,width,height);AincradUi.panel(g,px,py,pw,ph);
        AincradUi.kicker(g,font,"CHARACTER / IDENTITY",x,py+10,w);
        AincradUi.title(g,font,confirmed?"Your adventurer":"Make your name",x,py+25,w);
        AincradUi.text(g,font,"Character name",x,nameY-13,AincradUi.MUTED,w);
        AincradUi.field(g,x,nameY,w,28,name!=null&&name.isFocused(),!confirmed&&!waiting);
        AincradUi.text(g,font,eligible?"Starting weapon":"Preferred weapon",x,weaponY-13,AincradUi.MUTED,w);
        AincradUi.text(g,font,confirmed?"Identity saved in this world":"Click the weapon to cycle your preference",x,weaponY+33,AincradUi.FAINT,w);
        AincradUi.text(g,font,status,x,statusY,waiting?AincradUi.ACCENT:confirmed?AincradUi.SUCCESS:AincradUi.MUTED,w);
        super.render(g,mx,my,partial);
        if(mx>=x&&mx<x+w&&my>=statusY&&my<statusY+10&&font.width(status)>w)
            g.renderTooltip(font,Component.literal(status),mx,my);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
