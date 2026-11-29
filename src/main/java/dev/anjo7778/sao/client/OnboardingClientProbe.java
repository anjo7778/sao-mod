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
    private static boolean opened,backupConfirmed,done,identityEdited,skinImported;
    private static String capturePending,captureDone;
    private static final java.util.Set<String> captures=new java.util.HashSet<>();
    private static Screen captureScreen;
    private static net.minecraft.world.phys.Vec3 guideStart,guideGateStart;
    private static float guideGateYaw;
    private static int guideGateDx,guideGateDz;
    private static java.util.List<net.minecraft.core.BlockPos> guideGateRoute=java.util.List.of();
    private static java.util.UUID npcId;
    private static net.minecraft.world.phys.Vec3 returnPosition;
    private static float returnYaw,returnPitch;
    private static long npcFrames,lastPostNpcFrames,npcContourBefore,npcSurfaceBefore,lastOpenReads,lastHalfReads,lastClosedReads,lastSpeechReads;
    private static boolean greetingSent;
    private static int previousSelected;
    private static boolean npcWasNoAi,previousHudHidden;
    private static float npcYaw,npcPitch,npcBodyYaw,npcHeadYaw;
    private static net.minecraft.client.CameraType returnCamera;
    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        long frames=CityNpcRenderer.watchedFrames();
        boolean watchedDrawn=frames>lastPostNpcFrames;
        lastPostNpcFrames=frames;
        long open=CityNpcRenderer.watchedOpen(),half=CityNpcRenderer.watchedHalf(),closed=CityNpcRenderer.watchedClosed();
        boolean openDrawn=open>lastOpenReads,halfDrawn=half>lastHalfReads,closedDrawn=closed>lastClosedReads;
        lastOpenReads=open;lastHalfReads=half;lastClosedReads=closed;
        long speech=CityNpcRenderer.watchedSpeech();boolean speechDrawn=speech>lastSpeechReads;lastSpeechReads=speech;
        var c=Minecraft.getInstance();if(capturePending!=null&&c.screen==captureScreen){
            // The chosen NPC must have actually submitted geometry in the
            // just-rendered framebuffer, not simply have drawn sometime earlier.
            if("08-npc-closeup".equals(capturePending)&&(!watchedDrawn||!openDrawn))return;
            if("08-npc-blink-half".equals(capturePending)&&(!watchedDrawn||!halfDrawn))return;
            if("08-npc-blink-closed".equals(capturePending)&&(!watchedDrawn||!closedDrawn))return;
            if("08-npc-speaking".equals(capturePending)&&(!watchedDrawn||!speechDrawn))return;
            capture(c,capturePending);captureDone=capturePending;captures.add(captureDone);capturePending=null;
        }
    }
    private static boolean captured(Minecraft c,String label){
        if(captures.contains(label))return true;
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
                if(HdAvatarSkins.size()!=8192)return;
                verifyHd(c,8192);LOG.info("SAO_AVATAR_8K_REOPEN_OK");
                action(c,OnboardingClientProbe::verifyKit);next();
            }else if(stage==1&&ticks>=10){ProfileNetwork.beginAdventure();next();}
            else if(stage==2&&s!=null&&"ALREADY_CLAIMED".equals(s.result())){
                action(c,OnboardingClientProbe::verifyKit);next();
            }else if(stage==3&&ticks>=20){
                if(!captured(c,"reopened"))return;
                require(AdventureGuide.progress()==dev.anjo7778.sao.simulation.AdventureGuideProgress.COMPLETE,"Completed guide survives save reopen");
                finish(c,"SAO_ONBOARDING_REOPEN_PASS");
            }
            return;
        }
        switch(stage){
            case 0->{
                if(ticks<15||!(c.screen instanceof HdAvatarScreen screen))return;
                require(s!=null&&s.onboarding()&&!s.claimed(),"Automatic onboarding in new preset");
                if(!skinImported){
                    require(screen.awaitingSkin(),"First entry asks for explicit skin choice");
                    if(!captured(c,"00-avatar-import"))return;
                    var first=fixture(c,192);screen.onFilesDrop(java.util.List.of(first));verifyHd(c,192);
                    var large=fixture(c,8192);screen.onFilesDrop(java.util.List.of(large));verifyHd(c,8192);
                    var texture=HdAvatarSkins.texture();
                    press(screen,"Slim arms");require(texture.equals(HdAvatarSkins.texture()),"Model change reuses full resolution texture");
                    press(screen,"Classic arms");verifyHd(c,8192);
                    require(!screen.awaitingSkin(),"Validated upload enables continue");
                    skinImported=true;LOG.info("SAO_AVATAR_8K_IMPORT_OK");return;
                }
                if(!captured(c,"01-wardrobe"))return;
                press(screen,"Continue");
                press(screen,"Body");press(screen,"Tall");
                require(screen.draft().body()==dev.anjo7778.sao.simulation.AvatarAppearance.Body.TALL
                    &&AvatarLooks.current().body()!=screen.draft().body(),"Direct body choice only changes draft");
                press(screen,"Hair");press(screen,"Long layers");
                require(screen.draft().hair()==dev.anjo7778.sao.simulation.AvatarAppearance.Hair.LONG,"Direct hairstyle choice");
                press(screen,"Continue");next();
            }
            case 1->{
                if(ticks<12||!(c.screen instanceof HdAvatarScreen screen))return;
                if(!identityEdited){
                    for(var child:screen.children())if(child instanceof EditBox edit)edit.setValue(ALIAS);
                    press(screen,"Bow");identityEdited=true;return;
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
                if(ticks<12||!(c.screen instanceof HdAvatarScreen screen))return;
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
                if(ticks<12||!(c.screen instanceof HdAvatarScreen screen))return;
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
                guideStart=c.player.position();c.options.keyUp.setDown(true);next();
            }
            case 11->{
                if(AdventureGuide.progress()!=dev.anjo7778.sao.simulation.AdventureGuideProgress.MENU)return;
                c.options.keyUp.setDown(false);
                require(c.player.position().subtract(guideStart).horizontalDistance()>=4,"Real movement completes first guide objective");
                pressKey(c,org.lwjgl.glfw.GLFW.GLFW_KEY_M);next();
            }
            case 12->{
                if(!(c.screen instanceof AincradMenu menu)||menu.summoning()
                    ||AdventureGuide.progress()!=dev.anjo7778.sao.simulation.AdventureGuideProgress.FAVORITES)return;
                if(!captured(c,"06-guide-menu"))return;
                menu.onClose();next();
            }
            case 13->{
                if(c.screen!=null||ticks<12)return;
                pressKey(c,org.lwjgl.glfw.GLFW.GLFW_KEY_B);next();
            }
            case 14->{
                if(!(c.screen instanceof SkillFavoritesScreen book)
                    ||AdventureGuide.progress()!=dev.anjo7778.sao.simulation.AdventureGuideProgress.FIELD)return;
                if(!captured(c,"07-guide-favorites"))return;
                book.onClose();next();
            }
            case 15->{
                if(c.screen!=null||ticks<15)return;
                returnCamera=c.options.getCameraType();previousHudHidden=c.options.hideGui;
                c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);c.options.hideGui=true;
                action(c,p->{
                    var level=p.serverLevel();
                    var nearby=level.getEntitiesOfClass(dev.anjo7778.sao.entity.CityNpc.class,p.getBoundingBox().inflate(50),
                        n->n.isAlive()&&!n.isInvisible()&&n.appearance().hasGeometry()
                            &&n.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()
                            &&CityRules.isCity(level,n.getBlockX(),n.getBlockZ()));
                    nearby.sort(java.util.Comparator.comparingDouble(p::distanceToSqr));
                    for(var npc:nearby){
                        for(int[] offset:new int[][]{{0,3},{3,0},{0,-3},{-3,0},{3,3},{-3,-3}}){
                            var pos=ExpeditionGround.walkable(level,1,npc.getBlockX()+offset[0],npc.getBlockZ()+offset[1]);
                            if(pos==null||!CityRules.isCity(level,pos.getX(),pos.getZ()))continue;
                            var box=new net.minecraft.world.phys.AABB(pos.getX()+.2,pos.getY(),pos.getZ()+.2,pos.getX()+.8,pos.getY()+1.8,pos.getZ()+.8);
                            if(!level.noCollision(p,box))continue;
                            var eye=new net.minecraft.world.phys.Vec3(pos.getX()+.5,pos.getY()+1.62,pos.getZ()+.5);
                            if(level.clip(new net.minecraft.world.level.ClipContext(eye,npc.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,
                                net.minecraft.world.level.ClipContext.Fluid.NONE,p)).getType()!=net.minecraft.world.phys.HitResult.Type.MISS)continue;
                            returnPosition=p.position();returnYaw=p.getYRot();returnPitch=p.getXRot();
                            double dx=npc.getX()-eye.x,dz=npc.getZ()-eye.z;
                            float yaw=(float)(Math.toDegrees(Math.atan2(dz,dx))-90);
                            require(p.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,java.util.Set.of(),yaw,0),"Real safe close-up view");
                            npcId=npc.getUUID();
                            // Pause this naturally spawned actor only for the
                            // disposable close-up. Restore its AI before saving.
                            npcWasNoAi=npc.isNoAi();npcYaw=npc.getYRot();npcPitch=npc.getXRot();npcBodyYaw=npc.yBodyRot;npcHeadYaw=npc.getYHeadRot();
                            npc.setNoAi(true);npc.getNavigation().stop();npc.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                            // Actual server actor faces the camera in this
                            // disposable close-up; restore pose and AI later.
                            float faceYaw=net.minecraft.util.Mth.wrapDegrees(yaw+180);
                            npc.setYRot(faceYaw);npc.setXRot(0);npc.yBodyRot=faceYaw;npc.setYHeadRot(faceYaw);
                            LOG.info("SAO_NPC_CLOSEUP_TARGET {} appearance={} distance={}",npcId,npc.appearance(),npc.distanceTo(p));
                            return;
                        }
                    }
                    throw new IllegalStateException("No naturally projected cosmetic NPC with a safe close-up view");
                });next();
            }
            case 16->{
                if(ticks==1){
                    CityNpcRenderer.watchCosmetic(npcId);lastPostNpcFrames=0;npcFrames=0;
                    npcContourBefore=ContourRig.npcFrames();npcSurfaceBefore=ContourRig.surfaceFrames();lastOpenReads=lastHalfReads=lastClosedReads=lastSpeechReads=0;
                }
                var npc=java.util.stream.StreamSupport.stream(c.level.entitiesForRendering().spliterator(),false)
                    .filter(e->e instanceof dev.anjo7778.sao.entity.CityNpc&&e.getUUID().equals(npcId)).findFirst().orElse(null);
                if(npc==null||npc.distanceTo(c.player)>9){
                    if(ticks%40==0)LOG.info("SAO_NPC_CLOSEUP_WAIT target={} clientPresent={} distance={}",npcId,npc!=null,npc==null?-1:npc.distanceTo(c.player));
                    return;
                }
                double dx=npc.getX()-c.player.getX(),dz=npc.getZ()-c.player.getZ();
                double dy=npc.getY()+npc.getBbHeight()*.62-c.player.getEyeY();
                float yaw=(float)(Math.toDegrees(Math.atan2(dz,dx))-90);
                float pitch=(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
                c.player.setYRot(yaw);c.player.yRotO=yaw;c.player.setXRot(pitch);c.player.xRotO=pitch;
                if(ticks<20)return;
                // Wait for actual server-authored head orientation to arrive
                // instead of accepting a rear/side view of the right texture.
                var toViewer=c.player.position().subtract(npc.position());
                float toward=(float)(Math.toDegrees(Math.atan2(toViewer.z,toViewer.x))-90);
                var living=(dev.anjo7778.sao.entity.CityNpc)npc;
                if(Math.abs(net.minecraft.util.Mth.wrapDegrees(toward-living.getYHeadRot()))>30)return;
                if(CityNpcRenderer.watchedFrames()<=npcFrames){
                    if(ticks%40==0)LOG.info("SAO_NPC_CLOSEUP_WAIT target={} appearance={} watchedFrames={}",npcId,((dev.anjo7778.sao.entity.CityNpc)npc).appearance(),CityNpcRenderer.watchedFrames());
                    return;
                }
                var local=NpcSkinCatalog.entry(npcId);
                require(local!=null&&local.profile()!=null&&local.slim(),"Real local NPC companion profile and slim UV loaded");
                require(ContourRig.npcFrames()>npcContourBefore&&ContourRig.surfaceFrames()>npcSurfaceBefore,"NPC/native surface geometry submitted");
                if(!NpcFaceTextures.ready((dev.anjo7778.sao.entity.CityNpc)npc))return;
                if(!captured(c,"08-npc-closeup"))return;
                if(!captured(c,"08-npc-blink-half"))return;
                if(!captured(c,"08-npc-blink-closed"))return;
                var actor=(dev.anjo7778.sao.entity.CityNpc)npc;
                if(!NpcFaceTextures.speechReady(actor))return;
                if(!greetingSent){
                    previousSelected=c.player.getInventory().selected;
                    c.player.getInventory().selected=8;
                    require(c.player.getMainHandItem().isEmpty(),"Empty hand for actual NPC greeting");
                    c.gameMode.interact(c.player,actor,net.minecraft.world.InteractionHand.MAIN_HAND);
                    greetingSent=true;return;
                }
                if(!captured(c,"08-npc-speaking"))return;
                require(CityNpcRenderer.watchedSpeech()>0,"Actual greeting produced speaking texture");
                c.player.getInventory().selected=previousSelected;
                LOG.info("SAO_STUDIO_NPC_SPEECH_OK frames={}",CityNpcRenderer.watchedSpeech());
                require(CityNpcRenderer.watchedOpen()>0&&CityNpcRenderer.watchedHalf()>0&&CityNpcRenderer.watchedClosed()>0,"Natural NPC blink reached all three rendered states");
                require(NpcFaceTextures.profiles()<=NpcFaceTextures.MAX_PROFILES&&NpcFaceTextures.rgbaBytes()<=NpcFaceTextures.MAX_RGBA_BYTES,"NPC facial atlas cache remains bounded");
                LOG.info("SAO_STUDIO_NPC_BLINK_OK open={} half={} closed={} profiles={} bytes={}",CityNpcRenderer.watchedOpen(),CityNpcRenderer.watchedHalf(),CityNpcRenderer.watchedClosed(),NpcFaceTextures.profiles(),NpcFaceTextures.rgbaBytes());
                LOG.info("SAO_STUDIO_NPC_PROFILE_OK contour={} surface={}",ContourRig.npcFrames(),ContourRig.surfaceFrames());
                LOG.info("SAO_NPC_CLOSEUP_RENDERED_OK {} frames={}",npcId,CityNpcRenderer.watchedFrames());
                CityNpcRenderer.watchCosmetic(null);c.options.setCameraType(returnCamera);c.options.hideGui=previousHudHidden;
                action(c,p->{
                    var serverActor=p.serverLevel().getEntity(npcId);
                    require(serverActor instanceof dev.anjo7778.sao.entity.CityNpc,"Watched natural NPC still exists");
                    var restored=(dev.anjo7778.sao.entity.CityNpc)serverActor;
                    restored.setYRot(npcYaw);restored.setXRot(npcPitch);restored.yBodyRot=npcBodyYaw;restored.setYHeadRot(npcHeadYaw);restored.setNoAi(npcWasNoAi);
                    require(p.teleportTo(p.serverLevel(),returnPosition.x,returnPosition.y,returnPosition.z,java.util.Set.of(),returnYaw,returnPitch),"Return from disposable close-up");
                    verifyKit(p);
                });next();
            }
            case 17->{
                if(ticks<20)return;
                require(AdventureGuide.progress()==dev.anjo7778.sao.simulation.AdventureGuideProgress.FIELD,"Tutorial completed movement, equipment, menu and favorites objectives");
                // Start on a real, walkable approach to a city gate. Do not
                // change terrain or the guide state. The player must actually
                // cross the existing safe-zone boundary using movement input.
                action(c,OnboardingClientProbe::prepareGuideExit);next();
            }
            case 18->{
                if(ticks<12||guideGateStart==null||c.player.position().distanceTo(guideGateStart)>.6||!c.player.onGround())return;
                require(AdventureGuide.progress()==dev.anjo7778.sao.simulation.AdventureGuideProgress.FIELD,
                    "Guide cannot complete while player remains inside capital");
                require(dev.anjo7778.sao.simulation.CityPlan.inside(1,c.player.getBlockX(),c.player.getBlockZ()),"Real guide crossing starts inside city");
                c.player.setYRot(guideGateYaw);c.player.yRotO=guideGateYaw;c.player.setXRot(0);c.player.xRotO=0;
                guideStart=c.player.position();c.options.keyUp.setDown(true);next();
            }
            case 19->{
                if(AdventureGuide.progress()!=dev.anjo7778.sao.simulation.AdventureGuideProgress.COMPLETE){
                    c.player.setYRot(guideGateYaw);c.player.setXRot(0);c.options.keyUp.setDown(true);
                    boolean jump=false;
                    if(c.player.onGround())for(var point:guideGateRoute){
                        double ahead=(point.getX()+.5-c.player.getX())*guideGateDx+(point.getZ()+.5-c.player.getZ())*guideGateDz;
                        if(ahead>.25&&ahead<=1.15&&point.getY()>c.player.getY()+.4){jump=true;break;}
                    }
                    c.options.keyJump.setDown(jump);
                    if(ticks%80==0)LOG.info("SAO_GUIDE_EXIT_WALK pos={} route={}",c.player.position(),guideGateRoute);
                    return;
                }
                c.options.keyUp.setDown(false);c.options.keyJump.setDown(false);
                if(!c.player.onGround())return;
                require(c.player.position().subtract(guideStart).horizontalDistance()>=3,"Actual walk across gate");
                if(!captured(c,"09-guide-complete"))return;
                action(c,p->{
                    require(!CityRules.isSafeZone(p.serverLevel(),p.getBlockX(),p.getBlockZ()),"Actual outdoor server location");
                    verifyKit(p);
                    require(p.teleportTo(p.serverLevel(),returnPosition.x,returnPosition.y,returnPosition.z,java.util.Set.of(),returnYaw,returnPitch),"Return to town after guide fixture");
                });next();
            }
            case 20->{
                if(ticks<20)return;
                require(AdventureGuide.progress()==dev.anjo7778.sao.simulation.AdventureGuideProgress.COMPLETE,"All five tutorial objectives observed");
                LOG.info("SAO_ONBOARDING_GUIDE_AND_NPC_OK");
                LOG.info("SAO_ONBOARDING_GUIDE_COMPLETE_OK");
                finish(c,"SAO_ONBOARDING_WRITE_PASS");
            }
            default->throw new IllegalStateException("Unknown onboarding probe stage");
        }
    }
    private static void prepareGuideExit(ServerPlayer p){
        var level=p.serverLevel();int h=dev.anjo7778.sao.simulation.CityPlan.half(1);
        // City paving is at a fixed height; surrounding blended terrain is
        // not. Prefer descending/flat lanes, then allow one-block jumps.
        for(int maxRise:new int[]{0,1})for(int[] direction:new int[][]{{0,1},{1,0},{0,-1},{-1,0}}){
            int dx=direction[0],dz=direction[1];
            for(int lane:new int[]{0,1,-1,2,-2,3,-3,4,-4,5,-5}){
                int x=dx*(h-5)+dz*lane,z=dz*(h-5)+dx*lane;
                var route=new java.util.ArrayList<net.minecraft.core.BlockPos>();
                String rejection=null;
                for(int i=0;i<=8;i++){
                    int xx=x+dx*i,zz=z+dz*i;level.getChunk(xx>>4,zz>>4);
                    var at=ExpeditionGround.walkable(level,1,xx,zz);
                    if(at==null){rejection="no supported surface at "+xx+","+zz;break;}
                    if(!route.isEmpty()){
                        int rise=at.getY()-route.getLast().getY();
                        if(rise>maxRise||rise< -1){rejection="unsafe step "+rise+" at "+at;break;}
                    }
                    var box=new net.minecraft.world.phys.AABB(xx+.16,at.getY(),zz+.16,xx+.84,at.getY()+1.8,zz+.84);
                    if(!level.noCollision(p,box)||!level.getFluidState(at).isEmpty()){rejection="collision or fluid at "+at;break;}
                    if(!route.isEmpty()&&at.getY()>route.getLast().getY()){
                        var prev=route.getLast();
                        var jumpBox=new net.minecraft.world.phys.AABB(prev.getX()+.16,prev.getY()+1,prev.getZ()+.16,
                            prev.getX()+.84,prev.getY()+2.8,prev.getZ()+.84);
                        if(!level.noCollision(p,jumpBox)){rejection="insufficient jump clearance at "+prev;break;}
                    }
                    route.add(at.immutable());
                    if(route.size()>=2&&!CityRules.isSafeZone(level,xx,zz)){
                        var prev=route.get(route.size()-2);
                        if(!CityRules.isSafeZone(level,prev.getX(),prev.getZ()))break;
                    }
                }
                if(rejection!=null||route.size()<5){
                    if(lane==0)LOG.info("SAO_GUIDE_GATE_REJECT direction={},{} maxRise={} reason={} route={}",dx,dz,maxRise,rejection,route);
                    continue;
                }
                var first=route.getFirst();var last=route.getLast();var prev=route.get(route.size()-2);
                if(!CityRules.isCity(level,first.getX(),first.getZ())||CityRules.isSafeZone(level,last.getX(),last.getZ())
                    ||CityRules.isSafeZone(level,prev.getX(),prev.getZ()))continue;
                float yaw=(float)(Math.toDegrees(Math.atan2(dz,dx))-90);
                require(p.teleportTo(level,first.getX()+.5,first.getY(),first.getZ()+.5,java.util.Set.of(),yaw,0),"Safe existing gate approach");
                guideGateStart=p.position();guideGateYaw=yaw;guideGateDx=dx;guideGateDz=dz;guideGateRoute=java.util.List.copyOf(route);
                LOG.info("SAO_GUIDE_EXIT {} {} yaw={} route={}",x,z,yaw,route);return;
            }
        }
        throw new IllegalStateException("No walkable existing capital gate crossing found (including normal one-block steps)");
    }
    private static void pressKey(Minecraft c,int key){
        long window=c.getWindow().getWindow();
        c.keyboardHandler.keyPress(window,key,0,org.lwjgl.glfw.GLFW.GLFW_PRESS,0);
        c.keyboardHandler.keyPress(window,key,0,org.lwjgl.glfw.GLFW.GLFW_RELEASE,0);
    }
    private static java.nio.file.Path fixture(Minecraft c,int size){
        var file=c.gameDirectory.toPath().resolve("sao-avatar-fixture-"+size+".png");
        try(var image=new com.mojang.blaze3d.platform.NativeImage(size,size,false)){
            image.fillRect(0,0,size,size,0xff778899);
            int scale=size/64;
            image.fillRect(40*scale,8*scale,4*scale,8*scale,0);
            image.writeToFile(file);
            return file;
        }catch(java.io.IOException ex){throw new IllegalStateException("Could not create disposable skin fixture",ex);}
    }
    private static void verifyHd(Minecraft c,int expected){
        require(HdAvatarSkins.size()==expected&&c.player.getSkin().texture().equals(HdAvatarSkins.texture()),"Actual avatar resolution "+expected);
        var t=c.getTextureManager().getTexture(HdAvatarSkins.texture());
        require(t instanceof net.minecraft.client.renderer.texture.DynamicTexture d&&d.getPixels()!=null
            &&d.getPixels().getWidth()==expected&&d.getPixels().getHeight()==expected,"Full resolution dynamic texture retained");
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
