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
    private static final ResourceLocation CORE=ResourceLocation.fromNamespaceAndPath("sao","ui/skill_wheel_core");
    private static boolean installed;
    private static final int INK=0xffe8f4fa,MUTED=0xffa1b6c4,BLUE=0xff8bd9ff,GOLD=0xffffda94,RED=0xffff8585,GREEN=0xff9ce9bb;
    private SkillWheelRenderer(){}
    static void prepare(){
        if(installed)return;
        try(var ring=new NativeImage(TILE*4,TILE*4,true);var icons=new NativeImage(ICON*4,ICON*4,true);var core=new NativeImage(TILE,TILE,true)){
            for(int slot=0;slot<8;slot++)for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){
                double dx=(x+.5-TILE/2.0)/(TILE/2),dy=(y+.5-TILE/2.0)/(TILE/2),rad=Math.hypot(dx,dy);
                double angle=Math.atan2(dx,-dy)-slot*Math.PI/4;
                double delta=Math.abs(Math.atan2(Math.sin(angle),Math.cos(angle)));
                // Crisp inset sectors; soften corners and separate the edge
                // mask so selected/readiness colors never muddy the glyphs.
                double inner=rad-SkillWheelLayout.INNER,outer=SkillWheelLayout.OUTER-rad;
                double side=rad*(Math.PI/8-.032-delta);
                double boundary=Math.min(Math.min(inner,outer),side);
                if(boundary<=-.007)continue;
                int alpha=(int)(255*Math.max(0,Math.min(1,boundary*128+.5)));
                double band=Math.exp(-Math.pow((rad-.90)/.15,2));
                int v=(int)(185+38*band+18*(1-delta/(Math.PI/8)));
                int px=slot%4*TILE+x,py=slot/4*TILE+y;
                ring.setPixelRGBA(px,py,(alpha<<24)|(v<<16)|(v<<8)|v);
                // Inner/outer rims and the thin outer instrument arc.
                double outline=Math.max(0,1-Math.max(0,boundary)*85);
                double arc=Math.max(0,1-Math.abs(rad-.941)*190);
                int edge=(int)(alpha*Math.max(outline*.77,arc*.50));
                ring.setPixelRGBA(px,py+2*TILE,(edge<<24)|0xffffff);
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
                    // Antialiased line core with a restrained soft halo,
                    // readable at low GUI resolution without noisy pixels.
                    double solid=Math.max(0,Math.min(1,3.1-best));
                    double halo=Math.max(0,Math.min(1,(5.2-best)/3.5))*.27;
                    int alpha=(int)(255*Math.max(solid,halo));
                    int v=best<=2.5?255:190;
                    icons.setPixelRGBA(slot%4*ICON+x,slot/4*ICON+y,(alpha<<24)|(v<<16)|(v<<8)|v);
                }
            }
            for(int y=0;y<TILE;y++)for(int x=0;x<TILE;x++){
                double dx=(x+.5-TILE/2.0)/(TILE/2),dy=(y+.5-TILE/2.0)/(TILE/2),rad=Math.hypot(dx,dy);
                if(rad>1)continue;
                int alpha=(int)(255*Math.min(1,(1-rad)*128));
                // Cache a solid, dark glass centre with two fine silver rings.
                int red=17+(int)(8*(1-rad)),green=29+(int)(10*(1-rad)),blue=42+(int)(12*(1-rad));
                if(rad>.958){red=110;green=149;blue=170;}
                else if(rad>.89&&rad<.906){red=48;green=81;blue=101;}
                core.setPixelRGBA(x,y,(alpha<<24)|(blue<<16)|(green<<8)|red);
            }
            // DynamicTexture owns its own images, not the temporary builders.
            var ringCopy=new NativeImage(TILE*4,TILE*2,true);ringCopy.copyFrom(ring);
            var iconCopy=new NativeImage(ICON*4,ICON*4,true);iconCopy.copyFrom(icons);
            var coreCopy=new NativeImage(TILE,TILE,true);coreCopy.copyFrom(core);
            var manager=Minecraft.getInstance().getTextureManager();
            manager.register(RING,new DynamicTexture(ringCopy));manager.register(ICONS,new DynamicTexture(iconCopy));manager.register(CORE,new DynamicTexture(coreCopy));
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
    static int radius(int w,int h){return Math.max(1,Math.min(132,Math.min(w/2-6,h/2-12)));}
    private static CombatNetwork.Snapshot snapshot(){
        var c=Minecraft.getInstance();var s=CombatNetwork.snapshot();
        return c.player!=null&&s!=null&&s.available()&&s.owner().equals(c.player.getUUID())?s:null;
    }
    private enum State{
        EMPTY(0xff192731,0xff71848e,"EMPTY"), LOCKED(0xff202e39,0xff9aadb8,"LOCKED"),
        UNKNOWN(0xff273847,MUTED,"SYNC"), WAIT(0xff263744,MUTED,"WAIT"),
        COOLDOWN(0xff293a47,0xffa1b6c4,"COOLDOWN"), STAMINA(0xff482d35,RED,"LOW STA"),
        READY(0xff284d63,0xffb9edff,"READY"), CONNECT(0xff254c43,GREEN,"CONNECT"),
        QUEUED(0xff53432f,GOLD,"QUEUED");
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
        // Readiness is authoritative: Creative test mode may waive stamina.
        if(w.ready(skill))return State.READY;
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
    private static void center(GuiGraphics g,String text,int x,int y,int max,int color){
        var f=Minecraft.getInstance().font;
        g.drawCenteredString(f,AincradType.fit(f,text,max),x,y,color);
    }
    private static void sector(GuiGraphics g,int cx,int cy,int r,int i,State state,boolean selected,float fade){
        try{
            tint(g,selected?0xffd49b48:state.fill,Math.min(1,.92f*fade));
            g.blit(RING,cx-r,cy-r,2*r,2*r,(i%4)*256f,(i/4)*256f,256,256,1024,1024);
            tint(g,selected?0xffffe0a1:state.ink,selected?fade:.55f*fade);
            g.blit(RING,cx-r,cy-r,2*r,2*r,(i%4)*256f,(i/4+2)*256f,256,256,1024,1024);
        }finally{g.setColor(1,1,1,1);}
    }
    static void draw(GuiGraphics g,int cx,int cy,int radius,SkillFavorites favorites,int selected,boolean editing,float fade){
        prepare();var snap=snapshot();
        for(int i=0;i<8;i++)if(i!=selected)sector(g,cx,cy,radius,i,state(favorites.skill(i),snap),false,fade);
        if(selected>=0&&selected<8)sector(g,cx,cy,radius,selected,state(favorites.skill(selected),snap),true,fade);
        for(int i=0;i<8;i++){
            Skill skill=favorites.skill(i);State st=state(skill,snap);boolean chosen=i==selected;
            int x=cx+SkillWheelLayout.offsetX(i,radius),y=cy+SkillWheelLayout.offsetY(i,radius);
            int size=SkillWheelLayout.iconSize(radius),tw=Math.max(8,(int)(radius*.49));
            boolean label=SkillWheelLayout.showLabel(radius);
            int ink=chosen?0xff182833:st.ink, nameInk=chosen?0xff182833:INK;
            // A single number and a large signature glyph per sector.
            // Status prose lives in the centre/panel, never all eight wedges.
            if(radius>=35)center(g,Integer.toString(i+1),x,y-size/2-9,16,ink);
            if(skill!=null)icon(g,skill,x-size/2,y-size/2-(label?3:0),size,ink);
            else center(g,"+",x,y-4,16,ink);
            if(label)center(g,slotName(skill,tw),x,y+size/2-1,tw,nameInk);
            // Tiny cooldown meter: distinguish unavailable slots without
            // relying on color or shrinking names to fit extra sentences.
            if(!editing&&skill!=null&&radius>=60&&snap!=null&&st==State.COOLDOWN){
                int w=Math.max(7,size-7),yy=y+size/2+(label?8:3);
                int progress=(int)Math.ceil(w*Math.min(1,snap.wheel().cooldown(skill)/(float)skill.cooldown));
                g.fill(x-w/2,yy,x-w/2+w,yy+2,0xff16242d);
                g.fill(x-w/2,yy,x-w/2+progress,yy+2,ink);
            }
        }
        int core=Math.max(1,(int)(radius*.445)),tw=Math.max(4,core*2-12);
        g.blit(CORE,cx-core,cy-core,core*2,core*2,0,0,256,256,256,256);
        Skill skill=favorites.skill(selected);
        if(selected<0){
            if(core>=25){
                center(g,editing?"FAVORITES":"SWORD",cx,cy-11,tw,MUTED);
                center(g,editing?"Pick slot":"SKILLS",cx,cy+1,tw,INK);
            }else if(core>=12)center(g,"+",cx,cy-4,tw,INK);
        }else if(skill==null){
            if(core>=19){center(g,"SLOT "+(selected+1),cx,cy-10,tw,GOLD);center(g,"EMPTY",cx,cy+2,tw,MUTED);}
        }else{
            State st=state(skill,snap);
            if(core>=29){
                int size=Math.min(23,core-9);
                icon(g,skill,cx-size/2,cy-size-3,size,GOLD);
                center(g,detail(st,skill,snap),cx,cy-1,tw,st.ink);
                center(g,skill.move.cost+" STA",cx,cy+10,tw,INK);
            }else if(core>=14)center(g,Integer.toString(selected+1),cx,cy-4,tw,GOLD);
        }
    }
    static void focusPanel(GuiGraphics g,SkillWheelLayout layout,SkillFavorites favorites,int selected,String binding,boolean test){
        int cx=layout.cx(),y=layout.panelY(),w=layout.panelWidth(),x=cx-w/2;
        var snap=snapshot();Skill skill=favorites.skill(selected);State st=state(skill,snap);
        if(layout.title())center(g,test?"SWORD SKILLS  /  TEST":"SWORD SKILLS",cx,layout.titleY(),w,0xffd5eaf4);
        boolean compact=!layout.hints();
        int height=compact?18:28;
        g.fill(x+3,y,x+w-3,y+height,0xf01a2b38);
        g.fill(x,y+3,x+w,y+height-3,0xf01a2b38);
        g.fill(x+4,y,x+w-4,y+1,selected>=0?GOLD:0xff6f9aad);
        String title=skill==null?(selected<0?"Choose a technique":"Empty favorite"):SkillWheelControls.label(skill);
        if(skill!=null)title+="  /  "+detail(st,skill,snap);
        center(g,title,cx,y+3,w-10,selected>=0?GOLD:INK);
        if(!compact)center(g,selected<0?"Flick  |  "+binding+" + 1-8  |  Center cancels":
            "Release "+binding+" to cast  |  ESC cancels",cx,y+15,w-10,MUTED);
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
