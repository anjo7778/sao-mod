package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Cached procedural ring and technique icons. No disk reads, shader changes,
 * or per-frame texture allocation. Both editor and combat wheel share artwork. */
final class SkillWheelRenderer {
    private static final int TILE=256,ICON=64;
    private static final ResourceLocation RING=ResourceLocation.fromNamespaceAndPath("sao","ui/skill_wheel_ring");
    private static final ResourceLocation ICONS=ResourceLocation.fromNamespaceAndPath("sao","ui/skill_wheel_icons");
    private static boolean installed;
    private static final int INK=0xffe8f4fa,MUTED=0xffa1b6c4,BLUE=0xff8bd9ff,GOLD=0xffffda94,RED=0xffff8585,GREEN=0xff9ce9bb;
    private SkillWheelRenderer(){}
    static void prepare(){
        if(installed)return;
        try(var ring=new NativeImage(TILE*4,TILE*2,true);var icons=new NativeImage(ICON*4,ICON*4,true)){
            for(int slot=0;slot<8;slot++)for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){
                double dx=(x+.5-TILE/2.0)/(TILE/2),dy=(y+.5-TILE/2.0)/(TILE/2),rad=Math.hypot(dx,dy);
                double angle=Math.atan2(dx,-dy)-slot*Math.PI/4;
                double delta=Math.abs(Math.atan2(Math.sin(angle),Math.cos(angle)));
                double boundary=Math.min(Math.min(rad-.425,.985-rad),rad*(Math.PI/8-.018-delta));
                if(boundary<=0)continue;
                int alpha=(int)(255*Math.min(1,boundary*128));
                int v=boundary<.018?255:(int)(208+25*rad);
                ring.setPixelRGBA(slot%4*TILE+x,slot/4*TILE+y,(alpha<<24)|(v<<16)|(v<<8)|v);
            }
            for(var skill:Skill.values()){
                int slot=skill.ordinal();var plan=SkillIconPlan.of(skill);
                for(int y=0;y<ICON;y++)for(int x=0;x<ICON;x++){
                    double best=100;
                    for(var s:plan.lines()){
                        double dx=s.x2()-s.x1(),dy=s.y2()-s.y1();
                        double t=Math.max(0,Math.min(1,((x+.5-s.x1())*dx+(y+.5-s.y1())*dy)/(dx*dx+dy*dy)));
                        best=Math.min(best,Math.hypot(x+.5-(s.x1()+dx*t),y+.5-(s.y1()+dy*t)));
                    }
                    int alpha=(int)(255*Math.max(0,Math.min(1,(5.5-best)/3)));
                    int v=best<=1.15?255:best<=3?235:160;
                    icons.setPixelRGBA(slot%4*ICON+x,slot/4*ICON+y,(alpha<<24)|(v<<16)|(v<<8)|v);
                }
            }
            // DynamicTexture owns its own images, not the temporary builders.
            var ringCopy=new NativeImage(TILE*4,TILE*2,true);ringCopy.copyFrom(ring);
            var iconCopy=new NativeImage(ICON*4,ICON*4,true);iconCopy.copyFrom(icons);
            var manager=Minecraft.getInstance().getTextureManager();
            manager.register(RING,new DynamicTexture(ringCopy));manager.register(ICONS,new DynamicTexture(iconCopy));
            installed=true;
        }
    }
    private static void tint(GuiGraphics g,int color,float alpha){
        g.setColor(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,alpha);
    }
    static void icon(GuiGraphics g,Skill skill,int x,int y,int size,int color){
        if(skill==null||size<=0)return;
        prepare();int n=skill.ordinal();
        try{
            tint(g,color,1);g.blit(ICONS,x,y,size,size,n%4*64f,n/4*64f,64,64,256,256);
        }finally{g.setColor(1,1,1,1);}
    }
    static int radius(int w,int h){return Math.max(32,Math.min(112,Math.min(w/2-9,h/2-21)));}
    private static CombatNetwork.Snapshot snapshot(){
        var c=Minecraft.getInstance();var s=CombatNetwork.snapshot();
        return c.player!=null&&s!=null&&s.available()&&s.owner().equals(c.player.getUUID())?s:null;
    }
    private enum State{
        EMPTY(0xff25323c,MUTED,"EMPTY"), LOCKED(0xff33404a,MUTED,"LOCKED"),
        UNKNOWN(0xff334754,MUTED,"STATUS —"), WAIT(0xff304758,MUTED,"WAIT"),
        COOLDOWN(0xff344653,MUTED,"COOLDOWN"), STAMINA(0xff643d42,RED,"LOW STA"),
        READY(0xff2e5061,BLUE,"READY"), CONNECT(0xff306250,GREEN,"CONNECT"),
        QUEUED(0xff66513a,GOLD,"QUEUED");
        final int fill,ink;final String label;
        State(int fill,int ink,String label){this.fill=fill;this.ink=ink;this.label=label;}
    }
    private static State state(Skill skill,CombatNetwork.Snapshot s){
        if(skill==null)return State.EMPTY;
        if(s==null)return SkillWheelControls.learned(skill)?State.UNKNOWN:State.LOCKED;
        var w=s.wheel();
        if(w.queued(skill))return State.QUEUED;
        if(!w.learned(skill))return State.LOCKED;
        if(w.connects(skill))return State.CONNECT;
        if(s.stamina()<skill.move.cost)return State.STAMINA;
        if(w.cooldown(skill)>0)return State.COOLDOWN;
        return w.ready(skill)?State.READY:State.WAIT;
    }
    private static String detail(State state,Skill skill,CombatNetwork.Snapshot s){
        if(state==State.COOLDOWN&&s!=null)return String.format(java.util.Locale.ROOT,"%.1fs",s.wheel().cooldown(skill)/20f);
        return state.label;
    }
    private static String slotName(Skill skill,int max){
        if(skill==null)return "Empty";
        String name=SkillIconPlan.of(skill).shortName();
        if(AincradType.width(Minecraft.getInstance().font,name)<=max)return name;
        return switch(skill){
            case HORIZONTAL->"Horiz.";case VERTICAL->"Vert.";
            case SONIC_LEAP->"Sonic";case HORIZONTAL_SQUARE->"H. Sq";case VERTICAL_SQUARE->"V. Sq";
            case TWIN_FANG->"Fangs";case CROSS_SLASH->"Cross";case RISING_ARC->"Rise";
            default->name;
        };
    }
    private static void disk(GuiGraphics g,int x,int y,int r,int color){
        for(int dy=-r;dy<=r;dy++){
            int half=(int)Math.sqrt(r*r-dy*dy);g.fill(x-half,y+dy,x+half+1,y+dy+1,color);
        }
    }
    static void draw(GuiGraphics g,int cx,int cy,int radius,SkillFavorites favorites,int selected,boolean editing,float fade){
        prepare();var c=Minecraft.getInstance();var font=c.font;var snap=snapshot();
        for(int i=0;i<8;i++){
            Skill skill=favorites.skill(i);State state=state(skill,snap);
            try{
                tint(g,selected==i?0xffa57e42:state.fill,Math.max(.96f,fade));
                g.blit(RING,cx-radius,cy-radius,radius*2,radius*2,(i%4)*256f,(i/4)*256f,256,256,1024,512);
            }finally{g.setColor(1,1,1,1);}
            double a=i*Math.PI/4;int x=cx+(int)Math.round(Math.sin(a)*radius*.71),y=cy-(int)Math.round(Math.cos(a)*radius*.71);
            int size=Math.max(13,Math.min(30,(int)(radius*.28))),textWidth=Math.max(17,(int)(radius*.47));
            int col=selected==i?GOLD:state.ink;
            if(skill!=null)icon(g,skill,x-size/2,y-size/2-3,size,col);
            else g.drawCenteredString(font,"—",x,y-5,MUTED);
            g.drawCenteredString(font,""+(i+1),x,y-size/2-11,col);
            String name=slotName(skill,textWidth);
            g.drawCenteredString(font,AincradType.fit(font,name,textWidth),x,y+size/2-1,INK);
            if(radius>=83&&!editing&&skill!=null)
                g.drawCenteredString(font,AincradType.fit(font,detail(state,skill,snap),textWidth),x,y+size/2+8,col);
            if(radius<83&&!editing&&skill!=null&&snap!=null&&snap.wheel().cooldown(skill)>0&&state!=State.CONNECT){
                int w=Math.max(6,size-4),progress=(int)Math.ceil(w*Math.min(1,snap.wheel().cooldown(skill)/(float)skill.cooldown));
                g.fill(x-w/2,y+size/2+7,x-w/2+w,y+size/2+9,0xff1b2933);
                g.fill(x-w/2,y+size/2+7,x-w/2+progress,y+size/2+9,state==State.STAMINA?RED:BLUE);
            }
        }
        int core=Math.max(13,(int)(radius*.412));
        disk(g,cx,cy,core,0xff708b9b);disk(g,cx,cy,core-1,0xef162631);
        Skill skill=favorites.skill(selected);int tw=Math.max(12,2*core-10);
        if(selected<0){
            g.drawCenteredString(font,editing?"FAVORITES":"SWORD",cx,cy-10,MUTED);
            g.drawCenteredString(font,editing?"Pick slot":"SKILLS",cx,cy+1,GOLD);
        }else if(skill==null){
            g.drawCenteredString(font,"SLOT "+(selected+1),cx,cy-9,GOLD);
            g.drawCenteredString(font,"EMPTY",cx,cy+3,MUTED);
        }else{
            var state=state(skill,snap);int col=state.ink;
            g.drawCenteredString(font,AincradType.fit(font,SkillIconPlan.of(skill).shortName(),tw),cx,cy-13,GOLD);
            g.drawCenteredString(font,skill.move.cost+" STA",cx,cy-1,INK);
            g.drawCenteredString(font,AincradType.fit(font,detail(state,skill,snap),tw),cx,cy+10,col);
        }
    }
    static void hud(GuiGraphics g,SkillFavorites favorites){
        if(g.guiHeight()<155||g.guiWidth()<175)return;
        var snap=snapshot();if(snap==null)return;
        int step=21,start=g.guiWidth()/2-step*8/2,y=g.guiHeight()-50;
        for(int i=0;i<8;i++){
            Skill skill=favorites.skill(i);if(skill==null)continue;
            int x=start+i*step;State state=state(skill,snap);
            g.fill(x,y,x+19,y+19,0xd5223441);g.fill(x,y,x+19,y+1,state.ink);
            icon(g,skill,x+2,y+1,15,state.ink);
            g.drawString(Minecraft.getInstance().font,Integer.toString(i+1),x+1,y+11,INK,false);
            if(snap.wheel().cooldown(skill)>0){
                int remain=(int)Math.ceil(17*Math.min(1,snap.wheel().cooldown(skill)/(float)skill.cooldown));
                g.fill(x+1,y+17,x+1+remain,y+18,state.ink);
            }
        }
    }
}
