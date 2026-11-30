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
        g.fillGradient(0,0,width,height,color(0x101b25,fade),color(0x080f17,fade));
        float radius=Math.min(width,height)*.43f;
        // A quiet connection dial frames the title. Reduced motion keeps the
        // same hierarchy and progress without the travelling light trails.
        var pose=g.pose();
        for(int i=0;i<48;i++){
            pose.pushPose();
            try{
                pose.translate(cx,cy,0);pose.mulPose(Axis.ZP.rotationDegrees(i*7.5f));
                boolean major=i%4==0;int start=(int)radius;
                g.fill(start,-1,start+(major?8:3),1,color(major?0x9c8259:0x455863,fade*(major?.45f:.28f)));
            }finally{pose.popPose();}
        }
        if(!reduced){
            float span=(float)Math.hypot(width,height)*.65f;
            for(int i=0;i<24;i++){
                float lane=(i*37%101)/101f,progress=(t*.012f+lane)%1f;
                float distance=span*progress*progress,trail=5+progress*span*.22f;
                float alpha=fade*smooth(progress/.15f)*smooth((1-progress)/.18f)*.36f;
                int tint=switch(i%4){case 0->0xefb45d;case 1->0xf2f1eb;case 2->0x8da3af;default->0xb2a180;};
                pose.pushPose();
                try{
                    pose.translate(cx,cy,0);pose.mulPose(Axis.ZP.rotationDegrees(i*15+lane*9));
                    g.fill((int)distance,-1,(int)(distance+trail),1,color(tint,alpha));
                }finally{pose.popPose();}
            }
        }
        int panel=Math.min(width-24,360),left=cx-panel/2,top=cy-60,h=120;
        float textAlpha=fade*smooth((t-6)/16);
        g.fill(left+4,top+5,left+panel+4,top+h+5,color(0x000000,fade*.3f));
        g.fillGradient(left,top,left+panel,top+h,color(0x1a2833,fade*.97f),color(0x14212c,fade*.97f));
        AincradUi.outline(g,left,top,panel,h,color(0x435461,fade));
        g.fill(left+panel/3,top,left+2*panel/3,top+1,color(0xefb45d,fade));
        AincradUi.center(g,font,"AINCRAD / CONNECTION",left+12,top+14,panel-24,color(0xb0bdc6,textAlpha));
        String title="LINK START";float scale=2.2f;
        pose.pushPose();
        try{
            pose.translate(cx-font.width(title)*scale/2,top+33,0);pose.scale(scale,scale,1);
            g.drawString(font,title,0,0,color(0xf2f1eb,textAlpha),false);
        }finally{pose.popPose();}
        String line=t<32?"Character identity verified":t<64?"Connection established":"Floor 1 / Town of Beginnings";
        AincradUi.center(g,font,line,left+12,top+65,panel-24,color(0xb0bdc6,textAlpha));
        int w=panel-40,bx=left+20;
        g.fill(bx,top+85,bx+w,top+88,color(0x0d1822,fade));
        g.fill(bx,top+85,bx+(int)(w*smooth(t/80)),top+88,color(0xefb45d,fade));
        for(int i=0;i<3;i++){
            String label=switch(i){case 0->"IDENTITY";case 1->"LINK";default->"FLOOR 01";};
            AincradUi.center(g,font,label,bx+i*w/3,top+100,w/3,color(t>=i*32?0xefb45d:0x7f919e,textAlpha));
        }
        AincradUi.center(g,font,"Click / Esc: skip  ·  Right click: "+(reduced?"full motion":"reduce motion"),
            8,height-18,width-16,color(0xb0bdc6,Math.max(.55f,fade)));
    }
    @Override public void onClose(){
        if(!finished){finished=true;if(minecraft.player!=null)AdventureGuide.start(minecraft);}
        minecraft.setScreen(null);
    }
}
