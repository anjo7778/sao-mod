package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.SkillFavorites;
import dev.anjo7778.sao.simulation.SkillWheelGesture;
import dev.anjo7778.sao.simulation.SkillIconPlan;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Direct assignment: click a radial slot, then the desired technique.
 * No repeated cycling. The combat wheel and editor use identical icons. */
public final class SkillFavoritesScreen extends Screen {
    private final Screen parent;
    private SkillFavorites draft;
    private boolean showHud;
    private int selected=0,cx,cy,radius,left,right,optionsW,top,row;
    private String status="Pick a slot, then choose a learned technique.";
    public SkillFavoritesScreen(Screen parent){
        super(Component.literal("Aincrad | Sword skillbook"));this.parent=parent;
        draft=SkillFavoritesStore.current();MenuPreferences.load();showHud=MenuPreferences.skillHud;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float p){}
    @Override protected void init(){
        left=7;right=width/2+4;optionsW=Math.max(80,width-right-8);top=28;
        cx=right/2;cy=(height-40+top)/2;radius=Math.min(SkillWheelRenderer.radius(right-8,height-56),Math.max(30,(height-75)/2));
        row=Math.max(12,Math.min(23,(height-82)/6));
        int cols=2,col=optionsW/2;
        for(var skill:Skill.values()){
            int i=skill.ordinal(),x=right+(i%cols)*col,y=top+12+i/cols*(row+2);
            var button=addRenderableWidget(new SkillButton(x,y,col-2,row,skill,skill==draft.skill(selected),()->assign(skill)));
            button.active=SkillWheelControls.learned(skill);
        }
        int toggleY=top+12+6*(row+2);
        addRenderableWidget(new FlatButton(right,toggleY,optionsW,14,"Favorite HUD: "+(showHud?"On":"Off"),showHud,()->{showHud=!showHud;rebuildWidgets();}));
        int total=width-16,w=total/4,y=height-21;
        addRenderableWidget(new FlatButton(8,y,w-2,17,"Clear slot",false,()->assign(null)));
        addRenderableWidget(new FlatButton(8+w,y,w-2,17,"Reset",false,()->{draft=SkillFavorites.DEFAULT;rebuildWidgets();}));
        addRenderableWidget(new FlatButton(8+w*2,y,w-2,17,"Cancel",false,this::onClose));
        addRenderableWidget(new FlatButton(8+w*3,y,total-w*3,17,"Apply",true,this::apply));
    }
    private void assign(Skill skill){
        if(skill!=null&&!SkillWheelControls.learned(skill))return;
        draft=draft.with(selected,skill);status="Slot "+(selected+1)+": "+SkillWheelControls.label(skill);rebuildWidgets();
    }
    private void apply(){
        try{
            SkillFavoritesStore.save(minecraft,draft);
            MenuPreferences.skillHud=showHud;MenuPreferences.save();onClose();
        }catch(Exception e){status="Could not save favorites.";}
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(super.mouseClicked(x,y,button))return true;
        if(button==0&&Math.hypot(x-cx,y-cy)<=radius&&Math.hypot(x-cx,y-cy)>=radius*dev.anjo7778.sao.simulation.SkillWheelLayout.INNER){
            int n=SkillWheelGesture.sector(x-cx,y-cy,radius*dev.anjo7778.sao.simulation.SkillWheelLayout.INNER);
            if(n>=0){selected=n;status="Assign a technique to slot "+(n+1)+".";rebuildWidgets();return true;}
        }
        return false;
    }
    @Override public void tick(){if(minecraft==null||!HdAvatarSkins.allowed(minecraft))onClose();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0xf2111d29);g.fill(0,0,width,25,0xff20313d);
        AincradType.draw(g,font,"AINCRAD  /  SWORD FAVORITES",8,5,0xfff1deb4,width-16);
        AincradType.draw(g,font,SkillWheelControls.binding()+"  •  Fixed combat directions",8,15,0xffacbfcc,width-16);
        AincradType.draw(g,font,"CHOOSE TECHNIQUE",right,top,0xffe5bf78,optionsW);
        SkillWheelRenderer.draw(g,cx,cy,radius,draft,selected,true,1);
        AincradType.draw(g,font,status,8,height-33,0xffd4e2e9,width-16);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    private static class FlatButton extends Button{
        final boolean selected;
        FlatButton(int x,int y,int w,int h,String name,boolean selected,Runnable action){
            super(x,y,w,h,Component.literal(name),b->action.run(),DEFAULT_NARRATION);this.selected=selected;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            g.fill(x,y,x+w,y+h,selected?0xff4a4f4c:isHoveredOrFocused()&&active?0xff334c5e:0xff253846);
            g.fill(x,y,x+w,y+1,selected?0xffe9c27f:0xff4b6473);
            var f=net.minecraft.client.Minecraft.getInstance().font;
            g.drawCenteredString(f,AincradType.fit(f,getMessage().getString(),w-4),x+w/2,y+(h-8)/2,active?0xffeaf2f6:0xff8297a4);
        }
    }
    private static final class SkillButton extends FlatButton{
        private final Skill skill;
        SkillButton(int x,int y,int w,int h,Skill skill,boolean selected,Runnable action){
            super(x,y,w,h,SkillIconPlan.of(skill).shortName(),selected,action);this.skill=skill;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight(),size=Math.min(20,h-2);
            g.fill(x,y,x+w,y+h,selected?0xff635139:isHoveredOrFocused()&&active?0xff334c5e:0xff253846);
            g.fill(x,y,x+w,y+1,selected?0xffe9c27f:0xff4b6473);
            SkillWheelRenderer.icon(g,skill,x+2,y+(h-size)/2,size,active?0xff8bd9ff:0xff75828a);
            AincradType.draw(g,net.minecraft.client.Minecraft.getInstance().font,SkillIconPlan.of(skill).shortName(),
                x+size+3,y+(h-8)/2,active?0xffeaf2f6:0xff8297a4,w-size-6);
        }
    }
}
