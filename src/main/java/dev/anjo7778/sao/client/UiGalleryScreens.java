package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.AvatarAppearance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import java.util.ArrayList;
import java.util.List;

/** Isolated UI-gallery fixture. Uses real screens and controls; excluded from releases. */
final class UiGalleryScreens {
    private static final List<String> NAMES=List.of("creator-race","creator-body","creator-skin","creator-hair",
        "creator-clothing","creator-identity","identity-dialog","camera","link-start");
    private static Screen returnTo;
    private static AvatarAppearance savedAppearance;
    private UiGalleryScreens(){}

    static List<String> names(){return NAMES;}

    static void open(Minecraft c,int index,Screen parent){
        require(index>=0&&index<NAMES.size(),"Known gallery screen index");
        returnTo=parent;savedAppearance=AvatarLooks.current();
        if(index<6){
            var screen=new HdAvatarScreen(parent,false);c.setScreen(screen);
            switch(index){
                case 0->{press(screen,"Race");press(screen,"Beastkin");press(screen,"Wolfkin");}
                case 1->{press(screen,"Body");press(screen,"Tall");}
                case 2->press(screen,"Face & skin");
                case 3->{press(screen,"Hair");press(screen,"Long layers");press(screen,"Silver");}
                case 4->{press(screen,"Clothing");press(screen,"Traveler scarf");press(screen,"Indigo");}
                case 5->{
                    press(screen,"Identity");
                    // Existing identities remain server-owned; only an editable
                    // unconfirmed form receives an unsaved gallery draft.
                    for(var child:screen.children())if(child instanceof Button button&&button.active&&"Bow".equals(button.getMessage().getString())){
                        for(var field:screen.children())if(field instanceof EditBox edit)edit.setValue("Aincrad Scout");
                        press(screen,"Bow");break;
                    }
                }
                default->throw new IllegalStateException("Unexpected creator category");
            }
        }else if(index==6)c.setScreen(new CharacterIdentityScreen(parent));
        else if(index==7)c.setScreen(new RpgCameraScreen(parent));
        else c.setScreen(new LinkStartScreen());
    }

    static boolean ready(Minecraft c,int index,int ticks){
        return ticks>=(index==8?35:8)&&expected(c.screen,index);
    }

    static void verify(Minecraft c,int index){
        Screen screen=c.screen;require(expected(screen,index),"Expected production screen "+NAMES.get(index));
        require(screen.width>=320&&screen.height>=240,"Supported gallery viewport");
        require(!screen.isPauseScreen(),"World remains live behind "+NAMES.get(index));
        var widgets=new ArrayList<AbstractWidget>();
        for(var child:screen.children())if(child instanceof AbstractWidget widget&&widget.visible){
            require(widget.getWidth()>0&&widget.getHeight()>0,"Positive control size: "+widget.getMessage().getString());
            require(widget.getX()>=0&&widget.getY()>=0&&widget.getX()+widget.getWidth()<=screen.width
                &&widget.getY()+widget.getHeight()<=screen.height,"Control inside viewport: "+widget.getMessage().getString());
            widgets.add(widget);
        }
        if(index!=8)require(!widgets.isEmpty(),"Production controls present");
        for(int i=0;i<widgets.size();i++)for(int j=i+1;j<widgets.size();j++){
            var a=widgets.get(i);var b=widgets.get(j);
            boolean overlap=a.getX()<b.getX()+b.getWidth()&&a.getX()+a.getWidth()>b.getX()
                &&a.getY()<b.getY()+b.getHeight()&&a.getY()+a.getHeight()>b.getY();
            require(!overlap,"Controls do not overlap: "+a.getMessage().getString()+" / "+b.getMessage().getString());
        }
        if(screen instanceof HdAvatarScreen editor){
            require(editor.previewCenterX()>0&&editor.previewCenterX()<screen.width&&editor.previewCenterY()>0
                &&editor.previewCenterY()<screen.height,"Live model stage remains inside viewport");
            require(AvatarLooks.current().equals(savedAppearance),"Gallery edits remain an unsaved appearance draft");
        }
    }

    static void close(Minecraft c,int index){
        if(index==8){
            // A visual fixture must not start onboarding guidance. Production
            // Link Start skip/finish is exercised by OnboardingClientProbe.
            c.setScreen(returnTo);
        }else{
            require(expected(c.screen,index),"Closing expected gallery screen");
            if(index<6)press(c.screen,"Cancel");
            else press(c.screen,index==6?"Back":"Cancel");
        }
        require(c.screen==returnTo,"Return to gallery parent");
        require(AvatarLooks.current().equals(savedAppearance),"Gallery close preserves saved appearance");
    }

    private static boolean expected(Screen screen,int index){
        return index<6?screen instanceof HdAvatarScreen:index==6?screen instanceof CharacterIdentityScreen:
            index==7?screen instanceof RpgCameraScreen:index==8&&screen instanceof LinkStartScreen;
    }

    private static void press(Screen screen,String label){
        for(var child:screen.children())if(child instanceof Button button&&button.visible&&button.active&&label.equals(button.getMessage().getString())){
            double x=button.getX()+button.getWidth()/2.0,y=button.getY()+button.getHeight()/2.0;
            require(screen.mouseClicked(x,y,0),"Production control accepts click: "+label);
            screen.mouseReleased(x,y,0);return;
        }
        throw new IllegalStateException("Gallery control not found: "+label);
    }

    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
