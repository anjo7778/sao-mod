package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Aincrad command ring. Cached antialiased glass discs and thin radial marks;
 * no filled wedges, shader changes, disk reads or frame-time texture creation.
 * Atlas cells are all within the exact uploaded dimensions. */
final class SkillWheelRenderer {
    private static final int TILE=128,ICON=64,ARC=64,STEPS=32;
    private static final ResourceLocation ART=id("command_ring_art");
    private static final ResourceLocation ICONS=id("command_ring_icons");
    private static final ResourceLocation COOLDOWN=id("command_ring_cooldown");
    private static final int ORBIT=0,GLASS=1,CORE=2,HALO=3,HOLLOW=4,OUTLINE=5,SELECTED=6,FIRST_DIRECTION=8;
    private static final int INK=0xff263e4b,WHITE=0xfff5fafc,MUTED=0xffc0d4de,CYAN=0xffc2e8f2,
        AMBER=0xffffc274,ORANGE=0xffeb9e47,GREEN=0xff8ce9bd,RED=0xffff9292;
    private static boolean installed;
    private SkillWheelRenderer(){}
    private static ResourceLocation id(String s){return ResourceLocation.fromNamespaceAndPath("sao","ui/"+s);}
    private static double clamp(double n){return Math.max(0,Math.min(1,n));}
    private static double line(double distance,double width){return clamp((width-Math.abs(distance))*64+.5);}
    private static int channel(double v){return (int)Math.round(255*clamp(v));}
    private static int abgr(double r,double g,double b,double a){return channel(a)<<24|channel(b)<<16|channel(g)<<8|channel(r);}
    static void prepare(){
        if(installed)return;
        var art=new NativeImage(4*TILE,4*TILE,true);
        var icons=new NativeImage(4*ICON,4*ICON,true);
        var cooldown=new NativeImage(8*ARC,5*ARC,true);
        for(int tile=0;tile<16;tile++)for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){
            double dx=(x+.5-TILE/2.0)/(TILE/2),dy=(y+.5-TILE/2.0)/(TILE/2),r=Math.hypot(dx,dy);
            double edge=clamp((.97-r)*64+.5),light=clamp(.5-dy*.48),alpha=0,red=1,green=1,blue=1;
            switch(tile){
                case ORBIT -> alpha=Math.max(.44*line(r-SkillWheelLayout.SLOT_CENTER,.006),.15*line(r-SkillWheelLayout.SLOT_CENTER+.035,.0035));
                case GLASS -> {
                    // Ivory ice glass: soft vertical gradient, pearly rim, and subtle edge reflection.
                    red=.83+.16*light;green=.91+.09*light;blue=.95+.05*light;
                    alpha=edge*.94;
                    if(r>.906&&r<.97){red=.98;green=1;blue=1;alpha=edge;}
                    else if(r>.86&&r<.90){red=.66;green=.80;blue=.86;}
                }
                case SELECTED -> {
                    red=1;green=.74+.23*light;blue=.40+.39*light;alpha=.98*edge;
                    if(r>.91){red=1;green=.95;blue=.83;alpha=edge;}
                }
                case CORE -> {
                    red=.075+.075*light;green=.14+.09*light;blue=.19+.12*light;alpha=edge*.84;
                    if(r>.925){red=.72;green=.86;blue=.92;alpha=edge*.82;}
                    else if(r>.85&&r<.872){red=.42;green=.63;blue=.73;alpha=edge*.50;}
                }
                case HALO -> alpha=.45*Math.exp(-Math.pow((r-.69)/.155,2))*clamp((1-r)*20);
                case HOLLOW -> {
                    red=.16;green=.25;blue=.31;alpha=edge*.42;
                    if(r>.91){red=.69;green=.83;blue=.89;alpha=edge*.72;}
                }
                case OUTLINE -> alpha=line(r-.94,.012);
                default -> {
                    double a=Math.atan2(dx,-dy)-(tile-FIRST_DIRECTION)*Math.PI/4;
                    double d=Math.abs(Math.atan2(Math.sin(a),Math.cos(a)));
                    // Separate thin selection arc, not a colored sector.
                    alpha=line(r-.973,.012)*clamp((.30-d)*75);
                }
            }
            if(alpha>0)art.setPixelRGBA(tile%4*TILE+x,tile/4*TILE+y,abgr(red,green,blue,alpha));
        }
        for(Skill skill:Skill.values()){
            int n=skill.ordinal();var plan=SkillIconPlan.of(skill);
            for(int y=0;y<ICON;y++)for(int x=0;x<ICON;x++){
                double distance=100;
                for(var s:plan.lines()){
                    double vx=s.x2()-s.x1(),vy=s.y2()-s.y1();
                    double t=clamp(((x+.5-s.x1())*vx+(y+.5-s.y1())*vy)/(vx*vx+vy*vy));
                    distance=Math.min(distance,Math.hypot(x+.5-s.x1()-t*vx,y+.5-s.y1()-t*vy));
                }
                double alpha=clamp(2.65-distance);
                if(alpha>0)icons.setPixelRGBA(n%4*ICON+x,n/4*ICON+y,abgr(1,1,1,alpha));
            }
        }
        // 33 cached circular countdown masks. Quantization is fine at icon size.
        for(int step=1;step<=STEPS;step++)for(int y=0;y<ARC;y++)for(int x=0;x<ARC;x++){
            double dx=(x+.5-ARC/2.0)/(ARC/2),dy=(y+.5-ARC/2.0)/(ARC/2),r=Math.hypot(dx,dy);
            double a=Math.atan2(dx,-dy);if(a<0)a+=2*Math.PI;
            double alpha=clamp((.035-Math.abs(r-.925))*32+.5);
            if(a<=step*2*Math.PI/STEPS&&alpha>0)
                cooldown.setPixelRGBA(step%8*ARC+x,step/8*ARC+y,abgr(1,1,1,alpha));
        }
        var m=Minecraft.getInstance().getTextureManager();
        // DynamicTexture takes ownership of the full-size images.
        var a=new DynamicTexture(art);var i=new DynamicTexture(icons);var c=new DynamicTexture(cooldown);
        m.register(ART,a);m.register(ICONS,i);m.register(COOLDOWN,c);
        // Linear filtering keeps circles and thin arcs smooth at GUI scales
        // where an atlas cell is much larger than its screen-space node.
        a.setFilter(true,false);i.setFilter(true,false);c.setFilter(true,false);
        installed=true;
    }
    private static void tint(GuiGraphics g,int color,float alpha){
        g.setColor(((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,alpha);
    }
    private static void art(GuiGraphics g,int tile,int x,int y,int radius,int color,float alpha){
        if(radius<1||alpha<=0)return;
        try{tint(g,color,alpha);g.blit(ART,x-radius,y-radius,2*radius,2*radius,tile%4*(float)TILE,tile/4*(float)TILE,TILE,TILE,4*TILE,4*TILE);}
        finally{g.setColor(1,1,1,1);}
    }
    static void icon(GuiGraphics g,Skill skill,int x,int y,int size,int color){
        icon(g,skill,x,y,size,color,1);
    }
    private static void icon(GuiGraphics g,Skill skill,int x,int y,int size,int color,float alpha){
        if(skill==null||size<=0||alpha<=0)return;
        prepare();int n=skill.ordinal();
        try{tint(g,color,alpha);g.blit(ICONS,x,y,size,size,n%4*64f,n/4*64f,64,64,256,256);}
        finally{g.setColor(1,1,1,1);}
    }
    static int radius(int w,int h){return Math.max(1,Math.min(128,Math.min(w/2-6,h/2-12)));}
    private static CombatNetwork.Snapshot lastSnapshot;
    private static long snapshotAt;
    private static CombatNetwork.Snapshot snapshot(){
        var c=Minecraft.getInstance();var s=CombatNetwork.snapshot();
        if(c.player==null||s==null||!s.available()||!s.owner().equals(c.player.getUUID())){lastSnapshot=null;return null;}
        if(s!=lastSnapshot){lastSnapshot=s;snapshotAt=System.nanoTime();}
        return s;
    }
    private enum State{
        EMPTY(0xff8499a4,"EMPTY"),LOCKED(0xff8a9ba5,"LOCKED"),UNKNOWN(MUTED,"SYNC"),
        WAIT(0xffa4bbc7,"WAIT"),COOLING(0xff698ca3,"COOLDOWN"),STAMINA(RED,"LOW STA"),
        READY(CYAN,"READY"),CONNECT(GREEN,"CONNECT"),QUEUED(GREEN,"QUEUED");
        final int ink;final String label;State(int ink,String label){this.ink=ink;this.label=label;}
    }
    private static State state(Skill skill,CombatNetwork.Snapshot s){
        if(skill==null)return State.EMPTY;
        if(s==null)return SkillWheelControls.learned(skill)?State.UNKNOWN:State.LOCKED;
        var w=s.wheel();
        if(w.queued(skill))return State.QUEUED;
        if(!w.learned(skill))return State.LOCKED;
        if(w.connects(skill))return State.CONNECT;
        if(w.ready(skill))return State.READY;
        if(s.stamina()<skill.move.cost)return State.STAMINA;
        if(w.cooldown(skill)>0)return State.COOLING;
        return State.WAIT;
    }
    private static double remaining(Skill skill,CombatNetwork.Snapshot s){
        if(skill==null||s==null)return 0;
        int ticks=s.wheel().cooldown(skill);
        // Smooth visual countdown only; never predicts readiness or grants a cast.
        return ticks==0?0:Math.max(1,ticks-Math.min(4,Math.max(0,(System.nanoTime()-snapshotAt)/50_000_000.0)));
    }
    private static String detail(State state,Skill skill,CombatNetwork.Snapshot s){
        if(state==State.COOLING)return String.format(java.util.Locale.ROOT,"%.1fs",Math.ceil(remaining(skill,s)/2)/10);
        return state.label;
    }
    private static String shortLabel(Skill skill){
        if(skill==null)return "Empty";
        return switch(skill){
            case HORIZONTAL->"Horiz.";case SLANT->"Slant";case VERTICAL->"Vert.";case SONIC_LEAP->"Sonic";
            case HORIZONTAL_SQUARE->"H. Sq.";case VERTICAL_SQUARE->"V. Sq.";case TWIN_FANG->"Fangs";
            case CROSS_SLASH->"Cross";case TEMPEST->"Tempest";case RISING_ARC->"Rising";case STARFALL->"Starfall";case ECLIPSE->"Eclipse";
        };
    }
    private static int alpha(int c,float a){return (Math.max(4,Math.min(255,Math.round((c>>>24)*a)))<<24)|(c&0xffffff);}
    private static void text(GuiGraphics g,String str,int x,int y,int max,int color,float opacity,boolean shadow){
        if(max<4||opacity<=0)return;
        var f=Minecraft.getInstance().font;var fitted=AincradType.fit(f,str,max);
        g.drawString(f,fitted,x-f.width(fitted)/2,y,alpha(color,opacity),shadow);
    }
    private static void countdown(GuiGraphics g,int x,int y,int r,int amount,int color,float fade){
        if(amount<=0||r<2)return;amount=Math.min(STEPS,amount);
        try{tint(g,color,fade);g.blit(COOLDOWN,x-r,y-r,2*r,2*r,amount%8*(float)ARC,amount/8*(float)ARC,ARC,ARC,8*ARC,5*ARC);}
        finally{g.setColor(1,1,1,1);}
    }
    private static void node(GuiGraphics g,int cx,int cy,int radius,int i,SkillFavorites favorites,
                             CombatNetwork.Snapshot snap,int selected,float opening,float selection,float fade,boolean editing){
        Skill skill=favorites.skill(i);State st=state(skill,snap);boolean chosen=i==selected;
        double spread=.86+.14*opening;
        int x=cx+(int)Math.round(SkillWheelLayout.offsetX(i,radius)*spread);
        int y=cy+(int)Math.round(SkillWheelLayout.offsetY(i,radius)*spread);
        int base=SkillWheelLayout.nodeRadius(radius),nr=base+(chosen?(int)Math.round(base*.10*selection):0);
        boolean muted=st==State.EMPTY||st==State.LOCKED,dim=st==State.COOLING||st==State.STAMINA||st==State.WAIT;
        if(chosen)art(g,HALO,x,y,nr+Math.max(3,nr/4),AMBER,fade*(.7f+.3f*selection));
        if(chosen)art(g,SELECTED,x,y,nr,WHITE,fade);
        else if(muted)art(g,HOLLOW,x,y,nr,WHITE,fade);
        else art(g,GLASS,x,y,nr,dim?0xffacc1cd:WHITE,fade);
        int color=chosen?INK:muted?MUTED:INK;
        int size=Math.max(6,Math.min(34,(int)(nr*1.26)));
        if(skill!=null)icon(g,skill,x-size/2,y-size/2+(nr>=15?2:0),size,color,fade*(muted?.57f:1));
        else text(g,"+",x,y-4,16,color,fade,false);
        if(nr>=13)text(g,Integer.toString(i+1),x,y-nr+4,16,color,fade,false);
        if(!editing&&skill!=null&&snap!=null){
            if(st==State.COOLING){
                int amount=(int)Math.ceil(STEPS*clamp(remaining(skill,snap)/skill.cooldown));
                countdown(g,x,y,nr+2,amount,chosen?WHITE:0xff588ba8,fade);
            }else if(st==State.CONNECT||st==State.QUEUED||st==State.STAMINA)
                art(g,OUTLINE,x,y,nr+2,st.ink,fade);
        }
        // Brief names retain fast combat recognition; tiny GUIs use icons and the focus readout.
        if(SkillWheelLayout.showLabel(radius)&&!chosen){
            int max=(int)(radius*.52);String label=shortLabel(skill);
            // Never render visual ellipses in the wheel. At small GUI scales,
            // the signature glyph is more useful than a truncated name.
            if(AincradType.width(Minecraft.getInstance().font,label)<=max)
                text(g,label,x,y+nr+2,max,muted?0xffadc2ce:WHITE,fade,true);
        }
    }
    static void draw(GuiGraphics g,int cx,int cy,int radius,SkillFavorites favorites,int selected,boolean editing,float fade){
        draw(g,cx,cy,radius,favorites,selected,editing,fade,1,1);
    }
    static void draw(GuiGraphics g,int cx,int cy,int radius,SkillFavorites favorites,int selected,boolean editing,float fade,float opening,float selection){
        prepare();var snap=snapshot();int orbit=(int)Math.round(radius*(.86+.14*opening));
        art(g,ORBIT,cx,cy,orbit,CYAN,.8f*fade);
        if(selected>=0&&selected<8)art(g,FIRST_DIRECTION+selected,cx,cy,radius,AMBER,fade*(.65f+.35f*selection));
        int core=SkillWheelLayout.coreRadius(radius),tw=Math.max(6,core*2-12);
        art(g,CORE,cx,cy,core,WHITE,fade);
        Skill skill=favorites.skill(selected);
        if(selected<0){
            if(core>=24){
                text(g,"SWORD",cx,cy-11,tw,MUTED,fade,false);
                text(g,editing?"FAVORITES":"SKILLS",cx,cy+1,tw,WHITE,fade,false);
            }else if(core>=9)text(g,"+",cx,cy-4,tw,WHITE,fade,false);
        }else if(skill==null){
            if(core>=17){text(g,"SLOT "+(selected+1),cx,cy-10,tw,WHITE,fade,false);text(g,"EMPTY",cx,cy+2,tw,MUTED,fade,false);}
        }else{
            State st=state(skill,snap);
            if(core>=25){
                int size=Math.min(32,(int)(core*.86));
                icon(g,skill,cx-size/2,cy-size+5,size,AMBER,fade);
                text(g,detail(st,skill,snap),cx,cy+9,tw,st==State.COOLING?WHITE:st.ink,fade,false);
            }else if(core>=10)icon(g,skill,cx-core/2,cy-core/2,core,AMBER,fade);
        }
        for(int i=0;i<8;i++)if(i!=selected)node(g,cx,cy,radius,i,favorites,snap,selected,opening,selection,fade,editing);
        if(selected>=0&&selected<8)node(g,cx,cy,radius,selected,favorites,snap,selected,opening,selection,fade,editing);
    }
    static void focusPanel(GuiGraphics g,SkillWheelLayout layout,SkillFavorites favorites,int selected,String binding,boolean test,float fade){
        int cx=layout.cx(),y=layout.panelY(),w=layout.panelWidth();
        Skill skill=favorites.skill(selected);var snap=snapshot();
        // No title at the screen top: leave health, boss bars and external
        // mod indicators alone. Neutral centre already names this interface.
        String title=skill==null?(selected<0?"Flick to choose":"Empty favorite"):SkillWheelControls.label(skill);
        if(layout.compact()&&skill!=null)title+="  /  "+detail(state(skill,snap),skill,snap);
        String info=skill==null?binding+" + 1-8  |  Center cancels":skill.move.cost+" STA   ·   "+skill.move.hits+(skill.move.hits==1?" hit":" hits")+"   ·   Release "+binding;
        var font=Minecraft.getInstance().font;
        int half=Math.min(w/2,Math.max(40,Math.max(AincradType.width(font,title),layout.hints()?AincradType.width(font,info):0)/2+9));
        int height=layout.hints()?28:18;
        // Small rounded translucent plaque, fitted to the text, not a
        // full-screen modal. Keep text readable over snow, lava and daylight.
        for(int row=0;row<height;row++){
            int inset=Math.max(0,4-Math.min(row,height-1-row));
            g.fill(cx-half+inset,y+row,cx+half-inset,y+row+1,alpha(0xc91b303c,fade));
        }
        g.fill(cx-22,y,cx+22,y+1,alpha(selected>=0?AMBER:CYAN,.9f*fade));
        text(g,title,cx,y+4,half*2-10,selected>=0?AMBER:WHITE,fade,false);
        if(layout.hints())text(g,info,cx,y+16,half*2-10,WHITE,fade,false);
    }
    static void hud(GuiGraphics g,SkillFavorites favorites){
        if(g.guiHeight()<155||g.guiWidth()<175)return;
        var snap=snapshot();if(snap==null)return;prepare();
        int step=21,start=g.guiWidth()/2-step*8/2,y=g.guiHeight()-50;
        for(int i=0;i<8;i++){
            Skill skill=favorites.skill(i);if(skill==null)continue;
            int x=start+i*step+9;State st=state(skill,snap);
            art(g,HOLLOW,x,y+9,10,WHITE,1);
            icon(g,skill,x-7,y+2,14,st.ink);
            if(st==State.COOLING)countdown(g,x,y+9,10,(int)Math.ceil(STEPS*clamp(remaining(skill,snap)/skill.cooldown)),CYAN,1);
        }
    }
}
