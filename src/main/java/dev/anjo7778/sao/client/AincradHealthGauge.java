package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.ChatFormatting;
import dev.anjo7778.sao.simulation.HudLayout;
import dev.anjo7778.sao.simulation.HudLayout.Size;

/** Original redraw of the user-approved Aincrad health gauge. A neutral fill mask
 * and a separate frame keep the gauge shape identical at every health fraction.
 * All displayed values come from the live character rather than the reference image.
 */
final class AincradHealthGauge {
    static final int WIDTH=400,HEIGHT=64;
    private static final ResourceLocation TEXTURE=ResourceLocation.fromNamespaceAndPath("sao","textures/gui/health_gauge.png");
    private AincradHealthGauge(){}
    static int width(int screenWidth){return HudLayout.width(screenWidth,MenuPreferences.hudSize);}
    static int height(int width){return HudLayout.height(width,MenuPreferences.hudSize);}
    static void draw(GuiGraphics g,int x,int y,int width,String name,long level,String hp,float fraction,float trail,float absorption){
        if(MenuPreferences.hudSize!=Size.CLASSIC){compact(g,x,y,width,name,level,hp,fraction,trail,absorption);return;}
        float scale=width/(float)WIDTH;
        g.pose().pushPose();
        g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
        g.setColor(1,1,1,1);
        g.blit(TEXTURE,0,0,WIDTH,HEIGHT,0f,0f,WIDTH,HEIGHT,WIDTH,HEIGHT*2);
        fill(g,trail,0xffc9a039);
        fill(g,fraction,AincradHud.healthColor(fraction));
        if(absorption>0){
            // Additional protection is identified separately; never misrepresent it as base HP.
            g.fill(84,37,84+Math.round(142*Math.min(1,absorption)),39,0xffedbd4c);
        }
        label(g,name,33,14,45,false);
        label(g,hp,244,41,91,true);
        label(g,"LV. "+level,342,41,43,true);
        g.setColor(1,1,1,1);g.pose().popPose();
    }
    /** Compact redraw of the same stepped SAO gauge. Keep labels at legible GUI-pixel
     * size instead of shrinking the old narrow name column with the entire texture. */
    private static void compact(GuiGraphics g,int x,int y,int w,String name,long level,String hp,float fraction,float trail,float absorption){
        if(w<36)return;
        int h=height(w),barY=y+12,barRows=h-15;
        // Translucent grey plate, restrained outline, and compact numeric header.
        for(int row=0;row<h;row++){
            int right=w-(row>=12?Math.max(0,(row-12)/3):0);
            g.fill(x,y+row,x+right,y+row+1,row==0||row==h-1?0xc0adb6b6:0xc34b5051);
        }
        g.fill(x,y+1,x+1,y+h-1,0xc0adb6b6);
        var font=Minecraft.getInstance().font;
        String lv="LV. "+level;
        int lvW=Math.min(Math.max(20,w/5),Math.max(20,AincradType.width(font,lv)+8));
        int hpW=Math.min(Math.max(24,w/3),Math.max(26,AincradType.width(font,hp)+8));
        int lvX=x+w-3-lvW,hpX=lvX-hpW-1;
        g.fill(hpX,y+2,lvX-1,y+11,0xc7808989);
        g.fill(lvX,y+2,x+w-3,y+11,0xc7808989);
        g.fill(lvX-2,y+2,lvX-1,y+11,0xaee1e7e7);
        AincradType.draw(g,font,name,x+5,y+2,0xfff7f9f9,Math.max(0,hpX-x-8));
        compactLabel(g,hp,hpX+2,y+2,hpW-4);
        compactLabel(g,lv,lvX+2,y+2,lvW-4);
        int bx=x+5,bw=w-10,rows=barRows;
        for(int row=0;row<rows;row++){
            int right=HudLayout.barRight(bw,row,rows);
            g.fill(bx,barY+row,bx+right,barY+row+1,0xff9ba5a5);
        }
        int inner=bw-4,innerRows=rows-2;
        if(inner>0&&innerRows>0)for(int row=0;row<innerRows;row++){
            int right=Math.min(HudLayout.barRight(inner,row,innerRows),HudLayout.barRight(bw,row+1,rows)-3);
            if(right<=0)continue;
            int left=bx+2,yy=barY+1+row;
            g.fill(left,yy,left+right,yy+1,0xff344347);
            int old=Math.min(right,Math.round(inner*Math.max(0,Math.min(1,trail))));
            int current=Math.min(right,Math.round(inner*Math.max(0,Math.min(1,fraction))));
            if(old>0)g.fill(left,yy,left+old,yy+1,0xffc9a039);
            if(current>0)g.fill(left,yy,left+current,yy+1,AincradHud.healthColor(fraction));
        }
        if(absorption>0)g.fill(bx+2,barY+rows,bx+2+Math.round((bw-4)*Math.min(1,absorption)),barY+rows+1,0xffedbd4c);
    }
    private static void compactLabel(GuiGraphics g,String value,int x,int y,int max){
        if(max<=0)return;
        var font=Minecraft.getInstance().font;
        var text=AincradType.component(value).copy().withStyle(ChatFormatting.BOLD);
        int natural=Math.max(1,font.width(text));
        float sx=Math.min(1f,max/(float)natural);
        g.pose().pushPose();
        g.pose().translate(x+(max-natural*sx)/2,y,0);
        g.pose().scale(sx,1,1);
        g.drawString(font,text,0,0,0xfffcfcfc,false);
        g.pose().popPose();
    }
    private static void fill(GuiGraphics g,float ratio,int tint){
        if(ratio<=0)return;
        int end=Math.min(WIDTH,84+(int)Math.ceil(290*Math.max(0,Math.min(1,ratio))));
        g.setColor(((tint>>>16)&255)/255f,((tint>>>8)&255)/255f,(tint&255)/255f,1f);
        g.blit(TEXTURE,0,0,end,HEIGHT,0f,(float)HEIGHT,end,HEIGHT,WIDTH,HEIGHT*2);
        g.setColor(1,1,1,1);
    }
    private static void label(GuiGraphics g,String value,int x,int y,int max,boolean centered){
        var font=Minecraft.getInstance().font;
        var text=AincradType.component(value).copy().withStyle(ChatFormatting.BOLD);
        int natural=Math.max(1,font.width(text));
        float sx=Math.min(.94f,max/(float)natural);
        // Tall lettering and independently fitted width: no truncation of numerical HP.
        float actual=natural*sx;
        g.pose().pushPose();g.pose().translate(x+(centered?(max-actual)/2:0),y,0);g.pose().scale(sx,1.65f,1);
        g.drawString(font,text,0,0,0xfffcfcfc,false);
        g.pose().popPose();
    }
}
