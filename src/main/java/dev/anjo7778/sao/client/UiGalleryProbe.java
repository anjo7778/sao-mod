package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CharacterProgress;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.HudLayout;
import dev.anjo7778.sao.simulation.NpcRoster;
import dev.anjo7778.sao.world.CharacterProgressData;
import dev.anjo7778.sao.world.NpcPopulationData;
import net.minecraft.client.CameraType;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Real framebuffer and interaction acceptance in a disposable world. Every
 * UiGallery*.class (including nested classes) is excluded from release builds.
 * Inventory, XP, NPC positioning and health below are explicitly fixture setup. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class UiGalleryProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.uiGalleryProbe");
    private static final String WORLD="sao-ui-gallery-test";
    private static final String[] PAGES={"Character","Equipment","Tech tree","Professions","Social","World","Controls","Camera","Guide"};
    private static final Set<String> CAPTURED=new HashSet<>();
    private static final List<String> RECEIPT=new ArrayList<>();
    private static int stage,ticks,view,page,helper,hud,quitTicks;
    private static boolean opened,backupConfirmed,done,scrolled,helperOpen,inspectionSent,quitting,quitPressed;
    private static volatile boolean serverStopped;
    private static UUID npcId;
    private static CompletableFuture<Void> pending;
    private static String capturePending;
    private static Screen captureScreen;
    private static long frames,captureAfter;
    private UiGalleryProbe(){}

    @SubscribeEvent public static void stopped(ServerStoppedEvent event){if(ENABLED&&quitting)serverStopped=true;}
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        if(!ENABLED||done)return;frames++;
        var c=Minecraft.getInstance();
        if(capturePending==null||c.screen!=captureScreen||frames<captureAfter)return;
        try{
            Path dir=evidence(c);Files.createDirectories(dir);Path path=dir.resolve(capturePending+".png");
            require(!Files.exists(path),"No old screenshot may satisfy gallery acceptance");
            try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){
                image.writeToFile(path);
                RECEIPT.add(capturePending+"\t"+image.getWidth()+"x"+image.getHeight()+"\t"
                    +c.getWindow().getGuiScaledWidth()+"x"+c.getWindow().getGuiScaledHeight()+"\t"
                    +(c.screen==null?"world":c.screen.getClass().getSimpleName()));
            }
            if(capturePending.contains("-hud-")&&!capturePending.endsWith("hidden")&&!capturePending.endsWith("chat"))UiGalleryHud.verifyPixels(c,path);
            if(c.screen instanceof NpcDialogueScreen dialogue)verifyDialoguePixels(c,dialogue,path);
            LOG.info("SAO_UI_FRAME {}",capturePending);CAPTURED.add(capturePending);capturePending=null;
        }catch(Exception ex){throw new IllegalStateException("Could not capture actual UI framebuffer",ex);}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||done)return;var c=Minecraft.getInstance();
        if(quitting){quit(c);return;}
        if(!opened&&c.screen instanceof TitleScreen title){
            opened=true;require(!Files.exists(c.gameDirectory.toPath().resolve("saves/"+WORLD)),"Fresh gallery world required");
            require(!Files.exists(evidence(c)),"Fresh UI evidence required");
            c.options.renderDistance().set(4);c.options.simulationDistance().set(5);c.options.guiScale().set(2);
            var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);rules.getRule(GameRules.RULE_NATURAL_REGENERATION).set(false,null);
            var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
            c.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings("SAO interface gallery",GameType.SURVIVAL,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);return;
        }
        if(!backupConfirmed&&c.screen instanceof BackupConfirmScreen screen
            &&(key(screen.getTitle(),"selectWorld.backupQuestion.experimental")||key(screen.getTitle(),"selectWorld.backupQuestion.customized"))){
            for(var child:screen.children())if(child instanceof Button b&&b.active&&b.visible&&key(b.getMessage(),"selectWorld.backupJoinSkipButton")){
                backupConfirmed=true;click(screen,b);return;
            }
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        require(++ticks<600,"UI gallery timeout stage="+stage+" view="+view+" screen="+c.screen);
        switch(stage){
            case 0->{
                var s=ProfileNetwork.clientSnapshot();if(ticks<60||s==null||!s.available()||c.screen!=null)return;
                action(c,UiGalleryProbe::setup);resize(c,0);next();
            }
            case 1->{
                if(ticks<20||!dimensions(c,view)||npc(c)==null)return;
                c.player.getInventory().selected=8;c.options.setCameraType(CameraType.FIRST_PERSON);
                pressKey(c,GLFW.GLFW_KEY_M);next();
            }
            case 2->menuGallery(c);
            case 3->{
                require(c.screen instanceof AincradMenu,"Real menu returned after navigation");
                var menu=(AincradMenu)c.screen;click(menu,menu.navigationButton("Character"));click(menu,menu.actionButton("appearance"));
                require(c.screen instanceof HdAvatarScreen,"Appearance action opened the actual creator");checkWidgets(c.screen);c.screen.onClose();next();
            }
            case 4->{
                var menu=(AincradMenu)c.screen;click(menu,menu.navigationButton("Equipment"));click(menu,menu.actionButton("inventory"));
                require(c.screen instanceof AincradInventoryScreen,"Equipment action opened the actual container");next();
            }
            case 5->{
                var screen=(AincradInventoryScreen)c.screen;if(ticks<10)return;checkInventory(c,screen);
                if(!captured(c,prefix()+"inventory"))return;
                // Pick up a real stack, click the decorative frame, split one and return the remainder.
                slotClick(screen,9,0);require(screen.getMenu().getCarried().getCount()==8,"Real inventory pickup");
                screen.mouseClicked(screen.frameX()+7,screen.frameY()+7,0);screen.mouseReleased(screen.frameX()+7,screen.frameY()+7,0);
                require(screen.getMenu().getCarried().getCount()==8,"Decorative frame click never drops a carried stack");
                slotClick(screen,13,1);require(screen.getMenu().getCarried().getCount()==7,"Native right-click split");slotClick(screen,9,0);
                require(screen.getMenu().getCarried().isEmpty(),"Native cursor stack returned");
                // Exercise vanilla's real quick-move protocol. A synthetic key
                // callback cannot change GLFW's physical Shift state in Xvfb.
                c.gameMode.handleInventoryMouseClick(screen.getMenu().containerId,13,0,
                    net.minecraft.world.inventory.ClickType.QUICK_MOVE,c.player);
                next();
            }
            case 6->{
                if(ticks<12)return;
                action(c,p->{
                    int count=0;for(int i=0;i<36;i++)if(p.getInventory().getItem(i).is(Items.STICK))count+=p.getInventory().getItem(i).getCount();
                    require(count==8&&p.inventoryMenu.getCarried().isEmpty(),"Server confirms item conservation and empty cursor");
                    require(p.getInventory().getItem(9).is(Items.STICK)&&p.getInventory().getItem(9).getCount()==7,"Server confirms split remainder");
                    require(p.getInventory().getItem(13).isEmpty(),"Native quick-move emptied its source slot");
                    require(p.getInventory().getItem(1).is(Items.STICK)&&p.getInventory().getItem(1).getCount()==1,"Native quick-move reached the actual hotbar");
                    p.getInventory().setItem(1,ItemStack.EMPTY);p.getInventory().setItem(9,new ItemStack(Items.STICK,8));p.containerMenu.broadcastChanges();
                    LOG.info("SAO_UI_INVENTORY_OK view={} source=server slots=true split=true quick_move=true frame_drop=false",view);
                });
                var screen=(AincradInventoryScreen)c.screen;click(screen,screen.backButton());require(c.screen instanceof AincradMenu,"Native close returned to owner menu");next();
            }
            case 7->{
                var menu=(AincradMenu)c.screen;click(menu,menu.navigationButton("Tech tree"));click(menu,menu.actionButton("mastery"));next();
            }
            case 8->{
                if(!(c.screen instanceof WeaponMasteryScreen screen)||!screen.ready()||ticks<10)return;
                checkWidgets(screen);if(!captured(c,prefix()+"tech-tree"))return;screen.onClose();helper=0;helperOpen=false;next();
            }
            case 9->{
                if(helper>=UiGalleryScreens.names().size()){c.setScreen(null);hud=0;AdventureGuide.replay(c);next();return;}
                if(!helperOpen){UiGalleryScreens.open(c,helper,new AincradMenu());helperOpen=true;ticks=0;return;}
                if(!UiGalleryScreens.ready(c,helper,ticks))return;
                UiGalleryScreens.verify(c,helper);if(!captured(c,prefix()+UiGalleryScreens.names().get(helper)))return;
                UiGalleryScreens.close(c,helper);helper++;helperOpen=false;ticks=0;
            }
            case 10->{
                if(hud>=HudLayout.Size.values().length){action(c,p->{p.setHealth(5);p.getFoodData().setFoodLevel(6);});next();return;}
                var size=HudLayout.Size.values()[hud];MenuPreferences.hudSize=size;
                if(ticks<12||AincradHud.target()==null)return;
                UiGalleryHud.verify(c,true,view==0||AincradHud.rightDockWidth(c.getWindow().getGuiScaledWidth())>=90);
                if(!captured(c,prefix()+"hud-"+size.name().toLowerCase(java.util.Locale.ROOT)))return;
                hud++;ticks=0;
            }
            case 11->{
                if(c.screen instanceof net.minecraft.client.gui.screens.ChatScreen){
                    if(ticks<8)return;
                    require(AincradHud.targetBounds(c.getWindow().getGuiScaledWidth())==null
                        &&AdventureGuide.bounds(c.getWindow().getGuiScaledWidth(),c.getWindow().getGuiScaledHeight())==null,
                        "Focused chat keeps the upper overlay area clear");
                    if(!captured(c,prefix()+"hud-chat"))return;c.screen.onClose();c.options.hideGui=true;next();return;
                }
                if(ticks<20||c.player.getHealth()>6)return;UiGalleryHud.verify(c,true,false);
                if(!captured(c,prefix()+"hud-low"))return;
                c.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));ticks=0;
            }
            case 12->{
                if(ticks<8)return;require(!AincradHud.active()&&AincradHud.targetBounds(c.getWindow().getGuiScaledWidth())==null
                    &&AdventureGuide.bounds(c.getWindow().getGuiScaledWidth(),c.getWindow().getGuiScaledHeight())==null,"Hide GUI hides all owned HUD cards");
                if(!captured(c,prefix()+"hud-hidden"))return;c.options.hideGui=false;
                action(c,p->{p.setHealth(15);p.getFoodData().setFoodLevel(17);});next();
            }
            case 13->{
                if(ticks<12||npc(c)==null)return;require(c.screen==null,"World is active before actual NPC interaction");
                c.gameMode.interact(c.player,npc(c),InteractionHand.MAIN_HAND);next();
            }
            case 14->{
                if(!(c.screen instanceof NpcDialogueScreen screen)||ticks<8)return;
                require(screen.snapshot().owner().equals(c.player.getUUID())&&screen.snapshot().npc().equals(npcId)
                    &&screen.snapshot().section().equals("Conversation"),"Normal interaction delivered the real server-authored NPC response");
                checkWidgets(screen);if(!captured(c,prefix()+"npc-conversation"))return;click(screen,screen.closeButton());
                c.options.keyShift.setDown(true);inspectionSent=false;next();
            }
            case 15->{
                if(!inspectionSent){
                    if(ticks<25)return;require(c.player.isShiftKeyDown(),"Normal crouch input reached the local player");
                    c.gameMode.interact(c.player,npc(c),InteractionHand.MAIN_HAND);inspectionSent=true;ticks=0;return;
                }
                c.options.keyShift.setDown(false);
                if(!(c.screen instanceof NpcDialogueScreen screen)||ticks<8)return;
                require(screen.snapshot().section().equals("Character profile")&&screen.snapshot().npc().equals(npcId),"Crouch interaction delivered a real inspection");
                require(screen.snapshot().lines().size()>32,"All real mastery rows survive the bounded inspection packet");
                checkWidgets(screen);if(!captured(c,prefix()+"npc-profile"))return;
                require(screen.scrollMaximum()>0&&screen.keyPressed(GLFW.GLFW_KEY_END,0,0),"Long NPC profile is keyboard-scrollable");
                if(!captured(c,prefix()+"npc-profile-scrolled"))return;click(screen,screen.closeButton());
                LOG.info("SAO_UI_VIEWPORT_PASS gui={}x{} frames={}",c.getWindow().getGuiScaledWidth(),c.getWindow().getGuiScaledHeight(),CAPTURED.size());
                if(view==0){view=1;page=0;scrolled=false;resize(c,1);stage=1;ticks=0;return;}
                view=0;resize(c,0);next();
            }
            case 16->{if(ticks>=12&&dimensions(c,view)){action(c,UiGalleryWorld::prepare);next();}}
            case 17->{
                if(ticks<20||!UiGalleryWorld.ready(c))return;UiGalleryWorld.verify(c);
                if(!captured(c,prefix()+"npc-world-menu"))return;
                if(view==0){view=1;resize(c,1);stage=16;ticks=0;return;}
                LOG.info("SAO_UI_WORLD_MENU_OK");finish(c);
            }
            default->throw new IllegalStateException("Unknown UI gallery stage "+stage);
        }
    }
    private static void menuGallery(Minecraft c){
        if(!(c.screen instanceof AincradMenu menu)||menu.age()<22)return;
        if(page>=PAGES.length){next();return;}
        String name=PAGES[page];
        if(!menu.pageName().equals(name)){click(menu,menu.navigationButton(name));ticks=0;return;}
        if(ticks<8)return;checkWidgets(menu);
        String label=prefix()+"menu-"+name.toLowerCase(java.util.Locale.ROOT).replace(' ','-')+(scrolled?"-scrolled":"");
        if(!captured(c,label))return;
        if(!scrolled&&menu.scrollMaximum()>0){
            require(menu.keyPressed(GLFW.GLFW_KEY_END,0,0),"Real menu accepts keyboard End scrolling");
            require(menu.scrollOffset()==menu.scrollMaximum(),"Keyboard reaches the last real content row");scrolled=true;ticks=0;return;
        }
        menu.keyPressed(GLFW.GLFW_KEY_HOME,0,0);require(menu.scrollOffset()==0,"Keyboard Home restores content start");
        page++;scrolled=false;ticks=0;
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();level.setDayTime(6000);int y=CityPlan.GROUND+8;
        for(int x=-6;x<=6;x++)for(int z=-4;z<=9;z++){
            var at=new BlockPos(x,y,z);level.setBlock(at.below(),Blocks.SMOOTH_STONE.defaultBlockState(),2);
            for(int dy=0;dy<4;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
        }
        require(p.teleportTo(level,.5,y,5.5,Set.of(),180,0),"Disposable UI observation platform");
        for(int i=0;i<36;i++)p.getInventory().setItem(i,ItemStack.EMPTY);
        p.getInventory().setItem(0,new ItemStack(SaoItems.STEEL_SWORD.get()));
        p.getInventory().setItem(9,new ItemStack(Items.STICK,8));p.getInventory().setItem(10,new ItemStack(Items.TORCH,16));
        p.getInventory().setItem(11,new ItemStack(Items.BREAD,12));p.getInventory().setItem(12,new ItemStack(SaoItems.STEEL_INGOT.get(),4));
        p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));p.setHealth(15);p.getFoodData().setFoodLevel(17);
        p.getInventory().selected=8;p.containerMenu.broadcastChanges();
        var data=CharacterProgressData.get(level.getServer());
        data.awardNext(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID()),CharacterProgress.Source.TRAIN,0,CharacterProgress.Mastery.SWORD,2240);
        var pop=NpcPopulationData.get(level.getServer());pop.discover(1,42);
        var chosen=NpcRoster.generate(42,1).stream().filter(s->s.profile().occupation()==NpcRoster.Occupation.RESIDENT).findFirst().orElseThrow();
        npcId=chosen.profile().id();if(level.getEntity(npcId)!=null)level.getEntity(npcId).discard();
        var npcOwner=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,npcId);
        var masteries=CharacterProgress.Mastery.values();
        for(int i=0;i<Math.min(34,masteries.length);i++)data.awardNext(npcOwner,CharacterProgress.Source.TRAIN,0,masteries[i],40);
        var npc=SaoEntities.CITY_NPC.get().create(level);require(npc!=null,"Actual roster NPC exists");
        npc.bind(pop.state(1,npcId));npc.setNoAi(true);npc.setNoGravity(true);npc.moveTo(.5,y,2.8,0,0);npc.yBodyRot=0;npc.yHeadRot=0;
        require(level.addFreshEntity(npc),"Bound roster NPC placed in disposable gallery");
        LOG.info("SAO_UI_FIXTURE_SEED artificial_setup=true sword_xp=2240 real_inventory=true npc={}",npcId);
    }
    private static CityNpc npc(Minecraft c){
        if(c.level==null)return null;
        for(var entity:c.level.entitiesForRendering())if(entity instanceof CityNpc npc&&npc.getUUID().equals(npcId))return npc;
        return null;
    }
    private static void checkInventory(Minecraft c,AincradInventoryScreen screen){
        checkWidgets(screen);require(screen.getMenu()==c.player.inventoryMenu,"Exactly the real player inventory menu");
        require(screen.frameX()>=0&&screen.frameY()>=0&&screen.frameX()+screen.frameWidth()<=screen.width
            &&screen.frameY()+screen.frameHeight()<=screen.height,"Entire inventory frame fits");
        for(var slot:screen.getMenu().slots)if(slot.isActive()){
            int x=screen.slotX(slot.index),y=screen.slotY(slot.index);
            require(x-8>=0&&x+8<=screen.width&&y-8>=0&&y+8<=screen.height,"Every actual slot remains inside the viewport");
            for(var child:screen.children())if(child instanceof AbstractWidget w&&w.visible)
                require(x+8<=w.getX()||x-8>=w.getX()+w.getWidth()||y+8<=w.getY()||y-8>=w.getY()+w.getHeight(),"No button covers an actual item slot");
        }
    }
    private static void slotClick(AincradInventoryScreen screen,int index,int button){
        double x=screen.slotX(index),y=screen.slotY(index);screen.mouseClicked(x,y,button);screen.mouseReleased(x,y,button);
    }
    static void checkWidgets(Screen screen){
        var seen=new ArrayList<AbstractWidget>();
        for(var child:screen.children())if(child instanceof AbstractWidget w&&w.visible){
            require(w.getX()>=0&&w.getY()>=0&&w.getX()+w.getWidth()<=screen.width&&w.getY()+w.getHeight()<=screen.height,
                "Visible control fits viewport: "+screen.getClass().getSimpleName()+" "+w.getMessage().getString());
            for(var other:seen)require(w.getX()+w.getWidth()<=other.getX()||other.getX()+other.getWidth()<=w.getX()
                ||w.getY()+w.getHeight()<=other.getY()||other.getY()+other.getHeight()<=w.getY(),"Visible native controls do not overlap: "+w.getMessage()+" / "+other.getMessage());
            seen.add(w);
        }
    }
    private static void click(Screen screen,Button b){
        require(b!=null&&b.visible&&b.active,"Visible enabled production control");
        double x=b.getX()+b.getWidth()/2.0,y=b.getY()+b.getHeight()/2.0;
        require(screen.mouseClicked(x,y,0),"Normal screen click handled "+b.getMessage());screen.mouseReleased(x,y,0);
    }
    private static boolean captured(Minecraft c,String label){
        if(CAPTURED.contains(label))return true;
        if(capturePending==null){
            // Fixture inventory/XP grants can enqueue recipe/advancement toasts.
            // Clear those test notifications so they cannot obscure the screen under review.
            c.getToasts().clear();
            if(c.screen!=null){
                c.screen.setFocused(null);for(var child:c.screen.children())if(child instanceof AbstractWidget w)w.setFocused(false);
                long window=c.getWindow().getWindow();GLFW.glfwSetCursorPos(window,2,2);
                try{var move=net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove",long.class,double.class,double.class);move.setAccessible(true);move.invoke(c.mouseHandler,window,2d,2d);}
                catch(ReflectiveOperationException ex){throw new IllegalStateException("Could not route fixture cursor",ex);}
            }
            capturePending=label;captureScreen=c.screen;captureAfter=frames+3;
        }return false;
    }
    private static void verifyDialoguePixels(Minecraft c,NpcDialogueScreen screen,Path path){
        // This detects the actual second-backdrop bug found in image review:
        // widgets stayed bright while the already-drawn dialogue text was dimmed.
        try{
            var image=javax.imageio.ImageIO.read(path.toFile());
            double sx=image.getWidth()/(double)c.getWindow().getGuiScaledWidth(),sy=image.getHeight()/(double)c.getWindow().getGuiScaledHeight();
            int matches=0,color=AincradUi.TEXT;
            for(int y=(int)(screen.textY()*sy);y<(screen.textY()+screen.textHeight())*sy;y++)
                for(int x=(int)(screen.textX()*sx);x<(screen.textX()+screen.textWidth())*sx;x++){
                    int pixel=image.getRGB(x,y);
                    if(Math.abs((pixel>>>16&255)-(color>>>16&255))<=12&&Math.abs((pixel>>>8&255)-(color>>>8&255))<=12
                        &&Math.abs((pixel&255)-(color&255))<=12)matches++;
                }
            require(matches>=30,"Actual NPC reply text keeps its intended foreground contrast: "+matches);
        }catch(java.io.IOException ex){throw new IllegalStateException("NPC dialogue framebuffer could not be read",ex);}
    }
    private static String prefix(){return view==0?"wide-":"compact-";}
    private static Path evidence(Minecraft c){return c.gameDirectory.toPath().resolve("ui-gallery-evidence");}
    private static void action(Minecraft c,Consumer<ServerPlayer> action){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(id);require(p!=null,"Real server player connected");action.accept(p);},server::execute);
    }
    private static void resize(Minecraft c,int view){c.options.guiScale().set(2);c.resizeDisplay();GLFW.glfwSetWindowSize(c.getWindow().getWindow(),view==0?1280:640,view==0?720:480);}
    private static boolean dimensions(Minecraft c,int view){return c.getWindow().getGuiScaledWidth()==(view==0?640:320)&&c.getWindow().getGuiScaledHeight()==(view==0?360:240);}
    private static void pressKey(Minecraft c,int key){long w=c.getWindow().getWindow();c.keyboardHandler.keyPress(w,key,0,GLFW.GLFW_PRESS,0);c.keyboardHandler.keyPress(w,key,0,GLFW.GLFW_RELEASE,0);}
    private static boolean key(Component value,String name){return value.getContents() instanceof TranslatableContents t&&t.getKey().equals(name);}
    private static void next(){stage++;ticks=0;}
    private static void finish(Minecraft c){
        require(pending==null&&capturePending==null,"All gallery work completed before normal shutdown");
        require(CAPTURED.size()>=56,"All active screens captured at both sizes");
        try{Files.writeString(evidence(c).resolve("frames.tsv"),"image\tframebuffer\tlogical_gui\tscreen\n"+String.join("\n",RECEIPT)+"\n",StandardCharsets.UTF_8);}
        catch(Exception ex){throw new IllegalStateException("Gallery receipt failed",ex);}
        quitting=true;quitTicks=0;c.setScreen(new PauseScreen(true));
    }
    private static void quit(Minecraft c){
        require(++quitTicks<900,"UI save-and-quit timeout");
        if(!quitPressed){
            if(quitTicks<2)return;require(c.screen instanceof PauseScreen,"Vanilla pause screen for normal Save and Quit");
            for(var child:c.screen.children())if(child instanceof Button b&&b.visible&&b.active
                &&(key(b.getMessage(),"menu.returnToMenu")||key(b.getMessage(),"menu.disconnect"))){quitPressed=true;click(c.screen,b);return;}
            throw new IllegalStateException("Save and Quit control missing");
        }
        if(serverStopped&&c.screen instanceof TitleScreen&&c.player==null&&c.level==null&&c.getSingleplayerServer()==null){
            require(Files.isRegularFile(c.gameDirectory.toPath().resolve("saves/"+WORLD+"/level.dat")),"Actual saved world after normal shutdown");
            LOG.info("SAO_UI_GALLERY_PASS frames={} viewports=640x360,320x240 native_controls=true real_inventory=true server_dialogue=true",CAPTURED.size());done=true;c.stop();
        }
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
