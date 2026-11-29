package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.StudioStyle;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;
import dev.anjo7778.sao.simulation.CharacterIdentity;
import dev.anjo7778.sao.simulation.CharacterIdentity.Starter;
import dev.anjo7778.sao.simulation.CreatorLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
    private static final int INK=0xffe7eef2,MUTED=0xff96aab8,GOLD=0xffe3bc74,EDGE=0xff3b4d59;
    private static final int PANEL=0xff18242e,SELECTED=0xff344653,BASE=0xff22313d;
    private static final String[] TABS={"Race","Body","Face & skin","Hair","Clothing","Identity","Studio"};
    private static final String[] DESCRIPTIONS={"Choose your ancestry","Choose a silhouette","Your HD skin and surface detail","Style and color","Traveler appearance","Name and starting weapon","Advanced HD appearance"};
    private final Screen parent;
    private final boolean onboarding;
    private AvatarAppearance draft;
    private PlayerSkin.Model chosen;
    private CreatorLayout layout;
    private String status="Choose the appearance of your adventurer.";
    private int tab,age,waitTicks;
    private float angle,zoom=1;
    private StudioTextures.Preview blinkPreview=StudioTextures.Preview.AUTO;
    private boolean rotating,head,skinDirty,requested,confirmed,waiting,starting,eligible,claimed,leaving;
    private boolean skinStep,skinReady;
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
        name=null;layout=CreatorLayout.of(width,height);
        var l=layout;int y=l.top()+7;
        int navStep=Math.max(12,Math.min(27,(l.panelHeight()-12)/TABS.length));
        for(int i=0;i<TABS.length;i++){
            final int n=i;var nav=button(TABS[i],l.navX()+4,y+i*navStep,l.navW()-8,navStep-2,i==tab,()->selectTab(n));
            nav.active=!waiting&&(!skinStep||n==2);
        }
        int vx=l.stageX()+4,viewW=l.stageW()-8,half=viewW/2;
        button("Full body",vx,l.bottom()-18,half-2,14,!head,()->view(false));
        button("Face",vx+half,l.bottom()-18,viewW-half,14,head,()->view(true));
        buildOptions();
        int total=width-2*l.margin(),footer=height-20,quarter=total/4;
        button("Randomize",l.margin(),footer,quarter-3,17,false,this::randomize).active=!skinStep&&!waiting;
        button("Reset 3D",l.margin()+quarter,footer,quarter-3,17,false,()->update(old->AvatarAppearance.DEFAULT)).active=!skinStep&&!waiting;
        button("Cancel",l.margin()+2*quarter,footer,quarter-3,17,false,this::onClose);
        primary=button(primaryLabel(),l.margin()+3*quarter,footer,total-3*quarter,17,true,this::primary);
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
    private void view(boolean face){head=face;zoom=1;angle=0;rebuildWidgets();}
    StudioTextures.Preview blinkPreview(){return blinkPreview;}
    void previewBlink(StudioTextures.Preview mode){
        if(waiting)return;
        blinkPreview=mode;head=true;angle=0;zoom=1;
        status=mode==StudioTextures.Preview.AUTO?"Automatic blinking":mode==StudioTextures.Preview.OPEN?"Original painted eyes":StudioTextures.canPreviewBlink()?"Held eyelid preview: "+mode.name().toLowerCase(java.util.Locale.ROOT):"Enable blinking and calibrate two eyes first";
        rebuildWidgets();
    }
    private int grid(int y,int cols,int count,java.util.function.IntFunction<String> label,
                     java.util.function.IntPredicate selected,java.util.function.IntConsumer action){
        int x=layout.optionLeft(),w=layout.optionWidth(),row=layout.row();
        for(int i=0;i<count;i++){
            final int index=i;int col=i%cols,left=x+col*w/cols,right=x+(col+1)*w/cols;
            button(label.apply(i),left,y+(i/cols)*(row+2),right-left-2,row,selected.test(i),()->action.accept(index));
        }
        return y+((count+cols-1)/cols)*(row+2);
    }
    private <E extends Enum<E>> int choices(int y,int cols,E[] values,E active,java.util.function.Function<E,String> label,Consumer<E> select){
        return grid(y,cols,values.length,i->label.apply(values[i]),i->values[i]==active,i->select.accept(values[i]));
    }
    private void palette(int y,Tone selected,Consumer<Tone> select){
        var colors=Tone.values();int x=layout.optionLeft(),w=layout.optionWidth(),size=Math.max(10,Math.min(layout.row(),(w-8)/4));
        for(int i=0;i<colors.length;i++){
            var tone=colors[i];int cx=x+(i%4)*w/4,cy=y+(i/4)*(size+3);
            addRenderableWidget(new Swatch(cx,cy,Math.max(8,w/4-3),size,tone,tone==selected,()->select.accept(tone)));
        }
    }
    private void buildOptions(){
        int y=layout.optionTop(),x=layout.optionLeft(),w=layout.optionWidth(),r=layout.row();
        int cols=w>=162?3:2;
        switch(tab){
            case 0->{
                boolean human=draft.ancestry()==Ancestry.HUMAN;
                y=grid(y,2,2,i->i==0?"Human":"Beastkin",i->(i==0)==human,
                    i->update(a->a.withAncestry(i==0?Ancestry.HUMAN:(human?Ancestry.WOLF:a.ancestry()))));
                if(!human){
                    var list=java.util.Arrays.stream(Ancestry.values()).filter(a->a!=Ancestry.HUMAN).toArray(Ancestry[]::new);
                    choices(y+6,cols,list,draft.ancestry(),a->a.label,a->update(old->old.withAncestry(a)));
                }
            }
            case 1->{int next=choices(y,2,Body.values(),draft.body(),a->a.label,a->update(old->old.withBody(a)));button("Artwork first",x,next+4,w,r,draft.relief()==Relief.ARTWORK,()->update(AvatarAppearance::artwork));}
            case 2->{
                y=grid(y,2,2,i->i==0?"Classic arms":"Slim arms",
                    i->chosen==(i==0?PlayerSkin.Model.WIDE:PlayerSkin.Model.SLIM),
                    i->changeModel(i==0?PlayerSkin.Model.WIDE:PlayerSkin.Model.SLIM));
                button("Import PNG / Studio",x,y+3,w,r,skinReady&&HdAvatarSkins.size()>0,this::chooseFile);
                button("Use account skin",x,y+r+6,w,r,skinReady&&HdAvatarSkins.size()==0,this::accountSkin);
                if(skinStep){
                    if(HdAvatarSkins.size()>0)button("Use this imported skin",x,y+2*r+9,w,r,skinReady,()->{
                        skinReady=true;status="Using the displayed HD avatar.";rebuildWidgets();
                    });
                }else{
                    int next=choices(y+2*r+10,3,Relief.values(),draft.relief(),a->a.label,a->update(old->a==Relief.ARTWORK?old.artwork():old.withRelief(a)));
                    // Compact 4-way state selector, only after onboarding's
                    // explicit skin choice. No timed screenshot race.
                    grid(next+2,2,4,i->new String[]{"Auto eyes","Open eyes","Half eyes","Closed eyes"}[i],
                        i->blinkPreview.ordinal()==i,i->previewBlink(StudioTextures.Preview.values()[i]));
                }
            }
            case 3->{
                y=choices(y,2,Hair.values(),draft.hair(),a->a.label,a->update(old->old.withHair(a)));
                palette(y+12,draft.hairTone(),a->update(old->old.withHairTone(a).withStudio(old.studio().withMotion(old.studio().motion().withPaletteHair()))));
            }
            case 4->{
                y=choices(y,2,Outfit.values(),draft.outfit(),a->a.label,a->update(old->old.withOutfit(a)));
                palette(y+12,draft.accessoryTone(),a->update(old->old.withAccessoryTone(a)));
            }
            case 6->{
                var style=draft.studio();
                y=grid(y,cols,6,i->switch(i){case 0->"Contours";case 1->"Blink";case 2->"Color grade";case 3->"Motion";case 4->"Fit armor";default->"Surface detail";},
                    i->switch(i){case 0->style.shape().enabled();case 1->style.eyes().enabled();case 2->style.grade().enabled();case 3->style.motion().enabled();case 4->style.armorFit();default->style.surface().enabled();},
                    i->update(a->a.withStudio(switch(i){case 0->style.withShape(style.shape().toggle());case 1->style.withEyes(style.eyes().toggle());case 2->style.withGrade(style.grade().toggle());case 3->style.withMotion(style.motion().toggle());case 4->style.withArmorFit(!style.armorFit());default->style.withSurface(style.surface().toggle());})));
                y=grid(y+4,2,4,i->new String[]{"Chest −","Chest +","Waist −","Waist +"}[i],i->false,
                    i->update(a->a.withStudio(style.withShape(i<2?style.shape().chestBy(i==0?-.1f:.1f):style.shape().waistBy(i==2?-.02f:.02f)))));
                button("Reset effects",x,y+5,w/2-2,r,false,()->update(a->a.withStudio(StudioStyle.DEFAULT)));
                button("Eyes / preview",x+w/2,y+5,w-w/2,r,false,()->{selectTab(2);head=true;rebuildWidgets();});
            }
            case 5->{
                name=new EditBox(font,x,y,w,Math.max(15,r+1),Component.literal("Character name"));
                name.setMaxLength(48);name.setValue(typed);name.setEditable(!confirmed&&!waiting);addRenderableWidget(name);
                int cardY=y+Math.max(15,r+1)+13;
                for(var value:Starter.values()){
                    var b=addRenderableWidget(new WeaponCard(x,cardY+value.ordinal()*(r+3),w,r,value,starter==value,()->{
                        if(!confirmed&&!waiting){starter=value;rebuildWidgets();}
                    }));
                    b.active=!confirmed&&!waiting;
                }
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
            Tone.values()[r.nextInt(Tone.values().length)],old.relief(),old.studio()));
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
            var patterns=stack.mallocPointer(2);
            patterns.put(stack.UTF8("*.png")).put(stack.UTF8("*.appearance.json")).flip();
            String path=org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(
                "Import Aincrad avatar", "",patterns,"PNG or HD Skin Studio project",false);
            if(path!=null)onFilesDrop(List.of(Path.of(path)));
        }catch(Exception|LinkageError ex){status="File picker unavailable. Drag a PNG or .appearance.json here.";}
    }
    @Override public void onFilesDrop(List<Path> files){
        if(waiting)return;
        if(files.size()!=1){status="Drop one PNG or Studio project at a time.";return;}
        try{
            Path file=files.getFirst();
            if(file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".appearance.json")){
                var project=StudioAppearanceProject.read(file);
                HdAvatarSkins.previewProject(minecraft,project);
                chosen=project.slim()?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE;
                draft=draft.withRelief(project.relief()).withStudio(project.studio()).withHair(project.hair());
                if(project.relief()==Relief.ARTWORK)draft=draft.artwork();
                skinDirty=true;skinReady=true;
                status="Studio appearance staged. Surface maps retained; shader pack PBR pending.";
            }else{
                HdAvatarSkins.previewImport(minecraft,file,chosen);
                draft=draft.withStudio(draft.studio().withEyes(draft.studio().eyes().withoutCalibration()));
                skinDirty=true;skinReady=true;
                status="HD skin preview: "+HdAvatarSkins.size()+" x "+HdAvatarSkins.size();
            }
            blinkPreview=StudioTextures.Preview.AUTO;StudioTextures.stopTestBlink();
            rebuildWidgets();
        }catch(Exception e){status="Import rejected: "+(e.getMessage()==null?"invalid appearance":e.getMessage());}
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
        return addRenderableWidget(new StudioButton(x,y,Math.max(1,w),Math.max(1,h),text,selected,run));
    }
    private static class StudioButton extends Button {
        final boolean selected;
        StudioButton(int x,int y,int w,int h,String text,boolean selected,Runnable run){
            super(x,y,w,h,Component.literal(text),b->run.run(),DEFAULT_NARRATION);this.selected=selected;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();boolean focus=isHoveredOrFocused()&&active;
            g.fill(x,y,x+w,y+h,selected?SELECTED:focus?0xff2d414f:BASE);
            g.fill(x,y,x+w,y+1,selected?GOLD:EDGE);g.fill(x,y+h-1,x+w,y+h,EDGE);
            if(selected||focus)g.fill(x,y,x+2,y+h,GOLD);
            var f=Minecraft.getInstance().font;var label=AincradType.fit(f,getMessage().getString(),w-7);
            g.drawString(f,label,x+(w-f.width(label))/2,y+(h-8)/2,active?INK:MUTED,false);
        }
    }
    private static final class Swatch extends StudioButton {
        final Tone tone;
        Swatch(int x,int y,int w,int h,Tone t,boolean selected,Runnable run){super(x,y,w,h,t.label,selected,run);tone=t;}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            g.fill(x,y,x+w,y+h,selected||isHoveredOrFocused()?GOLD:EDGE);
            g.fill(x+2,y+2,x+w-2,y+h-2,tone.color);
        }
    }
    private static final class WeaponCard extends StudioButton{
        private final ItemStack icon;
        WeaponCard(int x,int y,int w,int h,Starter s,boolean selected,Runnable run){
            super(x,y,w,h,s.label,selected,run);
            icon=new ItemStack(switch(s){case SWORD->Items.STONE_SWORD;case AXE->Items.STONE_AXE;case BOW->Items.BOW;});
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            super.renderWidget(g,mx,my,partial);
            if(getHeight()>=16&&getWidth()>=100)g.renderItem(icon,getX()+4,getY()+(getHeight()-16)/2);
        }
    }
    private boolean preview(double x,double y){return layout!=null&&x>=layout.stageX()&&x<layout.stageX()+layout.stageW()
        &&y>=layout.top()+2&&y<layout.bottom()-20;}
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
    private void text(GuiGraphics g,String value,int x,int y,int max,int color){AincradType.draw(g,font,value,x,y,color,max);}
    private static void panel(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x,y,x+w,y+h,PANEL);g.fill(x,y,x+w,y+1,EDGE);g.fill(x,y+h-1,x+w,y+h,EDGE);
    }
    private void stage(GuiGraphics g){
        var l=layout;int x=l.stageX(),y=l.top(),w=l.stageW(),h=l.panelHeight(),cx=l.previewCenterX();
        g.fillGradient(x,y,x+w,y+h,0xff253a49,0xff101c26);
        int floor=y+h-36,rx=Math.max(6,w/3);
        for(int i=0;i<13;i++){
            int dy=i-6,span=(int)(rx*Math.sqrt(Math.max(0,1-dy*dy/49.0)));
            g.fill(cx-span,floor+dy,cx+span+1,floor+dy+1,0x493d647a);
        }
        g.fill(cx-w/3,y+8,cx+w/3,y+9,0x507997a8);
        if(minecraft.player!=null&&h>40){
            var p=minecraft.player;
            float by=p.yBodyRot,byo=p.yBodyRotO,hy=p.yHeadRot,hyo=p.yHeadRotO,yr=p.getYRot(),yro=p.yRotO,xr=p.getXRot(),xro=p.xRotO;
            g.enableScissor(x+2,y+13,x+w-2,y+h-23);
            try{
                p.yBodyRot=p.yBodyRotO=p.yHeadRot=p.yHeadRotO=p.yRotO=180;p.setYRot(180);p.xRotO=0;p.setXRot(0);
                float available=Math.max(10,h-41);
                float scale=head?Math.max(8,Math.min(w*.78f,available*.92f))*zoom:
                    Math.max(8,Math.min(w*.72f,available*.42f))*zoom;
                float focal=head?p.getBbHeight()*.83f:p.getBbHeight()*.5f;
                var rotation=new Quaternionf().rotateZ((float)Math.PI).rotateY((float)Math.toRadians(angle));
                AvatarLooks.preview(draft,()->StudioTextures.preview(blinkPreview,()->{
                    InventoryScreen.renderEntityInInventory(g,cx,y+13+available/2,scale,new Vector3f(0,focal,0),rotation,null,p);
                    // Flush buffered GUI entity draws while the scoped texture
                    // and appearance state still belong to this portrait.
                    g.flush();
                }));
            }finally{
                p.yBodyRot=by;p.yBodyRotO=byo;p.yHeadRot=hy;p.yHeadRotO=hyo;p.setYRot(yr);p.yRotO=yro;p.setXRot(xr);p.xRotO=xro;g.disableScissor();
            }
        }
        text(g,head?"PORTRAIT":"FULL BODY",x+6,y+4,w-12,GOLD);
        text(g,"Drag to rotate / scroll to zoom",x+5,y+h-31,w-10,MUTED);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(layout==null)return;
        var l=layout;g.fill(0,0,width,height,0xff101a24);
        g.fill(0,0,width,27,0xff17232e);g.fill(0,27,width,28,EDGE);
        text(g,onboarding?"AINCRAD   /   CREATE CHARACTER":"AINCRAD   /   CHARACTER STUDIO",l.margin(),7,width-2*l.margin(),INK);
        text(g,skinStep?"STEP 01  /  IMPORT YOUR AVATAR":"AVATAR CONFIGURATION   •   FLOOR 01",l.margin(),17,width-2*l.margin(),MUTED);
        panel(g,l.navX(),l.top(),l.navW(),l.panelHeight());
        panel(g,l.optionsX(),l.top(),l.optionsW(),l.panelHeight());stage(g);
        int x=l.optionLeft(),y=l.top(),w=l.optionWidth(),r=l.row();
        text(g,skinStep?"IMPORT YOUR AVATAR":TABS[tab].toUpperCase(java.util.Locale.ROOT),x,y+5,w,GOLD);
        text(g,skinStep?"Choose a Minecraft UV skin":DESCRIPTIONS[tab],x,y+15,w,MUTED);
        int optionY=l.optionTop();
        if(tab==0&&draft.ancestry()==Ancestry.HUMAN)text(g,"Human · no racial attachment",x,optionY+r+10,w,MUTED);
        if(tab==1)text(g,draft.body().label+" · appearance only",x,l.bottom()-12,w,MUTED);
        if(tab==2){
            int note=skinStep?optionY+4*(r+2)+8:l.bottom()-23;
            if(skinStep){text(g,"PNG / Studio JSON",x,note,w,MUTED);text(g,"64 × 64 to 8192 × 8192",x,note+10,w,GOLD);}
            else if(blinkPreview!=StudioTextures.Preview.AUTO)text(g,StudioTextures.canPreviewBlink()?"Preview held: "+blinkPreview.name():StudioTextures.status(),x,l.bottom()-12,w,MUTED);
        }
        if(tab==3||tab==4){
            int rows=tab==3?3:2;
            text(g,tab==3?"HAIR COLOR":"CLOTH / FUR COLOR",x,optionY+rows*(r+2)+3,w,MUTED);
            text(g,(tab==3?draft.hairTone():draft.accessoryTone()).label,x,l.bottom()-12,w,MUTED);
        }
        if(tab==6){
            text(g,String.format(java.util.Locale.ROOT,"Chest %.2f / waist %.2f",draft.studio().shape().chest(),draft.studio().shape().waist()),x,l.bottom()-22,w,MUTED);
            text(g,draft.studio().surface().enabled()?StudioIrisMaterials.status():StudioTextures.status(),x,l.bottom()-12,w,MUTED);
        }
        if(tab==5)text(g,eligible?"Starter weapon · no permanent class":"Preferred weapon · no item grant",x,l.bottom()-12,w,MUTED);
        String skin=HdAvatarSkins.size()==0?"Account skin":HdAvatarSkins.size()+" × "+HdAvatarSkins.size()+" HD";
        text(g,draft.ancestry().label+"  /  "+draft.body().label+"  /  "+skin,l.margin(),height-42,width-2*l.margin(),GOLD);
        text(g,status,l.margin(),height-31,width-2*l.margin(),MUTED);
        super.render(g,mx,my,partial);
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
        StudioTextures.stopTestBlink();
        super.removed();
    }
}
