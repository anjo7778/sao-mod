package dev.anjo7778.sao.client;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CharacterProgress.Attribute;
import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.NpcMenuReview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Responsive owner menu. Only its visual language is shared with bounded NPC projections. */
public final class AincradMenu extends Screen {
    // Legacy dimensions remain source compatible with retired probes; owner layout never scales to these.
    static final int W=368,H=194,SUMMON=12;
    static final int NPC_W=210,NPC_H=112;
    static final ResourceLocation ATLAS=ResourceLocation.fromNamespaceAndPath("sao","textures/gui/aincrad_icons.png");
    private enum Page {
        CHARACTER("Character","Your progression and attributes",3),
        EQUIPMENT("Equipment","Your equipped items",8),
        TREE("Tech tree","Develop your weapon mastery",9),
        PROFESSIONS("Professions","Your craft and exploration progress",10),
        SOCIAL("Social","Connections in Aincrad",4),
        WORLD("World","Explore beyond the city",13),
        CONTROLS("Controls","Make the interface your own",7),
        CAMERA("Camera","Choose your view of the world",-1),
        GUIDE("Guide","Find your next step",11);
        final String title,subtitle;final int icon;
        Page(String title,String subtitle,int icon){this.title=title;this.subtitle=subtitle;this.icon=icon;}
    }
    private static final EquipmentSlot[] EQUIPMENT={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,
        EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] EQUIPMENT_LABELS={"Main hand","Off hand","Head","Chest","Legs","Feet"};
    private static final String[] SETTING_LABELS={"Open menu","Gesture sensitivity","Combat lock","NPC menus","Aincrad HUD","HUD size"};
    private static final String[] SETTING_HINTS={
        "Choose how to open the menu. Epic Fight uses the menu key to preserve its combat controls.",
        "How much mouse movement is needed for a menu gesture. Applies when gesture opening is enabled.",
        "Prevent the menu gesture from opening during combat.",
        "Show nearby characters briefly reviewing their equipment and plans.",
        "Use the Aincrad health gauge and hotbar, or the vanilla HUD.",
        "Cycle between Compact, Standard and Classic health gauges."};
    private static final List<Mastery> PROFESSIONS=Arrays.stream(Mastery.values())
        .filter(m->m.ordinal()>=Mastery.BLACKSMITHING.ordinal()).toList();
    private final Map<String,Button> actions=new LinkedHashMap<>();
    private final Map<Page,NavigationButton> navigation=new EnumMap<>(Page.class);
    private final Map<Attribute,Button> allocations=new EnumMap<>(Attribute.class);
    private final List<BodyControl> bodyControls=new ArrayList<>();
    private Page page=Page.CHARACTER;
    private MenuLayout layout;
    private CharacterLayout characterLayout;
    private int age,closing=-1,scroll,contentExtent,bodyX,bodyY,bodyW,bodyH;
    private Attribute pendingAttribute;
    private long pendingValue,pendingPoints;
    private int pendingAge,feedbackUntil;
    private String feedback="";

    /** Actual screen bounds, also used by accessibility and runtime capture tools. */
    record MenuLayout(int x,int y,int width,int height,int navX,int navY,int navWidth,
                      int navRowHeight,int navGap,int contentX,int contentY,int contentWidth,
                      int contentHeight,int footerY,boolean compact){}
    private record BodyControl(Button button,int offset){}
    /** The drawing, real allocation controls and scroll extent use these same measurements. */
    private record CharacterLayout(boolean dense,int columns,int cellWidth,int gap,int summaryHeight,
                                   int headingOffset,int rowsOffset,int rowHeight,int rowStep,
                                   int valueWidth,int extent){}

    interface Painter {
        void rect(int x,int y,int w,int h,int color);
        void tile(int tile,int x,int y,int size,int tint);
        void text(String value,int x,int y,int color,int maxWidth);
        int width(String value);
    }

    public AincradMenu(){super(Component.literal("Aincrad menu"));MenuPreferences.load();}
    public int age(){return age;}
    public float gesture(float partial){return Math.min(1f,(age+partial)/SUMMON);}
    public boolean summoning(){return age<SUMMON;}
    public boolean closing(){return closing>=0;}
    public float reveal(){return closing()?Math.max(.12f,1-closing/6f):Math.min(1,Math.max(.12f,(age-SUMMON+1)/6f));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mouseX,int mouseY,float partial){}

    // Semantic accessors refer to the exact controls used by players, never duplicate hit targets.
    Button navigationButton(String name){
        String key=name.toLowerCase(Locale.ROOT);
        if(key.equals("items"))key="equipment";
        if(key.equals("mastery")||key.equals("weapon mastery"))key="tech tree";
        for(var entry:navigation.entrySet())if(entry.getKey().title.equalsIgnoreCase(key))return entry.getValue();
        return null;
    }
    Button actionButton(String id){return actions.get(id);}
    Button attributeButton(Attribute attribute){return allocations.get(attribute);}
    String pageName(){return page.title;}
    MenuLayout layout(){return layout;}
    int scrollOffset(){return scroll;}
    int scrollMaximum(){return Math.max(0,contentExtent-bodyH);}

    @Override protected void init(){
        int margin=width<560||height<300?6:12;
        int w=Math.min(820,width-margin*2),h=Math.min(470,height-margin*2);
        int x=(width-w)/2,y=(height-h)/2;
        boolean compact=width<560;
        int header=height<300?40:48,footer=22,navWidth=compact?34:132;
        int contentHeight=h-header-footer-8;
        int navGap=height<300?2:4;
        int navRow=Math.min(28,(contentHeight-navGap*(Page.values().length-1))/Page.values().length);
        layout=new MenuLayout(x,y,w,h,x+10,y+header,navWidth,Math.max(16,navRow),navGap,
            x+navWidth+22,y+header,w-navWidth-34,contentHeight,y+h-footer,compact);
        navigation.clear();
        rebuildControls();
        if(minecraft!=null&&minecraft.player!=null)ProfileNetwork.request();
    }

    private void rebuildControls(){
        clearWidgets();actions.clear();allocations.clear();bodyControls.clear();
        var l=layout;
        for(var value:Page.values()){
            int y=l.navY()+value.ordinal()*(l.navRowHeight()+l.navGap());
            // Reuse navigation widgets across page changes so the activating widget retains focus.
            var button=navigation.get(value);
            if(button==null)button=new NavigationButton(l.navX(),y,l.navWidth(),l.navRowHeight(),value,l.compact());
            button.setTooltip(Tooltip.create(Component.literal(value.title+" — "+value.subtitle)));
            navigation.put(value,addRenderableWidget(button));
        }
        fixed("close",l.x()+l.width()-58,l.y()+11,46,22,"Done",false,b->onClose(),"Return to the world (M or Esc).");
        boolean denseCharacter=page==Page.CHARACTER&&height<300;
        int contentHeader=denseCharacter?36:44;
        bodyX=l.contentX()+12;bodyY=l.contentY()+contentHeader;bodyW=l.contentWidth()-36;
        boolean footer=page==Page.EQUIPMENT||page==Page.TREE||page==Page.CAMERA||page==Page.GUIDE;
        bodyH=l.contentHeight()-contentHeader-12-(footer?32:0);
        bodyH=Math.max(20,bodyH);
        int bottom=l.contentY()+l.contentHeight()-34;
        switch(page){
            case CHARACTER->{
                fixed("appearance",l.contentX()+l.contentWidth()-88,l.contentY()+9,76,22,"Appearance",false,
                    b->{if(minecraft!=null)minecraft.setScreen(new HdAvatarScreen(this));},"Customize your character (F8).");
                characterLayout=measureCharacter();
                var c=characterLayout;
                for(var a:Attribute.values()){
                    int col=a.ordinal()%c.columns(),row=a.ordinal()/c.columns();
                    var button=body("attribute_"+a.name().toLowerCase(Locale.ROOT),bodyX+col*(c.cellWidth()+c.gap())+c.cellWidth()-28,
                        c.rowsOffset()+row*c.rowStep()+(c.rowHeight()-22)/2,24,22,"+",false,b->allocate(a),
                        "Allocate 1 point to "+label(a.name())+". Allocation is permanent.");
                    allocations.put(a,button);
                }
                contentExtent=c.extent();
            }
            case EQUIPMENT->{
                contentExtent=((EQUIPMENT.length+equipmentColumns()-1)/equipmentColumns())*42+24;
                fixed("inventory",bodyX,bottom,bodyW,24,"Manage inventory",true,b->openInventory(),
                    "Open your real inventory, armor, crafting and offhand slots.");
            }
            case TREE->{
                contentExtent=156;
                fixed("mastery",bodyX,bottom,bodyW,24,"Open sword tech tree",true,
                    b->{if(minecraft!=null)minecraft.setScreen(new WeaponMasteryScreen(this));},"View prerequisites and spend your earned mastery points (B).");
            }
            case PROFESSIONS->contentExtent=PROFESSIONS.size()*36+4;
            case SOCIAL->contentExtent=4*78;
            case WORLD->contentExtent=3*78;
            case CONTROLS->{
                int columns=bodyW>=370?2:1,cell=(bodyW-(columns-1)*12)/columns;
                for(int i=0;i<SETTING_LABELS.length;i++){
                    final int setting=i;
                    body("setting_"+i,bodyX+(i%columns)*(cell+12),(i/columns)*53+19,cell,25,
                        settingValue(i),false,b->{
                            if(setting==0&&CombatBackend.epicFightLoaded())return;
                            MenuPreferences.cycle(setting);syncControls();
                        },SETTING_HINTS[i]);
                }
                contentExtent=((SETTING_LABELS.length+columns-1)/columns)*53;
            }
            case CAMERA->{
                contentExtent=128;
                fixed("camera",bodyX,bottom,bodyW,24,"Configure camera",true,
                    b->{if(minecraft!=null)minecraft.setScreen(new RpgCameraScreen(this));},"Adjust the camera and preview your settings before applying them.");
            }
            case GUIDE->{
                contentExtent=128;
                int half=(bodyW-8)/2;
                fixed("guide_replay",bodyX,bottom,half,24,"Start guide",true,
                    b->{AdventureGuide.replay(minecraft);onClose();},"Start or replay the optional beginner guide.");
                fixed("guide_dismiss",bodyX+half+8,bottom,bodyW-half-8,24,"Dismiss",false,
                    b->{AdventureGuide.dismiss(minecraft);onClose();},"Hide the guide. You can replay it from this page.");
            }
        }
        fixed("scroll_up",l.contentX()+l.contentWidth()-22,bodyY,18,17,"^",false,
            b->scrollBy(-Math.max(29,bodyH-24)),"Scroll up (Page Up).");
        fixed("scroll_down",l.contentX()+l.contentWidth()-22,bodyY+bodyH-17,18,17,"v",false,
            b->scrollBy(Math.max(29,bodyH-24)),"Scroll down (Page Down).");
        scroll=Math.max(0,Math.min(scroll,scrollMaximum()));
        syncControls();
    }

    private Button fixed(String id,int x,int y,int w,int h,String text,boolean primary,Button.OnPress action,String tooltip){
        var button=primary?AincradUi.primary(x,y,w,h,Component.literal(text),action):AincradUi.button(x,y,w,h,Component.literal(text),action);
        button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        actions.put(id,addRenderableWidget(button));return button;
    }
    private Button body(String id,int x,int offset,int w,int h,String text,boolean primary,Button.OnPress action,String tooltip){
        var button=fixed(id,x,bodyY+offset-scroll,w,h,text,primary,action,tooltip);
        bodyControls.add(new BodyControl(button,offset));return button;
    }
    private ProfileNetwork.Snapshot profile(){
        var s=ProfileNetwork.clientSnapshot();
        return s!=null&&s.available()&&minecraft!=null&&minecraft.player!=null&&s.owner().equals(minecraft.player.getUUID())?s:null;
    }
    private CharacterLayout measureCharacter(){
        boolean dense=height<300;
        var s=profile();int labelWidth=0,valueWidth=font.width("999");
        for(var attribute:Attribute.values()){
            labelWidth=Math.max(labelWidth,font.width(label(attribute.name())));
            if(s!=null)valueWidth=Math.max(valueWidth,font.width(Long.toString(s.attribute(attribute))));
        }
        // Reserve the full longest label, current values, a 24px native button and explicit gaps.
        int gap=dense?8:10,minimumCell=labelWidth+valueWidth+51;
        int columns=(bodyW-gap)/2>=minimumCell?2:1,cell=(bodyW-(columns-1)*gap)/columns;
        int summary=dense?31:55,heading=dense?-1:63,rowsOffset=dense?36:76;
        int rowHeight=dense?24:25,rowStep=dense?25:29;
        int rows=(Attribute.values().length+columns-1)/columns;
        int extent=rowsOffset+(rows-1)*rowStep+rowHeight+31;
        return new CharacterLayout(dense,columns,cell,gap,summary,heading,rowsOffset,rowHeight,rowStep,valueWidth,extent);
    }
    private void updateCharacterLayout(){
        if(page!=Page.CHARACTER||characterLayout==null)return;
        var next=measureCharacter();
        if(next.equals(characterLayout))return;
        characterLayout=next;contentExtent=next.extent();bodyControls.clear();
        // Keep the same widget instances and keyboard focus if a newly received value needs more room.
        allocations.forEach((attribute,button)->{
            int column=attribute.ordinal()%next.columns(),row=attribute.ordinal()/next.columns();
            button.setX(bodyX+column*(next.cellWidth()+next.gap())+next.cellWidth()-28);
            bodyControls.add(new BodyControl(button,next.rowsOffset()+row*next.rowStep()+(next.rowHeight()-22)/2));
        });
        scroll=Math.max(0,Math.min(scroll,scrollMaximum()));
    }
    private void syncControls(){
        updateCharacterLayout();
        var s=profile();
        allocations.forEach((attribute,button)->button.active=s!=null&&s.unspent()>0&&pendingAttribute==null&&!s.swordTest());
        for(var control:bodyControls){
            var button=control.button();button.setY(bodyY+control.offset()-scroll);
            button.visible=(page!=Page.CHARACTER||s!=null)&&button.getY()>=bodyY&&button.getY()+button.getHeight()<=bodyY+bodyH;
        }
        for(var id:List.of("inventory","mastery"))if(actions.containsKey(id))actions.get(id).active=s!=null;
        if(actions.containsKey("appearance"))actions.get("appearance").active=HdAvatarSkins.allowed(minecraft);
        for(int i=0;i<SETTING_LABELS.length;i++)if(actions.containsKey("setting_"+i)){
            var button=actions.get("setting_"+i);button.setMessage(Component.literal(settingValue(i)));
            button.active=i!=0||!CombatBackend.epicFightLoaded();
        }
        var up=actions.get("scroll_up");var down=actions.get("scroll_down");
        if(up!=null&&down!=null){up.visible=down.visible=scrollMaximum()>0;up.active=scroll>0;down.active=scroll<scrollMaximum();}
    }
    private void select(Page value){
        if(page==value)return;
        page=value;scroll=0;rebuildControls();setFocused(navigation.get(page));
        AincradSounds.play(AincradSounds.Cue.SELECT);
    }
    private void scrollBy(int delta){
        int next=Math.max(0,Math.min(scrollMaximum(),scroll+delta));
        if(next==scroll)return;
        scroll=next;syncControls();
        if(getFocused() instanceof Button focused&&!focused.visible)setFocused(navigation.get(page));
    }
    private void allocate(Attribute attribute){
        var s=profile();
        if(s==null||s.unspent()==0||pendingAttribute!=null||s.swordTest())return;
        pendingAttribute=attribute;pendingValue=s.attribute(attribute);pendingPoints=s.unspent();pendingAge=age;
        ProfileNetwork.allocate(attribute);syncControls();
    }
    private void openInventory(){
        if(minecraft==null||minecraft.player==null)return;
        var player=minecraft.player;
        if(player.isCreative()||player.containerMenu!=player.inventoryMenu)
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(player));
        else minecraft.setScreen(new AincradInventoryScreen(player,this));
    }
    @Override public void tick(){
        age++;
        if(minecraft==null||minecraft.player==null||minecraft.level==null||!minecraft.player.isAlive()){super.onClose();return;}
        if(closing()&&++closing>=6){super.onClose();return;}
        if(age==SUMMON)AincradSounds.play(AincradSounds.Cue.OPEN);
        if(pendingAttribute!=null){
            var s=profile();
            if(s!=null&&s.attribute(pendingAttribute)>pendingValue&&s.unspent()<pendingPoints){
                feedback="Point added to "+label(pendingAttribute.name());feedbackUntil=age+70;
                AincradSounds.play(AincradSounds.Cue.CONFIRM);pendingAttribute=null;
            }else if(age-pendingAge>80){
                feedback="No change received. Try again.";feedbackUntil=age+80;pendingAttribute=null;
            }
        }
        syncControls();
        if(age%20==0)ProfileNetwork.request();
    }
    @Override public void onClose(){if(!closing()){closing=0;AincradSounds.play(AincradSounds.Cue.CLOSE);}}

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        if(summoning()||layout==null)return;
        LocalTestCapture.revealedMenu();
        AincradUi.backdrop(g,width,height);
        var l=layout;float r=reveal();
        int inset=(int)((1-r)*l.width()/2);
        g.enableScissor(l.x()+inset,l.y(),l.x()+l.width()-inset,l.y()+l.height()+6);
        AincradUi.panel(g,l.x(),l.y(),l.width(),l.height());
        drawHeader(g);
        drawSidebar(g);
        g.fill(l.navX()+l.navWidth()+5,l.navY(),l.navX()+l.navWidth()+6,l.navY()+l.contentHeight(),AincradUi.LINE);
        AincradUi.surface(g,l.contentX(),l.contentY(),l.contentWidth(),l.contentHeight());
        AincradUi.title(g,font,page.title,l.contentX()+12,l.contentY()+11,l.contentWidth()-(page==Page.CHARACTER?108:24));
        if(page!=Page.CHARACTER||!characterLayout.dense())
            AincradUi.text(g,font,page.subtitle,l.contentX()+12,l.contentY()+(page==Page.CHARACTER?32:29),AincradUi.MUTED,l.contentWidth()-24);
        g.enableScissor(Math.max(bodyX,l.x()+inset),bodyY,Math.min(bodyX+bodyW,l.x()+l.width()-inset),bodyY+bodyH);
        drawContent(g,mouseX,mouseY);
        g.disableScissor();
        drawScrollbar(g);
        String help=scrollMaximum()>0?(l.compact()?"Scroll / Page keys":"Tab · navigate    Enter · select    Scroll / Page keys")
            :(l.compact()?"Tab / Enter · navigate":"Tab · navigate    Enter · select");
        int helpColor=AincradUi.FAINT;
        if(page==Page.CHARACTER&&characterLayout.dense()){
            if(pendingAttribute!=null){help="Allocating point...";helpColor=AincradUi.ACCENT;}
            else if(age<feedbackUntil){help=feedback;helpColor=AincradUi.MUTED;}
        }
        AincradUi.text(g,font,help,l.x()+12,l.footerY()+7,helpColor,l.width()-100);
        AincradUi.right(g,font,"M / Esc · close",l.x()+l.width()-12,l.footerY()+7,AincradUi.MUTED,90);
        super.render(g,mouseX,mouseY,partial);
        g.disableScissor();
        if(!closing()&&r>=.99f)equipmentTooltip(g,mouseX,mouseY);
    }
    private void drawHeader(GuiGraphics g){
        var l=layout;var s=profile();
        AincradUi.title(g,font,"AINCRAD",l.x()+12,l.y()+10,102);
        AincradUi.text(g,font,"PLAYER MENU",l.x()+13,l.y()+27,AincradUi.ACCENT,102);
        int x=l.x()+122,max=l.width()-190;
        AincradUi.text(g,font,s==null?"Connecting...":s.name(),x,l.y()+11,AincradUi.TEXT,max);
        String detail=s==null?"Waiting for your profile":"Level "+s.level()+"  ·  Floor "+s.floor();
        AincradUi.text(g,font,detail,x,l.y()+26,AincradUi.MUTED,max);
    }
    private void drawSidebar(GuiGraphics g){
        var l=layout;
        int occupied=Page.values().length*(l.navRowHeight()+l.navGap())-l.navGap();
        if(l.compact()||l.contentHeight()-occupied<82||profile()==null)return;
        int x=l.navX(),y=l.contentY()+l.contentHeight()-70,w=l.navWidth();
        AincradUi.surface(g,x,y,w,70);
        AincradUi.kicker(g,font,"VITALITY",x+9,y+9,w-18);
        float health=minecraft.player.getHealth(),max=minecraft.player.getMaxHealth();
        AincradUi.text(g,font,(int)Math.ceil(health)+" / "+(int)Math.ceil(max)+" HP",x+9,y+25,AincradUi.TEXT,w-18);
        AincradUi.meter(g,x+9,y+41,w-18,4,AincradHud.ratio(health,max),AincradHud.healthColor(AincradHud.ratio(health,max)));
        AincradUi.text(g,font,"Armor  "+minecraft.player.getArmorValue(),x+9,y+53,AincradUi.MUTED,w-18);
    }
    private void drawContent(GuiGraphics g,int mouseX,int mouseY){
        var s=profile();int y=bodyY-scroll;
        if(s==null&&page.ordinal()<=Page.PROFESSIONS.ordinal()){
            AincradUi.icon(g,3,bodyX+2,y+8,28,AincradUi.FAINT);
            AincradUi.text(g,font,"Waiting for your profile",bodyX,y+46,AincradUi.TEXT,bodyW);
            AincradUi.wrap(g,font,"Your character details will appear when they are available in this world.",bodyX,y+64,bodyW,AincradUi.MUTED,4);
            return;
        }
        switch(page){
            case CHARACTER->drawCharacter(g,s,y);
            case EQUIPMENT->drawEquipment(g,y);
            case TREE->drawTree(g,s,y);
            case PROFESSIONS->drawProfessions(g,s,y);
            case SOCIAL->drawUnavailable(g,y,new String[]{"Party","Guild","Friends","Messages"},
                new String[]{"Party creation and invitations are not available yet.","Guild creation and management are not available yet.","A friends list is not available yet.","Private messages are not available yet."});
            case WORLD->drawUnavailable(g,y,new String[]{"Map","Quests","Market"},
                new String[]{"World map is not available yet. Follow roads and gates to explore.",
                    "A quest journal is not available yet. Open Guide for your first steps.",
                    "A market screen is not available yet. Discover existing services in town."});
            case CONTROLS->drawSettings(g,y);
            case CAMERA->drawCamera(g,y);
            case GUIDE->drawGuide(g,y);
        }
    }
    private void drawCharacter(GuiGraphics g,ProfileNetwork.Snapshot s,int y){
        var c=characterLayout;
        AincradUi.surface(g,bodyX,y,bodyW,c.summaryHeight());
        int titleY=c.dense()?5:9;
        AincradUi.text(g,font,"LEVEL "+s.level(),bodyX+9,y+titleY,AincradUi.ACCENT,bodyW/2-12);
        AincradUi.right(g,font,s.unspent()+(c.dense()?" points":" points available"),bodyX+bodyW-9,y+titleY,AincradUi.TEXT,bodyW/2);
        if(c.dense()){
            AincradUi.text(g,font,s.into()+" / "+s.required()+" XP",bodyX+9,y+18,AincradUi.MUTED,bodyW/2-12);
            int meterX=bodyX+bodyW/2+5;
            AincradUi.meter(g,meterX,y+21,bodyX+bodyW-9-meterX,4,s.into()/(double)Math.max(1,s.required()),AincradUi.ACCENT);
        }else{
            AincradUi.meter(g,bodyX+9,y+26,bodyW-18,5,s.into()/(double)Math.max(1,s.required()),AincradUi.ACCENT);
            AincradUi.text(g,font,s.into()+" / "+s.required()+" RPG XP",bodyX+9,y+37,AincradUi.MUTED,bodyW-18);
            String status=pendingAttribute!=null?"Allocating point...":age<feedbackUntil?feedback:"ATTRIBUTES";
            AincradUi.text(g,font,status,bodyX,y+c.headingOffset(),pendingAttribute!=null?AincradUi.ACCENT:AincradUi.MUTED,bodyW);
        }
        for(var attribute:Attribute.values()){
            int x=bodyX+(attribute.ordinal()%c.columns())*(c.cellWidth()+c.gap());
            int row=y+c.rowsOffset()+(attribute.ordinal()/c.columns())*c.rowStep();
            int textY=row+(c.rowHeight()-font.lineHeight)/2;
            AincradUi.surface(g,x,row,c.cellWidth(),c.rowHeight());
            AincradUi.text(g,font,label(attribute.name()),x+8,textY,AincradUi.TEXT,c.cellWidth()-c.valueWidth()-51);
            AincradUi.right(g,font,Long.toString(s.attribute(attribute)),x+c.cellWidth()-35,textY,AincradUi.ACCENT,c.valueWidth());
        }
        int bottom=y+c.extent()-31;
        AincradUi.text(g,font,"Attribute bonuses are not active yet.",bodyX,bottom+3,AincradUi.FAINT,bodyW);
        AincradUi.text(g,font,"Enchanting level "+minecraft.player.experienceLevel,bodyX,bottom+17,AincradUi.MUTED,bodyW);
    }
    private int equipmentColumns(){return bodyW>=350?2:1;}
    private void drawEquipment(GuiGraphics g,int y){
        int columns=equipmentColumns(),cell=(bodyW-(columns-1)*10)/columns;
        for(int i=0;i<EQUIPMENT.length;i++){
            int x=bodyX+(i%columns)*(cell+10),row=y+(i/columns)*42;
            var stack=minecraft.player.getItemBySlot(EQUIPMENT[i]);
            AincradUi.surface(g,x,row,cell,36);
            g.fill(x+5,row+5,x+31,row+31,0xff14212b);
            if(stack.isEmpty())AincradUi.icon(g,8,x+9,row+9,18,AincradUi.FAINT);
            else{g.renderItem(stack,x+10,row+10);g.renderItemDecorations(font,stack,x+10,row+10);}
            AincradUi.text(g,font,EQUIPMENT_LABELS[i],x+38,row+6,AincradUi.MUTED,cell-46);
            AincradUi.text(g,font,stack.isEmpty()?"Empty":stack.getHoverName().getString(),x+38,row+21,
                stack.isEmpty()?AincradUi.FAINT:AincradUi.TEXT,cell-46);
        }
        AincradUi.text(g,font,"Armor rating  "+minecraft.player.getArmorValue(),bodyX,y+((EQUIPMENT.length+columns-1)/columns)*42+4,AincradUi.MUTED,bodyW);
    }
    private void equipmentTooltip(GuiGraphics g,int mouseX,int mouseY){
        if(page!=Page.EQUIPMENT||profile()==null||mouseY<bodyY||mouseY>=bodyY+bodyH)return;
        int columns=equipmentColumns(),cell=(bodyW-(columns-1)*10)/columns;
        for(int i=0;i<EQUIPMENT.length;i++){
            int x=bodyX+(i%columns)*(cell+10),y=bodyY-scroll+(i/columns)*42;
            var stack=minecraft.player.getItemBySlot(EQUIPMENT[i]);
            if(!stack.isEmpty()&&inside(mouseX,mouseY,x,y,cell,36))g.renderTooltip(font,stack,mouseX,mouseY);
        }
    }
    private void drawTree(GuiGraphics g,ProfileNetwork.Snapshot s,int y){
        AincradUi.surface(g,bodyX,y,bodyW,59);
        AincradUi.icon(g,9,bodyX+10,y+11,32,AincradUi.ACCENT);
        AincradUi.text(g,font,"SWORD",bodyX+52,y+12,AincradUi.MUTED,bodyW-62);
        AincradUi.text(g,font,"Mastery level "+s.mastery(Mastery.SWORD),bodyX+52,y+28,AincradUi.TEXT,bodyW-62);
        AincradUi.text(g,font,s.experience(Mastery.SWORD)+" sword XP",bodyX+52,y+43,AincradUi.ACCENT,bodyW-62);
        int next=AincradUi.wrap(g,font,"Earn mastery through combat. Spend your points on connected passive upgrades.",bodyX,y+72,bodyW,AincradUi.TEXT,4);
        AincradUi.wrap(g,font,"Sword is the first available tree. Your weapon attacks use Epic Fight animations.",bodyX,next+10,bodyW,AincradUi.MUTED,4);
    }
    private void drawProfessions(GuiGraphics g,ProfileNetwork.Snapshot s,int y){
        for(int i=0;i<PROFESSIONS.size();i++){
            var mastery=PROFESSIONS.get(i);int row=y+i*36;
            AincradUi.surface(g,bodyX,row,bodyW,31);
            AincradUi.text(g,font,label(mastery.name()),bodyX+9,row+6,AincradUi.TEXT,bodyW-83);
            AincradUi.right(g,font,s.experience(mastery)==0?"Untrained":"Lv. "+s.mastery(mastery),bodyX+bodyW-9,row+6,
                s.experience(mastery)==0?AincradUi.FAINT:AincradUi.ACCENT,72);
            AincradUi.text(g,font,s.experience(mastery)+" XP earned",bodyX+9,row+19,AincradUi.MUTED,bodyW-18);
        }
    }
    private void drawUnavailable(GuiGraphics g,int y,String[] names,String[] descriptions){
        for(int i=0;i<names.length;i++){
            int row=y+i*78;AincradUi.surface(g,bodyX,row,bodyW,72);
            AincradUi.text(g,font,names[i],bodyX+10,row+9,AincradUi.TEXT,bodyW-95);
            AincradUi.right(g,font,"Unavailable",bodyX+bodyW-10,row+9,AincradUi.FAINT,77);
            AincradUi.wrap(g,font,descriptions[i],bodyX+10,row+26,bodyW-20,AincradUi.MUTED,3);
        }
    }
    private void drawSettings(GuiGraphics g,int y){
        int columns=bodyW>=370?2:1,cell=(bodyW-(columns-1)*12)/columns;
        for(int i=0;i<SETTING_LABELS.length;i++)AincradUi.text(g,font,SETTING_LABELS[i],
            bodyX+(i%columns)*(cell+12),y+(i/columns)*53+4,AincradUi.MUTED,cell);
    }
    private static String settingValue(int setting){
        return switch(setting){
            case 0->CombatBackend.epicFightLoaded()?"Menu key (Epic Fight)":label(MenuPreferences.mode.name());
            case 1->label(MenuPreferences.sensitivity.name());
            case 2->MenuPreferences.combatGuard?"Enabled":"Disabled";
            case 3->MenuPreferences.npcMenus?"Visible":"Hidden";
            case 4->MenuPreferences.hud?"Aincrad":"Vanilla";
            case 5->label(MenuPreferences.hudSize.name());
            default->"";
        };
    }
    private void drawCamera(GuiGraphics g,int y){
        AincradUi.surface(g,bodyX,y,bodyW,49);
        cameraIcon(g,bodyX+10,y+9,29,AincradUi.ACCENT);
        AincradUi.text(g,font,CombatBackend.epicFightLoaded()?"Epic Fight camera":"Native camera",bodyX+48,y+12,AincradUi.TEXT,bodyW-58);
        AincradUi.text(g,font,"F5 switches perspective",bodyX+48,y+28,AincradUi.MUTED,bodyW-58);
        AincradUi.wrap(g,font,"Adjust your view distance and position. Preview changes, then apply them when the view feels right.",
            bodyX,y+64,bodyW,AincradUi.MUTED,5);
    }
    private void drawGuide(GuiGraphics g,int y){
        var step=AdventureGuide.progress();
        AincradUi.surface(g,bodyX,y,bodyW,49);
        AincradUi.icon(g,11,bodyX+10,y+10,28,AincradUi.ACCENT);
        AincradUi.text(g,font,"BEGINNER GUIDE",bodyX+48,y+11,AincradUi.MUTED,bodyW-58);
        AincradUi.text(g,font,step==null?"Ready when you are":step.title,bodyX+48,y+28,AincradUi.TEXT,bodyW-58);
        AincradUi.wrap(g,font,"Learn the first steps: movement, equipment, your menu, the tech tree and the road into the fields. Replay or dismiss it at any time.",
            bodyX,y+64,bodyW,AincradUi.MUTED,5);
    }
    private void drawScrollbar(GuiGraphics g){
        if(scrollMaximum()<=0)return;
        int x=layout.contentX()+layout.contentWidth()-13,top=bodyY+21,track=bodyH-42;
        if(track<6)return;
        g.fill(x,top,x+2,top+track,AincradUi.LINE);
        int thumb=Math.max(9,(int)(track*(bodyH/(float)contentExtent)));
        int y=top+(int)((track-thumb)*(scroll/(float)scrollMaximum()));
        g.fill(x-1,y,x+3,y+thumb,AincradUi.ACCENT);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        return !summoning()&&!closing()&&reveal()>=.99f&&super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(!summoning()&&!closing()&&layout!=null&&inside(x,y,layout.contentX(),layout.contentY(),layout.contentWidth(),layout.contentHeight())&&scrollMaximum()>0){
            scrollBy(vertical<0?29:vertical>0?-29:0);return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==GLFW.GLFW_KEY_ESCAPE||key==GLFW.GLFW_KEY_M){onClose();return true;}
        if(summoning()||closing())return true;
        if(key==GLFW.GLFW_KEY_PAGE_DOWN){scrollBy(Math.max(29,bodyH-24));return true;}
        if(key==GLFW.GLFW_KEY_PAGE_UP){scrollBy(-Math.max(29,bodyH-24));return true;}
        if(key==GLFW.GLFW_KEY_HOME){scrollBy(-scrollMaximum());return true;}
        if(key==GLFW.GLFW_KEY_END){scrollBy(scrollMaximum());return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    private static boolean inside(double x,double y,int left,int top,int w,int h){return x>=left&&x<left+w&&y>=top&&y<top+h;}
    private static String label(String value){value=value.toLowerCase(Locale.ROOT).replace('_',' ');return Character.toUpperCase(value.charAt(0))+value.substring(1);}
    private static void cameraIcon(GuiGraphics g,int x,int y,int size,int color){
        int top=y+size/4,bodyHeight=Math.max(7,size/2+2);
        AincradUi.outline(g,x+1,top,size-2,bodyHeight,color);
        g.fill(x+3,top-2,x+3+Math.max(3,size/3),top,color);
        int lens=Math.max(4,size/3),cx=x+size/2,cy=top+bodyHeight/2;
        AincradUi.outline(g,cx-lens/2,cy-lens/2,lens,lens,color);
        g.fill(x+size-4,top+2,x+size-3,top+3,color);
    }

    private final class NavigationButton extends Button {
        private final Page target;private final boolean compact;
        NavigationButton(int x,int y,int w,int h,Page target,boolean compact){
            super(x,y,w,h,Component.literal(target.title),b->AincradMenu.this.select(target),DEFAULT_NARRATION);this.target=target;this.compact=compact;
        }
        @Override protected void renderWidget(GuiGraphics g,int mouseX,int mouseY,float partial){
            boolean selected=page==target,hover=isHoveredOrFocused();
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            if(selected||hover)g.fill(x,y,x+w,y+h,selected?0xff493f31:AincradUi.RAISED);
            if(selected)g.fill(x,y,x+2,y+h,AincradUi.ACCENT);
            if(isFocused())AincradUi.outline(g,x,y,w,h,AincradUi.ACCENT);
            int size=Math.min(18,h-4),ix=compact?x+(w-size)/2:x+8;
            int iconY=y+(h-size)/2,color=selected?AincradUi.ACCENT:hover?AincradUi.TEXT:AincradUi.MUTED;
            if(target==Page.CAMERA)cameraIcon(g,ix,iconY,size,color);
            else AincradUi.icon(g,target.icon,ix,iconY,size,color);
            if(!compact)AincradUi.text(g,Minecraft.getInstance().font,target.title,x+32,y+(h-9)/2,
                selected?AincradUi.ACCENT:AincradUi.TEXT,w-39);
        }
    }

    /** Compact observer card: bounded independently of the owner's responsive screen. */
    static void drawNpc(Painter p,CityNpc npc,NpcMenuReview.Kind kind){
        p.rect(3,4,NPC_W-3,NPC_H-4,0x50000000);
        p.rect(0,0,NPC_W,NPC_H,AincradUi.PANEL);
        p.rect(0,0,NPC_W,1,AincradUi.LINE);p.rect(0,NPC_H-1,NPC_W,1,AincradUi.LINE);
        p.rect(0,0,1,NPC_H,AincradUi.LINE);p.rect(NPC_W-1,0,1,NPC_H,AincradUi.LINE);
        p.rect(0,0,26,2,AincradUi.ACCENT);
        p.tile(3,8,8,20,AincradUi.ACCENT);
        p.text(npc.getDisplayName().getString(),36,8,AincradUi.TEXT,NPC_W-44);
        String role=npc.displayOccupation()==null?"Resident":label(npc.displayOccupation().name());
        p.text("Lv. "+npc.displayLevel()+"  ·  "+role,36,21,AincradUi.MUTED,NPC_W-44);
        float hp=AincradHud.ratio(npc.getHealth(),npc.getMaxHealth());
        p.rect(8,35,NPC_W-16,3,0xff101a23);p.rect(8,35,(int)((NPC_W-16)*hp),3,AincradHud.healthColor(hp));
        p.rect(8,43,NPC_W-16,1,AincradUi.LINE);
        int icon=kind.group==3?13:kind.page==1?8:kind.page==2?9:3;
        p.tile(icon,8,47,13,AincradUi.ACCENT);p.text(kind.title,26,49,AincradUi.ACCENT,NPC_W-34);
        int y=66;
        for(String row:npc.menuDetail().split("\\|",4)){p.text(row,8,y,AincradUi.TEXT,NPC_W-16);y+=11;}
        if(kind.group==0&&kind.page==1&&y<=88){
            p.text(npc.getMainHandItem().isEmpty()?"Main hand · Empty":npc.getMainHandItem().getHoverName().getString(),8,99,AincradUi.MUTED,NPC_W-16);
        }
    }
}
