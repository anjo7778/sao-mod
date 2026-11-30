package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;
import dev.anjo7778.sao.simulation.CharacterIdentity;
import dev.anjo7778.sao.simulation.CharacterIdentity.Starter;
import dev.anjo7778.sao.simulation.CreatorLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.function.Consumer;

/** Full-screen RPG creation studio, shared by first entry and F8 customization.
 * Uses the real animated player rig and native UV textures, not a fake portrait.
 * Preview changes are staged until explicit confirmation. */
public final class HdAvatarScreen extends Screen {
    private static final String[] TABS={"Race","Body","Face & skin","Hair","Clothing","Identity"};
    private static final String[] DESCRIPTIONS={"Choose your ancestry","Choose a silhouette","Your HD skin and surface detail","Style and color","Traveler appearance","Name and starting weapon"};
    private static final String[] COMPACT_DESCRIPTIONS={"Your ancestry","Body shape","Skin & detail","Style & color","Outfit & color","Name & weapon"};
    private static final String[] SHORT_TABS={"Race","Body","Skin","Hair","Clothing","Identity"};
    private static final String[] NAV_HINTS={"Ancestry","Silhouette","Texture","Style & tone","Outfit","Name & gear"};
    private final Screen parent;
    private final boolean onboarding;
    private AvatarAppearance draft;
    private PlayerSkin.Model chosen;
    private CreatorLayout layout;
    private String status="Choose the appearance of your adventurer.";
    private int tab,age,waitTicks,optionEnd,colorY,nameY,nameH,weaponY;
    private float angle,zoom=1;
    private boolean rotating,head,skinDirty,requested,confirmed,waiting,starting,eligible,claimed,leaving;
    private boolean skinStep,skinReady,compact;
    private ProfileNetwork.IdentitySnapshot beforeStart;
    private EditBox name;
    private String typed;
    private Starter starter=Starter.SWORD;
    private Button primary;
    public HdAvatarScreen(Screen parent){this(parent,false);}
    public HdAvatarScreen(Screen parent,boolean onboarding){
        super(Component.literal("Aincrad | Character creation"));this.parent=parent;this.onboarding=onboarding;
        var c=Minecraft.getInstance();draft=AvatarLooks.current();tab=2;skinStep=onboarding;skinReady=!onboarding;
        if(skinStep)status="Import your 64–8192 pixel avatar PNG or explicitly choose a fallback.";
        chosen=HdAvatarSkins.size()>0?HdAvatarSkins.model():c.player==null?PlayerSkin.Model.WIDE:c.player.getSkin().model();
        typed=c.player==null?"":c.player.getName().getString();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override protected void init(){
        if(name!=null)typed=name.getValue();
        name=null;layout=CreatorLayout.of(width,height);compact=width<600||height<360;
        var l=layout;int y=l.top()+(compact?6:31);
        int navStep=Math.max(12,Math.min(compact?27:46,(l.panelHeight()-(compact?12:50))/TABS.length));
        for(int i=0;i<TABS.length;i++){
            final int n=i;var nav=addRenderableWidget(new SectionButton(l.navX()+(compact?4:8),y+i*navStep,
                l.navW()-(compact?8:16),navStep-3,i,i==tab,compact,()->selectTab(n)));
            nav.active=!waiting&&(!skinStep||n==2);
        }
        int vx=l.stageX()+(compact?4:12),viewW=l.stageW()-(compact?8:24),half=viewW/2;
        int viewY=l.bottom()-(compact?18:33),viewH=compact?14:23;
        button("Full body",vx,viewY,half-2,viewH,!head,()->view(false));
        button("Face",vx+half+2,viewY,viewW-half-2,viewH,head,()->view(true));
        buildOptions();
        int total=width-2*l.margin(),footer=height-(compact?20:35),gap=compact?4:8,h=compact?17:26;
        int primaryW=compact?Math.min(120,total*37/100):Math.min(174,total/3);
        int secondaryW=compact?(total-primaryW-3*gap)/3:104,right=width-l.margin();
        button("Randomize",l.margin(),footer,secondaryW,h,false,this::randomize).active=!skinStep&&!waiting;
        button("Reset 3D",l.margin()+secondaryW+gap,footer,secondaryW,h,false,()->update(old->AvatarAppearance.DEFAULT)).active=!skinStep&&!waiting;
        button("Cancel",right-primaryW-gap-secondaryW,footer,secondaryW,h,false,this::onClose);
        primary=addRenderableWidget(AincradUi.primary(right-primaryW,footer,primaryW,h,Component.literal(primaryLabel()),b->primary()));
        primary.setTooltip(Tooltip.create(Component.literal(primaryLabel())));
        primary.active=!waiting&&(!skinStep||skinReady);
        if(tab==5&&name!=null)name.setEditable(!confirmed&&!waiting);
        if(!requested){requested=true;ProfileNetwork.requestIdentity();}
    }
    private String primaryLabel(){
        if(skinStep)return "Continue";
        if(tab!=5)return onboarding?"Continue":"Apply appearance";
        if(!confirmed)return "Confirm identity";
        if(eligible&&!claimed)return "Link Start";
        return "Apply appearance";
    }
    private void selectTab(int n){
        if(waiting||skinStep&&n!=2)return;
        tab=n;head=n==2||n==3;zoom=1;angle=0;rebuildWidgets();
    }
    private void view(boolean face){head=face;zoom=1;rebuildWidgets();}
    private int grid(int y,int cols,int count,java.util.function.IntFunction<String> label,
                     java.util.function.IntPredicate selected,java.util.function.IntConsumer action){
        int x=layout.optionLeft(),w=layout.optionWidth(),row=layout.row(),gap=compact?2:6;
        for(int i=0;i<count;i++){
            final int index=i;int col=i%cols,left=x+col*(w+gap)/cols,right=x+(col+1)*(w+gap)/cols-gap;
            button(label.apply(i),left,y+(i/cols)*(row+gap),right-left,row,selected.test(i),()->action.accept(index));
        }
        return y+((count+cols-1)/cols)*(row+gap);
    }
    private <E extends Enum<E>> int choices(int y,int cols,E[] values,E active,java.util.function.Function<E,String> label,Consumer<E> select){
        return grid(y,cols,values.length,i->label.apply(values[i]),i->values[i]==active,i->select.accept(values[i]));
    }
    private void palette(int y,Tone selected,Consumer<Tone> select){
        var colors=Tone.values();int x=layout.optionLeft(),w=layout.optionWidth(),gap=compact?3:6;
        int size=Math.max(10,Math.min(layout.row(),(w-3*gap)/4));
        for(int i=0;i<colors.length;i++){
            var tone=colors[i];int cx=x+(i%4)*(w+gap)/4,cy=y+(i/4)*(size+gap);
            var swatch=addRenderableWidget(new Swatch(cx,cy,Math.max(8,(w+gap)/4-gap),size,tone,tone==selected,()->select.accept(tone)));
            swatch.active=!waiting;
        }
        optionEnd=y+2*(size+gap);
    }
    private void buildOptions(){
        int y=layout.optionTop(),x=layout.optionLeft(),w=layout.optionWidth(),r=layout.row();
        int cols=w>=162?3:2;optionEnd=y;colorY=0;
        switch(tab){
            case 0->{
                boolean human=draft.ancestry()==Ancestry.HUMAN;
                y=grid(y,2,2,i->i==0?"Human":"Beastkin",i->(i==0)==human,
                    i->update(a->a.withAncestry(i==0?Ancestry.HUMAN:(human?Ancestry.WOLF:a.ancestry()))));
                if(!human){
                    var list=java.util.Arrays.stream(Ancestry.values()).filter(a->a!=Ancestry.HUMAN).toArray(Ancestry[]::new);
                    y=choices(y+(compact?6:12),cols,list,draft.ancestry(),a->a.label,a->update(old->old.withAncestry(a)));
                }optionEnd=y;
            }
            case 1->optionEnd=choices(y,2,Body.values(),draft.body(),a->a.label,a->update(old->old.withBody(a)));
            case 2->{
                y=grid(y,2,2,i->i==0?"Classic arms":"Slim arms",
                    i->chosen==(i==0?PlayerSkin.Model.WIDE:PlayerSkin.Model.SLIM),
                    i->changeModel(i==0?PlayerSkin.Model.WIDE:PlayerSkin.Model.SLIM));
                int gap=compact?3:7;
                button("Import avatar PNG",x,y+gap,w,r,skinReady&&HdAvatarSkins.size()>0,this::chooseFile)
                    .setTooltip(Tooltip.create(Component.literal("Choose a square Minecraft UV PNG, from 64 × 64 to 8192 × 8192 in multiples of 64. You can also drag a file here.")));
                button("Use account skin",x,y+r+2*gap,w,r,skinReady&&HdAvatarSkins.size()==0,this::accountSkin);
                optionEnd=y+2*r+3*gap;
                if(skinStep){
                    if(HdAvatarSkins.size()>0){button("Use this imported skin",x,optionEnd,w,r,skinReady,()->{
                        skinReady=true;status="Using the displayed HD avatar.";rebuildWidgets();
                    });optionEnd+=r+gap;}
                }else optionEnd=choices(optionEnd+(compact?7:19),2,Relief.values(),draft.relief(),a->a.label,a->update(old->old.withRelief(a)));
            }
            case 3->{
                y=choices(y,2,Hair.values(),draft.hair(),a->a.label,a->update(old->old.withHair(a)));
                colorY=y+(compact?12:19);palette(colorY,draft.hairTone(),a->update(old->old.withHairTone(a)));
            }
            case 4->{
                y=choices(y,2,Outfit.values(),draft.outfit(),a->a.label,a->update(old->old.withOutfit(a)));
                colorY=y+(compact?12:19);palette(colorY,draft.accessoryTone(),a->update(old->old.withAccessoryTone(a)));
            }
            case 5->{
                nameY=y+(compact?10:14);nameH=compact?18:r+4;
                name=new EditBox(font,x+6,nameY+(nameH-9)/2,w-12,12,Component.literal("Character name"));
                name.setMaxLength(48);name.setBordered(false);name.setTextColor(AincradUi.TEXT);name.setTextColorUneditable(AincradUi.MUTED);
                name.setValue(typed);name.setEditable(!confirmed&&!waiting);addRenderableWidget(name);
                weaponY=nameY+nameH+(compact?6:16);
                int cardY=weaponY+11,cardH=compact?r:r+6,gap=compact?3:6;
                for(var value:Starter.values()){
                    var b=addRenderableWidget(new WeaponCard(x,cardY+value.ordinal()*(cardH+gap),w,cardH,value,starter==value,()->{
                        if(!confirmed&&!waiting){starter=value;rebuildWidgets();}
                    }));
                    b.active=!confirmed&&!waiting;
                }optionEnd=cardY+Starter.values().length*(cardH+gap);
            }
        }
    }
    private void update(UnaryOperator<AvatarAppearance> f){
        if(waiting)return;
        draft=f.apply(draft);status="Preview only. Confirm to save.";rebuildWidgets();
    }
    private void randomize(){
        if(waiting)return;
        var r=java.util.concurrent.ThreadLocalRandom.current();var old=draft;
        Ancestry ancestry=old.ancestry()==Ancestry.HUMAN?Ancestry.HUMAN:Ancestry.values()[1+r.nextInt(Ancestry.values().length-1)];
        update(a->new AvatarAppearance(Body.values()[r.nextInt(Body.values().length)],Hair.values()[r.nextInt(Hair.values().length)],
            ancestry,Outfit.values()[r.nextInt(Outfit.values().length)],Tone.values()[r.nextInt(Tone.values().length)],
            Tone.values()[r.nextInt(Tone.values().length)],old.relief()));
    }
    private void changeModel(PlayerSkin.Model model){
        if(waiting)return;
        try{if(HdAvatarSkins.size()>0){HdAvatarSkins.previewModel(minecraft,model);skinDirty=true;}
            chosen=model;status=HdAvatarSkins.size()>0?"Arm layout preview.":"Arm layout for your next PNG import.";rebuildWidgets();}
        catch(Exception e){status="Arm layout preview failed.";}
    }
    private void accountSkin(){
        if(waiting)return;
        try{HdAvatarSkins.previewAccount(minecraft);skinDirty=true;skinReady=true;chosen=minecraft.player.getSkin().model();
            status="Account skin preview. Confirm to save.";rebuildWidgets();}
        catch(Exception e){status="Could not preview account skin.";}
    }
    private void chooseFile(){
        if(waiting)return;
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
            var patterns=stack.mallocPointer(1);
            patterns.put(stack.UTF8("*.png")).flip();
            String path=org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(
                "Import Aincrad avatar skin (PNG)", "",patterns,"Minecraft UV skin (*.png)",false);
            if(path!=null)onFilesDrop(List.of(Path.of(path)));
        }catch(Exception|LinkageError ex){status="File picker unavailable. Drag a PNG onto this screen.";}
    }
    @Override public void onFilesDrop(List<Path> files){
        if(waiting)return;
        if(files.size()!=1){status="Drop one UV-mapped PNG at a time.";return;}
        try{HdAvatarSkins.previewImport(minecraft,files.getFirst(),chosen);skinDirty=true;skinReady=true;
            status="HD skin preview: "+HdAvatarSkins.size()+" x "+HdAvatarSkins.size();rebuildWidgets();}
        catch(Exception e){status="Import rejected: "+(e.getMessage()==null?"invalid PNG":e.getMessage());}
    }
    private boolean commitAppearance(){
        try{
            // Independent atomic files, deliberately never save on preview/Cancel.
            if(skinDirty){HdAvatarSkins.commitPreview(minecraft);skinDirty=false;}
            AvatarLooks.save(minecraft,draft);
            status="Appearance saved.";return true;
        }catch(Exception e){status="Could not save appearance. Check your world folder.";return false;}
    }
    private void primary(){
        if(waiting)return;
        if(skinStep){
            if(!skinReady)return;
            skinStep=false;selectTab(0);status="Customize your imported avatar.";return;
        }
        if(tab!=5){
            if(onboarding){selectTab(5);return;}
            if(commitAppearance())onClose();return;
        }
        if(confirmed){
            if(!commitAppearance())return;
            if(eligible&&!claimed){
                beforeStart=ProfileNetwork.identitySnapshot();starting=true;waiting=true;waitTicks=0;
                status="Connecting to Aincrad...";rebuildWidgets();ProfileNetwork.beginAdventure();
            }else onClose();
            return;
        }
        try{
            var proposed=new CharacterIdentity(name.getValue(),starter);
            if(!commitAppearance())return;
            waiting=true;waitTicks=0;status="Confirming character with world...";rebuildWidgets();ProfileNetwork.confirmIdentity(proposed);
        }catch(IllegalArgumentException ex){status=ex.getMessage();}
    }
    @Override public void tick(){
        age++;
        if(minecraft==null||!HdAvatarSkins.allowed(minecraft)){if(minecraft!=null)minecraft.setScreen(null);return;}
        var s=ProfileNetwork.identitySnapshot();
        if(s!=null&&s.owner().equals(minecraft.player.getUUID())){
            boolean refresh=eligible!=s.onboarding()||claimed!=s.claimed();
            eligible=s.onboarding();claimed=s.claimed();
            if(s.confirmed()&&!confirmed){
                confirmed=true;waiting=false;typed=s.name();name=null;starter=Starter.byId(s.starter());
                status=eligible&&!claimed?"Character confirmed. Ready for Link Start.":"Character identity saved.";
                refresh=true;
            }
            if(starting&&s!=beforeStart&&claimed){
                waiting=false;starting=false;leaving=true;minecraft.setScreen(new LinkStartScreen());return;
            }
            if(starting&&s!=beforeStart&&("NO_SPACE".equals(s.result())||"INELIGIBLE".equals(s.result())||"IDENTITY_REQUIRED".equals(s.result()))){
                waiting=false;starting=false;status="NO_SPACE".equals(s.result())?"Free 4–5 inventory slots and retry.":"Return to the capital in survival.";refresh=true;
            }
            if(refresh)rebuildWidgets();
        }else if(age%40==0)ProfileNetwork.requestIdentity();
        if(waiting&&++waitTicks>=100){waiting=false;starting=false;status="No confirmation received. Try again.";rebuildWidgets();ProfileNetwork.requestIdentity();}
    }
    // Test access to exact real editor/preview path.
    AvatarAppearance draft(){return draft;}
    boolean awaitingSkin(){return skinStep&&!skinReady;}
    void previewChoice(AvatarAppearance a){update(old->a);}
    void confirmDraft(){primary();}
    int previewCenterX(){return layout.previewCenterX();}
    int previewCenterY(){return layout.previewCenterY();}
    private Button button(String text,int x,int y,int w,int h,boolean selected,Runnable run){
        var result=addRenderableWidget(new StudioButton(x,y,Math.max(1,w),Math.max(1,h),text,selected,run));
        if(compact)result.visualLabel=Component.literal(compactChoice(text));
        result.active=!waiting;return result;
    }
    private static String compactChoice(String text){
        // Presentation labels only: Button messages, narration and tooltips keep
        // the full names used by the production controls and onboarding probes.
        return switch(text){
            case "Classic arms"->"Classic";case "Slim arms"->"Slim";
            case "Human"->"Human";case "Beastkin"->"Beast";
            case "Wolfkin"->"Wolf";case "Catkin"->"Cat";case "Foxkin"->"Fox";
            case "Rabbitkin"->"Rabbit";case "Lionkin"->"Lion";case "Deerkin"->"Deer";
            case "Bearkin"->"Bear";case "Tigerkin"->"Tiger";case "Avian"->"Avian";
            case "Standard"->"Default";
            case "From skin"->"Skin";case "Layered bob"->"Bob";case "Long layers"->"Long";
            case "Swept spikes"->"Spiked";case "Ponytail"->"Pony";
            case "Traveler scarf"->"Scarf";case "Split coat"->"Coat";case "Shoulder mantle"->"Mantle";
            case "Import avatar PNG"->"Import PNG";case "Use account skin"->"Account skin";
            case "Use this imported skin"->"Use imported";
            default->text;
        };
    }
    private static class StudioButton extends Button {
        final boolean selected;
        private Component visualLabel;
        StudioButton(int x,int y,int w,int h,String text,boolean selected,Runnable run){
            super(x,y,w,h,Component.literal(text),b->run.run(),DEFAULT_NARRATION);this.selected=selected;
            setTooltip(Tooltip.create(Component.literal(text)));
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            AincradUi.buttonFace(g,Minecraft.getInstance().font,visualLabel==null?getMessage():visualLabel,getX(),getY(),getWidth(),getHeight(),
                active,isHoveredOrFocused(),selected,false);
        }
    }
    private static final class SectionButton extends StudioButton {
        private final int index;
        private final boolean compact;
        SectionButton(int x,int y,int w,int h,int index,boolean selected,boolean compact,Runnable run){
            super(x,y,w,h,TABS[index],selected,run);this.index=index;this.compact=compact;
            setTooltip(Tooltip.create(Component.literal(TABS[index]+" · "+DESCRIPTIONS[index])));
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            var f=Minecraft.getInstance().font;int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            AincradUi.buttonFace(g,f,Component.empty(),x,y,w,h,active,isHoveredOrFocused(),selected,false);
            int ink=!active?AincradUi.FAINT:selected?AincradUi.ACCENT_HOVER:AincradUi.TEXT;
            if(compact||h<27){AincradUi.center(g,f,SHORT_TABS[index],x+5,y+(h-9)/2,w-10,ink);return;}
            int pad=h>=36?8:4;
            AincradUi.text(g,f,"0"+(index+1),x+9,y+pad,selected?AincradUi.ACCENT:AincradUi.FAINT,18);
            AincradUi.text(g,f,TABS[index],x+29,y+pad,ink,w-36);
            AincradUi.text(g,f,NAV_HINTS[index],x+29,y+pad+13,AincradUi.MUTED,w-36);
        }
    }
    private static final class Swatch extends StudioButton {
        final Tone tone;
        Swatch(int x,int y,int w,int h,Tone t,boolean selected,Runnable run){super(x,y,w,h,t.label,selected,run);tone=t;}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            g.fill(x,y,x+w,y+h,selected||isHoveredOrFocused()?AincradUi.ACCENT:AincradUi.LINE);
            g.fill(x+3,y+3,x+w-3,y+h-3,tone.color);
            if(selected&&w>=18&&h>=14){
                int tick=tone==Tone.IVORY||tone==Tone.SILVER||tone==Tone.GOLD?AincradUi.INK:AincradUi.TEXT;
                g.fill(x+w-12,y+6,x+w-10,y+9,tick);g.fill(x+w-10,y+8,x+w-8,y+11,tick);g.fill(x+w-8,y+5,x+w-6,y+9,tick);
            }
        }
    }
    private static final class WeaponCard extends StudioButton{
        private final ItemStack icon;
        private final Starter starter;
        WeaponCard(int x,int y,int w,int h,Starter s,boolean selected,Runnable run){
            super(x,y,w,h,s.label,selected,run);starter=s;
            icon=new ItemStack(switch(s){case SWORD->Items.STONE_SWORD;case AXE->Items.STONE_AXE;case BOW->Items.BOW;});
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            var f=Minecraft.getInstance().font;int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            AincradUi.buttonFace(g,f,Component.empty(),x,y,w,h,active,isHoveredOrFocused(),selected,false);
            int ink=!active?AincradUi.FAINT:selected?AincradUi.ACCENT_HOVER:AincradUi.TEXT;
            if(w>=130){
                g.renderItem(icon,x+8,y+(h-16)/2);
                AincradUi.text(g,f,getMessage().getString(),x+31,y+(h-9)/2,ink,w-39);
            }else AincradUi.center(g,f,starter==Starter.SWORD?"Sword":starter.label,x+4,y+(h-9)/2,w-8,ink);
        }
    }
    private boolean preview(double x,double y){return layout!=null&&x>=layout.stageX()&&x<layout.stageX()+layout.stageW()
        &&y>=layout.top()+2&&y<layout.bottom()-(compact?20:36);}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==1&&preview(x,y)){angle=0;zoom=1;return true;}
        if(button==0&&preview(x,y)){rotating=true;return true;}return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(rotating&&button==0){angle=(angle+(float)dx*2.5f)%360;return true;}return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(rotating){rotating=false;return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(preview(x,y)){zoom=Math.max(.72f,Math.min(1.5f,zoom+(float)vertical*.1f));return true;}
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    private void text(GuiGraphics g,String value,int x,int y,int max,int color){AincradUi.text(g,font,value,x,y,color,max);}
    private float previewCrown(){
        // Conservative height above the base head, in model units. This only
        // frames the existing rig; no player or cosmetic geometry is altered.
        float ancestry=switch(draft.ancestry()){
            case HUMAN->0;case RABBIT->8.6f;case DEER->7.1f;case FOX->4.9f;case WOLF->4.2f;
            case CAT,TIGER->3.2f;case BEAR,LION->2.4f;case AVIAN->2.2f;
        };
        float hair=switch(draft.hair()){
            case SKIN->0;case SPIKED->4.2f;case BOB,LONG,PONYTAIL->1.3f;
        };
        return Math.max(ancestry,hair)/16f;
    }
    private void stage(GuiGraphics g){
        var l=layout;int x=l.stageX(),y=l.top(),w=l.stageW(),h=l.panelHeight(),cx=l.previewCenterX();
        AincradUi.panel(g,x,y,w,h);g.fillGradient(x+1,y+2,x+w-1,y+h-1,0xff283a46,0xff15222d);
        int floor=y+h-(compact?36:57),rx=Math.max(6,w/3),depth=compact?6:11;
        for(int dy=-depth;dy<=depth;dy++){
            int span=(int)(rx*Math.sqrt(Math.max(0,1-dy*dy/(double)((depth+1)*(depth+1)))));
            g.fill(cx-span,floor+dy,cx+span+1,floor+dy+1,dy==depth||dy==-depth?0x807c6d50:0x503b4c55);
        }
        if(!compact){
            g.fill(cx-w/4,y+34,cx+w/4,y+35,0x254b6878);
            g.fill(x+14,y+48,x+15,floor-10,0x183c5666);g.fill(x+w-15,y+48,x+w-14,floor-10,0x183c5666);
        }
        if(minecraft.player!=null&&h>40){
            var p=minecraft.player;
            float by=p.yBodyRot,byo=p.yBodyRotO,hy=p.yHeadRot,hyo=p.yHeadRotO,yr=p.getYRot(),yro=p.yRotO,xr=p.getXRot(),xro=p.xRotO;
            int viewportTop=compact?13:38,viewportBottom=compact?23:48;
            g.enableScissor(x+2,y+viewportTop,x+w-2,y+h-viewportBottom);
            try{
                p.yBodyRot=p.yBodyRotO=p.yHeadRot=p.yHeadRotO=p.yRotO=180;p.setYRot(180);p.xRotO=0;p.setXRot(0);
                float available=Math.max(10,h-viewportTop-viewportBottom-5);
                float crown=previewCrown(),bodyHeight=draft.body().height,fullHeight=(2f+crown)*bodyHeight;
                float normal=head?Math.min(w*.78f,available*.92f):Math.min(w*.72f,available*.44f);
                float fit=head?available*.95f/((1.05f+crown)*bodyHeight):available*.95f/fullHeight;
                float scale=Math.max(8,Math.min(normal,fit))*zoom;
                // The native player model is rendered at 15/16 scale. Center
                // the full silhouette; portrait framing also includes its crest.
                float focal=head?p.getBbHeight()*.83f+.9375f*(2f*(bodyHeight-1)+crown*bodyHeight):.1f+.46875f*fullHeight;
                var rotation=new Quaternionf().rotateZ((float)Math.PI).rotateY((float)Math.toRadians(angle));
                AvatarLooks.preview(draft,()->InventoryScreen.renderEntityInInventory(g,cx,y+viewportTop+available/2,scale,
                    new Vector3f(0,focal,0),rotation,null,p));
            }finally{
                p.yBodyRot=by;p.yBodyRotO=byo;p.yHeadRot=hy;p.yHeadRotO=hyo;p.setYRot(yr);p.yRotO=yro;p.setXRot(xr);p.xRotO=xro;g.disableScissor();
            }
        }
        text(g,head?"PORTRAIT":"LIVE PREVIEW",x+(compact?6:14),y+(compact?4:12),w-(compact?12:28),AincradUi.ACCENT);
        if(!compact){
            text(g,draft.ancestry().label+" · "+draft.body().label,x+14,y+25,w-28,AincradUi.MUTED);
            String model=HdAvatarSkins.size()>0?"HD / "+HdAvatarSkins.size():"ACCOUNT SKIN";
            AincradUi.right(g,font,model,x+w-14,y+12,AincradUi.MUTED,w/2-14);
        }
        AincradUi.center(g,font,compact?"Drag / scroll":"Drag: rotate · Scroll: zoom · RMB: reset",
            x+5,y+h-(compact?30:45),w-10,AincradUi.FAINT);
    }
    private void note(GuiGraphics g,String heading,String body){
        int x=layout.optionLeft(),w=layout.optionWidth(),y=optionEnd+(compact?7:13),available=layout.bottom()-y-(compact?5:12);
        if(available<(compact?10:24))return;
        if(compact){
            text(g,heading,x,y,w,AincradUi.MUTED);
            if(available>=21)text(g,body,x,y+11,w,AincradUi.FAINT);
        }else{
            int h=Math.min(available,62);AincradUi.surface(g,x,y,w,h);
            text(g,heading,x+10,y+9,w-20,AincradUi.TEXT);
            if(h>=36)AincradUi.wrap(g,font,body,x+10,y+24,w-20,AincradUi.MUTED,Math.max(1,(h-27)/12));
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(layout==null)return;
        var l=layout;g.fill(0,0,width,height,0xff111c26);AincradUi.backdrop(g,width,height);
        if(compact){
            text(g,onboarding?"CREATE YOUR ADVENTURER":"CHARACTER STUDIO",l.margin(),6,width-2*l.margin(),AincradUi.TEXT);
            text(g,skinStep?"01 / Choose your skin":tab==5?"03 / Character identity":"02 / Shape your appearance",l.margin(),18,width-2*l.margin(),AincradUi.MUTED);
        }else{
            AincradUi.kicker(g,font,"AINCRAD / CHARACTER STUDIO",l.margin(),10,width-2*l.margin());
            AincradUi.title(g,font,onboarding?"Create your adventurer":"Your character, your story",l.margin(),28,width-2*l.margin()-230);
            int bx=width-l.margin()-218;
            for(int i=0;i<3;i++){
                int current=skinStep?0:tab==5?2:1,color=i==current?AincradUi.ACCENT:AincradUi.FAINT;
                String label=switch(i){case 0->"01 SKIN";case 1->"02 LOOK";default->"03 NAME";};
                text(g,label,bx+i*76,31,68,color);g.fill(bx+i*76,45,bx+i*76+65,47,color);
            }
        }
        AincradUi.panel(g,l.navX(),l.top(),l.navW(),l.panelHeight());
        AincradUi.panel(g,l.optionsX(),l.top(),l.optionsW(),l.panelHeight());stage(g);
        if(!compact)AincradUi.kicker(g,font,"CUSTOMIZE",l.navX()+13,l.top()+12,l.navW()-26);
        int x=l.optionLeft(),y=l.top(),w=l.optionWidth(),r=l.row();
        if(compact){
            text(g,skinStep?"AVATAR SKIN":TABS[tab],x,y+5,w,AincradUi.ACCENT);
            text(g,skinStep?"Choose a UV skin":COMPACT_DESCRIPTIONS[tab],x,y+16,w,AincradUi.MUTED);
        }else{
            AincradUi.title(g,font,skinStep?"Choose your skin":TABS[tab],x,y+13,w);
            text(g,skinStep?"Start with your own avatar texture.":DESCRIPTIONS[tab],x,y+34,w,AincradUi.MUTED);
        }
        int optionY=l.optionTop();
        if(tab==0)note(g,draft.ancestry().label,compact?"Cosmetic ancestry":draft.ancestry()==Ancestry.HUMAN?"A classic adventurer silhouette.":"Ancestry shapes your character's appearance.");
        if(tab==1)note(g,draft.body().label,compact?"Appearance only":"Choose the silhouette that feels like you.");
        if(tab==2){
            if(!skinStep&&!compact){
                int reliefY=optionY+(r+6)+2*r+21+19;
                text(g,"SURFACE DEPTH",x,reliefY-13,w,AincradUi.MUTED);
            }
            note(g,compact?"64–8192 px PNG":"Import a Minecraft UV skin",compact?"Square UV PNG":"Square PNG · multiples of 64 · up to 8K. You can also drag a file here.");
        }
        if(tab==3||tab==4){
            text(g,tab==3?"HAIR COLOR":"CLOTH / FUR",x,colorY-12,w,AincradUi.MUTED);
            if(!compact)AincradUi.right(g,font,(tab==3?draft.hairTone():draft.accessoryTone()).label,x+w,colorY-12,AincradUi.ACCENT,w/2);
            else if(l.bottom()-optionEnd>=13)text(g,(tab==3?draft.hairTone():draft.accessoryTone()).label,x,l.bottom()-12,w,AincradUi.MUTED);
            if(!compact)note(g,tab==3?draft.hair().label:draft.outfit().label,"Your changes appear in the live preview.");
        }
        if(tab==5){
            text(g,"Character name",x,optionY,w,AincradUi.MUTED);
            AincradUi.field(g,x,nameY,w,nameH,name!=null&&name.isFocused(),!confirmed&&!waiting);
            text(g,eligible?"Starting weapon":"Preferred weapon",x,weaponY,w,AincradUi.MUTED);
            note(g,compact?(confirmed?"Saved identity":"Identity draft"):(confirmed?"Identity confirmed":"Choose your beginning"),
                compact?(confirmed?"World profile":"No fixed class"):(confirmed?"Your identity is saved in this world.":"Your weapon preference does not set a permanent class."));
        }
        String skin=HdAvatarSkins.size()==0?"Account skin":HdAvatarSkins.size()+" × "+HdAvatarSkins.size()+" HD";
        if(compact)text(g,draft.ancestry().label+"  /  "+draft.body().label+"  /  "+skin,l.margin(),height-42,width-2*l.margin(),AincradUi.ACCENT);
        else AincradUi.rule(g,l.margin(),height-60,width-2*l.margin());
        int statusY=height-(compact?31:52);
        text(g,status,l.margin(),statusY,width-2*l.margin(),waiting?AincradUi.ACCENT:AincradUi.MUTED);
        super.render(g,mx,my,partial);
        if(my>=statusY&&my<statusY+10&&font.width(status)>width-2*l.margin())g.renderTooltip(font,Component.literal(status),mx,my);
    }
    @Override public void onClose(){
        if(waiting){status="Waiting for the server response.";return;}
        leaving=true;minecraft.setScreen(parent);
    }
    @Override public void removed(){
        // Also handles unexpected screen replacement (e.g. disconnect or death).
        if(skinDirty&&minecraft!=null){
            if(HdAvatarSkins.allowed(minecraft))HdAvatarSkins.reload(minecraft);
            else HdAvatarSkins.sync(minecraft);
            skinDirty=false;
        }
        super.removed();
    }
}
