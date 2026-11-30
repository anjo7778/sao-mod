package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import dev.anjo7778.sao.simulation.HudLayout;

/** A single readable vitals card at every HUD size. Text remains at native GUI
 * pixels; the preference changes the card's footprint rather than shrinking labels.
 */
final class AincradHealthGauge {
    private AincradHealthGauge(){}
    static int width(int screenWidth){return HudLayout.width(screenWidth,MenuPreferences.hudSize);}
    static int height(int width){
        return switch(MenuPreferences.hudSize){case COMPACT->36;case STANDARD->40;case CLASSIC->44;};
    }
    static void draw(GuiGraphics g,int x,int y,int w,String name,long level,String hp,float fraction,float trail,float absorption){
        if(w<36)return;
        var font=Minecraft.getInstance().font;
        int h=height(w),inset=MenuPreferences.hudSize==HudLayout.Size.COMPACT?6:8;
        int color=AincradHud.healthColor(fraction),right=x+w-7;
        AincradUi.panel(g,x,y,w,h);
        g.fill(x+7,y+inset+2,x+10,y+inset+7,color);
        String levelText="Lv. "+level;
        int levelWidth=Math.min(w/2,font.width(levelText));
        AincradUi.text(g,font,name,x+15,y+inset,AincradUi.TEXT,Math.max(0,w-levelWidth-27));
        AincradUi.right(g,font,levelText,right,y+inset,AincradUi.ACCENT,levelWidth);
        int valueY=y+h-19;
        AincradUi.text(g,font,w<150?"HP":"HEALTH",x+7,valueY,AincradUi.MUTED,w<150?18:40);
        AincradUi.right(g,font,hp,right,valueY,AincradUi.TEXT,w-(w<150?33:53));
        int barX=x+7,barY=y+h-8,barW=w-14;
        AincradUi.meter(g,barX,barY,barW,3,trail,0xff967441);
        int fill=Math.round(barW*Math.max(0,Math.min(1,fraction)));
        if(fill>0)g.fill(barX,barY,barX+fill,barY+3,color);
        if(absorption>0){
            // Extra protection has its own line; it never changes the real HP ratio.
            g.fill(barX,barY+4,barX+Math.round(barW*Math.min(1,absorption)),barY+5,AincradUi.ACCENT);
        }
    }
}
