package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.MasteryNetwork;
import dev.anjo7778.sao.simulation.WeaponMasteryTree;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Allocation;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Node;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Status;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Native, non-pausing tree. Every purchase is acknowledged by the authoritative server. */
public final class WeaponMasteryScreen extends Screen {
    private static final int INK=0xff354a55,MUTED=0xff687f8a,FAINT=0xff8699a1;
    private static final int PAPER=0xf0edf4f4,WHITE=0xfffbfdfc,EDGE=0xffbfced2;
    private static final int BLUE=0xff6f9cac,BLUE_LIGHT=0xffdceaf0,ORANGE=0xffdda13a;
    private static final int LEARNED=0xff4f9297,LOCKED=0xffd3dde0;
    private static final int REFRESH_TICKS=20,PURCHASE_TIMEOUT=100;
    private final Screen parent;
    private final Map<String,NodeButton> nodeButtons=new LinkedHashMap<>();
    private String selectedId="sao:sword_fundamentals";
    private ActionButton purchaseButton;
    private ClientLevel boundLevel;
    private ClientPacketListener boundConnection;
    private UUID boundOwner;
    private MasteryNetwork.Snapshot initialSnapshot,lastSeen,snapshot;
    private int age,lastRequest=-REFRESH_TICKS,pendingAt=-1,feedbackUntil;
    private long pendingRevision;
    private String feedback="";
    private boolean bound,compact;
    private int panelX,panelY,panelW,panelH,headerH,summaryH,footerY;
    private int treeX,treeY,treeW,treeH,detailX,detailY,detailW,detailH;

    public WeaponMasteryScreen(){this(null);}
    public WeaponMasteryScreen(Screen parent){super(Component.literal("Weapon Mastery"));this.parent=parent;}

    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){}

    @Override protected void init(){
        if(minecraft==null||minecraft.player==null||minecraft.level==null)return;
        if(!bound){
            bound=true;boundLevel=minecraft.level;boundConnection=minecraft.getConnection();
            boundOwner=minecraft.player.getUUID();
            // A snapshot already cached when this screen opens may belong to a previous world.
            initialSnapshot=MasteryNetwork.clientSnapshot();lastSeen=initialSnapshot;snapshot=null;
        }
        layout();clearWidgets();nodeButtons.clear();
        int columns=3;
        int gap=compact?7:10;
        int cardW=Math.max(32,Math.min(compact?126:132,(treeW-16-gap*(columns-1))/columns));
        int cardH=compact?Math.max(17,Math.min(34,(treeH-12)/3)):Math.max(32,Math.min(54,(treeH-54)/3));
        int rowGap=Math.max(4,(treeH-cardH*3)/(compact?2:4));
        int contentW=cardW*3+gap*2,contentH=cardH*3+rowGap*2;
        int originX=treeX+(treeW-contentW)/2,originY=treeY+(treeH-contentH)/2;
        for(Node node:WeaponMasteryTree.nodes()){
            NodeButton button=new NodeButton(node,originX+node.column()*(cardW+gap),
                originY+node.row()*(cardH+rowGap),cardW,cardH);
            nodeButtons.put(node.id(),addRenderableWidget(button));
        }
        int buttonH=compact?18:22,buttonY=footerY+(compact?4:5);
        addRenderableWidget(new ActionButton(panelX+8,buttonY,compact?48:64,buttonH,
            Component.literal("Back"),button->onClose(),false));
        int buyW=compact?Math.min(142,panelW-80):166;
        purchaseButton=addRenderableWidget(new ActionButton(panelX+panelW-buyW-8,buttonY,buyW,buttonH,
            Component.literal("Research"),button->purchaseSelected(),true));
        refreshWidgets();requestSnapshot();
    }

    private void layout(){
        compact=width<560||height<300;
        int margin=compact?6:12;
        panelW=Math.min(760,Math.max(1,width-margin*2));
        panelH=Math.min(430,Math.max(1,height-margin*2));
        panelX=(width-panelW)/2;panelY=(height-panelH)/2;
        headerH=compact?22:34;summaryH=compact?25:38;
        footerY=panelY+panelH-(compact?26:32);
        if(compact){
            detailH=height<220?20:height<280?51:61;
            detailX=panelX+8;detailW=panelW-16;detailY=footerY-detailH-4;
            treeX=panelX+4;treeY=panelY+headerH+summaryH+1;
            treeW=panelW-8;treeH=detailY-treeY-4;
        }else{
            detailW=Math.min(230,Math.max(190,panelW/3));
            detailX=panelX+panelW-detailW-10;detailY=panelY+headerH+summaryH+8;
            detailH=footerY-detailY-8;
            treeX=panelX+8;treeY=detailY;treeW=detailX-treeX-10;treeH=detailH;
        }
    }

    @Override public void tick(){
        super.tick();age++;
        if(!sameSession()){
            if(minecraft!=null)minecraft.setScreen(null);
            return;
        }
        pollSnapshot();
        if(pendingAt>=0&&age-pendingAt>=PURCHASE_TIMEOUT){
            pendingAt=-1;feedback="No response yet. Refreshing mastery...";feedbackUntil=age+100;
            refreshWidgets();
        }
        if(age-lastRequest>=REFRESH_TICKS)requestSnapshot();
        if(age%20==0)refreshWidgets();
    }

    private boolean sameSession(){
        return bound&&boundConnection!=null&&minecraft!=null&&minecraft.player!=null&&minecraft.player.isAlive()
            &&minecraft.level==boundLevel&&minecraft.getConnection()==boundConnection
            &&boundOwner.equals(minecraft.player.getUUID());
    }

    private void requestSnapshot(){
        if(sameSession()&&age-lastRequest>=10){lastRequest=age;MasteryNetwork.request();}
    }

    private void pollSnapshot(){
        MasteryNetwork.Snapshot candidate=MasteryNetwork.clientSnapshot();
        if(candidate==lastSeen)return;
        lastSeen=candidate;
        if(candidate==null||candidate==initialSnapshot||!sameSession()||!boundOwner.equals(candidate.owner())){
            snapshot=null;refreshWidgets();return;
        }
        snapshot=candidate;
        if(pendingAt>=0&&(candidate.allocation().revision()!=pendingRevision||!candidate.feedback().isBlank()))pendingAt=-1;
        if(!candidate.feedback().isBlank()){feedback=candidate.feedback();feedbackUntil=age+100;}
        refreshWidgets();
    }

    /** Probe and accessibility hooks expose the production controls; they never alter progression. */
    public Button nodeButton(String id){return nodeButtons.get(id);}
    public Button purchaseButton(){return purchaseButton;}
    public String selectedNodeId(){return selectedId;}
    public boolean ready(){return sameSession()&&snapshot!=null&&boundOwner.equals(snapshot.owner());}
    public MasteryNetwork.Snapshot displayedSnapshot(){return ready()?snapshot:null;}
    public boolean pendingPurchase(){return pendingAt>=0;}
    public void selectNode(String id){
        if(WeaponMasteryTree.node(id)==null)return;
        selectedId=id;refreshWidgets();
    }

    private void purchaseSelected(){
        pollSnapshot();Node node=selectedNode();
        if(node==null||!canPurchase(node))return;
        pendingAt=age;pendingRevision=snapshot.allocation().revision();
        feedback="Researching "+node.title()+"...";feedbackUntil=age+PURCHASE_TIMEOUT;
        refreshWidgets();
        MasteryNetwork.purchase(node.id(),pendingRevision);
    }

    private Node selectedNode(){return WeaponMasteryTree.node(selectedId);}
    private Allocation allocation(){return ready()?snapshot.allocation():WeaponMasteryTree.EMPTY;}
    private int rank(Node node){return allocation().rank(node.id());}
    private boolean canPurchase(Node node){
        return ready()&&snapshot.available()&&snapshot.backendReady()&&pendingAt<0
            &&WeaponMasteryTree.eligibility(snapshot.allocation(),snapshot.swordMastery(),node.id())==Status.PURCHASED;
    }

    private void refreshWidgets(){
        Node selected=selectedNode();
        if(purchaseButton!=null&&selected!=null){
            String label=pendingAt>=0?"Researching...":ready()&&rank(selected)>=selected.maxRank()?"Fully researched"
                :"Research ("+selected.cost()+" "+(selected.cost()==1?"point":"points")+")";
            purchaseButton.setMessage(Component.literal(label));purchaseButton.active=canPurchase(selected);
            purchaseButton.setTooltip(Tooltip.create(Component.literal(purchaseReason(selected))));
        }
        for(NodeButton button:nodeButtons.values()){
            Node node=button.node;
            String rankText=ready()?rank(node)+" / "+node.maxRank():"waiting for server";
            String information=node.title()+"\nRank "+rankText+"\n"+node.description()
                +"\nCost: "+node.cost()+" point"+(node.cost()==1?"":"s")+" per rank"
                +"\nRequires Sword mastery "+node.minMastery()+prerequisiteText(node,"\nRequires ")
                +"\n"+conditionText(node)+"\nNative one-handed swords; empty offhand."
                +"\n"+purchaseReason(node);
            button.setMessage(Component.literal(information.replace('\n', ' ')));
            button.setTooltip(Tooltip.create(Component.literal(information)));
        }
    }

    private String purchaseReason(Node node){
        if(!ready())return "Synchronizing sword mastery with the server...";
        if(!snapshot.available())return "Sword research is available on an unlocked Aincrad floor.";
        if(!snapshot.backendReady())return "Epic Fight must be ready before researching sword passives.";
        if(pendingAt>=0)return "Waiting for the server to confirm your research.";
        return switch(WeaponMasteryTree.eligibility(snapshot.allocation(),snapshot.swordMastery(),node.id())){
            case PURCHASED->"Ready to research. Costs "+node.cost()+" point"+(node.cost()==1?".":"s.");
            case MAX_RANK->"Every rank of this research is learned.";
            case MASTERY_REQUIRED->"Requires Sword mastery level "+node.minMastery()+".";
            case PREREQUISITE->prerequisiteText(node,"Requires ")+".";
            case NO_POINTS->"Earn more Sword mastery to gain research points.";
            case INVALID_STATE->"This saved allocation cannot be changed.";
            case STALE->"The tree changed. Review the current ranks.";
            case UNKNOWN_NODE->"This research is unavailable.";
        };
    }

    private String prerequisiteText(Node node,String prefix){
        if(node.prerequisites().isEmpty())return "";
        StringBuilder result=new StringBuilder(prefix);
        for(var entry:node.prerequisites().entrySet()){
            if(result.length()>prefix.length())result.append(", ");
            Node prerequisite=WeaponMasteryTree.node(entry.getKey());
            result.append(prerequisite==null?entry.getKey():shortTitle(prerequisite)).append(" ").append(entry.getValue());
        }
        return result.toString();
    }

    private double healthFraction(){
        if(minecraft==null||minecraft.player==null)return 0;
        return Math.max(0,Math.min(1,minecraft.player.getHealth()/Math.max(1.0,minecraft.player.getMaxHealth())));
    }
    private boolean conditionMet(Node node){
        return switch(node.condition()){
            case ALWAYS->true;case HEALTHY->healthFraction()>=.75;case WOUNDED->healthFraction()<=.35;
        };
    }
    private String conditionText(Node node){
        return switch(node.condition()){
            case ALWAYS->"Any health";
            case HEALTHY->"Health >= 75% "+(conditionMet(node)?"(met)":"(not met)");
            case WOUNDED->"Health <= 35% "+(conditionMet(node)?"(met)":"(not met)");
        };
    }
    private String currentBonus(){
        return ready()?percent(WeaponMasteryTree.bonus(snapshot.allocation(),snapshot.swordMastery(),healthFraction())):"--";
    }

    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(sameSession()?parent:null);}

    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        pollSnapshot();
        graphics.fill(0,0,width,height,0x6b142631);
        panel(graphics,panelX,panelY,panelW,panelH,PAPER);
        drawHeader(graphics);drawSummary(graphics);
        if(!compact){
            graphics.fill(treeX,treeY,treeX+treeW,treeY+treeH,0x45ffffff);
            text(graphics,"SWORD RESEARCH",treeX+10,treeY+7,MUTED,treeW-20);
            text(graphics,"Lines show required research ranks",treeX+10,treeY+treeH-13,FAINT,treeW-20);
            panel(graphics,detailX,detailY,detailW,detailH,0x90ffffff);
        }
        drawConnectors(graphics);drawDetails(graphics);drawFooter(graphics);
        super.render(graphics,mouseX,mouseY,partialTick);
    }

    private void drawHeader(GuiGraphics graphics){
        graphics.fill(panelX+1,panelY+1,panelX+panelW-1,panelY+headerH,0x90ffffff);
        graphics.fill(panelX+1,panelY+headerH-1,panelX+panelW-1,panelY+headerH,EDGE);
        int labelY=panelY+(compact?7:12);
        // The emblem is native geometry, matching the simple line work of the Aincrad menu.
        int sx=panelX+12,sy=labelY-2;
        graphics.fill(sx+4,sy,sx+6,sy+10,BLUE);graphics.fill(sx+1,sy+9,sx+9,sy+11,BLUE);
        graphics.fill(sx+4,sy+11,sx+6,sy+15,ORANGE);
        text(graphics,"Weapon Mastery",panelX+28,labelY,INK,panelW-104);
        String chip="SWORD";int chipW=font.width(chip)+14,chipX=panelX+panelW-chipW-10;
        graphics.fill(chipX,labelY-3,chipX+chipW,labelY+11,BLUE_LIGHT);
        text(graphics,chip,chipX+7,labelY,INK,chipW-14);
    }

    private void drawSummary(GuiGraphics graphics){
        int x=panelX+10,y=panelY+headerH+4,w=panelW-20;
        String level=ready()?"Sword Lv. "+number(snapshot.swordMastery()):"Sword mastery";
        String points=ready()?number(snapshot.points())+" point"+(snapshot.points()==1?"":"s"):"Syncing...";
        text(graphics,level,x,y,INK,w/2);
        rightText(graphics,points,x+w,y,ready()&&snapshot.points()>0?0xffa66e1e:MUTED,w/2);
        String xp=ready()?number(snapshot.swordXp())+" Sword XP":"Waiting for server data";
        String bonus=ready()?"At this HP: +"+currentBonus():"Bonus: --";
        text(graphics,xp,x,y+(compact?11:14),MUTED,w/2);
        rightText(graphics,bonus,x+w,y+(compact?11:14),BLUE,w/2);
        int barY=panelY+headerH+summaryH-2;
        graphics.fill(x,barY,x+w,barY+2,LOCKED);
        if(ready()){
            double levelNumber=snapshot.swordMastery();
            double into=snapshot.swordXp()-25d*(levelNumber-1)*levelNumber;
            double progress=Math.max(0,Math.min(1,into/(50d*levelNumber)));
            graphics.fill(x,barY,x+(int)Math.round(w*progress),barY+2,BLUE);
        }
    }

    private void drawConnectors(GuiGraphics graphics){
        // Locked lines first; fulfilled prerequisites remain visible at shared branch junctions.
        for(boolean learned:new boolean[]{false,true})for(Node node:WeaponMasteryTree.nodes()){
            for(var prerequisite:node.prerequisites().entrySet()){
                boolean fulfilled=ready()&&allocation().rank(prerequisite.getKey())>=prerequisite.getValue();
                if(fulfilled!=learned)continue;
                Button from=nodeButtons.get(prerequisite.getKey()),to=nodeButtons.get(node.id());
                if(from==null||to==null)continue;
                int x1=from.getX()+from.getWidth()/2,y1=from.getY()+from.getHeight();
                int x2=to.getX()+to.getWidth()/2,y2=to.getY(),middle=(y1+y2)/2;
                int color=fulfilled?BLUE:EDGE;
                graphics.fill(x1,y1,x1+1,middle+1,color);
                graphics.fill(Math.min(x1,x2),middle,Math.max(x1,x2)+1,middle+1,color);
                graphics.fill(x2,middle,x2+1,y2,color);
            }
        }
    }

    private void drawDetails(GuiGraphics graphics){
        Node node=selectedNode();if(node==null)return;
        String ranks=ready()?rank(node)+"/"+node.maxRank():"--/"+node.maxRank();
        if(compact){
            graphics.fill(detailX,detailY-2,detailX+detailW,detailY-1,EDGE);
            text(graphics,node.title()+"  "+ranks,detailX,detailY,INK,detailW);
            String effect="+"+percent(node.damagePerRank())+" / rank  |  "+conditionText(node);
            if(detailH<=20){
                text(graphics,age<feedbackUntil?feedback:effect,detailX,detailY+10,
                    age<feedbackUntil?0xff98651d:MUTED,detailW);
            }else{
                text(graphics,effect,detailX,detailY+11,MUTED,detailW);
                String needs="Needs Sword Lv. "+node.minMastery()+prerequisiteText(node," + ");
                text(graphics,needs,detailX,detailY+22,MUTED,detailW);
                text(graphics,age<feedbackUntil?feedback:purchaseReason(node),detailX,detailY+35,
                    canPurchase(node)?LEARNED:MUTED,detailW);
                if(detailH>=60)text(graphics,"Learned bonus at your current health: +"+currentBonus(),
                    detailX,detailY+47,BLUE,detailW);
            }
            return;
        }
        int x=detailX+10,y=detailY+10,w=detailW-20;
        text(graphics,"SELECTED RESEARCH",x,y,MUTED,w);y+=15;
        text(graphics,node.title(),x,y,INK,w);y+=14;
        text(graphics,"Rank "+ranks+"  |  "+node.cost()+" point"+(node.cost()==1?"":"s")+" per rank",x,y,MUTED,w);y+=17;
        y=wrapped(graphics,node.description(),x,y,w,INK,3)+8;
        y=wrapped(graphics,"Requires Sword Lv. "+node.minMastery()+prerequisiteText(node," + "),x,y,w,MUTED,2)+8;
        text(graphics,conditionText(node),x,y,conditionMet(node)?LEARNED:MUTED,w);y+=12;
        text(graphics,"Your health: "+Math.round(healthFraction()*100)+"%",x,y,MUTED,w);y+=15;
        double effect=ready()&&snapshot.available()&&snapshot.backendReady()&&healthFraction()>0&&conditionMet(node)
            &&WeaponMasteryTree.valid(snapshot.allocation(),snapshot.swordMastery())?rank(node)*node.damagePerRank():0;
        if(y+9<detailY+detailH-5)text(graphics,"This node now: +"+percent(effect)+" damage",x,y,BLUE,w);
        String scope="For native one-handed sword attacks with an empty offhand. Epic Fight owns every animation.";
        int scopeLines=font.split(Component.literal(scope),w).size();
        if(y+28+scopeLines*10<=detailY+detailH-6){
            graphics.fill(x,y+19,x+w,y+20,EDGE);
            wrapped(graphics,scope,x,y+28,w,MUTED,scopeLines);
        }
    }

    private void drawFooter(GuiGraphics graphics){
        graphics.fill(panelX+1,footerY,panelX+panelW-1,footerY+1,EDGE);
        if(!compact){
            String status=age<feedbackUntil?feedback:purchaseReason(selectedNode());
            int x=panelX+82,w=purchaseButton.getX()-x-10;
            text(graphics,status,x,footerY+11,age<feedbackUntil?0xff98651d:MUTED,w);
        }
    }

    private int wrapped(GuiGraphics graphics,String value,int x,int y,int maxWidth,int color,int maxLines){
        int line=0;
        for(var part:font.split(Component.literal(value),maxWidth)){
            if(line++>=maxLines)break;
            graphics.drawString(font,part,x,y,color,false);y+=10;
        }
        return y;
    }
    private void text(GuiGraphics graphics,String value,int x,int y,int color,int maxWidth){
        if(maxWidth<1)return;
        String fitted=value;
        if(font.width(fitted)>maxWidth){
            int room=maxWidth-font.width("...");
            fitted=room>0?font.plainSubstrByWidth(fitted,room)+"...":"";
        }
        graphics.drawString(font,fitted,x,y,color,false);
    }
    private void rightText(GuiGraphics graphics,String value,int right,int y,int color,int maxWidth){
        text(graphics,value,right-Math.min(maxWidth,font.width(value)),y,color,maxWidth);
    }
    private static String number(long value){return String.format(Locale.ROOT,"%,d",value);}
    private static String percent(double value){return Math.round(value*100)+"%";}
    private static String shortTitle(Node node){
        return node.id().equals("sao:sword_fundamentals")?"Fundamentals":node.title();
    }
    private static void panel(GuiGraphics graphics,int x,int y,int w,int h,int color){
        graphics.fill(x+2,y+3,x+w+2,y+h+3,0x28445a66);
        graphics.fill(x,y,x+w,y+h,color);
        graphics.fill(x,y,x+w,y+1,WHITE);graphics.fill(x,y,x+1,y+h,WHITE);
        graphics.fill(x+w-1,y,x+w,y+h,EDGE);graphics.fill(x,y+h-1,x+w,y+h,EDGE);
    }

    private final class NodeButton extends Button {
        private final Node node;
        private NodeButton(Node node,int x,int y,int w,int h){
            super(x,y,w,h,Component.literal(node.title()),button->selectNode(node.id()),DEFAULT_NARRATION);this.node=node;
        }
        @Override protected void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean selected=selectedId.equals(node.id()),hover=isHoveredOrFocused();
            int learned=rank(node),border=selected||hover?ORANGE:learned>0?BLUE:EDGE;
            graphics.fill(x+1,y+2,x+w+1,y+h+2,0x183e5865);
            graphics.fill(x,y,x+w,y+h,border);
            graphics.fill(x+1,y+1,x+w-1,y+h-1,selected?0xfffff5df:learned>0?0xffe1eff0:canPurchase(node)?0xffe8f2f5:0xffedf1f1);
            if(selected)graphics.fill(x,y,x+3,y+h,ORANGE);
            int textY=h>=34?y+6:y+(h-9)/2-1;
            text(graphics,shortTitle(node),x+6,textY,learned>0||canPurchase(node)||selected?INK:MUTED,w-12);
            if(h>=34)text(graphics,"+"+percent(node.damagePerRank())+(node.maxRank()>1?" / rank":" damage"),x+6,y+18,MUTED,w-12);
            int pipW=h<25?9:12,pipH=2,pipGap=3;
            for(int i=0;i<node.maxRank();i++){
                int px=x+w-6-node.maxRank()*(pipW+pipGap)+i*(pipW+pipGap)+pipGap;
                graphics.fill(px,y+h-5,px+pipW,y+h-5+pipH,ready()&&i<learned?LEARNED:LOCKED);
            }
            if(h>=41)text(graphics,ready()?learned+" / "+node.maxRank():"--",x+6,y+h-12,FAINT,w-42);
        }
    }

    private final class ActionButton extends Button {
        private final boolean primary;
        private ActionButton(int x,int y,int w,int h,Component label,OnPress action,boolean primary){
            super(x,y,w,h,label,action,DEFAULT_NARRATION);this.primary=primary;
        }
        @Override protected void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean hover=active&&isHoveredOrFocused();
            int border=hover?ORANGE:primary&&active?BLUE:EDGE;
            graphics.fill(x,y,x+w,y+h,border);
            graphics.fill(x+1,y+1,x+w-1,y+h-1,!active?0xffe0e7e8:primary?hover?0xffffefd0:BLUE_LIGHT:WHITE);
            String label=getMessage().getString();
            text(graphics,label,x+Math.max(5,(w-font.width(label))/2),y+(h-8)/2,active?INK:FAINT,w-10);
        }
    }
}
