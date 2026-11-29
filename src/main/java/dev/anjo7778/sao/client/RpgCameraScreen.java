package dev.anjo7778.sao.client;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.simulation.CameraProfile;
import dev.anjo7778.sao.simulation.CameraProfile.Mode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Staged camera preferences. First-person, F5 and Epic Fight's actual lock-on remain available. */
public final class RpgCameraScreen extends Screen {
    private final Screen parent;
    private final boolean epic=CombatBackend.epicFightLoaded();
    private CameraProfile draft;
    private String status="Changes apply only when confirmed.";
    public RpgCameraScreen(Screen parent){
        super(Component.literal("Aincrad | Camera"));this.parent=parent;RpgCameraPreferences.load();
        try{draft=epic?EpicCameraBridge.profile():RpgCameraPreferences.current();}
        catch(RuntimeException|LinkageError ex){draft=CameraProfile.DEFAULT;status="Camera backend unavailable.";}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override protected void init(){
        int w=Math.max(80,Math.min(width-16,288)),x=(width-w)/2,y=Math.max(4,(height-150)/2);
        addRenderableWidget(Button.builder(Component.literal(draft.mode().label),b->{
            Mode[] modes=epic?Mode.values():new Mode[]{Mode.VANILLA,Mode.CENTER};
            int n=java.util.Arrays.asList(modes).indexOf(draft.mode());
            draft=draft.withMode(modes[(n+1)%modes.length]);rebuildWidgets();
        }).bounds(x,y+34,w,18).build());
        control(x,y+56,w,"Distance: "+draft.distance()+" blocks",()->draft=draft.withZoom(draft.zoom()-1),()->draft=draft.withZoom(draft.zoom()+1));
        if(epic)control(x,y+78,w,"Height: "+draft.elevation(),()->draft=draft.withElevation(draft.elevation()-1),()->draft=draft.withElevation(draft.elevation()+1));
        int bw=w/3;
        addRenderableWidget(Button.builder(Component.literal("Reset"),b->{draft=CameraProfile.DEFAULT;rebuildWidgets();}).bounds(x,y+118,bw-2,18).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"),b->onClose()).bounds(x+bw,y+118,bw-2,18).build());
        addRenderableWidget(Button.builder(Component.literal("Apply"),b->apply()).bounds(x+2*bw,y+118,w-2*bw,18).build());
    }
    private void control(int x,int y,int w,String label,Runnable less,Runnable more){
        addRenderableWidget(Button.builder(Component.literal("-"),b->{less.run();rebuildWidgets();}).bounds(x,y,22,18).build());
        var center=addRenderableWidget(Button.builder(Component.literal(label),b->{}).bounds(x+24,y,w-48,18).build());center.active=false;
        addRenderableWidget(Button.builder(Component.literal("+"),b->{more.run();rebuildWidgets();}).bounds(x+w-22,y,22,18).build());
    }
    private void apply(){
        try{
            if(epic)EpicCameraBridge.apply(draft);else RpgCameraPreferences.save(draft);
            onClose();
        }catch(Exception|LinkageError ex){status="Could not apply camera settings.";com.mojang.logging.LogUtils.getLogger().warn("SAO camera settings rejected",ex);}
    }
    @Override public void tick(){if(minecraft.player==null||minecraft.level==null)onClose();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        int w=Math.max(80,Math.min(width-16,288)),x=(width-w)/2,y=Math.max(4,(height-150)/2);
        g.fill(0,0,width,height,0x90202930);g.fill(x-4,y-3,x+w+4,y+146,0xffedf3f5);
        g.drawString(font,"AINCRAD / CAMERA",x,y+3,0xff34454d,false);
        g.drawString(font,AincradType.fit(font,epic?"Epic Fight camera · global client settings":"Native centered camera · local client settings",w),x,y+15,0xff64747b,false);
        g.drawString(font,AincradType.fit(font,status,w),x,y+101,0xff64747b,false);
        g.drawString(font,AincradType.fit(font,"F5 changes view · original aim and reach retained",w),x,y+141,0xff64747b,false);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
