package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.HudLayout.Size;
import static dev.anjo7778.sao.simulation.HudLayout.*;

public final class HudLayoutChecks {
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        require(Size.parse(null)==Size.COMPACT&&Size.parse("invalid")==Size.COMPACT,"Safe compact default");
        for(var size:Size.values())require(Size.parse(size.name())==size,"Persisted size round trip");
        for(int screen:new int[]{240,320,426,480,640,854,1280,1920,3840}){
            int compact=width(screen,Size.COMPACT),standard=width(screen,Size.STANDARD),classic=width(screen,Size.CLASSIC);
            require(compact<standard&&standard<classic,"Ordered dimensions at "+screen);
            require(compact<=Math.ceil(classic*.68),"At least 32 percent narrower at "+screen);
            for(var size:Size.values()){
                int w=width(screen,size),target=targetWidth(screen,size);
                require(w<=size.cap&&w<=screen-18,"Responsive gauge bounds");
                require(w+target+28<=screen,"Player and target HUD remain separated");
                require(statusWidth(w,size)<=w&&statusWidth(w,size)<=size.statusCap,"Status width bounded");
            }
        }
        require(width(480,Size.COMPACT)==163&&height(163,Size.COMPACT)==25,"Compact geometry at representative viewport");
        require(height(width(480,Size.CLASSIC),Size.CLASSIC)==42,"Original classic height");
        for(int w=30;w<=208;w++)for(int rows=5;rows<=20;rows++){
            int last=w+1;
            for(int row=0;row<rows;row++){
                int right=barRight(w,row,rows);
                require(right>0&&right<=w,"Fill within frame");
                require(right<=last,"Stepped silhouette does not expand downward");
                last=right;
            }
        }
        System.out.println("PASS: compact and classic gauge sizes, responsive target separation, stepped fill and preference defaults");
    }
}
