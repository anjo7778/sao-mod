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
 * Covers native weapon attacks, appearance, camera, menu and physical defense.
 * Retired custom techniques/radial casts are deliberately absent from this suite. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class EpicFightClientProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.epicFightProbe");
    private static int stage,ticks;
    private static int motionStage=-1,motionTick=-100;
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
    private static int weaponIndex;
    private static long weaponMasteryBefore;
    private static boolean weaponActionRendered;
    private static final SteelWeaponSpec[] WEAPONS=SteelWeaponSpec.values();
    private static volatile int defenseTrial,defenseResult;
    private static int defenseHeldAt=-1;
    private static boolean defenseCaptured;
    private EpicFightClientProbe(){}

    /** Real native attack frames and defense frames, sampled at most once per tick. */
    @SubscribeEvent public static void renderedFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event){
        if(!ENABLED)return;var c=Minecraft.getInstance();
        if(c.player==null||c.level==null||c.screen!=null)return;
        if((stage==43||stage==46)&&defenseResult>0&&!defenseCaptured&&(Access.guardHeld(c)||Access.action(c))){
            capture(c,stage==43?"defense-timed-parry":"defense-held-block");defenseCaptured=true;
        }
        if((stage==6||stage==21)&&ticks>0&&ticks<=40&&(motionStage!=stage||motionTick!=ticks)){
            motionStage=stage;motionTick=ticks;
            sequence(c,stage==6?"native-sword":"native-"+WEAPONS[weaponIndex].id(),ticks);
        }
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
        if(c.screen!=null&&stage!=12&&stage!=13&&stage!=29&&!(stage==2&&c.screen instanceof HdAvatarScreen))return;
        ticks++;
        require(ticks<((stage==19||stage==27||stage==52)?600:240),"Epic Fight integration timed out at stage "+stage);
        switch(stage){
            case 1->{
                var profile=ProfileNetwork.clientSnapshot();
                if(ticks<80||profile==null||!profile.available()||!Access.mode(c))return;
                action(c,EpicFightClientProbe::setup);
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);stage=2;ticks=0;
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
                require(snap!=null&&snap.available()&&!snap.skillUnlocked()&&snap.pose()==0&&snap.combo()==0
                    &&snap.wheel().learnedMask()==0&&snap.wheel().readyMask()==0,"Retired techniques stay unavailable without native attack state");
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
                    for(int retired:new int[]{2,3,4,5,6,CombatNetwork.DIRECT_SKILL})SwordCombat.intent(p,retired,0);
                    LOG.info("SAO_EF_RETIRED_SKILL_INTENTS_OK");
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
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);stage=19;ticks=0;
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
                    var patch=yesman.epicfight.world.capabilities.EpicFightCapabilities.getServerPlayerPatch(p);
                    require(patch!=null,"Native player patch retained");patch.toEpicFightMode(true);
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
                });stage=52;ticks=0;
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
    private static void release(Minecraft c){
        c.options.keyUp.setDown(false);c.options.keySprint.setDown(false);
    }
    private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var uuid=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(uuid);require(p!=null,"Player missing");a.accept(p);},server::execute);
    }
    /** Real vanilla keyboard handler, not a prefilled KeyMapping click queue. */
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
