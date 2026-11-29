package dev.anjo7778.sao.client;

import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** First-entry cinematic after the server acknowledges the actual starter kit.
 * Original geometric artwork; reduced-motion and skip remain available. */
public final class LinkStartScreen extends Screen {
    private static final int DURATION=108;
    private int age;
    private boolean finished,reduced;
    public LinkStartScreen(){super(Component.literal("Link Start"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override public void tick(){
        if(minecraft.player==null){minecraft.setScreen(null);return;}
        if(age==1)AincradSounds.play(AincradSounds.Cue.OPEN);
        if(age==42)AincradSounds.play(AincradSounds.Cue.CONFIRM);
        if(++age>=DURATION)onClose();
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==1){reduced=!reduced;return true;}
        onClose();return true;
    }
    private static float smooth(float x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    private static int color(int rgb,float alpha){return ((int)(Math.max(0,Math.min(1,alpha))*255)<<24)|(rgb&0xffffff);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        float t=age+partial,fade=smooth(t/10)*smooth((DURATION-t)/20);
        int cx=width/2,cy=height/2;
        g.fill(0,0,width,height,color(0x111d2a,fade));
        if(!reduced){
            // Tunnel streaks travel out from the optical center, never flash
            // the full screen. 28 deterministic segments, bounded per frame.
            float span=(float)Math.hypot(width,height)*.65f;
            var pose=g.pose();
            for(int i=0;i<28;i++){
                float lane=(i*37%101)/101f,progress=(t*.012f+lane)%1f;
                float distance=span*progress*progress,trail=5+progress*span*.22f;
                float alpha=fade*smooth(progress/.15f)*smooth((1-progress)/.18f)*.55f;
                int tint=switch(i%4){case 0->0x8ee0ff;case 1->0xf0da9b;case 2->0xb4c8fc;default->0xe7f6ff;};
                pose.pushPose();
                try{
                    pose.translate(cx,cy,0);pose.mulPose(Axis.ZP.rotationDegrees(i*(360f/28)+lane*9));
                    g.fill((int)distance,-1,(int)(distance+trail),1,color(tint,alpha));
                }finally{pose.popPose();}
            }
        }
        int panel=Math.min(width-18,250),left=cx-panel/2,top=cy-37;
        float textAlpha=fade*smooth((t-6)/16);
        g.fill(left,top,left+panel,top+74,color(0x132434,fade*.88f));
        g.fill(left,top,left+panel,top+1,color(0x8dd8f5,fade));
        g.fill(left,top+73,left+panel,top+74,color(0x8dd8f5,fade));
        g.drawCenteredString(font,AincradType.component("L I N K   S T A R T"),cx,top+12,color(0xeaf9ff,textAlpha));
        String line=t<32?"Character identity verified":t<64?"Connection established":"Floor 1 / Town of Beginnings";
        g.drawCenteredString(font,AincradType.component(line),cx,top+31,color(0xc6dce8,textAlpha));
        int w=panel-32;
        g.fill(cx-w/2,top+49,cx+w/2,top+51,color(0x40586b,fade));
        g.fill(cx-w/2,top+49,cx-w/2+(int)(w*smooth(t/80)),top+51,color(0x9ee5ff,fade));
        g.drawCenteredString(font,AincradType.component("Left click / Esc: skip · Right click: reduce motion"),cx,height-17,color(0xd2e2eb,Math.max(.55f,fade)));
    }
    @Override public void onClose(){
        if(!finished){finished=true;if(minecraft.player!=null)AdventureGuide.start(minecraft);}
        minecraft.setScreen(null);
    }
}
