package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.SkillFavorites;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class SkillFavoritesScreen extends Screen {
    private final Screen parent;
    private SkillFavorites draft;
    private String status="Select learned skills for your wheel.";
    private int left,top,panelW,row;
    public SkillFavoritesScreen(Screen parent){
        super(Component.literal("Aincrad | Sword skillbook"));this.parent=parent;
        draft=SkillFavoritesStore.current();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float p){}
    @Override protected void init(){
        panelW=Math.min(356,width-14);left=(width-panelW)/2;row=Math.max(18,Math.min(30,(height-72)/4));
        top=Math.max(3,(height-(row*4+65))/2);int col=panelW/2;
        for(int i=0;i<8;i++){
            int slot=i,x=left+(i%2)*col,y=top+25+(i/2)*row;
            addRenderableWidget(Button.builder(Component.literal(AincradType.fit(font,(i+1)+". "+slotName(slot),col-28)),b->step(slot))
                .bounds(x,y,col-23,17).build());
            addRenderableWidget(Button.builder(Component.literal("×"),b->{draft=draft.with(slot,null);rebuildWidgets();})
                .bounds(x+col-21,y,18,17).build());
        }
        int y=top+29+row*4,w=panelW/3;
        addRenderableWidget(Button.builder(Component.literal("Reset"),b->{draft=SkillFavorites.DEFAULT;rebuildWidgets();}).bounds(left,y,w-2,17).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"),b->onClose()).bounds(left+w,y,w-2,17).build());
        addRenderableWidget(Button.builder(Component.literal("Apply"),b->apply()).bounds(left+2*w,y,panelW-2*w,17).build());
    }
    private String slotName(int slot){
        Skill skill=draft.skill(slot);
        return skill==null&&!draft.ids().get(slot).isEmpty()?"Unavailable":SkillWheelControls.label(skill);
    }
    private void step(int slot){
        var choices=new ArrayList<Skill>();choices.add(null);
        for(var skill:Skill.values())if(SkillWheelControls.learned(skill))choices.add(skill);
        int index=choices.indexOf(draft.skill(slot));
        draft=draft.with(slot,choices.get((index+1)%choices.size()));status="Preview changes. Apply to save.";rebuildWidgets();
    }
    private void apply(){
        try{SkillFavoritesStore.save(minecraft,draft);onClose();}
        catch(Exception e){status="Could not save favorites.";}
    }
    @Override public void tick(){if(minecraft==null||!HdAvatarSkins.allowed(minecraft))onClose();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0x90202930);
        g.fill(left-3,top-2,left+panelW+3,top+row*4+67,0xffedf3f5);
        g.drawString(font,"SWORD SKILLS / FAVORITES",left,top+2,0xff34454d,false);
        g.drawString(font,AincradType.fit(font,"Wheel: "+SkillWheelControls.binding()+" · configure in Controls",panelW),left,top+13,0xff64747b,false);
        g.drawString(font,AincradType.fit(font,status,panelW),left,top+row*4+50,0xff64747b,false);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
