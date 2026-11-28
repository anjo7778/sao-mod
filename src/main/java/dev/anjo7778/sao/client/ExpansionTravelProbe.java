package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.world.ExpansionPersistenceProbe;
import dev.anjo7778.sao.world.FloorTravel;
import dev.anjo7778.sao.world.SaoWorldData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.contents.TranslatableContents;
import java.nio.file.Files;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Third real launch of the expanded save, now as singleplayer. Excluded from JAR. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class ExpansionTravelProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.expansionTravelProbe");
    private static CompletableFuture<Void> pending;
    private static int stage,ticks;
    private static boolean opened, confirmedBackupWarning;
    private static Screen lastScreen;
    private static int screenTicks;
    private ExpansionTravelProbe(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||stage==4)return;
        var c=Minecraft.getInstance();
        if(!opened&&c.screen instanceof net.minecraft.client.gui.screens.TitleScreen title){
            opened=true;
            LOG.info("SAO_EXPANSION_OPEN_EXISTING");
            c.createWorldOpenFlows().openWorld(ExpansionPersistenceProbe.WORLD,()->{
                throw new IllegalStateException("Expansion test save open canceled");
            });
            return;
        }
        // The client is opening a disposable copy of the dedicated-server fixture.
        // A custom-world backup prompt is normal here; do not bypass unrelated errors,
        // safe mode, version downgrade warnings or the actual travel assertions.
        if(opened&&c.screen!=null){
            Screen screen=c.screen;
            if(screen!=lastScreen){
                lastScreen=screen;screenTicks=0;
                LOG.info("SAO_EXPANSION_SCREEN {} title={}",screen.getClass().getName(),screen.getTitle().getString());
            }
            if(!confirmedBackupWarning&&screen instanceof BackupConfirmScreen&&
                (key(screen.getTitle(),"selectWorld.backupQuestion.experimental")||
                 key(screen.getTitle(),"selectWorld.backupQuestion.customized"))){
                for(var child:screen.children())if(child instanceof Button button&&button.active&&button.visible&&
                    key(button.getMessage(),"selectWorld.backupJoinSkipButton")){
                    confirmedBackupWarning=true;
                    LOG.info("SAO_EXPANSION_FIXTURE_BACKUP_PROMPT_CONFIRMED");
                    button.onPress();return;
                }
            }
            if(++screenTicks==200){
                LOG.warn("SAO_EXPANSION_SCREEN_WAIT stage={} title={} buttons={}",stage,screen.getTitle().getString(),
                    screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .map(button->button.getMessage().getString()).toList());
                try{
                    var target=c.gameDirectory.toPath().resolve("logs/expansion-screen-stage-"+stage+".png");
                    Files.createDirectories(target.getParent());
                    try(var img=Screenshot.takeScreenshot(c.getMainRenderTarget())){img.writeToFile(target);}
                }catch(Exception ex){LOG.warn("Expansion screen evidence capture failed",ex);}
            }
        }else{lastScreen=null;screenTicks=0;}
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null)return;
        if(++ticks<40)return;
        ticks=0;
        switch(stage){
            case 0->action(c,p->{
                var server=p.serverLevel().getServer();
                require(ExpansionPersistenceProbe.WORLD.equals(server.getWorldData().getLevelName())&&FloorTravel.isAincrad(server),"Isolated expanded world");
                var data=SaoWorldData.get(server);
                require(data.availableLimit()==10000&&data.highestUnlocked()==1001&&!data.contentComplete(),"Third startup must be idempotent");
                ExpansionPersistenceProbe.verifyRetained(server);
                require(FloorTravel.currentFloor(p.serverLevel(),p.getBlockX(),p.getBlockZ())==1,"Fresh player starts on floor one");
                require(FloorTravel.request(p,10002)==0&&FloorTravel.request(p,1002)==0,"Unavailable and locked floor refusal");
                require(FloorTravel.request(p,1001)==1,"Actual travel to newly installed floor");
                LOG.info("SAO_EXPANSION_TRAVEL_REQUEST_OK");
            });
            case 1->{
                if(!c.level.dimension().equals(FloorTravel.UPPER))return;
                action(c,p->{
                    require(FloorTravel.currentFloor(p.serverLevel(),p.getBlockX(),p.getBlockZ())==1001,"Actual player arrived on floor 1001");
                    require(FloorTravel.isOutdoorArrival(p.serverLevel(),p.blockPosition()),"Safe player arrival");
                    require(FloorTravel.request(p,1000)==1,"Actual return to earlier upper floor");
                    LOG.info("SAO_EXPANSION_NEW_FLOOR_OK");
                });
            }
            case 2->action(c,p->{
                require(FloorTravel.currentFloor(p.serverLevel(),p.getBlockX(),p.getBlockZ())==1000,"Earlier floor remains accessible");
                ExpansionPersistenceProbe.verifyRetained(p.serverLevel().getServer());
                require(FloorTravel.request(p,1)==1,"Actual return to base floor");
                LOG.info("SAO_EXPANSION_OLD_FLOOR_OK");
            });
            case 3->{
                if(!c.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD))return;
                action(c,p->{
                    require(FloorTravel.currentFloor(p.serverLevel(),p.getBlockX(),p.getBlockZ())==1,"Actual return to first floor");
                    require(SaoWorldData.get(p.serverLevel().getServer()).highestUnlocked()==1001,"Travel never grants progression");
                    LOG.info("SAO_EXPANSION_TRAVEL_PASS");
                });
            }
            default->throw new IllegalStateException("Invalid probe stage");
        }
        stage++;
    }
    private static void action(Minecraft c,Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{
            var p=server.getPlayerList().getPlayer(id);require(p!=null,"Actual player missing");a.accept(p);
        },server::execute);
    }
    private static boolean key(net.minecraft.network.chat.Component value,String key){
        return value.getContents() instanceof TranslatableContents contents&&contents.getKey().equals(key);
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
