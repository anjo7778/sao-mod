package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CharacterIdentity.Starter;
import dev.anjo7778.sao.world.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Two graceful real client launches of an isolated adventure save. Excluded from release. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class OnboardingClientProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final String PHASE=System.getProperty("sao.onboardingPhase","off");
    private static final String WORLD="sao-onboarding-test",ALIAS="Aincrad Scout";
    private static int stage,ticks;
    private static boolean opened,backupConfirmed,done,identityEdited;
    private static String capturePending,captureDone;
    private static Screen captureScreen;
    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        var c=Minecraft.getInstance();if(capturePending!=null&&c.screen==captureScreen){
            capture(c,capturePending);captureDone=capturePending;capturePending=null;
        }
    }
    private static boolean captured(Minecraft c,String label){
        if(label.equals(captureDone))return true;
        if(capturePending==null){capturePending=label;captureScreen=c.screen;}
        return false;
    }
    private static CompletableFuture<Void> pending;
    private OnboardingClientProbe(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(done||!("write".equals(PHASE)||"resume".equals(PHASE)))return;
        var c=Minecraft.getInstance();
        if(!opened&&c.screen instanceof TitleScreen title){
            opened=true;
            if("write".equals(PHASE)){
                require(!Files.exists(c.gameDirectory.toPath().resolve("saves/"+WORLD)),"Fresh isolated world");
                c.options.renderDistance().set(6);c.options.simulationDistance().set(5);
                var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad_adventure"));
                c.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.SURVIVAL,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            }else{
                c.createWorldOpenFlows().openWorld(WORLD,()->{throw new IllegalStateException("Onboarding reopen canceled");});
            }
            return;
        }
        if(!backupConfirmed&&c.screen instanceof BackupConfirmScreen screen&&
            (key(screen.getTitle(),"selectWorld.backupQuestion.experimental")||key(screen.getTitle(),"selectWorld.backupQuestion.customized"))){
            for(var child:screen.children())if(child instanceof Button button&&button.active&&button.visible&&key(button.getMessage(),"selectWorld.backupJoinSkipButton")){
                backupConfirmed=true;button.onPress();return;
            }
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        require(++ticks<500,"Onboarding stage timeout "+PHASE+" "+stage+" screen="+c.screen);
        var s=ProfileNetwork.identitySnapshot();
        if("resume".equals(PHASE)){
            if(stage==0&&ticks>=60&&s!=null&&s.owner().equals(c.player.getUUID())){
                require(c.screen==null,"Completed character must not reopen onboarding");
                require(s.confirmed()&&s.claimed()&&ALIAS.equals(s.name()),"Confirmed identity and claim persisted");
                action(c,OnboardingClientProbe::verifyKit);next();
            }else if(stage==1&&ticks>=10){ProfileNetwork.beginAdventure();next();}
            else if(stage==2&&s!=null&&"ALREADY_CLAIMED".equals(s.result())){
                action(c,OnboardingClientProbe::verifyKit);next();
            }else if(stage==3&&ticks>=20){
                if(!captured(c,"reopened"))return;
                require(AdventureGuide.progress()!=null,"Guide survives save reopen");
                finish(c,"SAO_ONBOARDING_REOPEN_PASS");
            }
            return;
        }
        switch(stage){
            case 0->{
                if(ticks<15||!(c.screen instanceof HdAvatarScreen screen))return;
                require(s!=null&&s.onboarding()&&!s.claimed(),"Automatic onboarding in new preset");
                if(!captured(c,"01-wardrobe"))return;
                press(screen,"Continue");next();
            }
            case 1->{
                if(ticks<12||!(c.screen instanceof CharacterIdentityScreen screen))return;
                if(!identityEdited){
                    for(var child:screen.children())if(child instanceof EditBox edit)edit.setValue(ALIAS);
                    press(screen,"One-handed sword");press(screen,"Axe");identityEdited=true;return;
                }
                if(!captured(c,"02-character-identity"))return;
                press(screen,"Confirm identity");next();
            }
            case 2->{
                if(ticks<15||s==null||!s.confirmed())return;
                require(ALIAS.equals(s.name())&&Starter.BOW.id.equals(s.starter())&&!s.claimed(),"Identity and selected starter acknowledged without grant");
                action(c,p->{
                    require(StarterKit.adventure(p.serverLevel().getServer())&&!StarterKit.claimed(p),"New-world eligibility");
                    var inv=p.getInventory();
                    for(int i=0;i<36;i++)require(inv.getItem(i).isEmpty(),"No items before Link Start");
                    for(int i=0;i<34;i++)inv.setItem(i,new ItemStack(Items.STONE,64));
                    inv.setChanged();p.containerMenu.broadcastChanges();
                });next();
            }
            case 3->{
                if(ticks<12||!(c.screen instanceof CharacterIdentityScreen screen))return;
                press(screen,"Link Start");next();
            }
            case 4->{
                if(s==null||!"NO_SPACE".equals(s.result()))return;
                require(!s.claimed(),"Full inventory cannot consume starter claim");
                action(c,p->{
                    var inv=p.getInventory();
                    for(int i=0;i<34;i++)require(inv.getItem(i).is(Items.STONE)&&inv.getItem(i).getCount()==64,"No overwrite");
                    require(inv.getItem(34).isEmpty()&&inv.getItem(35).isEmpty()&&!StarterKit.claimed(p),"No partial grant");
                    inv.clearContent();inv.setChanged();p.containerMenu.broadcastChanges();
                });next();
            }
            case 5->{
                if(ticks<12||!(c.screen instanceof CharacterIdentityScreen screen))return;
                press(screen,"Link Start");next();
            }
            case 6->{
                if(!(c.screen instanceof LinkStartScreen)||ticks<28)return;
                require(s!=null&&s.claimed()&&"GRANTED".equals(s.result()),"Actual grant acknowledged before intro");
                if(!captured(c,"03-link-start"))return;
                action(c,OnboardingClientProbe::verifyKit);next();
            }
            case 7->{
                if(ticks<20||c.screen!=null)return;
                ProfileNetwork.beginAdventure();next();
            }
            case 8->{
                if(s==null||!"ALREADY_CLAIMED".equals(s.result()))return;
                action(c,OnboardingClientProbe::verifyKit);next();
            }
            case 9->{
                if(ticks<20||!captured(c,"04-started"))return;
                require(AdventureGuide.progress()!=null,"First entry guide started and persisted");
                next();
            }
            case 10->{
                if(ticks<20)return;
                if(!captured(c,"05-guide"))return;
                finish(c,"SAO_ONBOARDING_WRITE_PASS");
            }
            default->throw new IllegalStateException("Unknown onboarding probe stage");
        }
    }
    private static void verifyKit(ServerPlayer p){
        require(StarterKit.claimed(p),"Real persisted claim marker");
        var id=CharacterIdentityData.get(p.serverLevel().getServer()).identity(p.getUUID());
        require(id!=null&&ALIAS.equals(id.name())&&id.starter()==Starter.BOW,"Saved character identity");
        var inv=p.getInventory();var kit=StarterKit.items(Starter.BOW);
        for(int i=0;i<36;i++)require(ItemStack.matches(inv.getItem(i),i<kit.size()?kit.get(i):ItemStack.EMPTY),"Exact starter inventory slot "+i);
    }
    private static void press(Screen screen,String label){
        for(var child:screen.children())if(child instanceof Button button&&button.active&&button.visible&&label.equals(button.getMessage().getString())){
            button.onPress();return;
        }
        throw new IllegalStateException("Missing actionable button "+label);
    }
    private static void action(Minecraft c,Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{
            var p=server.getPlayerList().getPlayer(id);require(p!=null,"Real player missing");a.accept(p);
        },server::execute);
    }
    private static void capture(Minecraft c,String label){
        try{
            var dir=c.gameDirectory.toPath().resolve("onboarding-evidence");Files.createDirectories(dir);
            try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){image.writeToFile(dir.resolve(label+".png"));}
        }catch(Exception ex){throw new IllegalStateException("Could not capture onboarding evidence",ex);}
    }
    private static boolean key(Component text,String key){return text.getContents() instanceof TranslatableContents t&&t.getKey().equals(key);}
    private static void next(){stage++;ticks=0;}
    private static void finish(Minecraft c,String message){LOG.info(message);done=true;c.stop();}
    private static void require(boolean b,String message){if(!b)throw new IllegalStateException(message);}
}
