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
    private int waitTicks;
    private ProfileNetwork.IdentitySnapshot beforeStart;
    public CharacterIdentityScreen(Screen parent){super(Component.literal("Aincrad | Character identity"));this.parent=parent;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override protected void init(){
        int w=Math.min(width-24,260),x=(width-w)/2,y=Math.max(20,(height-152)/2);
        if(name!=null)typed=name.getValue();
        name=new EditBox(font,x,y+35,w,20,Component.literal("Character name"));
        name.setMaxLength(48);
        name.setValue(typed.isEmpty()&&!requested&&minecraft.player!=null?minecraft.player.getName().getString():typed);
        addRenderableWidget(name);
        cycle=addRenderableWidget(Button.builder(Component.literal(starter.label),b->{
            starter=Starter.values()[(starter.ordinal()+1)%Starter.values().length];b.setMessage(Component.literal(starter.label));
        }).bounds(x,y+72,w,20).build());
        confirm=addRenderableWidget(Button.builder(Component.literal("Confirm identity"),b->confirm()).bounds(x,y+116,w/2-3,20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"),b->onClose()).bounds(x+w/2+3,y+116,w-w/2-3,20).build());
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
        int w=Math.min(width-24,260),x=(width-w)/2,y=Math.max(20,(height-152)/2);
        g.fill(0,0,width,height,0xb0202930);
        g.fill(x-7,y-8,x+w+7,y+143,0xffedf2f3);
        g.drawString(font,"AINCRAD / CHARACTER",x,y,0xff45484b,false);
        g.drawString(font,"Character name",x,y+23,0xff45484b,false);
        g.drawString(font,eligible?"Starter weapon (with clothing and food)":"Preferred starting weapon",x,y+60,0xff45484b,false);
        g.drawString(font,AincradType.fit(font,status,w),x,y+98,0xff45484b,false);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
