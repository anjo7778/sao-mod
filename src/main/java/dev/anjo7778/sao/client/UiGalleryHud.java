package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import java.nio.file.Path;
import java.util.ArrayList;
import javax.imageio.ImageIO;

/** Development gallery assertions over the production layout and live state.
 * Excluded from release artifacts alongside the gallery probe.
 */
final class UiGalleryHud {
    private UiGalleryHud(){}
    static void verify(Minecraft c,boolean requireTarget,boolean requireGuide){
        int w=c.getWindow().getGuiScaledWidth(),h=c.getWindow().getGuiScaledHeight();
        if(c.options.hideGui){
            require(!AincradHud.active(),"Hidden GUI still enables the HUD");
            require(AincradHud.targetBounds(w)==null,"Hidden GUI still enables a target card");
            require(AdventureGuide.bounds(w,h)==null,"Hidden GUI still enables the guide");
            return;
        }
        require(c.screen==null,"HUD verification requires an unobstructed game view");
        require(AincradHud.active(),"Real survival HUD is not eligible");
        inside("health",AincradHud.healthBounds(w),w,h);
        var cards=new ArrayList<Card>();
        cards.add(new Card("vitals",AincradHud.vitalsBounds(w)));
        cards.add(new Card("hotbar",AincradHud.hotbarBounds(w,h)));
        var target=AincradHud.targetBounds(w);
        var guide=AdventureGuide.bounds(w,h);
        var aimingArea=new AincradHud.HudBounds(w/2-6,h/2-6,12,12);
        if(requireTarget)require(target!=null,"The requested real crosshair target card is absent");
        if(requireGuide)require(guide!=null,"The requested persisted guide is absent");
        if(target!=null){
            require(target.width()>=Math.min(112,w-18),"Target text has no practical readable width");
            require(!target.overlaps(aimingArea),"The real target card covers the aiming area");
            cards.add(new Card("target",target));
        }
        if(guide!=null){
            require(!guide.overlaps(aimingArea),"The real guide covers the aiming area");
            cards.add(new Card("guide",guide));
        }
        for(int i=0;i<cards.size();i++){
            Card card=cards.get(i);inside(card.name,card.bounds,w,h);
            for(int j=i+1;j<cards.size();j++){
                Card other=cards.get(j);
                require(!card.bounds.overlaps(other.bounds),card.name+" overlaps "+other.name);
            }
        }
    }
    static void verifyPixels(Minecraft c,Path png){
        require(c.player!=null&&AincradHud.active(),"Health pixels need a live eligible HUD");
        try{
            var image=ImageIO.read(png.toFile());require(image!=null,"Could not read HUD capture");
            var b=AincradHud.healthBounds(c.getWindow().getGuiScaledWidth());
            double sx=image.getWidth()/(double)c.getWindow().getGuiScaledWidth();
            double sy=image.getHeight()/(double)c.getWindow().getGuiScaledHeight();
            int color=AincradHud.healthColor(AincradHud.ratio(c.player.getHealth(),c.player.getMaxHealth()));
            int left=Math.max(0,(int)Math.ceil((b.x()+7)*sx));
            int right=Math.min(image.getWidth(),(int)Math.floor((b.right()-7)*sx));
            int top=Math.max(0,(int)Math.ceil((b.bottom()-8)*sy));
            int bottom=Math.min(image.getHeight(),(int)Math.floor((b.bottom()-5)*sy));
            int matches=0;
            for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
                int pixel=image.getRGB(x,y);
                if(Math.abs((pixel>>>16&255)-(color>>>16&255))<=12
                    &&Math.abs((pixel>>>8&255)-(color>>>8&255))<=12
                    &&Math.abs((pixel&255)-(color&255))<=12)matches++;
            }
            require(matches>=10,"Actual live health fill was not rendered (matching pixels: "+matches+")");
        }catch(java.io.IOException ex){throw new IllegalStateException("UI gallery HUD: could not read "+png,ex);}
    }
    private static void inside(String name,AincradHud.HudBounds b,int w,int h){
        require(b!=null&&b.width()>0&&b.height()>0&&b.x()>=0&&b.y()>=0&&b.right()<=w&&b.bottom()<=h,
            name+" escapes "+w+"x"+h+": "+b);
    }
    private static void require(boolean condition,String message){
        if(!condition)throw new IllegalStateException("UI gallery HUD: "+message);
    }
    private record Card(String name,AincradHud.HudBounds bounds){}
}
