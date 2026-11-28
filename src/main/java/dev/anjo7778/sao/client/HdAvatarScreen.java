package dev.anjo7778.sao.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import java.nio.file.Path;
import java.util.List;

/** First local appearance slice, not the final race/character creation workflow. */
public final class HdAvatarScreen extends Screen {
    private PlayerSkin.Model chosen=HdAvatarSkins.model();
    private String status="Drop a correctly UV-mapped PNG here.";
    private final Screen parent;
    public HdAvatarScreen(Screen parent){super(Component.literal("Aincrad | Avatar"));this.parent=parent;}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        int x=width/2-104,y=height-68;
        addRenderableWidget(Button.builder(label(),b->{
            chosen=chosen==PlayerSkin.Model.WIDE?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE;
            try{HdAvatarSkins.changeModel(minecraft,chosen);b.setMessage(label());}
            catch(Exception e){chosen=HdAvatarSkins.model();b.setMessage(label());status="Could not save model selection.";}
        }).bounds(x,y,208,20).build());
        addRenderableWidget(Button.builder(Component.literal("Use account skin"),b->{
            try{HdAvatarSkins.reset(minecraft);chosen=PlayerSkin.Model.WIDE;status="Normal account skin restored.";rebuildWidgets();}
            catch(Exception e){status="Could not reset saved avatar.";}
        }).bounds(x,y+24,100,20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"),b->onClose()).bounds(x+108,y+24,100,20).build());
    }
    private Component label(){return Component.literal("Arm model: "+(chosen==PlayerSkin.Model.WIDE?"Classic":"Slim"));}
    @Override public void onFilesDrop(List<Path> files){
        if(files.size()!=1){status="Drop one PNG at a time.";return;}
        try{HdAvatarSkins.importSkin(minecraft,files.getFirst(),chosen);status="Imported "+HdAvatarSkins.size()+" x "+HdAvatarSkins.size()+" without resampling.";}
        catch(Exception e){status="Import rejected: "+(e.getMessage()==null?"invalid PNG":e.getMessage());}
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0xe9151921);
        g.drawCenteredString(font,title,width/2,12,0xffe8eaf0);
        g.drawCenteredString(font,"64 / 128 / 256 / 512 / 1024 PNG | Local to this world",width/2,27,0xffaeb6c2);
        int bottom=height-88,top=40;
        if(minecraft!=null&&minecraft.player!=null&&bottom>top+16){
            int scale=Math.max(12,Math.min(52,(bottom-top)/2));
            InventoryScreen.renderEntityInInventoryFollowsMouse(g,width/2-70,top,width/2+70,bottom,scale,0,mx,my,minecraft.player);
        }
        String resolution=HdAvatarSkins.size()==0?"Normal skin":HdAvatarSkins.size()+" x "+HdAvatarSkins.size()+" active";
        g.drawCenteredString(font,resolution,width/2,height-86,0xff81d2b4);
        g.drawCenteredString(font,font.plainSubstrByWidth(status,Math.max(1,width-12)),width/2,height-78,0xffe8eaf0);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
