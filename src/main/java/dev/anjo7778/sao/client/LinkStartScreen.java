package dev.anjo7778.sao.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Brief skippable local introduction after a real acknowledged starter claim. */
public final class LinkStartScreen extends Screen {
    private int age;
    public LinkStartScreen(){super(Component.literal("Link Start"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override public void tick(){if(minecraft.player==null||++age>=90)onClose();}
    @Override public boolean mouseClicked(double x,double y,int button){onClose();return true;}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        int alpha=(int)(235*Math.min(1,Math.min((age+1)/12f,(90-age)/16f)));
        g.fill(0,0,width,height,(alpha<<24)|0x111d2a);
        int cx=width/2,cy=height/2;
        g.drawCenteredString(font,"L I N K   S T A R T",cx,cy-20,0xffeef9ff);
        int w=Math.min(180,width-32);
        g.fill(cx-w/2,cy,cx+w/2,cy+2,0xff465c6f);
        g.fill(cx-w/2,cy,cx-w/2+(int)(w*Math.min(1,age/65f)),cy+2,0xff8bd9fa);
        if(age>30)g.drawCenteredString(font,"Floor 1 / Town of Beginnings",cx,cy+14,0xffeef9ff);
        g.drawCenteredString(font,"Click or Esc to skip",cx,height-18,0xffb6c9d5);
    }
    @Override public void onClose(){minecraft.setScreen(null);}
}
