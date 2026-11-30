package dev.anjo7778.sao.client;

import dev.anjo7778.sao.network.ProfileNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/** Presentation of the real player container. Vanilla owns slots, crafting,
 * quick-move, dragging and the carried stack; this screen only draws their frame. */
public final class AincradInventoryScreen extends AbstractContainerScreen<InventoryMenu> {
    private final AincradMenu parent;
    private final LocalPlayer owner;
    private int frameX,frameY,frameW,frameH;
    private boolean wide;
    private Button back;

    public AincradInventoryScreen(LocalPlayer player,AincradMenu parent){
        super(player.inventoryMenu,player.getInventory(),Component.literal("Equipment & inventory"));
        this.owner=player;this.parent=parent;imageWidth=176;imageHeight=166;
    }
    @Override protected void init(){
        super.init();wide=width>=520&&height>=300;
        frameW=wide?464:206;frameH=wide?270:224;frameX=(width-frameW)/2;frameY=(height-frameH)/2;
        leftPos=wide?frameX+266:frameX+15;topPos=frameY+(wide?58:34);
        back=addRenderableWidget(AincradUi.button(frameX+10,frameY+frameH-(wide?34:23),wide?92:60,wide?24:18,
            Component.literal("Back"),b->onClose()));
        back.setTooltip(Tooltip.create(Component.literal("Return to the SAO menu. Escape also closes inventory.")));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mouseX,int mouseY,float partial){
        // AbstractContainerScreen invokes this hook before drawing actual slots.
        AincradUi.backdrop(g,width,height);renderBg(g,partial,mouseX,mouseY);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        super.render(g,mouseX,mouseY,partial);renderTooltip(g,mouseX,mouseY);
    }
    @Override protected boolean hasClickedOutside(double mouseX,double mouseY,int guiLeft,int guiTop,int button){
        // A carried stack must never drop merely because the player clicked the
        // larger character/header panel outside vanilla's 176x166 slot rectangle.
        return mouseX<frameX||mouseY<frameY||mouseX>=frameX+frameW||mouseY>=frameY+frameH;
    }
    @Override protected void renderLabels(GuiGraphics g,int mouseX,int mouseY){}
    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY){
        int x=leftPos,y=topPos;
        AincradUi.panel(g,frameX,frameY,frameW,frameH);
        if(wide){
            AincradUi.kicker(g,font,"AINCRAD / EQUIPMENT",frameX+15,frameY+11,300);
            AincradUi.title(g,font,"Ready for the next floor",frameX+15,frameY+27,frameW-30);
            drawCharacter(g,mouseX,mouseY);
            AincradUi.surface(g,x-8,y-9,192,184);
            AincradUi.text(g,font,"Click to move  /  Shift to transfer  /  Right-click to split",frameX+115,frameY+frameH-25,AincradUi.MUTED,frameW-128);
        }else{
            AincradUi.icon(g,1,frameX+10,frameY+9,14,AincradUi.ACCENT);
            AincradUi.text(g,font,"Equipment & inventory",frameX+29,frameY+12,AincradUi.TEXT,frameW-37);
            AincradUi.rule(g,frameX+10,frameY+27,frameW-20);
            AincradUi.text(g,font,"Shift-click: transfer",frameX+77,frameY+frameH-17,AincradUi.MUTED,frameW-87);
        }
        // Every background follows the production Slot coordinates exactly.
        for(Slot slot:menu.slots){
            if(!slot.isActive())continue;
            boolean selected=slot.index>=36&&slot.index<=44&&slot.index-36==owner.getInventory().selected;
            int sx=x+slot.x,sy=y+slot.y;
            g.fill(sx-1,sy-1,sx+17,sy+17,selected?AincradUi.ACCENT:0xff526570);
            g.fill(sx,sy,sx+16,sy+16,0xff14212b);
            g.fill(sx,sy,sx+16,sy+1,0xff0c161f);
            if(!slot.hasItem()&&slot.index==45)AincradUi.outline(g,sx+5,sy+4,6,8,0xff465a69);
        }
        AincradUi.text(g,font,"CRAFT",x+99,y+4,AincradUi.MUTED,66);
        AincradUi.text(g,font,"INVENTORY",x+8,y+74,AincradUi.MUTED,154);
        // The arrow sits between the native 2x2 grid and its real result slot.
        g.fill(x+134,y+35,x+147,y+37,AincradUi.ACCENT);
        for(int i=0;i<4;i++)g.fill(x+144+i,y+32+i,x+145+i,y+40-i,AincradUi.ACCENT);
        AincradUi.rule(g,x+8,y+137,160);
        if(wide){
            AincradUi.surface(g,x+28,y+8,47,61);
            AincradUi.center(g,font,"ARMOR",x+30,y+20,43,AincradUi.FAINT);
            AincradUi.center(g,font,Integer.toString(owner.getArmorValue()),x+30,y+36,43,AincradUi.TEXT);
            AincradUi.center(g,font,"points",x+30,y+51,43,AincradUi.MUTED);
        }else if(minecraft!=null&&minecraft.player==owner){
            g.enableScissor(x+26,y+7,x+76,y+72);
            try{InventoryScreen.renderEntityInInventoryFollowsMouse(g,x+26,y+7,x+76,y+72,29,.0625f,mouseX,mouseY,owner);}
            finally{g.disableScissor();}
        }
    }
    private void drawCharacter(GuiGraphics g,int mouseX,int mouseY){
        int x=frameX+14,y=frameY+49,w=228,h=184;
        AincradUi.surface(g,x,y,w,h);
        var snapshot=ProfileNetwork.clientSnapshot();
        boolean known=snapshot!=null&&snapshot.owner().equals(owner.getUUID())&&snapshot.available();
        AincradUi.text(g,font,known?snapshot.name():owner.getName().getString(),x+12,y+11,AincradUi.TEXT,w-24);
        String level=snapshot!=null&&snapshot.owner().equals(owner.getUUID())&&snapshot.available()?"Level "+snapshot.level():"Adventurer";
        AincradUi.text(g,font,level,x+12,y+25,AincradUi.ACCENT,w-24);
        int modelX=x+5,modelY=y+38,modelW=113,modelH=132;
        g.fillGradient(modelX,modelY,modelX+modelW,modelY+modelH,0x001b2935,0xff14212b);
        g.fill(modelX+21,modelY+modelH-7,modelX+modelW-21,modelY+modelH-5,0xff52616a);
        if(minecraft!=null&&minecraft.player==owner){
            g.enableScissor(modelX,modelY,modelX+modelW,modelY+modelH);
            try{InventoryScreen.renderEntityInInventoryFollowsMouse(g,modelX,modelY,modelX+modelW,modelY+modelH-8,52,.0625f,mouseX,mouseY,owner);}
            finally{g.disableScissor();}
        }
        int info=x+127,iw=w-139;
        AincradUi.kicker(g,font,"VITALITY",info,y+49,iw);
        AincradUi.text(g,font,(int)Math.ceil(owner.getHealth())+" / "+(int)Math.ceil(owner.getMaxHealth())+" HP",info,y+63,AincradUi.TEXT,iw);
        AincradUi.meter(g,info,y+78,iw,4,owner.getHealth()/Math.max(1,owner.getMaxHealth()),AincradUi.SUCCESS);
        AincradUi.kicker(g,font,"ARMOR",info,y+95,iw);
        AincradUi.text(g,font,owner.getArmorValue()+" points",info,y+109,AincradUi.TEXT,iw);
        AincradUi.kicker(g,font,"ENCHANTING",info,y+134,iw);
        AincradUi.text(g,font,"Level "+owner.experienceLevel,info,y+148,AincradUi.TEXT,iw);
    }
    // Real slot centers are also used by the client acceptance fixture.
    int slotX(int index){return leftPos+menu.getSlot(index).x+8;}
    int slotY(int index){return topPos+menu.getSlot(index).y+8;}
    Button backButton(){return back;}
    int frameX(){return frameX;} int frameY(){return frameY;} int frameWidth(){return frameW;} int frameHeight(){return frameH;}
    @Override public void onClose(){
        var client=minecraft;
        boolean returnToMenu=parent!=null&&client!=null&&client.player==owner&&owner.isAlive()
            &&owner.containerMenu==owner.inventoryMenu;
        super.onClose();
        if(returnToMenu&&client.player==owner&&owner.isAlive()&&owner.containerMenu==owner.inventoryMenu)client.setScreen(parent);
    }
}
