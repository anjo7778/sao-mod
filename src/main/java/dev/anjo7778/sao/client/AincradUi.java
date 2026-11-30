package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Shared presentation primitives. No gameplay state, packets or item copies. */
final class AincradUi {
    static final int TEXT=0xfff2f1eb, MUTED=0xffb0bdc6, FAINT=0xff7f919e;
    static final int ACCENT=0xffefb45d, ACCENT_HOVER=0xffffcf83, SUCCESS=0xff89d4ae, DANGER=0xfff18c87;
    static final int PANEL=0xf21a2530, SURFACE=0xf021303c, RAISED=0xff2c3d4b, LINE=0xff435461, INK=0xff19212a;
    private AincradUi() {}
    private static net.minecraft.world.entity.LivingEntity portraitActor;
    static boolean inPortrait(net.minecraft.world.entity.LivingEntity actor){return portraitActor==actor;}


    /** Stable UI portrait with enough headroom for the existing appearance rig.
     * Render rotations and the name-label context are restored in the same frame. */
    static void portrait(GuiGraphics g,net.minecraft.world.entity.LivingEntity actor,int x,int y,int w,int h){
        if(w<8||h<12)return;
        var previous=portraitActor;
        float body=actor.yBodyRot,oldBody=actor.yBodyRotO,head=actor.yHeadRot,oldHead=actor.yHeadRotO;
        float yaw=actor.getYRot(),oldYaw=actor.yRotO,pitch=actor.getXRot(),oldPitch=actor.xRotO;
        portraitActor=actor;g.enableScissor(x,y,x+w,y+h);
        try{
            actor.yBodyRot=actor.yBodyRotO=actor.yHeadRot=actor.yHeadRotO=actor.yRotO=180;
            actor.setYRot(180);actor.xRotO=0;actor.setXRot(0);
            float scale=Math.max(6,Math.min(w*.60f,h*.39f));
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g,x+w/2f,y+h*.54f,scale,
                new org.joml.Vector3f(0,actor.getBbHeight()*.54f,0),
                new org.joml.Quaternionf().rotateZ((float)Math.PI),null,actor);
        }finally{
            actor.yBodyRot=body;actor.yBodyRotO=oldBody;actor.yHeadRot=head;actor.yHeadRotO=oldHead;
            actor.setYRot(yaw);actor.yRotO=oldYaw;actor.setXRot(pitch);actor.xRotO=oldPitch;
            portraitActor=previous;g.disableScissor();
        }
    }

    static void backdrop(GuiGraphics g,int w,int h){
        g.fillGradient(0,0,w,h,0x96090f16,0xc0101b26);
    }
    static void panel(GuiGraphics g,int x,int y,int w,int h){
        if(w<3||h<3)return;
        g.fill(x+3,y+5,x+w+3,y+h+5,0x50000000);
        g.fillGradient(x,y,x+w,y+h,PANEL,0xf215202a);
        outline(g,x,y,w,h,LINE);
        g.fill(x+1,y+1,x+w-1,y+2,0x306d8493);
        int n=Math.min(24,w-4);g.fill(x+2,y,x+2+n,y+1,ACCENT);
    }
    static void surface(GuiGraphics g,int x,int y,int w,int h){
        if(w<2||h<2)return;
        g.fill(x,y,x+w,y+h,SURFACE);
        outline(g,x,y,w,h,0xff344653);
    }
    static void outline(GuiGraphics g,int x,int y,int w,int h,int color){
        if(w<1||h<1)return;
        g.fill(x,y,x+w,y+1,color);g.fill(x,y+h-1,x+w,y+h,color);
        g.fill(x,y,x+1,y+h,color);g.fill(x+w-1,y,x+w,y+h,color);
    }
    static void rule(GuiGraphics g,int x,int y,int w){if(w>0)g.fill(x,y,x+w,y+1,LINE);}
    static String fit(Font font,String value,int max){
        if(max<1)return "";
        if(font.width(value)<=max)return value;
        int room=max-font.width("...");
        return room>0?font.plainSubstrByWidth(value,room)+"...":"";
    }
    static void text(GuiGraphics g,Font font,String value,int x,int y,int color,int max){
        if(max>0)g.drawString(font,fit(font,value,max),x,y,color,false);
    }
    static void right(GuiGraphics g,Font font,String value,int right,int y,int color,int max){
        String fitted=fit(font,value,max);g.drawString(font,fitted,right-font.width(fitted),y,color,false);
    }
    static void center(GuiGraphics g,Font font,String value,int x,int y,int w,int color){
        String fitted=fit(font,value,w);g.drawString(font,fitted,x+(w-font.width(fitted))/2,y,color,false);
    }
    static int wrap(GuiGraphics g,Font font,String value,int x,int y,int w,int color,int maxLines){
        if(w<1||maxLines<1)return y;
        int count=0;
        for(var line:font.split(Component.literal(value),w)){
            if(count++>=maxLines)break;
            g.drawString(font,line,x,y,color,false);y+=font.lineHeight+3;
        }
        return y;
    }
    static void title(GuiGraphics g,Font font,String value,int x,int y,int max){
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(1.25f,1.25f,1);
        text(g,font,value,0,0,TEXT,(int)(max/1.25f));g.pose().popPose();
    }
    static void kicker(GuiGraphics g,Font font,String value,int x,int y,int max){
        text(g,font,value.toUpperCase(Locale.ROOT),x,y,MUTED,max);
    }
    static void icon(GuiGraphics g,int tile,int x,int y,int size,int color){
        if(size<1)return;
        g.setColor(((color>>>16)&255)/255f,((color>>>8)&255)/255f,(color&255)/255f,((color>>>24)&255)/255f);
        g.blit(AincradMenu.ATLAS,x,y,size,size,(tile%4)*64f,(tile/4)*64f,64,64,256,256);
        g.setColor(1,1,1,1);
    }
    static void meter(GuiGraphics g,int x,int y,int w,int h,double ratio,int color){
        if(w<1||h<1)return;
        g.fill(x,y,x+w,y+h,0xff101a23);
        int filled=(int)Math.round(w*Math.max(0,Math.min(1,Double.isFinite(ratio)?ratio:0)));
        if(filled>0){g.fill(x,y,x+filled,y+h,color);if(h>2)g.fill(x,y,x+filled,y+1,0x70ffffff);}
    }
    static int chip(GuiGraphics g,Font font,String value,int x,int y,int color){
        int w=font.width(value)+12;g.fill(x,y,x+w,y+15,RAISED);
        g.fill(x,y,x+2,y+15,color);text(g,font,value,x+7,y+4,color,w-10);return w;
    }
    static void field(GuiGraphics g,int x,int y,int w,int h,boolean focused,boolean active){
        if(w<2||h<2)return;
        g.fill(x,y,x+w,y+h,active?0xff101b25:0xff1c2832);
        outline(g,x,y,w,h,focused?ACCENT:LINE);
        if(focused)g.fill(x+1,y+h-2,x+w-1,y+h-1,ACCENT);
    }
    static UiButton button(int x,int y,int w,int h,Component label,Button.OnPress action){
        return new UiButton(x,y,w,h,label,action,false,false);
    }
    static UiButton primary(int x,int y,int w,int h,Component label,Button.OnPress action){
        return new UiButton(x,y,w,h,label,action,true,false);
    }
    static UiButton tab(int x,int y,int w,int h,Component label,Button.OnPress action,boolean selected){
        return new UiButton(x,y,w,h,label,action,false,selected);
    }
    static void buttonFace(GuiGraphics g,Font font,Component label,int x,int y,int w,int h,
                           boolean active,boolean hover,boolean selected,boolean primary){
        if(w<2||h<2)return;
        int fill=!active?0xff202c36:primary?(hover?ACCENT_HOVER:ACCENT):selected?0xff493f31:hover?0xff344b5b:RAISED;
        int edge=!active?0xff33424e:hover||selected?ACCENT:primary?ACCENT:LINE;
        g.fill(x,y,x+w,y+h,fill);outline(g,x,y,w,h,edge);
        if(selected&&!primary)g.fill(x,y,x+3,y+h,ACCENT);
        int ink=!active?FAINT:primary?INK:selected?ACCENT_HOVER:TEXT;
        center(g,font,label.getString(),x+5,y+(h-font.lineHeight)/2,w-10,ink);
        if(hover&&active)g.fill(x+2,y+h-2,x+w-2,y+h-1,primary?0xff9f722d:ACCENT);
    }
    static final class UiButton extends Button {
        private final boolean primary;
        private boolean selected;
        private UiButton(int x,int y,int w,int h,Component label,OnPress action,boolean primary,boolean selected){
            super(x,y,w,h,label,action,DEFAULT_NARRATION);this.primary=primary;this.selected=selected;
        }
        void setSelected(boolean value){selected=value;}
        @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float partial){
            buttonFace(g,Minecraft.getInstance().font,getMessage(),getX(),getY(),getWidth(),getHeight(),
                active,isHoveredOrFocused(),selected,primary);
        }
    }
}
