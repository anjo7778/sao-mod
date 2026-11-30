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
        int gap=compact?8:12;
        int cardW=Math.max(32,Math.min(compact?142:154,(treeW-16-gap*2)/3));
        int graphH=treeH-(compact?4:46);
        int cardH=Math.max(18,Math.min(compact?32:64,(graphH-16)/3));
        int rowGap=Math.max(4,(graphH-cardH*3)/2);
        int contentW=cardW*3+gap*2,contentH=cardH*3+rowGap*2;
        int originX=treeX+(treeW-contentW)/2,originY=treeY+(compact?2:25)+(graphH-contentH)/2;
        for(Node node:WeaponMasteryTree.nodes()){
            NodeButton button=new NodeButton(node,originX+node.column()*(cardW+gap),
                originY+node.row()*(cardH+rowGap),cardW,cardH);
            nodeButtons.put(node.id(),addRenderableWidget(button));
        }
        int buttonH=compact?20:26,buttonY=footerY+(compact?4:6);
        addRenderableWidget(new ActionButton(panelX+8,buttonY,compact?48:64,buttonH,
            Component.literal("Back"),button->onClose(),false));
        int buyW=compact?Math.min(146,panelW-80):174;
        purchaseButton=addRenderableWidget(new ActionButton(panelX+panelW-buyW-8,buttonY,buyW,buttonH,
            Component.literal("Research"),button->purchaseSelected(),true));
        refreshWidgets();requestSnapshot();
    }

    private void layout(){
        compact=width<620||height<340;
        int margin=compact?6:12;
        panelW=Math.min(840,Math.max(1,width-margin*2));
        panelH=Math.min(496,Math.max(1,height-margin*2));
        panelX=(width-panelW)/2;panelY=(height-panelH)/2;
        headerH=compact?25:49;summaryH=compact?30:54;
        footerY=panelY+panelH-(compact?28:38);
        if(compact){
            detailH=height<220?24:height<280?48:60;
            detailX=panelX+8;detailW=panelW-16;detailY=footerY-detailH-4;
            treeX=panelX+4;treeY=panelY+headerH+summaryH+2;
            treeW=panelW-8;treeH=detailY-treeY-4;
        }else{
            detailW=Math.min(250,Math.max(210,panelW/3));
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
        AincradUi.backdrop(graphics,width,height);
        AincradUi.panel(graphics,panelX,panelY,panelW,panelH);
        drawHeader(graphics);drawSummary(graphics);
        AincradUi.surface(graphics,treeX,treeY,treeW,treeH);
        if(!compact){
            AincradUi.kicker(graphics,font,"Research path",treeX+12,treeY+9,treeW-24);
            int legendY=treeY+treeH-14;
            legend(graphics,"Available",treeX+12,legendY,AincradUi.ACCENT);
            legend(graphics,"Learned",treeX+88,legendY,AincradUi.SUCCESS);
            legend(graphics,"Locked",treeX+158,legendY,AincradUi.FAINT);
            AincradUi.surface(graphics,detailX,detailY,detailW,detailH);
        }
        drawConnectors(graphics);drawDetails(graphics);drawFooter(graphics);
        super.render(graphics,mouseX,mouseY,partialTick);
    }

    private void drawHeader(GuiGraphics graphics){
        int x=panelX+12;
        if(compact){
            swordEmblem(graphics,x,panelY+7,12,AincradUi.ACCENT);
            text(graphics,"Weapon Mastery",x+19,panelY+9,AincradUi.TEXT,panelW-108);
            rightText(graphics,"SWORD",panelX+panelW-12,panelY+9,AincradUi.ACCENT,64);
        }else{
            swordEmblem(graphics,x+1,panelY+13,21,AincradUi.ACCENT);
            AincradUi.kicker(graphics,font,"Character progression",x+33,panelY+10,panelW-160);
            AincradUi.title(graphics,font,"Weapon Mastery",x+33,panelY+25,panelW-170);
            AincradUi.chip(graphics,font,"SWORD",panelX+panelW-font.width("SWORD")-28,panelY+19,AincradUi.ACCENT);
        }
        AincradUi.rule(graphics,panelX+1,panelY+headerH,panelW-2);
    }

    private void drawSummary(GuiGraphics graphics){
        int x=panelX+12,y=panelY+headerH+6,w=panelW-24;
        String level=ready()?number(snapshot.swordMastery()):"--";
        String points=ready()?number(snapshot.points()):"--";
        String xp=ready()?number(snapshot.swordXp())+" Sword XP":"Synchronizing mastery...";
        if(compact){
            text(graphics,"Sword Lv. "+level,x,y,AincradUi.TEXT,w/2-4);
            rightText(graphics,points+" research points",x+w,y,AincradUi.ACCENT,w/2-4);
            text(graphics,xp,x,y+12,AincradUi.MUTED,w/2-4);
            rightText(graphics,"Current bonus +"+currentBonus(),x+w,y+12,AincradUi.SUCCESS,w/2-4);
        }else{
            int cell=w/3;
            summaryMetric(graphics,"SWORD MASTERY","Level "+level,x,y,cell-12,AincradUi.TEXT);
            summaryMetric(graphics,"RESEARCH POINTS",points+" available",x+cell,y,cell-12,AincradUi.ACCENT);
            summaryMetric(graphics,"BONUS AT CURRENT HP","+"+currentBonus()+" damage",x+cell*2,y,w-cell*2,AincradUi.SUCCESS);
            graphics.fill(x+cell-8,y+1,x+cell-7,y+28,AincradUi.LINE);
            graphics.fill(x+cell*2-8,y+1,x+cell*2-7,y+28,AincradUi.LINE);
        }
        double progress=0;
        if(ready()){
            double levelNumber=Math.max(1,snapshot.swordMastery());
            double into=snapshot.swordXp()-25d*(levelNumber-1)*levelNumber;
            progress=into/(50d*levelNumber);
        }
        AincradUi.meter(graphics,x,panelY+headerH+summaryH-3,w,2,progress,AincradUi.ACCENT);
    }

    private void summaryMetric(GuiGraphics g,String label,String value,int x,int y,int w,int color){
        AincradUi.kicker(g,font,label,x,y,w);
        text(g,value,x,y+16,color,w);
    }

    private void drawConnectors(GuiGraphics graphics){
        // Draw fulfilled branches last so a shared junction never hides progress.
        for(boolean learned:new boolean[]{false,true})for(Node node:WeaponMasteryTree.nodes()){
            for(var prerequisite:node.prerequisites().entrySet()){
                boolean fulfilled=ready()&&allocation().rank(prerequisite.getKey())>=prerequisite.getValue();
                if(fulfilled!=learned)continue;
                Button from=nodeButtons.get(prerequisite.getKey()),to=nodeButtons.get(node.id());
                if(from==null||to==null)continue;
                int x1=from.getX()+from.getWidth()/2,y1=from.getY()+from.getHeight();
                int x2=to.getX()+to.getWidth()/2,y2=to.getY(),middle=(y1+y2)/2;
                int color=fulfilled?0xffa88957:0xff465766;
                graphics.fill(x1,y1,x1+1,middle+1,color);
                graphics.fill(Math.min(x1,x2),middle,Math.max(x1,x2)+1,middle+1,color);
                graphics.fill(x2,middle,x2+1,y2,color);
                if(!compact&&Math.abs(y2-y1)>8){
                    graphics.fill(x2-1,middle-1,x2+2,middle+2,fulfilled?AincradUi.ACCENT:AincradUi.FAINT);
                }
            }
        }
    }

    private void drawDetails(GuiGraphics graphics){
        Node node=selectedNode();if(node==null)return;
        String ranks=ready()?rank(node)+" / "+node.maxRank():"-- / "+node.maxRank();
        if(compact){
            AincradUi.rule(graphics,detailX,detailY-1,detailW);
            text(graphics,node.title(),detailX,detailY+4,AincradUi.TEXT,detailW-50);
            rightText(graphics,ranks,detailX+detailW,detailY+4,AincradUi.ACCENT,46);
            String effect="+"+percent(node.damagePerRank())+" damage / rank  |  "+conditionText(node);
            if(detailH<=24){
                text(graphics,age<feedbackUntil?feedback:effect,detailX,detailY+16,
                    age<feedbackUntil?AincradUi.ACCENT:AincradUi.MUTED,detailW);
            }else{
                text(graphics,effect,detailX,detailY+16,AincradUi.MUTED,detailW);
                text(graphics,"Needs Sword Lv. "+node.minMastery()+prerequisiteText(node," + "),
                    detailX,detailY+28,AincradUi.MUTED,detailW);
                text(graphics,age<feedbackUntil?feedback:purchaseReason(node),detailX,detailY+40,
                    canPurchase(node)?AincradUi.SUCCESS:AincradUi.FAINT,detailW);
                if(detailH>=60)text(graphics,"One-handed sword / empty offhand",detailX,detailY+52,AincradUi.FAINT,detailW);
            }
            return;
        }
        boolean roomy=detailH>=246,dense=detailH<200;
        int x=detailX+12,y=detailY+(dense?9:12),w=detailW-24;
        AincradUi.kicker(graphics,font,"Selected research",x,y,w);y+=dense?14:17;
        AincradUi.title(graphics,font,node.title(),x,y,w);y+=dense?19:22;
        text(graphics,"Rank "+ranks,x,y,AincradUi.TEXT,w/2);
        rightText(graphics,researchState(node),x+w,y,stateColor(node),w/2);y+=dense?16:18;
        AincradUi.rule(graphics,x,y,w);y+=dense?10:13;
        text(graphics,"+"+percent(node.damagePerRank())+" damage per rank",x,y,AincradUi.ACCENT,w);y+=dense?13:14;
        text(graphics,conditionText(node),x,y,conditionMet(node)?AincradUi.SUCCESS:AincradUi.MUTED,w);y+=dense?15:19;
        if(roomy){
            y=AincradUi.wrap(graphics,font,node.description(),x,y,w,AincradUi.MUTED,3)+10;
        }
        AincradUi.kicker(graphics,font,"Requirements",x,y,w);y+=dense?13:14;
        requirement(graphics,"Sword mastery "+node.minMastery(),ready()&&snapshot.swordMastery()>=node.minMastery(),x,y,w);y+=13;
        for(var entry:node.prerequisites().entrySet()){
            Node prerequisite=WeaponMasteryTree.node(entry.getKey());
            String label=(prerequisite==null?entry.getKey():shortTitle(prerequisite))+" / rank "+entry.getValue();
            if(y+9>detailY+detailH-10)break;
            requirement(graphics,label,ready()&&allocation().rank(entry.getKey())>=entry.getValue(),x,y,w);y+=13;
        }
        if(y+9<=detailY+detailH-10){
            requirement(graphics,node.cost()+" research point"+(node.cost()==1?"":"s"),ready()&&snapshot.points()>=node.cost(),x,y,w);y+=17;
        }
        if(y+26<=detailY+detailH-10){
            AincradUi.rule(graphics,x,y,w);y+=12;
            text(graphics,"One-handed sword / empty offhand",x,y,AincradUi.FAINT,w);
        }
    }

    private void requirement(GuiGraphics graphics,String label,boolean met,int x,int y,int w){
        graphics.fill(x,y+2,x+4,y+6,met?AincradUi.SUCCESS:AincradUi.LINE);
        text(graphics,label,x+10,y,met?AincradUi.MUTED:AincradUi.FAINT,w-10);
    }

    private void drawFooter(GuiGraphics graphics){
        AincradUi.rule(graphics,panelX+1,footerY,panelW-2);
        if(!compact){
            String status=age<feedbackUntil?feedback:purchaseReason(selectedNode());
            int x=panelX+84,w=purchaseButton.getX()-x-12;
            text(graphics,status,x,footerY+15,age<feedbackUntil?AincradUi.ACCENT:AincradUi.MUTED,w);
        }
    }

    private String researchState(Node node){
        if(!ready())return "SYNCING";
        if(rank(node)>=node.maxRank())return "LEARNED";
        if(canPurchase(node))return "AVAILABLE";
        return rank(node)>0?"IN PROGRESS":"LOCKED";
    }
    private int stateColor(Node node){
        return ready()&&rank(node)>=node.maxRank()?AincradUi.SUCCESS:canPurchase(node)?AincradUi.ACCENT:AincradUi.FAINT;
    }
    private void legend(GuiGraphics graphics,String value,int x,int y,int color){
        if(x+font.width(value)+9>treeX+treeW-8)return;
        graphics.fill(x,y+2,x+4,y+6,color);
        text(graphics,value,x+9,y,AincradUi.MUTED,treeX+treeW-x-17);
    }
    private static void swordEmblem(GuiGraphics graphics,int x,int y,int h,int color){
        int center=x+h/2;
        graphics.fill(center,y,center+2,y+h-4,color);
        graphics.fill(center-4,y+h-6,center+6,y+h-4,color);
        graphics.fill(center,y+h-4,center+2,y+h,color);
        graphics.fill(center+2,y+1,center+3,y+h-8,0xff8b7657);
    }
    private void text(GuiGraphics graphics,String value,int x,int y,int color,int maxWidth){
        AincradUi.text(graphics,font,value,x,y,color,maxWidth);
    }
    private void rightText(GuiGraphics graphics,String value,int right,int y,int color,int maxWidth){
        AincradUi.right(graphics,font,value,right,y,color,maxWidth);
    }
    private static String number(long value){return String.format(Locale.ROOT,"%,d",value);}
    private static String percent(double value){return Math.round(value*100)+"%";}
    private static String shortTitle(Node node){
        return node.id().equals("sao:sword_fundamentals")?"Fundamentals":node.title();
    }

    private final class NodeButton extends Button {
        private final Node node;
        private NodeButton(Node node,int x,int y,int w,int h){
            super(x,y,w,h,Component.literal(node.title()),button->selectNode(node.id()),DEFAULT_NARRATION);this.node=node;
        }
        @Override protected void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean selected=selectedId.equals(node.id()),hover=isHoveredOrFocused(),available=canPurchase(node);
            int learned=rank(node),color=stateColor(node);
            int border=selected||hover?AincradUi.ACCENT:learned>0?0xff557c6b:available?0xff9a7950:AincradUi.LINE;
            graphics.fill(x+1,y+3,x+w+1,y+h+3,0x40000000);
            graphics.fill(x,y,x+w,y+h,selected?0xff40392f:hover?AincradUi.RAISED:learned>0?0xff233a35:0xff263541);
            AincradUi.outline(graphics,x,y,w,h,border);
            if(selected)graphics.fill(x,y,x+3,y+h,AincradUi.ACCENT);
            int textY=y+(h>=34?7:4),padding=compact?5:7;
            text(graphics,shortTitle(node),x+padding,textY,selected?AincradUi.ACCENT_HOVER:learned>0||available?AincradUi.TEXT:AincradUi.MUTED,w-padding*2);
            if(h>=48)text(graphics,"+"+percent(node.damagePerRank())+(node.maxRank()>1?" / rank":" damage"),x+7,y+23,AincradUi.MUTED,w-14);
            int pipW=h<30?10:12,pipGap=3;
            for(int i=0;i<node.maxRank();i++){
                int px=x+w-7-node.maxRank()*(pipW+pipGap)+i*(pipW+pipGap)+pipGap;
                graphics.fill(px,y+h-7,px+pipW,y+h-4,ready()&&i<learned?AincradUi.SUCCESS:AincradUi.LINE);
            }
            if(h>=34){
                int pipSpace=node.maxRank()*(pipW+pipGap)+6;
                text(graphics,researchState(node),x+7,y+h-13,color,w-pipSpace-14);
            }
        }
    }

    private final class ActionButton extends Button {
        private final boolean primary;
        private ActionButton(int x,int y,int w,int h,Component label,OnPress action,boolean primary){
            super(x,y,w,h,label,action,DEFAULT_NARRATION);this.primary=primary;
        }
        @Override protected void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
            AincradUi.buttonFace(graphics,font,getMessage(),getX(),getY(),getWidth(),getHeight(),
                active,isHoveredOrFocused(),false,primary);
        }
    }
}
