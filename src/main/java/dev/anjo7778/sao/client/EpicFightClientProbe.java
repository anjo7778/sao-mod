package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.SteelWeaponSpec;
import dev.anjo7778.sao.world.WeaponItems;
import dev.anjo7778.sao.simulation.CharacterProgress;
import dev.anjo7778.sao.simulation.SwordActions;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.world.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Opt-in fresh-world integration probe. No test classes in the release JAR.
 * This verifies a real Epic Fight attack, not an animation plus an independent hit. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class EpicFightClientProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.epicFightProbe");
    private static final boolean RING_ONLY=Boolean.getBoolean("sao.commandRingProbe");
    private static int stage,ticks;
    private static int motionSkill=-1,motionTick=-100;
    private static final java.util.concurrent.atomic.AtomicReference<Throwable> captureFailure=new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.ThreadPoolExecutor captureWriter=new java.util.concurrent.ThreadPoolExecutor(
        1,1,0L,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<>(224),
        r->{var t=new Thread(r,"SAO gameplay evidence PNG writer");t.setDaemon(true);return t;});
    private static void checkCapture(){
        Throwable failure=captureFailure.get();
        if(failure!=null)throw new IllegalStateException("Actual framebuffer evidence write failed",failure);
    }
    private static boolean captureDrained(){
        checkCapture();return captureWriter.getCompletedTaskCount()>=captureWriter.getTaskCount();
    }
    private static CompletableFuture<Void> pending;
    private static Vec3 origin,centerCamera;
    private static final java.util.Map<BlockPos,net.minecraft.world.level.block.state.BlockState> cameraWall=new java.util.HashMap<>();
    private static EpicCameraBridge.Live cameraBefore;
    private static String previousPose;
    private static int avatarPhase,avatarUiAge,avatarFramesBefore,avatarEpicBefore,avatarScaleBefore;
    private static UUID target;
    private static float targetHealth;
    private static int durability;
    private static boolean actionRendered;
    private static SwordCombatData.Entry beforeClock;
    private static final Skill[] PORTED=Skill.values();
    private static int skillIndex,weaponIndex;
    private static long weaponMasteryBefore;
    private static boolean weaponActionRendered;
    private static final SteelWeaponSpec[] WEAPONS=SteelWeaponSpec.values();
    private static UUID bystander;
    private static boolean skillVisual,skillPaid,skillConfirmed,leapBlockedChecked,extendedSelected;
    private static Vec3 leapOrigin;
    private static int skillUsesBefore,interruptUsesBefore;
    private static dev.anjo7778.sao.simulation.CharacterProgress.State realBeforeTest;
    private static dev.anjo7778.sao.simulation.SwordSkillProgress.State skillBeforeTest;
    private static SwordCombatData.Entry clockBeforeTest;
    private static UUID testDummy;
    private static boolean testVisual;
    private static float skillLoss,interruptHealth;
    private static int interruptWear;
    private static volatile int defenseTrial,defenseResult;
    private static int defenseHeldAt=-1;
    private static boolean defenseCaptured,connectVisual,wheelNeutral,wheelSelected,wheelHitVisual;
    private static long wheelFramesBefore;
    private static int wheelHotbar;
    private static long chatHiddenBefore;
    private static boolean ringFrameCaptured;
    private static int slantUsesBefore;
    private static dev.anjo7778.sao.simulation.SkillFavorites beforeConnectFavorites;
    private static final java.util.Set<Integer> renderedStrikes=new java.util.HashSet<>();
    private static final java.util.Set<String> sampledSwordPoses=new java.util.HashSet<>();
    private static final java.util.Set<String> sampledStances=new java.util.HashSet<>();
    private EpicFightClientProbe(){}

    /** Capture once per newly rendered frame, at most once per game
     * tick. Short moves need enough samples even with software rendering. */
    @SubscribeEvent public static void renderedFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        if(!ENABLED)return;
        var c=Minecraft.getInstance();
        if(RING_ONLY){
            if(c.player!=null&&c.screen==null&&!ringFrameCaptured){
                if(stage==71&&!SkillWheelControls.visible()){
                    capture(c,"command-ring-chat-before");ringFrameCaptured=true;
                }else if(stage==72&&SkillWheelControls.visible()&&SkillWheelControls.selectedSlot()==-1&&ticks>=8){
                    require(SkillWheelControls.chatSuppressedFrames()>chatHiddenBefore,"Actual chat layer suppressed");
                    capture(c,"command-ring-neutral");ringFrameCaptured=true;
                }else if(stage==73&&SkillWheelControls.visible()&&SkillWheelControls.selectedSlot()==0&&ticks>=6){
                    capture(c,"command-ring-selected");ringFrameCaptured=true;
                }else if(stage==74&&!SkillWheelControls.held()&&!SkillWheelControls.visible()&&ticks>=5){
                    capture(c,"command-ring-chat-restored");ringFrameCaptured=true;
                }
            }
            return;
        }
        if((stage==43||stage==46)&&defenseResult>0&&!defenseCaptured&&c.player!=null
            &&c.screen==null&&(Access.guardHeld(c)||Access.action(c))){
            capture(c,stage==43?"defense-timed-parry":"defense-held-block");defenseCaptured=true;
        }
        if(stage==51&&!connectVisual&&c.player!=null&&c.screen==null&&Access.skillAction(c,Skill.SLANT,0)){
            capture(c,"skill-connect-slant");connectVisual=true;
        }
        if(stage==55&&!wheelNeutral&&SkillWheelControls.visible()&&SkillWheelControls.selectedSlot()==-1
            &&SkillWheelControls.renderedFrames()>wheelFramesBefore&&SkillWheelControls.renderedSlot()==-1){
            capture(c,"radial-neutral");wheelNeutral=true;
        }
        if(stage==58&&!wheelSelected&&SkillWheelControls.visible()&&SkillWheelControls.selectedSlot()==0
            &&SkillWheelControls.renderedFrames()>wheelFramesBefore&&SkillWheelControls.renderedSlot()==0){
            capture(c,"radial-horizontal-selected");wheelSelected=true;
        }
        if(stage==59&&!wheelHitVisual&&c.player!=null&&Access.skillAction(c,Skill.HORIZONTAL,0)){
            capture(c,"radial-horizontal-attack");wheelHitVisual=true;
        }
        if(stage!=9||ticks<=0||skillIndex<0||skillIndex>=PORTED.length)return;
        if(c.player==null||c.level==null||c.screen!=null)return;
        if(motionSkill!=skillIndex){motionSkill=skillIndex;motionTick=-100;}
        if(ticks-motionTick<1)return;
        motionTick=ticks;
        checkCapture();
        Skill skill=PORTED[skillIndex];
        String name="skill-"+skill.name().toLowerCase(java.util.Locale.ROOT);
        sequence(c,name,ticks);
        Access.phaseSample(c,skill,name,ticks,event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||stage==14)return;
        var c=Minecraft.getInstance();
        if(stage==0&&c.screen instanceof TitleScreen title){
            require(CombatBackend.epicFightLoaded()&&net.neoforged.fml.ModList.get().isLoaded("geckolib"),"Pinned runtime mods must actually load");
            require(net.neoforged.fml.ModList.get().isLoaded("parcool")&&net.neoforged.fml.ModList.get().isLoaded("epicparcool"),"Both pinned parkour mods must load");
            LOG.info("SAO_EF_PARKOUR_STACK_OK");
            require(!Files.exists(c.gameDirectory.toPath().resolve("saves/sao-epic-fight-test")),"Fresh isolated world required");
            c.options.renderDistance().set(6);c.options.simulationDistance().set(5);
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
            var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
            c.createWorldOpenFlows().createFreshLevel("sao-epic-fight-test",
                new LevelSettings("SAO Epic Fight integration",GameType.SURVIVAL,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            stage=1;return;
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        if(c.screen!=null&&stage!=12&&stage!=13&&stage!=29&&stage!=34&&stage!=35&&!(stage==2&&c.screen instanceof HdAvatarScreen))return;
        ticks++;
        require(ticks<((stage==7||stage==15||stage==19||stage==27||stage==52)?600:240),"Epic Fight integration timed out at stage "+stage);
        switch(stage){
            case 1->{
                var profile=ProfileNetwork.clientSnapshot();
                if(ticks<80||profile==null||!profile.available()||!Access.mode(c))return;
                action(c,p->{
                    setup(p);
                    if(RING_ONLY){
                        p.setGameMode(GameType.CREATIVE);
                        require(DeveloperSwordTest.enable(p),"Disposable Creative test session");
                        ProfileNetwork.push(p);
                    }
                });
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);stage=RING_ONLY?70:2;ticks=0;
            }
            case 2->{
                if(ticks<24||!c.player.getMainHandItem().is(SaoItems.STEEL_SWORD.get())||!Access.mode(c))return;
                if(avatarPhase==1){
                    if(!(c.screen instanceof HdAvatarScreen screen))return;
                    if(++avatarUiAge==1){
                        double x=screen.previewCenterX(),y=screen.previewCenterY();
                        require(screen.mouseClicked(x,y,0)&&screen.mouseDragged(x,y,0,48,0)&&screen.mouseReleased(x,y,0)
                            &&screen.mouseScrolled(x,y,0,1),"Preview rotation and zoom input");
                        var saved=AvatarLooks.current();
                        screen.previewChoice(saved.withOutfit(dev.anjo7778.sao.simulation.AvatarAppearance.Outfit.SCARF));
                        require(screen.draft().outfit()==dev.anjo7778.sao.simulation.AvatarAppearance.Outfit.SCARF
                            &&AvatarLooks.current().equals(saved),"Draft does not modify committed appearance");
                        screen.previewChoice(saved);
                    }
                    if(avatarUiAge<12)return;
                    require(AvatarGeometry.nativeFrames()+AvatarGeometry.epicFrames()>avatarFramesBefore,"Actual preview geometry submitted");
                    capture(c,"avatar-creator-rotated");
                    avatarEpicBefore=AvatarGeometry.epicFrames();avatarScaleBefore=AvatarGeometry.scaleFrames();
                    c.setScreen(null);avatarPhase=2;ticks=0;return;
                }
                if(avatarPhase==2){
                    require(AvatarGeometry.epicFrames()>avatarEpicBefore,"Actual Epic Fight joint-attached appearance rendered");
                    require(AvatarGeometry.scaleFrames()>avatarScaleBefore,"Body proportion visual transformation rendered");
                    require(HdAvatarSkins.size()==1024,"HD skin remains intact");
                    require(SkinReliefRenderer.epicParts().size()==6,"Actual classic relief submitted for all six overlay parts");
                    capture(c,"avatar-relief-classic");
                    try{HdAvatarSkins.changeModel(c,net.minecraft.client.resources.PlayerSkin.Model.SLIM);}
                    catch(Exception e){throw new IllegalStateException("Slim relief switch",e);}
                    avatarPhase=3;ticks=0;return;
                }
                if(avatarPhase==3){
                    require(HdAvatarSkins.model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM,"Slim skin model selected");
                    require(SkinReliefRenderer.epicParts().size()==6,"Actual slim relief submitted for all six overlay parts");
                    require(HdAvatarSkins.size()==1024,"HD resolution preserved across model switch");
                    capture(c,"avatar-relief-slim");
                    capture(c,"avatar-epic-fight-world");
                    LOG.info("SAO_EF_SKIN_RELIEF_OK classic=6 slim=6");
                    LOG.info("SAO_EF_APPEARANCE_OK persistent 3D geometry and HD skin");
                    previousPose=Access.pose(c);
                    capture(c,"01-epic-fight-idle");
                    LOG.info("SAO_EF_OWNER_OK");
                    cameraBefore=EpicCameraBridge.snapshot();
                    EpicCameraBridge.preview(new dev.anjo7778.sao.simulation.CameraProfile(dev.anjo7778.sao.simulation.CameraProfile.Mode.CENTER,8,0));
                    stage=37;ticks=0;return;
                }
                require(!HumanoidMotionRenderer.enabled(c.player),"Native player motion must be disabled");
                var snap=CombatNetwork.snapshot();
                require(snap!=null&&snap.available()&&snap.pose()==0&&snap.combo()==0,"Skill snapshot has no native player animation/attack state");
                require(Access.sword(c),"Steel sword resolved as actual Epic Fight sword capability");
                require(HdAvatarSkins.allowed(c),"HD local avatar eligible");
                try{
                    var file=c.gameDirectory.toPath().resolve("hd-probe.png");
                    try(var img=new com.mojang.blaze3d.platform.NativeImage(1024,1024,false)){
                        for(int y=0;y<1024;y++)for(int x=0;x<1024;x++)img.setPixelRGBA(x,y,((x/2+y/2)%2==0?0xffb019ee:0xff15c8ec));
                        // All six outer layers contain alpha cutouts, with opaque
                        // base face and torso preserved; this is not a real user skin.
                        int[][] boxes={{32,0,32,16},{16,32,24,16},{40,32,16,16},{48,48,16,16},{0,32,16,16},{0,48,16,16}};
                        for(int[] box:boxes)for(int y=box[1]*16;y<(box[1]+box[3])*16;y++)
                            for(int x=box[0]*16;x<(box[0]+box[2])*16;x++)
                                if((x/32+y/32)%4==0)img.setPixelRGBA(x,y,0);
                        img.writeToFile(file);
                    }
                    HdAvatarSkins.importSkin(c,file,net.minecraft.client.resources.PlayerSkin.Model.WIDE);
                    require(HdAvatarSkins.size()==1024&&c.player.getSkin().texture().equals(HdAvatarSkins.texture()),"Real player HD skin override");
                    var actual=c.getTextureManager().getTexture(HdAvatarSkins.texture());
                    require(actual instanceof net.minecraft.client.renderer.texture.DynamicTexture&&
                        ((net.minecraft.client.renderer.texture.DynamicTexture)actual).getPixels().getWidth()==1024,"GPU texture retains full resolution");
                    var bad=c.gameDirectory.toPath().resolve("invalid-hd-probe.png");
                    java.nio.file.Files.write(bad,new byte[33]);
                    boolean rejected=false;
                    try{HdAvatarSkins.importSkin(c,bad,net.minecraft.client.resources.PlayerSkin.Model.WIDE);}
                    catch(Exception expected){rejected=true;}
                    require(rejected&&HdAvatarSkins.size()==1024,"Invalid import preserves previous avatar");
                    HdAvatarSkins.reload(c);
                    require(HdAvatarSkins.size()==1024&&c.player.getSkin().texture().equals(HdAvatarSkins.texture()),"Persisted HD avatar reload");
                    LOG.info("SAO_EF_HD_SKIN_OK resolution=1024");
                }catch(Exception ex){throw new IllegalStateException("HD skin probe",ex);}
                try{
                    var chosen=new dev.anjo7778.sao.simulation.AvatarAppearance(
                        dev.anjo7778.sao.simulation.AvatarAppearance.Body.LITHE,
                        dev.anjo7778.sao.simulation.AvatarAppearance.Hair.LONG,
                        dev.anjo7778.sao.simulation.AvatarAppearance.Ancestry.FOX,
                        dev.anjo7778.sao.simulation.AvatarAppearance.Outfit.COAT,
                        dev.anjo7778.sao.simulation.AvatarAppearance.Tone.OBSIDIAN,
                        dev.anjo7778.sao.simulation.AvatarAppearance.Tone.CRIMSON);
                    AvatarLooks.save(c,chosen);AvatarLooks.reload(c);
                    require(chosen.equals(AvatarLooks.current()),"Cosmetic profile persists independently of PNG");
                    require(HdAvatarSkins.size()==1024,"Cosmetic change keeps HD skin");
                }catch(Exception ex){throw new IllegalStateException("Appearance persistence probe",ex);}
                avatarFramesBefore=AvatarGeometry.nativeFrames()+AvatarGeometry.epicFrames();
                KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F8));
                avatarPhase=1;ticks=24;return;
            }
            case 37->{
                if(ticks<12)return;
                require(EpicCameraBridge.active(),"Actual Epic Fight TPS controller active for centered preset");
                centerCamera=c.gameRenderer.getMainCamera().getPosition().subtract(c.player.getEyePosition());
                capture(c,"camera-centered");
                EpicCameraBridge.preview(new dev.anjo7778.sao.simulation.CameraProfile(dev.anjo7778.sao.simulation.CameraProfile.Mode.RIGHT,8,0));
                stage=38;ticks=0;
            }
            case 38->{
                if(ticks<12)return;
                require(EpicCameraBridge.active(),"Actual Epic Fight TPS controller active for shoulder preset");
                Vec3 shoulder=c.gameRenderer.getMainCamera().getPosition().subtract(c.player.getEyePosition());
                require(shoulder.distanceTo(centerCamera)>.20,"Real camera offset changes under the delegated preset");
                capture(c,"camera-shoulder");
                EpicCameraBridge.preview(new dev.anjo7778.sao.simulation.CameraProfile(dev.anjo7778.sao.simulation.CameraProfile.Mode.CENTER,8,0));
                action(c,p->{
                    var level=p.serverLevel();var at=p.blockPosition().offset(0,0,-2);
                    for(int x=-2;x<=2;x++)for(int y=0;y<4;y++){
                        var pos=at.offset(x,y,0);cameraWall.put(pos,level.getBlockState(pos));
                        level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                    }
                });stage=40;ticks=0;
            }
            case 40->{
                if(ticks<15)return;
                double clipped=c.gameRenderer.getMainCamera().getPosition().distanceTo(c.player.getEyePosition());
                require(clipped<centerCamera.length()-.35,"Delegated camera retracts before real wall");
                capture(c,"camera-wall");
                action(c,p->{cameraWall.forEach((pos,state)->p.serverLevel().setBlockAndUpdate(pos,state));cameraWall.clear();});
                stage=41;ticks=0;
            }
            case 41->{
                if(ticks<15)return;
                require(c.gameRenderer.getMainCamera().getPosition().distanceTo(c.player.getEyePosition())>centerCamera.length()-.3,"Camera recovers after wall removed");
                EpicCameraBridge.restore(cameraBefore);LOG.info("SAO_EF_CAMERA_PRESETS_OK");
                stage=39;ticks=0;
            }
            case 39->{
                if(ticks<12)return;
                origin=c.player.position();release(c);c.options.keyUp.setDown(true);stage=3;ticks=0;
            }
            case 3->{
                if(ticks<22||c.player.position().distanceTo(origin)<1)return;
                require(!Access.pose(c).equals(previousPose),"Actual animated skeleton changes while walking");
                capture(c,"02-epic-fight-walk");LOG.info("SAO_EF_WALK_OK");
                origin=c.player.position();previousPose=Access.pose(c);
                c.options.keySprint.setDown(true);stage=4;ticks=0;
            }
            case 4->{
                if(ticks<18||c.player.position().distanceTo(origin)<1||!c.player.isSprinting())return;
                require(!Access.pose(c).equals(previousPose),"Actual animated skeleton changes while sprinting");
                capture(c,"03-epic-fight-run");LOG.info("SAO_EF_RUN_OK");
                release(c);c.options.setCameraType(CameraType.FIRST_PERSON);
                action(c,EpicFightClientProbe::prepareTarget);
                stage=5;ticks=0;
            }
            case 5->{
                if(ticks<24)return;
                capture(c,"04-epic-fight-first-person-idle");
                action(c,p->{
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"Quarry present");
                    targetHealth=mob.getHealth();durability=p.getMainHandItem().getDamageValue();
                    var key=new SwordCombatData.Key(false,p.getUUID());
                    beforeClock=SwordCombatData.get(p.serverLevel().getServer()).entry(key);
                    SwordCombat.intent(p,4,0);
                    require(java.util.Objects.equals(beforeClock,SwordCombatData.get(p.serverLevel().getServer()).entry(key)),"Legacy packet must not spend native stamina or arm an attack");
                    require(mob.getHealth()==targetHealth,"No legacy hit");
                    Access.attack(p,mob);
                });
                stage=6;ticks=0;
            }
            case 6->{
                if(!actionRendered&&Access.action(c)){
                    actionRendered=true;capture(c,"05-epic-fight-first-person-action");
                }
                if(ticks<45)return;
                require(actionRendered,"Synchronized Epic Fight action reached the client");
                action(c,p->{
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null&&mob.getHealth()<targetHealth,"Epic Fight must deal actual damage through its attack animation");
                    require(p.getMainHandItem().getDamageValue()>durability,"Actual weapon wear");
                    var key=new SwordCombatData.Key(false,p.getUUID());
                    require(java.util.Objects.equals(beforeClock,SwordCombatData.get(p.serverLevel().getServer()).entry(key)),"No second native attack ledger");
                    require(!SwordCombat.authorizedPlayerHit(p),"Native charge override disabled");
                    LOG.info("SAO_EF_ATTACK_OK loss={} wear={}",targetHealth-mob.getHealth(),p.getMainHandItem().getDamageValue()-durability);
                    mob.discard();
                });
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);stage=32;ticks=0;
            }
            case 32->{
                if(ticks==1){
                    Access.warmSwordClips();
                    if(c.getWindow().getWidth()>854||c.getWindow().getHeight()>480)
                        GLFW.glfwSetWindowSize(c.getWindow().getWindow(),854,480);
                }
                if(ticks<40)return;
                // Actual rejected keyboard input must appear in the local action trace.
                press(c,GLFW.GLFW_KEY_X);stage=33;ticks=0;
            }
            case 33->{
                if(ticks<24)return;
                stage=7;ticks=0;
            }
            case 7->{
                if(ticks<12||!captureDrained())return;
                skillVisual=false;skillPaid=false;skillConfirmed=false;leapBlockedChecked=false;extendedSelected=false;renderedStrikes.clear();sampledSwordPoses.clear();sampledStances.clear();
                action(c,p->prepareSkill(p,PORTED[skillIndex]));
                stage=8;ticks=0;
            }
            case 8->{
                if(PORTED[skillIndex].move.extended()&&!extendedSelected&&ticks>=4){
                    extendedSelected=true;
                    Skill chosen=PORTED[skillIndex];
                    action(c,p->SwordCombat.intent(p,5,chosen.ordinal()));
                    return;
                }
                var snap=CombatNetwork.snapshot();
                if(ticks<8||snap==null||!snap.available()||!snap.skillUnlocked()
                    ||snap.selectedSkill()!=PORTED[skillIndex].ordinal()||snap.skillCooldown()!=0)return;
                if(PORTED[skillIndex]==Skill.SONIC_LEAP&&!leapBlockedChecked){
                    leapBlockedChecked=true;
                    action(c,p->{
                        var level=p.serverLevel();var mob=(Husk)level.getEntity(target);
                        require(mob!=null&&SwordCombat.prepareSkillLeap(p,mob)!=null,"Clear advancing approach");
                        var block=BlockPos.containing(p.position().add(0,0,.8));
                        var old=level.getBlockState(block);require(old.isAir(),"Disposable obstruction cell");
                        var before=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
                        var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
                        float stamina=patch.getStamina();
                        level.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
                        try{
                            require(SwordCombat.prepareSkillLeap(p,mob)==null,"Blocked corridor rejects advancing skill");
                            SwordCombat.intent(p,4,0);
                            require(java.util.Objects.equals(before,SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID())))
                                &&patch.getStamina()==stamina,"Blocked approach spends no cooldown or stamina");
                        }finally{level.setBlockAndUpdate(block,old);}
                        LOG.info("SAO_EF_LEAP_BLOCKED_OK");
                    });
                    ticks=0;return;
                }
                if(PORTED[skillIndex]==Skill.HORIZONTAL){
                    // Real keyboard callback path, with F10 held during number press.
                    // The existing stage 9 assertions still require a paid clip and actual damage.
                    long window=c.getWindow().getWindow();int hotbar=c.player.getInventory().selected;
                    c.keyboardHandler.keyPress(window,GLFW.GLFW_KEY_F10,0,GLFW.GLFW_PRESS,0);
                    require(SkillWheelControls.held(),"F10 sniper modifier owns input");
                    c.keyboardHandler.keyPress(window,GLFW.GLFW_KEY_1,0,GLFW.GLFW_PRESS,0);
                    c.keyboardHandler.keyPress(window,GLFW.GLFW_KEY_1,0,GLFW.GLFW_REPEAT,0);
                    c.keyboardHandler.keyPress(window,GLFW.GLFW_KEY_1,0,GLFW.GLFW_RELEASE,0);
                    c.keyboardHandler.keyPress(window,GLFW.GLFW_KEY_F10,0,GLFW.GLFW_RELEASE,0);
                    require(!SkillWheelControls.held()&&c.player.getInventory().selected==hotbar,"Chord releases ownership without switching hotbar");
                    LOG.info("SAO_EF_F10_CHORD_OK");
                }else press(c,GLFW.GLFW_KEY_X);
                stage=9;ticks=0;
            }
            case 9->{
                Skill skill=PORTED[skillIndex];var snap=CombatNetwork.snapshot();
                // Motion evidence is captured after the actual render above.
                if(snap!=null&&snap.selectedSkill()==skill.ordinal()&&snap.skillCooldown()>0){
                    if(snap.stamina()<=100-skill.move.cost+2)skillPaid=true;
                    if(snap.landedHits()==skill.move.hits)skillConfirmed=true;
                }
                for(int i=0;i<skill.move.hits;i++){
                    if(Access.skillAction(c,skill,i)){
                        sampledSwordPoses.add(Access.swordPose(c));
                        sampledStances.add(Access.stancePose(c));
                        if(renderedStrikes.add(i)){
                            skillVisual=true;
                            capture(c,"skill-"+skill.name().toLowerCase(java.util.Locale.ROOT)+"-strike-"+(i+1));
                        }
                    }
                }
                if(ticks<(skill.move.hits>4?200:skill.move.hits>1?100:45))return;
                if(dev.anjo7778.sao.simulation.SaoSwordPath.get(skill,0)!=null){
                    for(int strike=0;strike<skill.move.hits;strike++)
                        require(dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike).get().authored(),"Actual loaded blade trajectory "+skill+" strike "+strike);
                    if(dev.anjo7778.sao.compat.ImportedSwordPlan.available())
                        for(int strike=0;strike<skill.move.hits;strike++)
                            require(dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike).get().imported(),
                                "Paid strike uses the original imported asset "+skill+" "+strike);
                    if(dev.anjo7778.sao.simulation.SaoSwordMotion.hasNativeClip(skill))
                        for(int strike=0;strike<skill.move.hits;strike++)
                            require(dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike).get().nativeAuthored(),
                                skill+" actually loaded native strike "+(strike+1));
                    LOG.info("SAO_EF_CHOREOGRAPHY_{}_OK",skill.name());
                    require(sampledStances.size()>=3,"Live animated stance and free arm: "+skill);
                    LOG.info("SAO_EF_STANCE_{}_OK poses={}",skill.name(),sampledStances.size());
                }
                require(skillVisual&&skillPaid&&skillConfirmed&&renderedStrikes.size()==skill.move.hits&&sampledSwordPoses.size()>=3,
                    "Every synchronized paid clip, moving sword arm, stamina and confirmed hit: "+skill+" clips="+renderedStrikes+" poses="+sampledSwordPoses.size()+" confirmed="+skillConfirmed);
                action(c,p->{
                    var level=p.serverLevel();var mob=(Husk)level.getEntity(target);var other=(Husk)level.getEntity(bystander);
                    require(mob!=null&&other!=null&&mob.getHealth()<targetHealth,"Real Epic Fight skill damage: "+skill);
                    require(other.getHealth()==100,"No collateral damage to bystander");
                    boolean imported=dev.anjo7778.sao.compat.ImportedSwordPlan.available();
                    if(imported&&skill!=Skill.SONIC_LEAP){
                        Vec3 moved=p.position().subtract(leapOrigin);
                        // Imported curves are forward/retreat, not the legacy
                        // alternating lateral profiles. Keep actual position gate.
                        require(moved.z>=.08&&moved.horizontalDistance()<=.50
                            &&Math.abs(moved.x)<=.18&&Math.abs(moved.y)<.14,
                            "Imported paid skill must produce bounded actual ground movement: "+skill+" "+moved);
                        LOG.info("SAO_EF_{}_IMPORTED_REAL_FOOTWORK_OK displacement={}",skill.name(),moved);
                        if(skill==Skill.HORIZONTAL||skill==Skill.SLANT||skill==Skill.VERTICAL)
                            LOG.info("SAO_EF_{}_REAL_FOOTWORK_OK displacement={}",skill.name(),moved);
                        if(skill==Skill.HORIZONTAL_SQUARE||skill==Skill.VERTICAL_SQUARE)
                            LOG.info("SAO_EF_{}_REAL_COMBO_FOOTWORK_OK displacement={}",skill.name(),moved);
                    }
                    if(!imported&&dev.anjo7778.sao.simulation.SaoSwordMotion.usesNativeStep(skill)&&skill.move.hits==1){
                        Vec3 moved=p.position().subtract(leapOrigin);
                        double lateral=dev.anjo7778.sao.simulation.SaoSwordMotion.profile(skill,0).lateral();
                        // Fixture faces +Z: actor-right is world -X. Test the
                        // actual player, not the local animation root.
                        require(moved.horizontalDistance()>=.10&&moved.horizontalDistance()<=.34
                            &&moved.z>=.035&&-moved.x*Math.signum(lateral)>=.025&&Math.abs(moved.y)<.12,
                            "Native "+skill+" must really step in its authored direction: "+moved);
                        LOG.info("SAO_EF_{}_REAL_FOOTWORK_OK displacement={}",skill.name(),moved);
                    }
                    if(!imported&&(skill==Skill.HORIZONTAL_SQUARE||skill==Skill.VERTICAL_SQUARE)){
                        Vec3 moved=p.position().subtract(leapOrigin);
                        double totalBudget=0;
                        for(int strike=0;strike<skill.move.hits;strike++){
                            var step=dev.anjo7778.sao.simulation.SaoSwordMotion.profile(skill,strike);
                            totalBudget+=Math.hypot(step.forward(),step.lateral());
                        }
                        require(moved.horizontalDistance()>=.08&&moved.horizontalDistance()<=totalBudget+.10
                            &&Math.abs(moved.y)<.12,
                            "Real bounded Square footwork, not a stationary model spin: "+skill+" "+moved);
                        LOG.info("SAO_EF_{}_REAL_COMBO_FOOTWORK_OK displacement={}",skill.name(),moved);
                    }
                    if(skill==Skill.SONIC_LEAP){
                        Vec3 moved=p.position().subtract(leapOrigin);
                        require(dev.anjo7778.sao.simulation.SonicLeapRules.validDisplacement(moved.x,moved.y,moved.z,0,1,true),
                            "Real forward ground displacement during Sonic Leap: "+moved);
                        if(imported)require(moved.z>=1.2,"Imported Sonic Leap must demonstrate a meaningful rush: "+moved);
                    }
                    require(p.getMainHandItem().getDamageValue()==durability+skill.move.hits,"Exactly one real weapon wear per confirmed strike");
                    require(skillUses(p,skill)==skillUsesBefore+1,"One proficiency completion per paid full skill, not per hit");
                    var skills=SwordSkillData.get(level.getServer());
                    var restored=SwordSkillData.load(skills.save(new net.minecraft.nbt.CompoundTag(),level.registryAccess()),level.registryAccess());
                    require(restored.state(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID())).uses(skill)==skillUsesBefore+1,"Technique proficiency survives serialization");
                    var key=new SwordCombatData.Key(false,p.getUUID());
                    var paid=SwordCombatData.get(level.getServer()).entry(key);
                    require(paid!=null&&paid.selected()==skill&&paid.clock().cooldowns().get(skill.ordinal())>0,"Paid cooldown and selected skill persisted");
                    require(!SwordCombat.authorizedPlayerHit(p),"Native attack resolver remains disabled");
                    skillLoss=targetHealth-mob.getHealth();
                    float after=mob.getHealth();
                    SwordCombat.intent(p,4,0);
                    require(mob.getHealth()==after&&java.util.Objects.equals(paid,SwordCombatData.get(level.getServer()).entry(key)),"Cooldown rejection cannot spend or damage");
                    LOG.info("SAO_EF_SKILL_{}_OK loss={} wear={}",skill.name(),skillLoss,p.getMainHandItem().getDamageValue()-durability);
                });
                stage=10;ticks=0;
            }
            case 10->{
                if(ticks<12)return;
                Skill completed=PORTED[skillIndex];
                action(c,p->{
                    var level=p.serverLevel();var mob=(Husk)level.getEntity(target);var other=(Husk)level.getEntity(bystander);
                    require(mob!=null&&other!=null&&Math.abs(mob.getHealth()-(targetHealth-skillLoss))<.0001,"No delayed replay during cooldown");
                    require(skillUses(p,completed)==skillUsesBefore+1,"No proficiency replay during cooldown");
                    mob.discard();other.discard();
                });
                skillIndex++;
                stage=skillIndex<PORTED.length?7:15;ticks=0;
            }
            case 15->{
                if(ticks<12||!captureDrained())return;
                action(c,p->{prepareSkill(p,Skill.HORIZONTAL_SQUARE);interruptUsesBefore=skillUses(p,Skill.HORIZONTAL_SQUARE);});
                stage=16;ticks=0;
            }
            case 16->{
                var snap=CombatNetwork.snapshot();
                if(ticks<8||snap==null||!snap.available()||!snap.skillUnlocked()
                    ||snap.selectedSkill()!=Skill.HORIZONTAL_SQUARE.ordinal()||snap.skillCooldown()!=0)return;
                press(c,GLFW.GLFW_KEY_X);
                stage=17;ticks=0;
            }
            case 17->{
                var snap=CombatNetwork.snapshot();
                if(snap==null||snap.landedHits()!=1)return;
                action(c,p->{
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null&&mob.getHealth()<targetHealth,"First real strike confirmed");
                    interruptHealth=mob.getHealth();interruptWear=p.getMainHandItem().getDamageValue();
                    require(interruptWear==durability+1,"Interrupted fixture began with one genuine hit");
                    mob.moveTo(p.getX(),p.getY(),p.getZ()+8,180,0);
                });
                stage=18;ticks=0;
            }
            case 18->{
                if(ticks<100)return;
                action(c,p->{
                    var level=p.serverLevel();var mob=(Husk)level.getEntity(target);var other=(Husk)level.getEntity(bystander);
                    require(mob!=null&&mob.getHealth()==interruptHealth&&p.getMainHandItem().getDamageValue()==interruptWear,
                        "Out-of-reach target stops remaining animated strikes");
                    var paid=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
                    require(paid!=null&&paid.clock().cooldowns().get(Skill.HORIZONTAL_SQUARE.ordinal())>0,"Interruption does not refund cooldown");
                    require(other!=null&&other.getHealth()==100,"No substitute target on interruption");
                    require(skillUses(p,Skill.HORIZONTAL_SQUARE)==interruptUsesBefore,"Incomplete sequence cannot earn proficiency");
                    LOG.info("SAO_EF_SKILL_PROGRESSION_OK");
                    mob.discard();other.discard();LOG.info("SAO_EF_CHAIN_INTERRUPT_OK");
                });
                stage=19;ticks=0;
            }
            case 19->{
                if(ticks<12||!captureDrained())return;
                weaponActionRendered=false;
                action(c,p->{
                    SteelWeaponSpec spec=WEAPONS[weaponIndex];
                    prepareTarget(p);
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"New weapon target");
                    mob.moveTo(p.getX(),p.getY(),p.getZ()+(spec==SteelWeaponSpec.DAGGER?.90:1.35),180,0);
                    mob.setHealth(2);
                    var stack=new ItemStack(SaoItems.steelWeapon(spec));
                    require(WeaponItems.classify(stack)==spec.family&&stack.isDamageableItem(),"Real distinct native weapon");
                    p.setItemInHand(InteractionHand.MAIN_HAND,stack);
                    durability=stack.getDamageValue();
                    weaponMasteryBefore=CharacterProgressData.get(p.serverLevel().getServer())
                        .state(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID())).masteryExperience(spec.family.mastery);
                    targetHealth=mob.getHealth();
                });
                stage=20;ticks=0;
            }
            case 20->{
                SteelWeaponSpec spec=WEAPONS[weaponIndex];
                if(ticks<20||!c.player.getMainHandItem().is(SaoItems.steelWeapon(spec)))return;
                require(Access.weapon(c,spec),"Epic Fight category and actual moveset: "+spec);
                var model=c.getItemRenderer().getModel(c.player.getMainHandItem(),c.level,c.player,0);
                require(model.isGui3d()&&model!=c.getModelManager().getMissingModel(),"Actual 3D weapon model: "+spec);
                capture(c,"weapon-"+spec.id()+"-stance");
                action(c,p->{
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"New weapon quarry");
                    Access.weaponAttack(p,mob,spec);
                });
                stage=21;ticks=0;
            }
            case 21->{
                if(!weaponActionRendered&&Access.action(c)){
                    weaponActionRendered=true;capture(c,"weapon-"+WEAPONS[weaponIndex].id()+"-attack");
                }
                if(ticks<70)return;
                require(weaponActionRendered,"Real synchronized family attack animation");
                action(c,p->{
                    SteelWeaponSpec spec=WEAPONS[weaponIndex];
                    var state=CharacterProgressData.get(p.serverLevel().getServer())
                        .state(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID()));
                    require(state.masteryExperience(spec.family.mastery)>weaponMasteryBefore,"Real kill earns correct distinct mastery: "+spec);
                    require(p.getMainHandItem().getDamageValue()==durability+1,"Real weapon durability: "+spec);
                    require(!SwordCombat.authorizedPlayerHit(p),"No duplicate native sword attack");
                    LOG.info("SAO_EF_WEAPON_{}_OK",spec.name());
                });
                stage=22;ticks=0;
            }
            case 22->{
                if(ticks<12)return;
                weaponIndex++;
                if(weaponIndex<WEAPONS.length){stage=19;ticks=0;}
                else{
                    action(c,p->p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get())));
                    stage=11;ticks=0;
                }
            }
            case 11->{
                if(ticks==1)c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                if(ticks<8)return;
                EpicMenuGesture.resetEvidence();
                press(c,GLFW.GLFW_KEY_M);
                stage=12;ticks=0;
            }
            case 12->{
                if(!(c.screen instanceof AincradMenu menu))return;
                if(menu.age()<=24&&menu.age()%2==0)sequence(c,"menu-third-person",menu.age());
                if(menu.age()<24)return;
                require(EpicMenuGesture.frames(false)>=3&&EpicMenuGesture.motion(false)>.10,
                    "Actual Epic Fight third-person free-hand joint moves during menu summon: "+EpicMenuGesture.motion(false));
                capture(c,"06-epic-fight-sao-menu");LOG.info("SAO_EF_MENU_OK");
                c.setScreen(null);c.options.setCameraType(CameraType.FIRST_PERSON);stage=28;ticks=0;
            }
            case 28->{
                if(ticks<8)return;
                press(c,GLFW.GLFW_KEY_M);stage=29;ticks=0;
            }
            case 29->{
                if(!(c.screen instanceof AincradMenu menu))return;
                if(menu.age()<=24&&menu.age()%2==0)sequence(c,"menu-first-person",menu.age());
                if(menu.age()<24)return;
                require(EpicMenuGesture.frames(true)>=3&&EpicMenuGesture.motion(true)>.10,
                    "Actual Epic Fight first-person free-hand joint moves during menu summon: "+EpicMenuGesture.motion(true));
                LOG.info("SAO_EF_MENU_GESTURE_OK thirdMotion={} firstMotion={}",EpicMenuGesture.motion(false),EpicMenuGesture.motion(true));
                c.setScreen(null);c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                action(c,p->Access.vanilla(p));stage=13;ticks=0;
            }
            case 13->{
                if(ticks<30)return;
                require(!Access.mode(c),"Bridge must not force battle mode every tick");
                LOG.info("SAO_EF_MODE_TOGGLE_OK");
                action(c,p->{
                    var server=p.serverLevel().getServer();
                    var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID());
                    require(!DeveloperSwordTest.enable(p),"Normal survival cannot enable test mode");
                    realBeforeTest=CharacterProgressData.get(server).state(owner);
                    skillBeforeTest=SwordSkillData.get(server).state(owner);
                    clockBeforeTest=SwordCombatData.get(server).entry(new SwordCombatData.Key(false,p.getUUID()));
                    p.setGameMode(GameType.CREATIVE);
                    require(!DeveloperSwordTest.enabled(p),"Creative is not implicitly developer mode");
                    command(p,"sao test on");
                    require(DeveloperSwordTest.enabled(p),"Explicit local Creative command activates test mode");
                    command(p,"sao test mastery 100");
                    command(p,"sao test rank horizontal 5");
                    command(p,"sao test cooldown false");
                    command(p,"sao test stamina false");
                    require(DeveloperSwordTest.session(p).rank(Skill.HORIZONTAL)==5,"Temporary technique rank");
                    var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
                    require(patch.isEpicFightMode(),"Test mode itself enables battle mode");
                    patch.setStamina(patch.getMaxStamina());
                    require(p.teleportTo(p.serverLevel(),p.getX(),p.getY(),p.getZ(),Set.of(),0,0),"Face the training lane");
                });
                stage=23;ticks=0;
            }
            case 23->{
                if(ticks<24||!c.player.isCreative()||!Access.mode(c))return;
                action(c,p->{
                    command(p,"sao test dummy");
                    var dummy=DeveloperSwordTest.target(p);
                    require(dummy!=null&&DeveloperSwordTest.owns(p,dummy),"Real local training dummy from chat command");
                    testDummy=dummy.getUUID();
                    var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
                    patch.setAttackTarget(null);
                });
                ProfileNetwork.request();stage=24;ticks=0;
            }
            case 24->{
                var profile=ProfileNetwork.clientSnapshot();var snap=CombatNetwork.snapshot();
                if(ticks<8||profile==null||!profile.swordTest()||snap==null||!snap.available()||!snap.skillUnlocked())return;
                require(profile.effectiveSwordMastery()==100&&profile.effectiveSwordRank(Skill.HORIZONTAL)==5,"Server-synced temporary mastery and rank");
                require(profile.mastery(CharacterProgress.Mastery.SWORD)!=100,"Real mastery remains separate");
                // Reproduce a saved non-X binding surviving Studio upgrades.
                var mapping=java.util.Arrays.stream(c.options.keyMappings).filter(k->k.getName().equals("key.sao.sword_skill")).findFirst().orElseThrow();
                mapping.setKeyModifierAndCode(net.neoforged.neoforge.client.settings.KeyModifier.NONE,InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_U));
                KeyMapping.resetMapping();c.options.save();c.options.load();
                require(mapping.matches(GLFW.GLFW_KEY_U,0),"Saved non-X binding survives options reload");
                c.setScreen(new AincradMenu());stage=34;ticks=0;
            }
            case 34->{
                if(ticks<24)return;
                require(c.screen instanceof AincradMenu,"Menu remains open during diagnostic key test");
                physicalX(c);stage=35;ticks=0;
            }
            case 35->{
                if(ticks<24)return;
                require(c.screen instanceof AincradMenu&&!Access.skillAction(c,Skill.HORIZONTAL,0),"X while menu open cannot cast");
                action(c,p->require(DeveloperSwordTest.session(p).hits()==0,"No hit while menu open"));
                c.setScreen(null);stage=36;ticks=0;
            }
            case 36->{
                if(ticks<12)return;
                testVisual=false;physicalX(c);stage=25;ticks=0;
            }
            case 25->{
                if(ticks%2==0&&ticks<=40)sequence(c,"developer-dummy-hit",ticks);
                if(Access.skillAction(c,Skill.HORIZONTAL,0)&&!testVisual){testVisual=true;capture(c,"developer-creative-hit");}
                if(ticks<50)return;
                require(testVisual,"Actual OS X-key skill animation despite saved non-X binding");
                LOG.info("SAO_EF_PHYSICAL_X_OK");
                action(c,p->{
                    var s=DeveloperSwordTest.session(p);
                    require(s!=null&&s.hits()==1&&s.damage()>0&&s.lastSkill()==Skill.HORIZONTAL,"Actual test dummy damage and hit report");
                    var dummy=(Husk)p.serverLevel().getEntity(testDummy);
                    require(dummy!=null&&dummy.getHealth()<dummy.getMaxHealth()
                        &&Math.abs(dummy.getMaxHealth()-dummy.getHealth()-s.damage())<.02f,"Training dummy retains actual reported health loss");
                    requireRealUnchanged(p);
                    command(p,"sao test reset");
                    require(dummy.getHealth()==dummy.getMaxHealth(),"Explicit dummy reset restores health");
                    command(p,"sao test clear");
                    require(p.serverLevel().getEntity(testDummy)==null||p.serverLevel().getEntity(testDummy).isRemoved(),"Dummy cleanup");
                });
                c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                stage=30;ticks=0;
            }
            case 30->{
                if(ticks<8)return;
                testVisual=false;physicalX(c);stage=31;ticks=0;
            }
            case 31->{
                if(ticks%2==0)sequence(c,"developer-no-target-x",ticks);
                if(Access.skillAction(c,Skill.HORIZONTAL,0))testVisual=true;
                if(ticks<40)return;
                require(testVisual,"Real X-key animation even with no training dummy");
                action(c,p->{
                    requireRealUnchanged(p);
                    require(DeveloperSwordTest.target(p)==null&&DeveloperSwordTest.session(p).hits()==1,"Visual preview did not hit or create a dummy");
                    command(p,"sao test cast horizontal_square");
                });
                LOG.info("SAO_EF_CREATIVE_NO_TARGET_OK");
                renderedStrikes.clear();stage=26;ticks=0;
            }
            case 26->{
                if(ticks%2==0&&ticks<=100)sequence(c,"developer-square-preview",ticks);
                for(int i=0;i<Skill.HORIZONTAL_SQUARE.move.hits;i++)if(Access.skillAction(c,Skill.HORIZONTAL_SQUARE,i))renderedStrikes.add(i);
                if(ticks<120)return;
                require(renderedStrikes.size()==4,"Direct cast command previews all four clips without a target");
                action(c,p->{
                    requireRealUnchanged(p);
                    command(p,"sao test off");
                    require(!DeveloperSwordTest.enabled(p),"Explicit disable");
                    requireRealUnchanged(p);
                    p.setGameMode(GameType.SURVIVAL);
                    LOG.info("SAO_EF_DEVELOPER_TEST_OK actual creative hit, isolated state, all preview clips");
                });
                stage=27;ticks=0;
            }
            case 27->{
                if(ticks<30||c.player.isCreative()||!captureDrained())return;
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                action(c,p->{
                    p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
                    p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
                    prepareTarget(p);Access.armDefense(p,1);
                });stage=42;ticks=0;
            }
            case 42->{
                if(ticks<15||!Access.defenseReady(c))return;
                defenseCaptured=false;physicalGuard(c,true);stage=43;ticks=0;
            }
            case 43->{
                if(defenseResult!=1||!defenseCaptured)return;
                physicalGuard(c,false);stage=44;ticks=0;
            }
            case 44->{
                if(ticks<30||Access.guardHeld(c))return;
                action(c,p->{Access.requireGuardReleased(p);Access.armDefense(p,2);});
                stage=45;ticks=0;
            }
            case 45->{
                if(ticks<15||!Access.defenseReady(c))return;
                defenseCaptured=false;physicalGuard(c,true);stage=46;ticks=0;
            }
            case 46->{
                if(defenseResult!=2||!defenseCaptured)return;
                physicalGuard(c,false);stage=47;ticks=0;
            }
            case 47->{
                if(ticks<30||Access.guardHeld(c))return;
                action(c,p->{
                    Access.requireGuardReleased(p);
                    var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"Real defense attacker remains");
                    mob.moveTo(p.getX(),p.getY(),p.getZ()+1.6,180,0);
                    float before=p.getHealth();mob.doHurtTarget(p);
                    require(p.getHealth()<before,"Released guard no longer prevents real health loss");
                    LOG.info("SAO_EF_GUARD_RELEASE_OK");
                    mob.discard();
                });stage=48;ticks=0;
            }
            case 48->{
                if(ticks<45||Access.action(c)||!captureDrained())return;
                beforeConnectFavorites=SkillFavoritesStore.current();
                try{SkillFavoritesStore.save(c,dev.anjo7778.sao.simulation.SkillFavorites.DEFAULT.with(1,Skill.SLANT));}
                catch(java.io.IOException ex){throw new IllegalStateException("Test favorites setup",ex);}
                action(c,p->{prepareSkill(p,Skill.HORIZONTAL);slantUsesBefore=skillUses(p,Skill.SLANT);});
                stage=49;ticks=0;
            }
            case 49->{
                var snap=CombatNetwork.snapshot();
                if(ticks<12||snap==null||!snap.available()||!snap.skillUnlocked()||snap.skillCooldown()!=0
                    ||snap.selectedSkill()!=Skill.HORIZONTAL.ordinal())return;
                chord(c,1);stage=50;ticks=0;
            }
            case 50->{
                var snap=CombatNetwork.snapshot();
                if(snap==null||snap.selectedSkill()!=Skill.HORIZONTAL.ordinal()||snap.skillCooldown()<=0)return;
                int elapsed=Skill.HORIZONTAL.cooldown-snap.skillCooldown();
                // The next skill must be requested before global recovery
                // expires, after the first real hit has already landed.
                if(elapsed<19||snap.phase()!=SwordActions.Phase.RECOVERY.ordinal())return;
                require(elapsed<=27,"Follow-up must arrive during late recovery, not as an ordinary idle cast");
                require(snap.wheel().connects(Skill.SLANT),"Authoritative late-recovery Slant highlight");
                connectVisual=false;chord(c,2);stage=51;ticks=0;
            }
            case 51->{
                if(ticks<55)return;
                require(connectVisual,"Queued Slant real animation reached the client");
                action(c,p->{
                    var level=p.serverLevel();var mob=(Husk)level.getEntity(target);var other=(Husk)level.getEntity(bystander);
                    require(mob!=null&&mob.getHealth()<targetHealth&&other!=null&&other.getHealth()==100,"Actual chain target only");
                    require(p.getMainHandItem().getDamageValue()==durability+2,"Exactly two real weapon wear transactions");
                    require(skillUses(p,Skill.HORIZONTAL)==skillUsesBefore+1&&skillUses(p,Skill.SLANT)==slantUsesBefore+1,
                        "One confirmed proficiency use for each connected skill");
                    var paid=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
                    require(paid!=null&&paid.selected()==Skill.SLANT&&paid.clock().cooldowns().get(Skill.HORIZONTAL.ordinal())>0
                        &&paid.clock().cooldowns().get(Skill.SLANT.ordinal())>0,"Both paid cooldowns retained");
                    mob.discard();other.discard();LOG.info("SAO_EF_SKILL_CONNECT_OK");
                });
                stage=53;ticks=0;
            }
            case 53->{
                if(ticks<45||Access.action(c)||!captureDrained())return;
                var favorite=dev.anjo7778.sao.simulation.SkillFavorites.DEFAULT;
                for(int i=0;i<8;i++)favorite=favorite.with(i,PORTED[i]);
                try{SkillFavoritesStore.save(c,favorite);}
                catch(java.io.IOException ex){throw new IllegalStateException("Disposable radial loadout",ex);}
                action(c,p->prepareSkill(p,Skill.HORIZONTAL));stage=54;ticks=0;
            }
            case 54->{
                var s=CombatNetwork.snapshot();
                if(ticks<12||s==null||!s.available()||!s.wheel().ready(Skill.HORIZONTAL))return;
                require(s.wheel().cooldown(Skill.HORIZONTAL)==0,"All-slot cooldown ready");
                wheelFramesBefore=SkillWheelControls.renderedFrames();wheelNeutral=false;
                wheelHotbar=c.player.getInventory().selected;wheelInput(c,"keydown","F10");stage=55;ticks=0;
            }
            case 55->{
                if(!wheelNeutral)return;
                wheelInput(c,"keyup","F10");stage=56;ticks=0;
            }
            case 56->{
                if(ticks<15||SkillWheelControls.held())return;
                var s=CombatNetwork.snapshot();
                require(c.player.getInventory().selected==wheelHotbar&&s!=null&&s.wheel().cooldown(Skill.HORIZONTAL)==0,
                    "Neutral wheel release must not cast or change hotbar");
                wheelInput(c,"keydown","F10");stage=57;ticks=0;
            }
            case 57->{
                if(!SkillWheelControls.visible()||SkillWheelControls.selectedSlot()!=-1)return;
                wheelFramesBefore=SkillWheelControls.renderedFrames();wheelSelected=false;wheelHitVisual=false;
                wheelInput(c,"mousemove_relative","--","0","-80");stage=58;ticks=0;
            }
            case 58->{
                if(!wheelSelected)return;
                wheelInput(c,"keyup","F10");stage=59;ticks=0;
            }
            case 59->{
                if(ticks<45)return;
                require(!SkillWheelControls.held()&&wheelHitVisual&&c.player.getInventory().selected==wheelHotbar,"Real radial release restores input and animates chosen skill");
                action(c,p->{
                    var level=p.serverLevel();var mob=(Husk)level.getEntity(target);var other=(Husk)level.getEntity(bystander);
                    require(mob!=null&&mob.getHealth()<targetHealth&&other!=null&&other.getHealth()==100,"Real radial cast damages only target");
                    require(p.getMainHandItem().getDamageValue()==durability+1&&skillUses(p,Skill.HORIZONTAL)==skillUsesBefore+1,
                        "Exactly one real paid radial cast and proficiency");
                    var paid=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
                    require(paid!=null&&paid.clock().cooldowns().get(Skill.HORIZONTAL.ordinal())>0,"Radial cast keeps actual cooldown");
                    mob.discard();other.discard();LOG.info("SAO_EF_RADIAL_FLICK_OK");
                });
                try{SkillFavoritesStore.save(c,beforeConnectFavorites);}
                catch(java.io.IOException ex){throw new IllegalStateException("Restore disposable favorites",ex);}
                stage=52;ticks=0;
            }
            // Separate visual-only run in a fresh disposable world. All inputs
            // are real physical edges; no fake snapshots or injected draw calls.
            case 70->{
                var profile=ProfileNetwork.clientSnapshot();var snap=CombatNetwork.snapshot();
                if(ticks<24||profile==null||!profile.swordTest()||snap==null||!snap.available())return;
                var favorite=dev.anjo7778.sao.simulation.SkillFavorites.DEFAULT;
                for(int i=0;i<8;i++)favorite=favorite.with(i,PORTED[i]);
                try{SkillFavoritesStore.save(c,favorite);}
                catch(java.io.IOException ex){throw new IllegalStateException("Disposable command ring loadout",ex);}
                for(int i=0;i<6;i++)c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("[TEST] Previous training message "+(i+1)));
                chatHiddenBefore=SkillWheelControls.chatSuppressedFrames();
                wheelHotbar=c.player.getInventory().selected;ringFrameCaptured=false;stage=71;ticks=0;
            }
            case 71->{
                if(!ringFrameCaptured)return;
                ringFrameCaptured=false;wheelInput(c,"keydown","F10");stage=72;ticks=0;
            }
            case 72->{
                if(!ringFrameCaptured)return;
                ringFrameCaptured=false;
                // This isolated screenshot run validates the real capture
                // path but not the OS pointer driver. The full probe retains
                // its distinct physical X11 mouse-flick acceptance gate.
                require(SkillWheelControls.motion(0,-80)&&SkillWheelControls.selectedSlot()==0,
                    "Actual wheel gesture selects the top node");
                LOG.info("SAO_COMMAND_RING_VISUAL_LOGICAL_FLICK");
                stage=73;ticks=0;
            }
            case 73->{
                if(!ringFrameCaptured)return;
                // ESC cancels without any skill activation or ability spend.
                ringFrameCaptured=false;wheelInput(c,"key","Escape","keyup","F10");stage=74;ticks=0;
            }
            case 74->{
                if(!ringFrameCaptured||!captureDrained())return;
                require(c.player.getInventory().selected==wheelHotbar,"Cancel retains hotbar");
                require(!SkillWheelControls.focusActive(),"Focus clears after cancellation");
                LOG.info("SAO_COMMAND_RING_VISUAL_PROBE_PASS");
                stage=14;ticks=0;
            }
            case 52->{
                if(!captureWriter.isShutdown())captureWriter.shutdown();
                checkCapture();
                if(!captureWriter.isTerminated())return;
                LOG.info("SAO_EF_CAPTURE_DRAINED_OK");
                LOG.info("SAO_EF_PROBE_PASS");stage=14;
            }
            default->{}
        }
    }
    @SubscribeEvent public static void actualDefenseTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event){
        if(ENABLED&&defenseTrial!=0&&event.getEntity() instanceof ServerPlayer p)Access.defenseTick(p);
    }
    private static void chord(Minecraft c,int slot){
        long w=c.getWindow().getWindow();int key=GLFW.GLFW_KEY_1+slot-1,hotbar=c.player.getInventory().selected;
        c.keyboardHandler.keyPress(w,GLFW.GLFW_KEY_F10,0,GLFW.GLFW_PRESS,0);
        require(SkillWheelControls.held(),"Real F10 modifier callback");
        c.keyboardHandler.keyPress(w,key,0,GLFW.GLFW_PRESS,0);
        c.keyboardHandler.keyPress(w,key,0,GLFW.GLFW_REPEAT,0);
        c.keyboardHandler.keyPress(w,key,0,GLFW.GLFW_RELEASE,0);
        c.keyboardHandler.keyPress(w,GLFW.GLFW_KEY_F10,0,GLFW.GLFW_RELEASE,0);
        require(!SkillWheelControls.held()&&c.player.getInventory().selected==hotbar,"No hotbar switch or duplicate release cast");
    }
    private static void wheelInput(Minecraft c,String... args){
        long xid=org.lwjgl.glfw.GLFWNativeX11.glfwGetX11Window(c.getWindow().getWindow());
        require(xid!=0,"Actual focused X11 wheel input");
        var cmd=new java.util.ArrayList<String>(java.util.List.of("xdotool","windowfocus","--sync",Long.toUnsignedString(xid)));
        cmd.addAll(java.util.List.of(args));
        pending=CompletableFuture.runAsync(()->{
            try{
                var process=new ProcessBuilder(cmd).redirectErrorStream(true).start();
                if(!process.waitFor(5,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();throw new IllegalStateException("Wheel input timed out");}
                require(process.exitValue()==0,"Physical F10/mouse input driver");
            }catch(java.io.IOException|InterruptedException ex){throw new IllegalStateException("Physical radial input",ex);}
        });
    }
    private static void physicalGuard(Minecraft c,boolean down){
        long xid=org.lwjgl.glfw.GLFWNativeX11.glfwGetX11Window(c.getWindow().getWindow());
        require(xid!=0,"Actual focused X11 mouse input");
        pending=CompletableFuture.runAsync(()->{
            try{
                var process=new ProcessBuilder("xdotool","windowfocus","--sync",Long.toUnsignedString(xid),down?"mousedown":"mouseup","3")
                    .redirectErrorStream(true).start();
                if(!process.waitFor(5,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();throw new IllegalStateException("Mouse input timed out");}
                require(process.exitValue()==0,"Mouse 2 input driver");
            }catch(java.io.IOException|InterruptedException ex){throw new IllegalStateException("Physical Mouse 2",ex);}
        });
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();level.setDayTime(4000);
        int x=CityPlan.half(1)+58,z=0;
        for(int cx=(x-12)>>4;cx<=(x+12)>>4;cx++)for(int cz=(z-4)>>4;cz<=(z+36)>>4;cz++)level.getChunk(cx,cz);
        var start=ExpeditionGround.walkable(level,1,x,z);require(start!=null,"Fixture ground");
        int y=start.getY();
        for(int dx=-12;dx<=12;dx++)for(int dz=-4;dz<=36;dz++){
            var at=new BlockPos(x+dx,y,z+dz);
            level.setBlock(at.below(),(dx%3==0&&dz%3==0?Blocks.SEA_LANTERN:Blocks.STONE).defaultBlockState(),2);
            for(int dy=0;dy<3;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
        }
        require(p.teleportTo(level,x+.5,y,z+.5,Set.of(),0,0),"Place on test lane");
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
        p.getFoodData().setFoodLevel(20);
    }
    private static void prepareTarget(ServerPlayer p){
        var level=p.serverLevel();
        p.setSprinting(false);p.setDeltaMovement(Vec3.ZERO);
        require(p.teleportTo(level,p.getX(),p.getY(),p.getZ(),Set.of(),0,0),"Face the target");
        var mob=EntityType.HUSK.create(level);require(mob!=null,"Real hostile fixture");
        mob.setNoAi(true);mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);mob.setHealth(100);
        mob.moveTo(p.getX(),p.getY(),p.getZ()+1.6,180,0);
        require(level.addFreshEntity(mob)&&p.hasLineOfSight(mob),"Hostile in reach");
        target=mob.getUUID();
    }
    private static void prepareSkill(ServerPlayer p,Skill skill){
        var level=p.serverLevel();var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID());
        var progress=CharacterProgressData.get(level.getServer());
        // Isolated test fixture only: seed mastery for acceptance after the earlier locked-skill check.
        if(progress.state(owner).mastery(CharacterProgress.Mastery.SWORD)<11)
            require(progress.awardNext(owner,CharacterProgress.Source.TRAIN,0,CharacterProgress.Mastery.SWORD,4000),"Fixture mastery");
        if(skill.move.extended()){
            // Disposable fixture only: advance the mastery independently, then
            // prove the branch gate rejects a high-level character lacking practice.
            if(progress.state(owner).mastery(CharacterProgress.Mastery.SWORD)<45)
                require(progress.awardNext(owner,CharacterProgress.Source.TRAIN,0,CharacterProgress.Mastery.SWORD,60000),"Extended mastery fixture");
            long mastery=progress.state(owner).mastery(CharacterProgress.Mastery.SWORD);
            var data=SwordSkillData.get(level.getServer());
            var parent=dev.anjo7778.sao.simulation.SwordSkillProgress.prerequisite(skill);
            int rank=dev.anjo7778.sao.simulation.SwordSkillProgress.entryRank(skill);
            int uses=dev.anjo7778.sao.simulation.SwordSkillProgress.usesRequired(rank);
            require(!SwordSkillData.learned(p,level,skill),"High mastery alone cannot unlock "+skill);
            var before=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
            SwordCombat.intent(p,5,skill.ordinal());
            require(java.util.Objects.equals(before,SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()))),"Server rejected missing prerequisite");
            while(data.state(owner).uses(parent)<uses){
                long stamp=data.state(owner).lastTick()+1;
                require(stamp<level.getServer().overworld().getGameTime(),"Fixture timestamps must precede live combat");
                require(data.recordConfirmed(owner,parent,mastery,stamp),"Isolated prerequisite practice");
            }
            require(SwordSkillData.learned(p,level,skill),"Real branch prerequisite unlocks "+skill);
        }
        require(progress.state(owner).mastery(CharacterProgress.Mastery.SWORD)>=skill.mastery,"Test skill mastery");
        prepareTarget(p);
        var mob=(Husk)level.getEntity(target);require(mob!=null,"Skill target");
        leapOrigin=p.position();
        mob.moveTo(p.getX(),p.getY(),p.getZ()+(skill==Skill.SONIC_LEAP?3.05:1.25),180,0);
        var other=EntityType.HUSK.create(level);require(other!=null,"Collateral fixture");
        other.setNoAi(true);other.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        other.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);other.setHealth(100);
        other.moveTo(p.getX()+1.5,p.getY(),p.getZ()+(skill==Skill.SONIC_LEAP?3.05:1.25),180,0);
        require(level.addFreshEntity(other),"Spawn bystander");bystander=other.getUUID();
        Access.prepareSkill(p,mob);
        require(SwordCombat.aimedTarget(p,level,skill)==mob,"Actual server view-ray picks hostile without preset Epic Fight target");
        if(skill.move.extended()){
            // Selection and rejected intent must not share one tick. Schedule
            // the accepted action through the next client stage, not a fake selection.
        }else SwordCombat.intent(p,5,skill.ordinal());
        var entry=SwordCombatData.get(level.getServer()).entry(new SwordCombatData.Key(false,p.getUUID()));
        // A fully rested default Horizontal selection intentionally has no durable record.
        if(!skill.move.extended())require(entry==null?skill==Skill.HORIZONTAL:entry.selected()==skill,"Server accepted learned selection");
        targetHealth=mob.getHealth();durability=p.getMainHandItem().getDamageValue();
        skillUsesBefore=skillUses(p,skill);
    }
    private static int skillUses(ServerPlayer p,Skill skill){
        return SwordSkillData.get(p.serverLevel().getServer()).state(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID())).uses(skill);
    }
    private static void command(ServerPlayer p,String text){
        p.serverLevel().getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack(),text);
    }
    private static void requireRealUnchanged(ServerPlayer p){
        var server=p.serverLevel().getServer();
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID());
        require(realBeforeTest.equals(CharacterProgressData.get(server).state(owner)),"Creative test did not mutate real XP/mastery");
        require(skillBeforeTest.equals(SwordSkillData.get(server).state(owner)),"Creative test did not award real technique uses");
        require(java.util.Objects.equals(clockBeforeTest,SwordCombatData.get(server).entry(new SwordCombatData.Key(false,p.getUUID()))),"Creative test did not mutate saved combat ledger");
    }
    private static void release(Minecraft c){
        c.options.keyUp.setDown(false);c.options.keySprint.setDown(false);
    }
    private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var uuid=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(uuid);require(p!=null,"Player missing");a.accept(p);},server::execute);
    }
    /** Real vanilla keyboard handler, not a prefilled KeyMapping click queue. */
    /** Linux CI only: actual X11 focused-window keyboard events, not a
     * direct call into Minecraft's keyboard handler. */
    private static void physicalX(Minecraft c){
        try{
            long xid=org.lwjgl.glfw.GLFWNativeX11.glfwGetX11Window(c.getWindow().getWindow());
            require(xid!=0,"Real X11 test window");
            var process=new ProcessBuilder("xdotool","windowfocus","--sync",Long.toUnsignedString(xid),
                "keydown","x","sleep","0.18","keyup","x").redirectErrorStream(true).start();
            java.util.concurrent.CompletableFuture.runAsync(()->{
                try{
                    if(!process.waitFor(5,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();LOG.error("Physical X driver timed out");}
                    else if(process.exitValue()!=0)LOG.error("Physical X driver exited {}",process.exitValue());
                }catch(InterruptedException e){Thread.currentThread().interrupt();}
            });
        }catch(java.io.IOException e){throw new IllegalStateException("X11 input driver unavailable",e);}
    }
    private static void press(Minecraft c,int key){
        long window=c.getWindow().getWindow();
        c.keyboardHandler.keyPress(window,key,0,GLFW.GLFW_PRESS,0);
        c.keyboardHandler.keyPress(window,key,0,GLFW.GLFW_RELEASE,0);
    }
    private static void sequence(Minecraft c,String name,int tick){
        var dir=c.gameDirectory.toPath().resolve("epic-fight-probe").resolve("frames").resolve(name);
        writeFramebuffer(c,dir.resolve(String.format(java.util.Locale.ROOT,"%04d.png",tick)));
    }
    private static void capture(Minecraft c,String name){
        writeFramebuffer(c,c.gameDirectory.toPath().resolve("epic-fight-probe").resolve(name+".png"));
    }
    /** Minecraft readback is synchronous; only detached image encoding and
     * file writes run on the worker. Never fabricate or repeat frames, and
     * never silently lose evidence on a saturated queue. */
    private static void writeFramebuffer(Minecraft c,java.nio.file.Path path){
        checkCapture();
        var original=Screenshot.takeScreenshot(c.getMainRenderTarget());
        // The 224-entry bound is also a memory bound: max 960 x 540 RGBA,
        // below 450 MiB queued even on a very large desktop framebuffer.
        com.mojang.blaze3d.platform.NativeImage image=original;
        if(original.getWidth()>960||original.getHeight()>540){
            float scale=Math.min(960f/original.getWidth(),540f/original.getHeight());
            try(original){
                image=new com.mojang.blaze3d.platform.NativeImage(
                    Math.max(1,(int)(original.getWidth()*scale)),Math.max(1,(int)(original.getHeight()*scale)),true);
                try{original.resizeSubRectTo(0,0,original.getWidth(),original.getHeight(),image);}
                catch(Throwable ex){image.close();throw ex;}
            }
        }
        var frame=image;
        try{
            captureWriter.execute(()->{
                try(frame){
                    Files.createDirectories(path.getParent());
                    frame.writeToFile(path);
                }catch(Throwable ex){captureFailure.compareAndSet(null,ex);}
            });
        }catch(RuntimeException ex){
            frame.close();throw new IllegalStateException("Bounded framebuffer evidence queue saturated",ex);
        }
    }

    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}

    /** Separate optional API linkage, loaded only by the explicitly enabled probe. */
    private static final class Access {
        static boolean guardHeld(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            if(patch==null)return false;
            var slot=patch.getSkill(yesman.epicfight.skill.SkillSlots.GUARD);
            return slot!=null&&slot.isActivated();
        }
        static boolean defenseReady(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return patch!=null&&patch.isEpicFightMode()&&sword(c)&&!patch.isHoldingAny()&&!patch.getEntityState().inaction();
        }
        static void requireGuardReleased(ServerPlayer p){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null&&!patch.isHoldingAny()&&!patch.getSkill(yesman.epicfight.skill.SkillSlots.GUARD).isActivated(),
                "Physical release cleared the real server guard container");
        }
        static void armDefense(ServerPlayer p,int trial){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null&&patch.getSkill(yesman.epicfight.skill.SkillSlots.GUARD).getSkill()
                instanceof yesman.epicfight.skill.guard.ParryingSkill,"Real starter Parrying is equipped");
            requireGuardReleased(p);
            p.stopUsingItem();p.setHealth(p.getMaxHealth());patch.setStamina(patch.getMaxStamina());
            var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"Defense attacker");
            mob.moveTo(p.getX(),p.getY(),p.getZ()+1.6,180,0);
            require(!CityRules.isSafeZone(p.serverLevel(),p.getBlockX(),p.getBlockZ()),"Outdoor defense");
            defenseResult=0;defenseHeldAt=-1;defenseTrial=trial;
        }
        static void defenseTick(ServerPlayer p){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            if(patch==null)return;
            var slot=patch.getSkill(yesman.epicfight.skill.SkillSlots.GUARD);
            if(slot==null||!slot.isActivated()||!patch.isHoldingAny())return;
            int trial=defenseTrial;
            if(defenseHeldAt<0)defenseHeldAt=p.tickCount;
            if(trial==2&&p.tickCount-defenseHeldAt<14)return;
            var mob=(Husk)p.serverLevel().getEntity(target);require(mob!=null,"Live hostile defense fixture");
            // Position stays within the real front-facing melee envelope.
            mob.moveTo(p.getX(),p.getY(),p.getZ()+1.6,180,0);
            int parries=slot.getDataManager().getDataValue(yesman.epicfight.registry.entries.EpicFightSkillDataKeys.PARRY_MOTION_COUNTER);
            float hp=p.getHealth(),stamina=patch.getStamina();
            mob.doHurtTarget(p);
            int after=slot.getDataManager().getDataValue(yesman.epicfight.registry.entries.EpicFightSkillDataKeys.PARRY_MOTION_COUNTER);
            require(Math.abs(p.getHealth()-hp)<.0001f&&patch.getStamina()<stamina,"Real guard blocks health loss and spends stamina");
            require(trial==1?after==parries+1:after==parries,"Precise parry distinguished from held block");
            LOG.info(trial==1?"SAO_EF_GUARD_PARRY_OK":"SAO_EF_HELD_GUARD_OK");
            defenseTrial=0;defenseResult=trial;
        }
        static void warmSwordClips(){
            int count=0;
            for(var skill:PORTED)for(int strike=0;strike<skill.move.hits;strike++){
                var clip=dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike).get();
                require(clip.getAnimationClip()!=null&&clip.authored(),"Preload authored clip "+skill+" strike "+strike);
                count++;
            }
            require(count==34,"All 34 strike clips preloaded");
            LOG.info("SAO_EF_CLIP_PRELOAD_OK count={}",count);
        }
        static boolean mode(Minecraft c){
            var p=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return p!=null&&p.isEpicFightMode();
        }
        static String pose(Minecraft c){
            var p=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            require(p!=null,"Local player patch");
            var pose=p.getAnimator().getPose(.5f);
            require(pose.getJointTransformData().size()>=8,"Actually sampled skeletal animation");
            return pose.toString();
        }
        static String stancePose(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            var pose=patch.getAnimator().getPose(.5f);
            return pose.orElseEmpty("Thigh_R").rotation().toString()+pose.orElseEmpty("Leg_R").rotation().toString()
                +pose.orElseEmpty("Thigh_L").rotation().toString()+pose.orElseEmpty("Leg_L").rotation().toString()
                +pose.orElseEmpty("Arm_L").rotation().toString();
        }
        static String swordPose(Minecraft c){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            var pose=patch.getAnimator().getPose(.5f);
            String side=c.player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?"_R":"_L";
            return pose.orElseEmpty("Arm"+side).rotation().toString()+pose.orElseEmpty("Hand"+side).rotation().toString();
        }
        static boolean sword(Minecraft c){
            var p=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return p!=null&&p.getHoldingItemCapability(InteractionHand.MAIN_HAND).getWeaponCategory()
                ==yesman.epicfight.world.capabilities.item.CapabilityItem.WeaponCategories.SWORD;
        }
        static boolean action(Minecraft c){
            var p=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            return p!=null&&p.getEntityState().inaction();
        }
        static void attack(ServerPlayer p,Husk mob){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null&&patch.isEpicFightMode()&&patch.getEntityState().canBasicAttack(),"Server battle patch ready");
            patch.setAttackTarget(mob);
            patch.playAnimationSynchronized(yesman.epicfight.gameasset.Animations.SWORD_AUTO1,0);
        }
        static void prepareSkill(ServerPlayer p,Husk mob){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null&&patch.isEpicFightMode()&&!patch.getEntityState().inaction(),"Ready for paid skill");
            patch.setStamina(patch.getMaxStamina());patch.setAttackTarget(null);
        }
        /** Link the framebuffer sample with the observed client animation state.
         * The sample is tick-aligned, not a claim that the pixel buffer and pose
         * are rendered at precisely the same sub-tick. */
        static void phaseSample(Minecraft c,Skill skill,String name,int tick,float partial){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            if(patch==null)return;
            var player=patch.getAnimator().getPlayerFor(null);
            if(player==null||player.getAnimation()==null||player.getRealAnimation()==null)return;
            for(int strike=0;strike<skill.move.hits;strike++){
                var accessor=dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike);
                if(accessor==null||!accessor.registryName().equals(player.getRealAnimation().registryName()))continue;
                float elapsed=net.minecraft.util.Mth.lerp(net.minecraft.util.Mth.clamp(partial,0f,1f),
                    player.getPrevElapsedTime(),player.getElapsedTime());
                var clip=accessor.get();
                var phase=clip.phases[0];
                boolean link=player.getAnimation().get().isLinkAnimation();
                String segment=link?"link":elapsed<phase.preDelay?"windup":elapsed<=phase.contact?"contact":"follow-through";
                var j=new com.google.gson.JsonObject();
                j.addProperty("tick",tick);j.addProperty("strike",strike+1);j.addProperty("phase",segment);
                j.addProperty("elapsed",elapsed);j.addProperty("contact_start",phase.preDelay);j.addProperty("contact_end",phase.contact);
                j.addProperty("render_sample",true);
                if(clip.imported()){
                    j.addProperty("imported_clip",clip.importedPlan().source());
                    j.addProperty("root_rotation",patch.getAnimator().getPose(partial).orElseEmpty("Root").rotation().toString());
                    j.addProperty("player_x",c.player.getX());j.addProperty("player_z",c.player.getZ());
                }
                if(!clip.imported()&&!link&&dev.anjo7778.sao.simulation.SaoSwordTurn.turning(skill,strike,elapsed)){
                    j.addProperty("turn_degrees",dev.anjo7778.sao.simulation.SaoSwordTurn.degrees(skill,strike,elapsed));
                    j.addProperty("root_rotation",patch.getAnimator().getPose(partial).orElseEmpty("Root").rotation().toString());
                }
                var snapshot=CombatNetwork.snapshot();
                if(snapshot!=null)j.addProperty("landed_hits",snapshot.landedHits());
                try{
                    var dir=c.gameDirectory.toPath().resolve("epic-fight-probe").resolve("phase-samples");
                    Files.createDirectories(dir);
                    Files.writeString(dir.resolve(name+".jsonl"),j.toString()+"\n",java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
                }catch(java.io.IOException ex){throw new IllegalStateException("Phase capture metadata",ex);}
                return;
            }
        }
        static boolean skillAction(Minecraft c,Skill skill,int strike){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            var animation=dev.anjo7778.sao.compat.EpicFightSaoAnimations.get(skill,strike);
            return patch!=null&&animation!=null&&patch.getAnimator().getPlayer(animation).isPresent();
        }
        static boolean weapon(Minecraft c,SteelWeaponSpec spec){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getLocalPlayerPatch(c.player);
            if(patch==null)return false;
            var cap=patch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
            var category=yesman.epicfight.world.capabilities.item.CapabilityItem.WeaponCategories.valueOf(spec.family.name());
            return cap.getWeaponCategory()==category&&!cap.getAutoAttackMotion(patch).isEmpty();
        }
        static void weaponAttack(ServerPlayer p,Husk mob,SteelWeaponSpec spec){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null&&patch.isEpicFightMode()&&patch.getEntityState().canBasicAttack(),"Ready for family attack");
            var cap=patch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
            require(cap.getWeaponCategory()==yesman.epicfight.world.capabilities.item.CapabilityItem.WeaponCategories.valueOf(spec.family.name()),"Server weapon category");
            var moves=cap.getAutoAttackMotion(patch);
            require(!moves.isEmpty(),"Real family moveset");
            patch.setAttackTarget(mob);patch.playAnimationSynchronized(moves.getFirst(),0);
        }
        static void vanilla(ServerPlayer p){
            var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
            require(patch!=null,"Server patch");patch.toVanillaMode(true);
        }
    }
}
