package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.MasteryNetwork;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CharacterProgress;
import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.WeaponMasteryTree;
import dev.anjo7778.sao.simulation.WeaponMasteryTree.Allocation;
import dev.anjo7778.sao.world.CharacterProgressData;
import dev.anjo7778.sao.world.CityRules;
import dev.anjo7778.sao.world.ExpeditionGround;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Disposable two-process acceptance fixture, excluded from the release JAR.
 * The initial 2,240 Sword XP is explicitly seeded test setup. All research uses
 * the production screen and packets. The later XP comes from a real native
 * Epic Fight sword kill through RpgEvents; no damage event is manually posted. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class WeaponMasteryClientProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final String PHASE=System.getProperty("sao.masteryPhase","off");
    private static final boolean ENABLED="write".equals(PHASE)||"resume".equals(PHASE);
    private static final String WORLD="sao-weapon-mastery-test";
    private static final String ROOT="sao:sword_fundamentals",EDGE="sao:sword_edge",
        STEADY="sao:sword_steady",RESOLVE="sao:sword_resolve",MASTER="sao:sword_master";
    // Eight points at level 9. The native kill must earn level 10's ninth point.
    private static final long FIXTURE_SWORD_XP=2240;
    private static final String[] PURCHASES={ROOT,EDGE,EDGE,STEADY,STEADY,RESOLVE,MASTER};
    private static final Set<String> CAPTURED=new HashSet<>();
    private static int stage,ticks,purchaseIndex,lastPurchase=-20,captureAt,cursorMoveAt,quitTicks;
    private static boolean opened,backupConfirmed,done,actionRendered,cursorFinal,quitting;
    private static String capturePending;
    private static Screen captureScreen;
    private static Allocation expectedAllocation;
    private static CompletableFuture<Void> pending;
    private static volatile UUID target;
    private static volatile int nativeHits;
    private static volatile float nativeMultiplier,nativeDamage;
    private static volatile boolean nativeItemAttributed;
    private static volatile String nativeAnimation="";
    private static float targetHealth;
    private static int durability;
    private static long swordXpBefore;
    private static Properties persistedReceipt;
    private static String completionMarker;
    private static volatile MinecraftServer shutdownServer;
    private static volatile boolean shutdownServerStopped;
    private static volatile String shutdownStep="not_started";
    private WeaponMasteryClientProbe(){}

    @SubscribeEvent public static void afterDamage(LivingDamageEvent.Post event){
        if(ENABLED&&target!=null&&target.equals(event.getEntity().getUUID())&&event.getNewDamage()>0)
            Access.observe(event);
    }

    @SubscribeEvent public static void serverStopped(ServerStoppedEvent event){
        if(ENABLED&&event.getServer()==shutdownServer){
            shutdownServerStopped=true;
            LOG.info("SAO_MASTERY_SERVER_STOPPED phase={}",PHASE);
        }
    }

    @SubscribeEvent public static void rendered(RenderFrameEvent.Post event){
        if(!ENABLED||done||quitting)return;
        var c=Minecraft.getInstance();
        if(capturePending!=null&&c.screen==captureScreen){
            // A second move on a later tick survives Minecraft's first-move reset.
            if(!cursorFinal&&ticks>=cursorMoveAt){
                moveCaptureCursor(c,2,2);cursorFinal=true;captureAt=ticks+3;
            }
            if(cursorFinal&&ticks>=captureAt){
                double mouseX=c.mouseHandler.xpos()*captureScreen.width/c.getWindow().getScreenWidth();
                double mouseY=c.mouseHandler.ypos()*captureScreen.height/c.getWindow().getScreenHeight();
                require(mouseX>=0&&mouseX<captureScreen.width&&mouseY>=0&&mouseY<captureScreen.height,
                    "Real renderer cursor remains inside the viewport");
                // Xvfb can deliver the earlier warp after the later callback.
                // Either clear corner is valid; test actual hover/focus rather
                // than requiring one exact OS event ordering.
                for(var child:captureScreen.children())if(child instanceof AbstractWidget widget&&widget.visible)
                    require(!widget.isMouseOver(mouseX,mouseY)&&!widget.isFocused(),
                        "No visible control is hovered or focused in the captured frame");
                capture(c,capturePending);CAPTURED.add(capturePending);capturePending=null;
            }
        }
        if(("write".equals(PHASE)&&stage==8||"resume".equals(PHASE)&&stage==4)
            &&!actionRendered&&c.player!=null&&c.screen==null&&Access.action(c)){
            capture(c,"write".equals(PHASE)?"04-native-earned":"07-native-reopened");
            actionRendered=true;
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||done)return;
        var c=Minecraft.getInstance();
        if(quitting){quit(c);return;}
        if(!opened&&c.screen instanceof TitleScreen title){
            opened=true;
            require(CombatBackend.epicFightLoaded(),"The pinned Epic Fight runtime must be loaded");
            if("write".equals(PHASE)){
                require(!Files.exists(c.gameDirectory.toPath().resolve("saves/"+WORLD)),"Fresh disposable mastery world required");
                require(!Files.exists(evidence(c)),"Fresh mastery evidence directory required");
                c.options.renderDistance().set(4);c.options.simulationDistance().set(5);
                var rules=new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                rules.getRule(GameRules.RULE_NATURAL_REGENERATION).set(false,null);
                var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
                c.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings("SAO weapon mastery acceptance",GameType.SURVIVAL,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            }else{
                require(Files.isRegularFile(evidence(c).resolve("write-receipt.properties")),"Write receipt must predate the reopened process");
                c.createWorldOpenFlows().openWorld(WORLD,()->{throw new IllegalStateException("Mastery reopen canceled");});
            }
            return;
        }
        if(!backupConfirmed&&c.screen instanceof BackupConfirmScreen screen
            &&(key(screen.getTitle(),"selectWorld.backupQuestion.experimental")||key(screen.getTitle(),"selectWorld.backupQuestion.customized"))){
            for(var child:screen.children())if(child instanceof Button button&&button.active&&button.visible
                &&key(button.getMessage(),"selectWorld.backupJoinSkipButton")){
                backupConfirmed=true;click(screen,button);return;
            }
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        require(++ticks<600,"Mastery client stage timed out: "+PHASE+" "+stage+" screen="+c.screen);
        if("write".equals(PHASE))write(c);else resume(c);
    }

    private static void write(Minecraft c){
        switch(stage){
            case 0->{
                var profile=ProfileNetwork.clientSnapshot();
                if(ticks<60||profile==null||!profile.available()||!Access.ready(c)||c.screen!=null)return;
                action(c,WeaponMasteryClientProbe::setup);resize(c,1280,720);next();
            }
            case 1->{
                if(ticks<20||!dimensions(c,640,360)||!c.player.getMainHandItem().is(SaoItems.STEEL_SWORD.get())||!Access.ready(c))return;
                pressKey(c,GLFW.GLFW_KEY_B);next();
            }
            case 2->{
                var screen=readyScreen(c);if(screen==null)return;
                var snapshot=screen.displayedSnapshot();
                require(snapshot.swordXp()==FIXTURE_SWORD_XP&&snapshot.swordMastery()==9&&snapshot.points()==8
                    &&snapshot.allocation().equals(WeaponMasteryTree.EMPTY),"Server-derived initial fixture budget");
                select(screen,MASTER);require(!screen.purchaseButton().active,"Missing prerequisite disables capstone purchase");
                checkLayout(screen);if(!captured(c,"01-wide-locked"))return;
                LOG.info("SAO_MASTERY_UI_OPEN_OK key=B source=authoritative_snapshot");next();
            }
            case 3->{
                var screen=readyScreen(c);if(screen==null)return;
                if(expectedAllocation!=null){
                    if(screen.displayedSnapshot().allocation().revision()<expectedAllocation.revision()){
                        // The integrated server can tick more slowly while generating terrain.
                        // Retry only an explicitly rejected throttle; never retry an unacknowledged purchase.
                        if(!screen.pendingPurchase()&&screen.displayedSnapshot().feedback().equals("Please wait a moment before another purchase.")
                            &&ticks-lastPurchase>=10){
                            lastPurchase=ticks;buy(screen,PURCHASES[purchaseIndex]);
                        }
                        return;
                    }
                    require(screen.displayedSnapshot().allocation().equals(expectedAllocation),"UI purchase acknowledged exactly once");
                    require(screen.displayedSnapshot().swordXp()==FIXTURE_SWORD_XP,"Research cannot award mastery XP");
                    LOG.info("SAO_MASTERY_UI_PURCHASE_OK node={} revision={} spent={}",PURCHASES[purchaseIndex],expectedAllocation.revision(),expectedAllocation.spent());
                    expectedAllocation=null;purchaseIndex++;lastPurchase=ticks;
                }
                if(purchaseIndex==PURCHASES.length){next();return;}
                if(ticks-lastPurchase<6||screen.pendingPurchase())return;
                lastPurchase=ticks;buy(screen,PURCHASES[purchaseIndex]);
            }
            case 4->{
                var screen=readyScreen(c);if(screen==null)return;
                var snapshot=screen.displayedSnapshot();
                require(snapshot.allocation().revision()==7&&snapshot.allocation().spent()==8&&snapshot.points()==0
                    &&snapshot.allocation().rank(RESOLVE)==1,"Eight research points spent before the real kill");
                select(screen,RESOLVE);require(!screen.purchaseButton().active,"Empty derived budget disables the remaining rank");
                checkLayout(screen);if(!captured(c,"02-wide-allocated"))return;
                resize(c,640,480);next();
            }
            case 5->{
                if(!dimensions(c,320,240))return;
                var screen=readyScreen(c);if(screen==null)return;
                checkLayout(screen);if(!captured(c,"03-compact-320"))return;
                LOG.info("SAO_MASTERY_COMPACT_LAYOUT_OK gui=320x240 framebuffer={}x{}",c.getWindow().getWidth(),c.getWindow().getHeight());
                pressKey(c,GLFW.GLFW_KEY_ESCAPE);next();
            }
            case 6->{
                if(c.screen!=null)return;
                resize(c,1280,720);action(c,p->prepareTarget(p,true));next();
            }
            case 7->{
                if(ticks<20||!dimensions(c,640,360)||!Access.ready(c))return;
                action(c,WeaponMasteryClientProbe::attack);next();
            }
            case 8->{
                if(ticks<65)return;
                require(actionRendered,"A real synchronized native sword animation reached a rendered frame");
                action(c,p->verifyNative(p,true,c));next();
            }
            case 9->{
                // Let the ordinary advancement toast expire and terrain work settle
                // before the final wide frame and the normal save-and-quit path.
                if(ticks>=160){pressKey(c,GLFW.GLFW_KEY_B);next();}
            }
            case 10->{
                var screen=readyScreen(c);if(screen==null)return;
                var snapshot=screen.displayedSnapshot();
                require(snapshot.swordXp()>FIXTURE_SWORD_XP&&snapshot.swordMastery()==10&&snapshot.points()==1,
                    "The real native kill earned level 10 and exactly one new research point");
                buy(screen,RESOLVE);next();
            }
            case 11->{
                var screen=readyScreen(c);if(screen==null||screen.displayedSnapshot().allocation().revision()<8)return;
                require(screen.displayedSnapshot().allocation().equals(expectedAllocation),"Final rank acknowledged through production network");
                require(screen.displayedSnapshot().points()==0,"Final point consumed once");
                checkLayout(screen);if(!captured(c,"05-full-tree"))return;
                action(c,p->{
                    var data=CharacterProgressData.get(p.serverLevel().getServer());var owner=owner(p);
                    require(data.masteryAllocation(owner).equals(expectedAllocation),"Receipt uses the server allocation");
                    requireComplete(data.masteryAllocation(owner));
                    writeProperties(evidence(c).resolve("write-receipt.properties"),receipt(p));
                });next();
            }
            case 12->finish(c,"SAO_MASTERY_WRITE_PASS");
            default->throw new IllegalStateException("Unknown mastery write stage "+stage);
        }
    }

    private static void resume(Minecraft c){
        switch(stage){
            case 0->{
                var profile=ProfileNetwork.clientSnapshot();
                if(ticks<60||profile==null||!profile.available()||c.screen!=null||!Access.ready(c))return;
                action(c,p->{
                    persistedReceipt=readProperties(evidence(c).resolve("write-receipt.properties"));
                    require(persistedReceipt.equals(receipt(p)),"A separate JVM reopened the exact saved XP, allocation, revision and budget");
                    requireComplete(CharacterProgressData.get(p.serverLevel().getServer()).masteryAllocation(owner(p)));
                    LOG.info("SAO_MASTERY_PERSISTENCE_OK sword_xp={} revision=8 spent=9 points=0",persistedReceipt.getProperty("swordXp"));
                });resize(c,1280,720);next();
            }
            case 1->{if(ticks>=12&&dimensions(c,640,360)){pressKey(c,GLFW.GLFW_KEY_B);next();}}
            case 2->{
                var screen=readyScreen(c);if(screen==null)return;
                var snapshot=screen.displayedSnapshot();requireComplete(snapshot.allocation());
                require(snapshot.swordXp()==Long.parseLong(persistedReceipt.getProperty("swordXp"))&&snapshot.swordMastery()==10&&snapshot.points()==0,
                    "Reopened screen displays persisted authoritative progression");
                select(screen,RESOLVE);require(!screen.purchaseButton().active,"Completed rank remains unpurchasable after reopen");
                checkLayout(screen);if(!captured(c,"06-reopened-tree"))return;
                pressKey(c,GLFW.GLFW_KEY_ESCAPE);action(c,p->prepareTarget(p,false));next();
            }
            case 3->{
                if(ticks<20||c.screen!=null||!Access.ready(c))return;
                action(c,WeaponMasteryClientProbe::attack);next();
            }
            case 4->{
                if(ticks<65)return;
                require(actionRendered,"Native basic combat still renders after reopening the save");
                action(c,p->{
                    verifyNative(p,false,c);
                    require(persistedReceipt.equals(receipt(p)),"A nonlethal native hit neither resets research nor fabricates XP");
                    writeProperties(evidence(c).resolve("reopen-receipt.properties"),receipt(p));
                });next();
            }
            case 5->finish(c,"SAO_MASTERY_REOPEN_PASS");
            default->throw new IllegalStateException("Unknown mastery reopen stage "+stage);
        }
    }

    private static WeaponMasteryScreen readyScreen(Minecraft c){
        if(!(c.screen instanceof WeaponMasteryScreen screen)||!screen.ready())return null;
        require(screen.displayedSnapshot().available()&&screen.displayedSnapshot().backendReady(),"Aincrad and native Epic Fight are server-ready");
        require(screen.displayedSnapshot().owner().equals(c.player.getUUID()),"Snapshot belongs to the actual player");
        return screen;
    }
    private static void buy(WeaponMasteryScreen screen,String id){
        select(screen,id);var snapshot=screen.displayedSnapshot();
        var expected=WeaponMasteryTree.purchase(snapshot.allocation(),snapshot.swordMastery(),snapshot.allocation().revision(),id);
        require(expected.successful()&&screen.purchaseButton().active,"Research is actually available: "+id);
        expectedAllocation=expected.allocation();click(screen,screen.purchaseButton());
        require(screen.pendingPurchase(),"Production button sent its revision-bound request");
    }
    private static void select(WeaponMasteryScreen screen,String id){
        // A stage may wait through several render frames. Re-clicking the same
        // node each tick would restore keyboard focus while capturing its layout.
        if(!id.equals(screen.selectedNodeId()))click(screen,screen.nodeButton(id));
        require(id.equals(screen.selectedNodeId()),"Actual node button selected "+id);
    }
    private static void click(Screen screen,Button button){
        require(button!=null&&button.active&&button.visible,"Visible enabled production button");
        double x=button.getX()+button.getWidth()/2.0,y=button.getY()+button.getHeight()/2.0;
        require(screen.mouseClicked(x,y,0),"Normal screen mouse click was handled");screen.mouseReleased(x,y,0);
    }
    private static void checkLayout(WeaponMasteryScreen screen){
        var visible=new ArrayList<AbstractWidget>();
        for(var child:screen.children())if(child instanceof AbstractWidget widget&&widget.visible){
            require(widget.getX()>=0&&widget.getY()>=0&&widget.getX()+widget.getWidth()<=screen.width
                &&widget.getY()+widget.getHeight()<=screen.height,"Visible control lies inside the real viewport");
            for(var other:visible)require(widget.getX()+widget.getWidth()<=other.getX()||other.getX()+other.getWidth()<=widget.getX()
                ||widget.getY()+widget.getHeight()<=other.getY()||other.getY()+other.getHeight()<=widget.getY(),"Visible controls do not overlap");
            visible.add(widget);
        }
        for(var node:WeaponMasteryTree.nodes())require(screen.nodeButton(node.id())!=null&&screen.nodeButton(node.id()).visible,"Every catalog node is reachable");
        require(visible.size()==7,"All five nodes, purchase, and back controls exist");
    }

    private static void setup(ServerPlayer player){
        require(!player.isCreative()&&!player.isSpectator(),"Fixture is an ordinary survival player");
        var level=player.serverLevel();level.setDayTime(4000);
        int x=CityPlan.half(1)+58,z=0;
        for(int cx=(x-8)>>4;cx<=(x+8)>>4;cx++)for(int cz=(z-8)>>4;cz<=(z+8)>>4;cz++)level.getChunk(cx,cz);
        var ground=ExpeditionGround.walkable(level,1,x,z);require(ground!=null,"Disposable combat lane has ground");
        int y=ground.getY();
        for(int dx=-7;dx<=7;dx++)for(int dz=-7;dz<=7;dz++){
            var at=new BlockPos(x+dx,y,z+dz);level.setBlock(at.below(),Blocks.STONE.defaultBlockState(),2);
            for(int dy=0;dy<4;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
        }
        require(player.teleportTo(level,x+.5,y,z+.5,Set.of(),0,0),"Survival player placed on disposable lane");
        require(!CityRules.isSafeZone(level,x,z),"Actual combat fixture is outside city protection");
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
        player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);player.getFoodData().setFoodLevel(20);
        var data=CharacterProgressData.get(level.getServer());var owner=owner(player);
        require(data.state(owner).masteryExperience(Mastery.SWORD)==0&&data.masteryAllocation(owner).equals(WeaponMasteryTree.EMPTY),"Fresh progression before the explicit fixture grant");
        require(data.awardNext(owner,CharacterProgress.Source.TRAIN,0,Mastery.SWORD,FIXTURE_SWORD_XP),"Disposable fixture mastery grant");
        require(data.state(owner).mastery(Mastery.SWORD)==9,"Fixture starts just below mastery level 10");
        LOG.info("SAO_MASTERY_FIXTURE_SEED sword_xp={} source=TRAIN artificial_setup=true",FIXTURE_SWORD_XP);
    }
    private static void prepareTarget(ServerPlayer player,boolean lethal){
        var level=player.serverLevel();
        require(player.getMainHandItem().is(SaoItems.STEEL_SWORD.get())&&player.getOffhandItem().isEmpty(),"Real persisted mainhand sword and empty offhand");
        player.setSprinting(false);player.setDeltaMovement(Vec3.ZERO);
        require(player.teleportTo(level,player.getX(),player.getY(),player.getZ(),Set.of(),0,0),"Face native attack target");
        player.setHealth(player.getMaxHealth()*(lethal?1.0f:.30f));
        var mob=EntityType.HUSK.create(level);require(mob!=null,"Ordinary real hostile target created");
        mob.setNoAi(true);mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);mob.setHealth(lethal?2:100);
        mob.moveTo(player.getX(),player.getY(),player.getZ()+1.35,180,0);
        require(level.addFreshEntity(mob)&&player.hasLineOfSight(mob),"Real hostile target is in native sword reach");
        target=mob.getUUID();targetHealth=mob.getHealth();durability=player.getMainHandItem().getDamageValue();
        swordXpBefore=CharacterProgressData.get(level.getServer()).state(owner(player)).masteryExperience(Mastery.SWORD);
        nativeHits=0;nativeMultiplier=0;nativeDamage=0;nativeItemAttributed=false;nativeAnimation="";actionRendered=false;
    }
    private static void attack(ServerPlayer player){
        var mob=(Husk)player.serverLevel().getEntity(target);require(mob!=null&&mob.isAlive(),"Live native target before attack");
        Access.attack(player,mob);
    }
    private static void verifyNative(ServerPlayer player,boolean lethal,Minecraft c){
        var mob=player.serverLevel().getEntity(target);
        long after=CharacterProgressData.get(player.serverLevel().getServer()).state(owner(player)).masteryExperience(Mastery.SWORD);
        require(nativeHits==1&&nativeDamage>0&&nativeItemAttributed&&nativeAnimation.startsWith("epicfight:"),"One real damage delivery from the actual native sword animation and used item");
        require(Math.abs(nativeMultiplier-(lethal?1.14f:1.16f))<.0001f,"Real native source carries the expected conditional mastery factor");
        require(player.getMainHandItem().getDamageValue()==durability+1,"One real native hit caused one durability loss");
        if(lethal){
            require(mob==null||!mob.isAlive(),"The real sword strike killed its target");
            require(after>swordXpBefore&&CharacterProgressData.get(player.serverLevel().getServer()).state(owner(player)).mastery(Mastery.SWORD)==10,
                "Normal attributed kill awarded Sword XP and crossed the next mastery threshold");
            LOG.info("SAO_MASTERY_NATIVE_EARNED_OK xp_before={} xp_after={} multiplier={} actual_damage={} animation={}",swordXpBefore,after,nativeMultiplier,nativeDamage,nativeAnimation);
        }else{
            require(mob instanceof Husk husk&&husk.isAlive()&&husk.getHealth()<targetHealth,"Basic native combat remains available after reopening");
            require(after==swordXpBefore,"A nonlethal hit grants no fabricated kill XP");
            LOG.info("SAO_MASTERY_NATIVE_REOPEN_OK xp_unchanged={} multiplier={} actual_damage={} animation={}",after,nativeMultiplier,nativeDamage,nativeAnimation);
        }
        var observed=new Properties();observed.setProperty("phase",PHASE);observed.setProperty("hits",Integer.toString(nativeHits));
        observed.setProperty("animation",nativeAnimation);observed.setProperty("multiplier",Float.toString(nativeMultiplier));
        observed.setProperty("damage",Float.toString(nativeDamage));observed.setProperty("swordXpBefore",Long.toString(swordXpBefore));
        observed.setProperty("swordXpAfter",Long.toString(after));observed.setProperty("wear",Integer.toString(player.getMainHandItem().getDamageValue()-durability));
        writeProperties(evidence(c).resolve(PHASE+"-native.properties"),observed);
        if(mob!=null)mob.discard();target=null;
    }

    private static CharacterProgressData.Owner owner(ServerPlayer player){return new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,player.getUUID());}
    private static Properties receipt(ServerPlayer player){
        var data=CharacterProgressData.get(player.serverLevel().getServer());var owner=owner(player);
        var state=data.state(owner);var allocation=data.masteryAllocation(owner);var result=new Properties();
        result.setProperty("catalogVersion",WeaponMasteryTree.VERSION);result.setProperty("owner",player.getUUID().toString());
        result.setProperty("fixtureSeedXp",Long.toString(FIXTURE_SWORD_XP));result.setProperty("characterState",state.toString());
        result.setProperty("swordXp",Long.toString(state.masteryExperience(Mastery.SWORD)));
        result.setProperty("swordMastery",Long.toString(state.mastery(Mastery.SWORD)));
        result.setProperty("points",Long.toString(WeaponMasteryTree.availablePoints(allocation,state.mastery(Mastery.SWORD))));
        result.setProperty("revision",Long.toString(allocation.revision()));result.setProperty("spent",Long.toString(allocation.spent()));
        result.setProperty("ranks",new TreeMap<>(allocation.ranks()).toString());return result;
    }
    private static void requireComplete(Allocation allocation){
        require(allocation.revision()==8&&allocation.spent()==9&&allocation.ranks().size()==5,"Complete bounded tree counters");
        for(var node:WeaponMasteryTree.nodes())require(allocation.rank(node.id())==node.maxRank(),"Saved research rank "+node.id());
    }
    private static void writeProperties(Path path,Properties values){
        // Stable order without timestamps makes the two independent-process receipts byte-comparable.
        var sorted=new TreeMap<String,String>();values.forEach((k,v)->sorted.put(k.toString(),v.toString()));
        var text=new StringBuilder();sorted.forEach((k,v)->{
            require(!k.contains("\n")&&!v.contains("\n")&&!v.contains("\\"),"Single-line acceptance receipt values");
            text.append(k).append('=').append(v).append('\n');
        });
        try{Files.createDirectories(path.getParent());Files.writeString(path,text,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);}
        catch(IOException ex){throw new IllegalStateException("Could not write fresh mastery acceptance evidence",ex);}
    }
    private static Properties readProperties(Path path){
        var values=new Properties();
        try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)){values.load(reader);return values;}
        catch(IOException ex){throw new IllegalStateException("Could not read the prior JVM's mastery receipt",ex);}
    }
    private static void action(Minecraft c,Consumer<ServerPlayer> action){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var player=server.getPlayerList().getPlayer(id);require(player!=null,"Integrated server player remains connected");action.accept(player);},server::execute);
    }
    private static void resize(Minecraft c,int width,int height){
        c.options.guiScale().set(2);c.resizeDisplay();GLFW.glfwSetWindowSize(c.getWindow().getWindow(),width,height);
    }
    private static boolean dimensions(Minecraft c,int width,int height){return c.getWindow().getGuiScaledWidth()==width&&c.getWindow().getGuiScaledHeight()==height;}
    private static void pressKey(Minecraft c,int key){
        long window=c.getWindow().getWindow();c.keyboardHandler.keyPress(window,key,0,GLFW.GLFW_PRESS,0);c.keyboardHandler.keyPress(window,key,0,GLFW.GLFW_RELEASE,0);
    }
    private static boolean captured(Minecraft c,String label){
        if(CAPTURED.contains(label))return true;
        if(capturePending==null){
            moveCaptureCursor(c,24,24);
            capturePending=label;captureScreen=c.screen;cursorFinal=false;cursorMoveAt=ticks+1;
        }
        return false;
    }
    private static void moveCaptureCursor(Minecraft c,double x,double y){
        if(c.screen!=null){
            c.screen.setFocused(null);
            for(var child:c.screen.children())if(child instanceof AbstractWidget widget)widget.setFocused(false);
        }
        long window=c.getWindow().getWindow();GLFW.glfwSetCursorPos(window,x,y);
        // GLFW warps can leave the render coordinates cached under Xvfb. Route the
        // same coordinates through the ordinary mapped callback; never edit pixels
        // or suppress production tooltips to make a screenshot appear correct.
        try{
            var move=net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove",long.class,double.class,double.class);
            move.setAccessible(true);move.invoke(c.mouseHandler,window,x,y);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("Could not route the fixture cursor through MouseHandler",ex);}
    }
    private static Path evidence(Minecraft c){return c.gameDirectory.toPath().resolve("weapon-mastery-evidence");}
    private static void capture(Minecraft c,String label){
        try{
            Files.createDirectories(evidence(c));var path=evidence(c).resolve(label+".png");
            require(!Files.exists(path),"No stale screenshot may satisfy acceptance");
            try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){image.writeToFile(path);}
        }catch(IOException ex){throw new IllegalStateException("Could not capture real mastery framebuffer",ex);}
    }
    private static boolean key(Component text,String key){return text.getContents() instanceof TranslatableContents contents&&contents.getKey().equals(key);}
    private static void next(){stage++;ticks=0;}
    private static void finish(Minecraft c,String marker){
        require(pending==null&&capturePending==null,"Acceptance work has drained before saving");
        shutdownServer=c.getSingleplayerServer();require(shutdownServer!=null,"The actual integrated server remains connected");
        completionMarker=marker;quitting=true;quitTicks=0;shutdownStep="pause_menu";
        startShutdownDiagnostics(evidence(c));
        // Use vanilla's own Save and Quit action while the client/render loop is
        // still running. Only stop the client after the server's normal save and
        // stop lifecycle has completed and the title screen has returned.
        c.setScreen(new PauseScreen(true));
        LOG.info("SAO_MASTERY_SAVE_QUIT_BEGIN phase={}",PHASE);
    }
    private static void quit(Minecraft c){
        quitTicks++;
        if(shutdownStep.equals("pause_menu")){
            require(c.screen instanceof PauseScreen,"Vanilla pause menu is open for Save and Quit");
            if(quitTicks<2)return;
            for(var child:c.screen.children())if(child instanceof Button button&&button.active&&button.visible
                &&(key(button.getMessage(),"menu.returnToMenu")||key(button.getMessage(),"menu.disconnect"))){
                // Set the phase first: vanilla disconnect can pump nested client
                // frames while it waits for the integrated server to stop.
                shutdownStep="saving_and_stopping_server";click(c.screen,button);return;
            }
            throw new IllegalStateException("Vanilla Save and Quit button was not found");
        }
        if(c.screen instanceof TitleScreen&&c.player==null&&c.level==null&&c.getSingleplayerServer()==null&&shutdownServerStopped){
            var save=c.gameDirectory.toPath().resolve("saves/"+WORLD);
            require(Files.isRegularFile(save.resolve("level.dat"))&&Files.isRegularFile(save.resolve("data/sao_characters.dat")),
                "Normal shutdown produced the real world and character save files");
            shutdownStep="stopping_client_after_saved_server";
            LOG.info("SAO_MASTERY_SAVE_QUIT_COMPLETE phase={}",PHASE);
            LOG.info(completionMarker);done=true;c.stop();
        }
    }
    private static void startShutdownDiagnostics(Path directory){
        var diagnostics=new Thread(()->{
            int previous=0;
            for(int elapsed:new int[]{30,60,120}){
                try{Thread.sleep((elapsed-previous)*1000L);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
                previous=elapsed;
                // This daemon cannot keep a successful JVM alive. If either the
                // normal server save or subsequent client close stalls, retain
                // bounded stacks before the outer harness timeout rejects it.
                String step=shutdownStep;
                var text=new StringBuilder("phase=").append(PHASE).append(" elapsed_seconds=").append(elapsed)
                    .append(" step=").append(step).append(" server_stopped=").append(shutdownServerStopped).append('\n');
                var threads=ManagementFactory.getThreadMXBean().dumpAllThreads(true,true,96);
                java.util.Arrays.sort(threads,java.util.Comparator.comparing(java.lang.management.ThreadInfo::getThreadName));
                for(var thread:threads){
                    text.append('\n').append('"').append(thread.getThreadName()).append("\" id=").append(thread.getThreadId())
                        .append(" state=").append(thread.getThreadState()).append(" lock=").append(thread.getLockInfo())
                        .append(" owner=").append(thread.getLockOwnerName()).append('\n');
                    for(var frame:thread.getStackTrace())text.append("    at ").append(frame).append('\n');
                    for(var lock:thread.getLockedMonitors())text.append("    locked monitor ").append(lock).append('\n');
                    for(var lock:thread.getLockedSynchronizers())text.append("    locked synchronizer ").append(lock).append('\n');
                }
                var path=directory.resolve(PHASE+"-shutdown-"+elapsed+"s.txt");
                try{Files.writeString(path,text,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
                    LOG.warn("SAO_MASTERY_SHUTDOWN_DIAGNOSTIC phase={} elapsed_seconds={} step={} file={}",PHASE,elapsed,step,path.getFileName());
                }catch(IOException ex){LOG.error("Could not retain mastery shutdown thread diagnostics",ex);}
            }
        },"SAO mastery shutdown diagnostics");
        diagnostics.setDaemon(true);diagnostics.start();
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}

    /** Optional API linkage is reached only by this explicitly enabled fixture. */
    private static final class Access {
        private static boolean ready(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return patch!=null&&patch.isEpicFightMode()&&patch.getEntityState().canBasicAttack();
        }
        private static boolean action(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return patch!=null&&patch.getEntityState().inaction();
        }
        private static void attack(ServerPlayer player,Husk target){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(player);
            require(patch!=null&&patch.isEpicFightMode()&&patch.getEntityState().canBasicAttack(),"Real server native sword attack is ready");
            var capability=patch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
            require(capability.getWeaponCategory()==yesman.epicfight.world.capabilities.item.CapabilityItem.WeaponCategories.SWORD
                &&capability.getStyle(patch)==yesman.epicfight.world.capabilities.item.CapabilityItem.Styles.ONE_HAND,"Native one-handed sword moveset");
            var moves=capability.getAutoAttackMotion(patch);require(!moves.isEmpty(),"Epic Fight supplies the actual sword animation");
            patch.setAttackTarget(target);patch.playAnimationSynchronized(moves.getFirst(),0);
        }
        private static void observe(LivingDamageEvent.Post event){
            if(!(event.getSource() instanceof yesman.epicfight.world.damagesource.EpicFightDamageSource source)
                ||!(source.getEntity() instanceof ServerPlayer player))return;
            nativeHits++;nativeDamage+=event.getNewDamage();
            nativeMultiplier=dev.anjo7778.sao.compat.EpicMasteryBridge.appliedMultiplier(source);
            nativeItemAttributed=source.getDirectEntity()==player&&source.getUsedItem()==player.getMainHandItem()
                &&source.getUsedItem().is(SaoItems.STEEL_SWORD.get());
            nativeAnimation=source.getAnimation().registryName().toString();
        }
    }
}
