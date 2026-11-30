package dev.anjo7778.sao.client;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.simulation.CameraProfile;
import dev.anjo7778.sao.simulation.CameraProfile.Mode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Staged camera preferences. First-person, F5 and native lock-on remain available. */
public final class RpgCameraScreen extends Screen {
    private final Screen parent;
    private final boolean epic=CombatBackend.epicFightLoaded();
    private CameraProfile draft;
    private String status="Choose your framing. Apply when ready.";
    private int px,py,pw,ph,contentY,rowH,footerY;
    private boolean compact;
    public RpgCameraScreen(Screen parent){
        super(Component.literal("Aincrad | Camera"));this.parent=parent;RpgCameraPreferences.load();
        try{draft=epic?EpicCameraBridge.profile():RpgCameraPreferences.current();}
        catch(RuntimeException|LinkageError ex){draft=CameraProfile.DEFAULT;status="Camera settings are unavailable right now.";}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override protected void init(){
        compact=width<440||height<300;
        pw=Math.max(160,Math.min(width-16,464));ph=Math.min(height-16,compact?224:290);
        px=(width-pw)/2;py=(height-ph)/2;contentY=py+(compact?48:63);rowH=compact?34:46;footerY=py+ph-32;
        int x=px+12,w=pw-24,controlW=compact?w/2:Math.min(214,w/2),right=x+w-controlW;
        var mode=addRenderableWidget(AincradUi.tab(right,contentY,controlW,compact?23:28,Component.literal(draft.mode().label),b->{
            Mode[] modes=epic?Mode.values():new Mode[]{Mode.VANILLA,Mode.CENTER};
            int n=java.util.Arrays.asList(modes).indexOf(draft.mode());
            draft=draft.withMode(modes[(n+1)%modes.length]);rebuildWidgets();
        },true));
        mode.setTooltip(Tooltip.create(Component.literal("Cycle the view position. F5 still switches between first and third person.")));
        control(right,contentY+rowH,controlW,"Distance: "+draft.distance()+" blocks",
            draft.zoom()>6,draft.zoom()<10,()->draft=draft.withZoom(draft.zoom()-1),()->draft=draft.withZoom(draft.zoom()+1));
        if(epic)control(right,contentY+2*rowH,controlW,"Height: "+draft.elevation(),
            draft.elevation()>-1,draft.elevation()<2,()->draft=draft.withElevation(draft.elevation()-1),()->draft=draft.withElevation(draft.elevation()+1));
        int small=Math.min(80,(w-12)/3),gap=6;
        addRenderableWidget(AincradUi.button(x,footerY,small,22,Component.literal("Reset"),b->{draft=CameraProfile.DEFAULT;rebuildWidgets();}));
        addRenderableWidget(AincradUi.button(x+w-2*small-gap,footerY,small,22,Component.literal("Cancel"),b->onClose()));
        addRenderableWidget(AincradUi.primary(x+w-small,footerY,small,22,Component.literal("Apply"),b->apply()));
    }
    private void control(int x,int y,int w,String label,boolean canLess,boolean canMore,Runnable less,Runnable more){
        int h=compact?23:28,step=23;
        var minus=addRenderableWidget(AincradUi.button(x,y,step,h,Component.literal("-"),b->{less.run();rebuildWidgets();}));
        var plus=addRenderableWidget(AincradUi.button(x+w-step,y,step,h,Component.literal("+"),b->{more.run();rebuildWidgets();}));
        minus.active=canLess;plus.active=canMore;
        minus.setTooltip(Tooltip.create(Component.literal("Decrease "+label.toLowerCase(java.util.Locale.ROOT))));
        plus.setTooltip(Tooltip.create(Component.literal("Increase "+label.toLowerCase(java.util.Locale.ROOT))));
    }
    private void apply(){
        try{
            if(epic)EpicCameraBridge.apply(draft);else RpgCameraPreferences.save(draft);
            onClose();
        }catch(Exception|LinkageError ex){status="Could not apply camera settings.";com.mojang.logging.LogUtils.getLogger().warn("SAO camera settings rejected",ex);}
    }
    @Override public void tick(){if(minecraft.player==null||minecraft.level==null)onClose();}
    private void row(GuiGraphics g,int index,String heading,String hint,String value){
        int x=px+12,w=pw-24,y=contentY+index*rowH,h=compact?23:28;
        int controlW=compact?w/2:Math.min(214,w/2),right=x+w-controlW;
        AincradUi.text(g,font,heading,x,y+2,AincradUi.TEXT,right-x-8);
        if(!compact)AincradUi.text(g,font,hint,x,y+15,AincradUi.MUTED,right-x-8);
        if(value!=null){
            AincradUi.surface(g,right+26,y,controlW-52,h);
            AincradUi.center(g,font,value,right+26,y+(h-8)/2,controlW-52,AincradUi.TEXT);
        }
        if(index<2)AincradUi.rule(g,x,y+rowH-5,w);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        AincradUi.backdrop(g,width,height);AincradUi.panel(g,px,py,pw,ph);
        AincradUi.kicker(g,font,"SYSTEM / PRESENTATION",px+12,py+9,pw-24);
        AincradUi.title(g,font,"Camera & perspective",px+12,py+23,pw-24);
        if(!compact)AincradUi.text(g,font,"Comfortable framing for exploration and combat.",px+12,py+44,AincradUi.MUTED,pw-24);
        row(g,0,"Perspective","View position",null);
        row(g,1,"Distance","Third-person framing",draft.distance()+" blocks");
        if(epic)row(g,2,"Elevation","Vertical camera offset",Integer.toString(draft.elevation()));
        else{
            int y=contentY+2*rowH;
            AincradUi.text(g,font,"F5 changes perspective",px+12,y+3,AincradUi.MUTED,pw-24);
        }
        AincradUi.text(g,font,status,px+12,footerY-14,AincradUi.MUTED,pw-24);
        super.render(g,mx,my,partial);
        if(mx>=px+12&&mx<px+pw-12&&my>=footerY-14&&my<footerY-4&&font.width(status)>pw-24)
            g.renderTooltip(font,Component.literal(status),mx,my);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
