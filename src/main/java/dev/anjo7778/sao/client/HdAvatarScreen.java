package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.AvatarAppearance;
import dev.anjo7778.sao.simulation.AvatarAppearance.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;

/** Local cosmetic wardrobe. Standard skin import remains independent of 3D choices. */
public final class HdAvatarScreen extends Screen {
    private static final int INK=0xff45484b,FAINT=0xff65717a,ACCENT=0xffe2a126,EDGE=0xffb5bfc4;
    private static final String[] TABS={"Skin","Body","Hair","Race","Outfit","Identity"};
    private AvatarAppearance draft;
    private PlayerSkin.Model chosen;
    private String status="Drop one UV-mapped PNG to import.";
    private final Screen parent;
    private final boolean onboarding;
    private int tab,px,py,pw,ph,rx,rw,rowHeight;
    private float angle,zoom=1;
    private boolean rotating;
    public HdAvatarScreen(Screen parent){this(parent,false);}
    public HdAvatarScreen(Screen parent,boolean onboarding){
        super(Component.literal("Aincrad | Avatar"));this.parent=parent;this.onboarding=onboarding;
        var c=Minecraft.getInstance();
        draft=AvatarLooks.current();
        chosen=HdAvatarSkins.size()>0?HdAvatarSkins.model():c.player==null?PlayerSkin.Model.WIDE:c.player.getSkin().model();
    }
    @Override public boolean isPauseScreen(){return false;}
    // The base Screen otherwise blurs the already drawn text and player preview.
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override public void tick(){if(minecraft==null||!HdAvatarSkins.allowed(minecraft))onClose();}
    @Override protected void init(){
        int margin=Math.max(5,(width-Math.min(width-12,480))/2);
        px=margin;py=37;pw=Math.max(48,(width-2*margin)*43/100);ph=Math.max(30,height-py-45);
        rx=px+pw+5;rw=Math.max(30,width-margin-rx);
        rowHeight=Math.max(13,Math.min(23,(ph-12)/4));
        int x=margin,y=17,total=width-margin*2;
        for(int i=0;i<TABS.length;i++){
            final int n=i;int left=x+i*total/TABS.length,right=x+(i+1)*total/TABS.length;
            button(TABS[i],left,y,right-left-2,16,tab==i,()->{
                if(n==5){minecraft.setScreen(new CharacterIdentityScreen(this));return;}
                tab=n;rebuildWidgets();
            });
        }
        var a=draft;int top=py+7;
        switch(tab){
            case 0->{
                button("Arms: "+(chosen==PlayerSkin.Model.SLIM?"Slim":"Classic"),rx+5,top,rw-10,rowHeight,false,()->{
                    var next=chosen==PlayerSkin.Model.WIDE?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE;
                    try{HdAvatarSkins.changeModel(minecraft,next);chosen=next;status="Arm model selected.";rebuildWidgets();}
                    catch(Exception e){status="Could not save arm model.";}
                });
                button("Use account skin",rx+5,top+rowHeight+4,rw-10,rowHeight,false,()->{
                    try{HdAvatarSkins.reset(minecraft);chosen=minecraft.player.getSkin().model();status="Account skin restored.";rebuildWidgets();}
                    catch(Exception e){status="Could not reset saved skin.";}
                });
                button("Skin depth: "+a.relief().label,rx+5,top+2*(rowHeight+4),rw-10,rowHeight,false,
                    ()->update(old->old.withRelief(AvatarAppearance.step(old.relief(),1))));
            }
            case 1->choice("Body",a.body().label,top,d->update(old->old.withBody(AvatarAppearance.step(old.body(),d))));
            case 2->{
                choice("Hair",a.hair().label,top,d->update(old->old.withHair(AvatarAppearance.step(old.hair(),d))));
                choice("Color",a.hairTone().label,top+rowHeight+18,d->update(old->old.withHairTone(AvatarAppearance.step(old.hairTone(),d))));
            }
            case 3->{
                boolean human=a.ancestry()==Ancestry.HUMAN;
                button(human?"Race: Human":"Race: Beastkin",rx+5,top,rw-10,rowHeight,false,
                    ()->update(old->old.withAncestry(human?Ancestry.WOLF:Ancestry.HUMAN)));
                if(!human)choice("Ancestry",a.ancestry().label,top+rowHeight+4,d->update(old->old.withAncestry(stepAncestry(old.ancestry(),d))));
                choice("Fur / accents",a.accessoryTone().label,top+2*rowHeight+18,d->update(old->old.withAccessoryTone(AvatarAppearance.step(old.accessoryTone(),d))));
            }
            case 4->{
                choice("Outfit",a.outfit().label,top,d->update(old->old.withOutfit(AvatarAppearance.step(old.outfit(),d))));
                choice("Cloth color",a.accessoryTone().label,top+rowHeight+18,d->update(old->old.withAccessoryTone(AvatarAppearance.step(old.accessoryTone(),d))));
            }
        }
        int footer=height-19;
        int part=total/4;
        button("Reset 3D",margin,footer,part-2,16,false,()->update(old->AvatarAppearance.DEFAULT));
        button("Randomize",margin+part,footer,part-2,16,false,this::randomize);
        button("Cancel",margin+2*part,footer,part-2,16,false,this::onClose);
        button(onboarding?"Continue":"Apply 3D",margin+3*part,footer,total-3*part,16,true,this::applyDraft);
    }
    private void choice(String label,String value,int y,java.util.function.IntConsumer action){
        int x=rx+5,w=rw-10,arrow=Math.min(19,w/4);
        button("<",x,y+12,arrow,rowHeight,false,()->action.accept(-1));
        button(value,x+arrow+2,y+12,w-arrow*2-4,rowHeight,false,()->action.accept(1));
        button(">",x+w-arrow,y+12,arrow,rowHeight,false,()->action.accept(1));
    }
    private void update(UnaryOperator<AvatarAppearance> f){
        draft=f.apply(draft);status="Preview only. Apply 3D to save.";rebuildWidgets();
    }
    private static Ancestry stepAncestry(Ancestry from,int delta){
        var list=dev.anjo7778.sao.simulation.AvatarProfileCodec.ancestries(dev.anjo7778.sao.simulation.AvatarProfileCodec.BEASTKIN);
        int index=0;for(int i=0;i<list.size();i++)if(list.get(i).geometry()==from)index=i;
        return list.get(Math.floorMod(index+delta,list.size())).geometry();
    }
    private void randomize(){
        var r=java.util.concurrent.ThreadLocalRandom.current();
        var old=draft;
        var ancestry=old.ancestry()==Ancestry.HUMAN?Ancestry.HUMAN:stepAncestry(old.ancestry(),r.nextInt(9));
        update(a->new AvatarAppearance(Body.values()[r.nextInt(Body.values().length)],Hair.values()[r.nextInt(Hair.values().length)],
            ancestry,Outfit.values()[r.nextInt(Outfit.values().length)],Tone.values()[r.nextInt(Tone.values().length)],
            Tone.values()[r.nextInt(Tone.values().length)],old.relief()));
    }
    private void applyDraft(){
        try{AvatarLooks.save(minecraft,draft);status="Appearance saved to this world.";
            if(onboarding)minecraft.setScreen(new CharacterIdentityScreen(this));else onClose();}
        catch(Exception e){status="Could not save appearance.";}
    }
    // Package-visible test hooks use the exact real draft/apply path.
    AvatarAppearance draft(){return draft;}
    void previewChoice(AvatarAppearance a){update(old->a);}
    void confirmDraft(){applyDraft();}
    private void button(String text,int x,int y,int w,int h,boolean selected,Runnable run){
        addRenderableWidget(new FlatButton(x,y,Math.max(1,w),Math.max(1,h),text,selected,run));
    }
    private static final class FlatButton extends Button{
        private final boolean selected;
        FlatButton(int x,int y,int w,int h,String text,boolean selected,Runnable run){
            super(x,y,w,h,Component.literal(text),b->run.run(),DEFAULT_NARRATION);this.selected=selected;
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean focus=isHoveredOrFocused();
            g.fill(x,y,x+w,y+h,focus?0xfff9e8bf:0xfff3f6f6);
            g.fill(x,y,x+w,y+1,0xffffffff);g.fill(x,y+h-1,x+w,y+h,EDGE);
            g.fill(x,y,x+1,y+h,EDGE);g.fill(x+w-1,y,x+w,y+h,EDGE);
            if(selected||focus)g.fill(x,y,x+2,y+h,ACCENT);
            var f=Minecraft.getInstance().font;
            var msg=AincradType.fit(f,getMessage().getString(),w-5);
            g.drawString(f,msg,x+(w-f.width(msg))/2,y+(h-8)/2,INK,false);
        }
    }
    @Override public void onFilesDrop(List<Path> files){
        if(files.size()!=1){status="Drop one PNG at a time.";return;}
        try{HdAvatarSkins.importSkin(minecraft,files.getFirst(),chosen);status="Imported "+HdAvatarSkins.size()+" x "+HdAvatarSkins.size()+" without resampling.";}
        catch(Exception e){status="Import rejected: "+(e.getMessage()==null?"invalid PNG":e.getMessage());}
    }
    private boolean preview(double x,double y){return x>=px&&x<px+pw&&y>=py&&y<py+ph;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==1&&preview(x,y)){angle=0;zoom=1;return true;}
        if(button==0&&preview(x,y)){rotating=true;return true;}return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(rotating&&button==0){angle=(angle+(float)dx*2.5f)%360;return true;}return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(rotating){rotating=false;return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(preview(x,y)){zoom=Math.max(.65f,Math.min(1.55f,zoom+(float)vertical*.12f));return true;}
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    private void panel(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x+1,y+2,x+w+1,y+h+2,0x55505b61);g.fill(x,y,x+w,y+h,0xffedf2f3);
        g.fill(x,y,x+w,y+1,0xffffffff);g.fill(x,y+h-1,x+w,y+h,EDGE);
    }
    private void text(GuiGraphics g,String s,int x,int y,int max,int color){AincradType.draw(g,font,s,x,y,color,max);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0x98202930);
        text(g,onboarding?"AINCRAD / NEW ADVENTURE":"AINCRAD / AVATAR",px,5,width-px*2,0xfff7fafb);
        panel(g,px,py,pw,ph);panel(g,rx,py,rw,ph);
        g.fill(px+3,py+3,px+pw-3,py+ph-3,0xffd8e3e7);
        if(minecraft!=null&&minecraft.player!=null&&ph>24){
            var p=minecraft.player;
            float by=p.yBodyRot,byo=p.yBodyRotO,hy=p.yHeadRot,hyo=p.yHeadRotO,yr=p.getYRot(),yro=p.yRotO,xr=p.getXRot(),xro=p.xRotO;
            g.enableScissor(px+3,py+3,px+pw-3,py+ph-3);
            try{
                p.yBodyRot=p.yBodyRotO=p.yHeadRot=p.yHeadRotO=p.yRotO=180;p.setYRot(180);p.xRotO=0;p.setXRot(0);
                // Reserve head/ears, boots, body scaling and the footer at normal zoom.
                float scale=Math.max(8,Math.min(pw*.42f,(ph-18)*.34f))*zoom;
                var rotation=new Quaternionf().rotateZ((float)Math.PI).rotateY((float)Math.toRadians(angle));
                AvatarLooks.preview(draft,()->InventoryScreen.renderEntityInInventory(g,px+pw/2f,py+3+(ph-18)/2f,scale,
                    new Vector3f(0,p.getBbHeight()/2,0),rotation,null,p));
            }finally{
                p.yBodyRot=by;p.yBodyRotO=byo;p.yHeadRot=hy;p.yHeadRotO=hyo;p.setYRot(yr);p.yRotO=yro;p.setXRot(xr);p.xRotO=xro;
                g.disableScissor();
            }
            text(g,"Drag / scroll / right-click reset",px+5,py+ph-12,pw-10,INK);
        }
        int top=py+7;
        if(tab==0){
            text(g,"PNG: 64 / 128 / 256 / 512 / 1024",rx+5,top+3*rowHeight+14,rw-10,INK);
            text(g,"PNG import saves immediately",rx+5,top+3*rowHeight+25,rw-10,FAINT);
        }else{
            String first=switch(tab){case 1->"BODY PROPORTIONS";case 2->"HAIRSTYLE";case 3->"SELECT ANCESTRY";default->"3D CLOTHING";};
            if(tab==3){
                if(draft.ancestry()!=Ancestry.HUMAN)text(g,"SELECT ANCESTRY",rx+5,top+rowHeight+4,rw-10,INK);
                text(g,"FUR / ACCENT COLOR",rx+5,top+2*rowHeight+18,rw-10,INK);
            }else{
                text(g,first,rx+5,top,rw-10,INK);
                if(tab!=1)text(g,tab==2?"HAIR COLOR":"CLOTHING COLOR",rx+5,top+rowHeight+18,rw-10,INK);
                else text(g,"Cosmetic only - no stat changes",rx+5,top+rowHeight+17,rw-10,FAINT);
            }
        }
        String resolution=HdAvatarSkins.size()==0?"Account skin":HdAvatarSkins.size()+" x "+HdAvatarSkins.size()+" active";
        text(g,resolution,px,height-41,width-px*2,0xfff1d69c);
        text(g,status,px,height-31,width-px*2,0xfff6f9fb);
        super.render(g,mx,my,partial);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
}
