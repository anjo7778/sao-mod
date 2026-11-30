package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.DefensiveMotion;
import dev.anjo7778.sao.simulation.SwordActions;
import dev.anjo7778.sao.world.SwordCombat;
import dev.anjo7778.sao.world.SwordCombatData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.HumanoidMotion;
import dev.anjo7778.sao.simulation.HudLayout;
import dev.anjo7778.sao.world.ExpeditionGround;
import net.minecraft.client.CameraType;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import static dev.anjo7778.sao.simulation.HumanoidMotion.Mode.*;

/** Test actual movement and model rendering, not merely a synthetic pose sampler.
 * KeyMapping state drives ordinary client movement in an isolated survival world. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class MotionClientProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.motionClientProbe");
    private static int phase,ticks;
    private static CompletableFuture<Void> pending;
    private static Vec3 origin;
    private static final EnumSet<HumanoidMotion.Mode> seen=EnumSet.noneOf(HumanoidMotion.Mode.class);
    private static boolean airborne,landed,dodgeVisual,flinchVisual,staggerVisual;
    private static java.util.UUID dummyId;
    private static float beforeHit,quarryHealth;
    private MotionClientProbe(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||phase==21)return;
        var c=Minecraft.getInstance();
        if(phase==0&&c.screen instanceof TitleScreen title){
            require(!Files.exists(c.gameDirectory.toPath().resolve("saves/sao-motion-test")),"Fresh isolated world required");
            c.options.renderDistance().set(6);c.options.simulationDistance().set(5);
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
            var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
            c.createWorldOpenFlows().createFreshLevel("sao-motion-test",
                new LevelSettings("Aincrad native locomotion",GameType.SURVIVAL,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            phase=1;return;
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null&&phase<11)return;
        ticks++;
        if(phase==1){
            var profile=ProfileNetwork.clientSnapshot();
            if(ticks<60||profile==null||!profile.available())return;
            c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            action(c,MotionClientProbe::setup);phase=2;ticks=0;return;
        }
        require(ticks<180,"Native motion probe timed out in phase "+phase+" seen="+seen);
        switch(phase){
            case 2->{
                if(ticks<24||!c.player.onGround()||!seen.contains(IDLE))return;
                require(AincradHud.active()&&MenuPreferences.hudSize==HudLayout.Size.COMPACT,"Default compact HUD active");
                int screen=c.getWindow().getGuiScaledWidth(),gauge=AincradHealthGauge.width(screen);
                require(gauge<=Math.ceil(HudLayout.width(screen,HudLayout.Size.CLASSIC)*.68),"Compact HUD footprint");
                origin=c.player.position();capture(c,"01-idle-sword");
                capture(c,"07-compact-hud-full");requireGaugeColor(c,"07-compact-hud-full",AincradHud.GREEN);
                LOG.info("SAO_MOTION_HUD_COMPACT_OK width={} screen={}",gauge,screen);
                release(c);c.options.keyUp.setDown(true);phase=3;ticks=0;
            }
            case 3->{
                if(ticks<20||!seen.contains(WALK)||c.player.position().distanceTo(origin)<1)return;
                LOG.info("SAO_MOTION_WALK_OK");
                capture(c,"02-walk");origin=c.player.position();
                c.options.keySprint.setDown(true);phase=4;ticks=0;
            }
            case 4->{
                if(ticks<18||!seen.contains(RUN)||c.player.position().distanceTo(origin)<1)return;
                LOG.info("SAO_MOTION_RUN_OK");capture(c,"03-run");
                release(c);c.options.keyLeft.setDown(true);origin=c.player.position();phase=5;ticks=0;
            }
            case 5->{
                if(ticks<14||!seen.contains(STRAFE)||c.player.position().distanceTo(origin)<.6)return;
                LOG.info("SAO_MOTION_STRAFE_OK");capture(c,"04-strafe");
                release(c);c.options.keyDown.setDown(true);origin=c.player.position();phase=6;ticks=0;
            }
            case 6->{
                if(ticks<14||!seen.contains(BACKPEDAL)||c.player.position().distanceTo(origin)<.6)return;
                LOG.info("SAO_MOTION_BACKPEDAL_OK");
                release(c);c.options.keyShift.setDown(true);phase=7;ticks=0;
            }
            case 7->{
                if(ticks<10||!c.player.isCrouching()||!seen.contains(CROUCH))return;
                LOG.info("SAO_MOTION_CROUCH_OK");capture(c,"05-crouch");
                release(c);phase=8;ticks=0;
            }
            case 8->{
                if(ticks<10)return;
                c.options.keyJump.setDown(true);phase=9;ticks=0;
            }
            case 9->{
                if(ticks>=3)c.options.keyJump.setDown(false);
                if(!c.player.onGround())airborne=true;
                if(airborne&&c.player.onGround())landed=true;
                if(!landed||!seen.contains(JUMP)||!seen.contains(FALL)||!seen.contains(LAND))return;
                LOG.info("SAO_MOTION_AIR_AND_LAND_OK");
                release(c);
                c.options.setCameraType(CameraType.FIRST_PERSON);
                action(c,p->{p.setHealth(5);p.getFoodData().setFoodLevel(6);p.getFoodData().setSaturation(0);});
                phase=10;ticks=0;
            }
            case 10->{
                if(ticks<24||c.player.getHealth()>6||c.player.getFoodData().getFoodLevel()>6)return;
                capture(c,"06-first-person");capture(c,"08-compact-hud-low");
                requireGaugeColor(c,"08-compact-hud-low",AincradHud.RED);
                LOG.info("SAO_MOTION_HUD_LOW_OK");
                c.setScreen(new AincradMenu());phase=11;ticks=0;
            }
            case 11->{
                if(!(c.screen instanceof AincradMenu menu)||menu.age()<22)return;
                clickMenu(c,"Controls",false);phase=12;ticks=0;
            }
            case 12->{
                if(ticks<8)return;
                clickMenu(c,"setting_5",true);
                require(MenuPreferences.hudSize==HudLayout.Size.STANDARD,"Select Standard through Controls");
                requireSavedSize("STANDARD");
                phase=13;ticks=0;
            }
            case 13->{
                if(ticks<10)return;
                capture(c,"09-hud-size-controls");
                clickMenu(c,"setting_5",true);
                require(MenuPreferences.hudSize==HudLayout.Size.CLASSIC,"Select Classic through Controls");
                requireSavedSize("CLASSIC");
                c.setScreen(null);phase=14;ticks=0;
            }
            case 14->{
                if(ticks<14)return;
                require(AincradHealthGauge.width(c.getWindow().getGuiScaledWidth())>
                    HudLayout.width(c.getWindow().getGuiScaledWidth(),HudLayout.Size.COMPACT),"Classic size larger");
                capture(c,"10-classic-hud-low");
                MenuPreferences.cycle(5);
                require(MenuPreferences.hudSize==HudLayout.Size.COMPACT,"Cycle returns to compact");
                requireSavedSize("COMPACT");
                LOG.info("SAO_MOTION_HUD_SIZE_OK");
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                action(c,p->{setup(p);p.setHealth(p.getMaxHealth());});
                phase=15;ticks=0;
            }
            case 15->{
                if(ticks<24||!c.player.onGround())return;
                var snapshot=CombatNetwork.snapshot();
                if(snapshot==null||!snapshot.available()||snapshot.phase()!=SwordActions.Phase.IDLE.ordinal()||snapshot.stamina()<100)return;
                origin=c.player.position();
                CombatNetwork.intent(1,1);phase=16;ticks=0;
            }
            case 16->{
                if(ticks<20)return;
                require(dodgeVisual,"Actual directional dodge pose not rendered");
                require(c.player.getX()-origin.x>=.25&&Math.abs(c.player.getZ()-origin.z)<.35,"Actual lateral dodge displacement");
                LOG.info("SAO_MOTION_DODGE_OK");phase=17;ticks=0;
            }
            case 17->{
                if(ticks<35)return;
                action(c,p->{
                    var level=p.serverLevel();
                    Husk dummy=EntityType.HUSK.create(level);
                    require(dummy!=null,"Damage fixture mob");
                    dummy.setNoAi(true);
                    dummy.moveTo(p.getX(),p.getY(),p.getZ()+1.8,180,0);
                    require(level.addFreshEntity(dummy),"Damage fixture spawned");
                    dummyId=dummy.getUUID();beforeHit=p.getHealth();
                    require(p.hurt(level.damageSources().mobAttack(dummy),2)&&p.getHealth()<beforeHit,"Actual light hostile health loss");
                });
                phase=18;ticks=0;
            }
            case 18->{
                if(ticks<25)return;
                require(flinchVisual,"Confirmed light hit did not render a flinch");
                LOG.info("SAO_MOTION_FLINCH_OK");phase=19;ticks=0;
            }
            case 19->{
                if(ticks<20)return;
                action(c,p->{
                    var level=p.serverLevel();var dummy=(Husk)level.getEntity(dummyId);
                    require(dummy!=null&&dummy.isAlive(),"Existing hostile target");
                    dummy.moveTo(p.getX(),p.getY(),p.getZ()+1.8,180,0);
                    p.setYRot(0);p.setXRot(0);p.setHealth(p.getMaxHealth());
                    quarryHealth=dummy.getHealth();beforeHit=p.getHealth();
                    p.attack(dummy);
                    var key=new SwordCombatData.Key(false,p.getUUID());
                    var armed=SwordCombatData.get(level.getServer()).entry(key);
                    require(armed!=null&&armed.clock().recovery()>0&&armed.clock().stamina()<100&&dummy.getHealth()==quarryHealth,"Actual paid sword windup");
                    require(p.hurt(level.damageSources().mobAttack(dummy),Math.max(6,p.getMaxHealth()*.30f))&&p.getHealth()<beforeHit,"Actual heavy hostile health loss");
                    var interrupted=SwordCombatData.get(level.getServer()).entry(key);
                    require(interrupted.clock().stamina()==armed.clock().stamina()&&interrupted.clock().recovery()>=12,"Stagger preserves cost and imposes recovery");
                });
                phase=20;ticks=0;
            }
            case 20->{
                if(ticks<24)return;
                require(staggerVisual,"Confirmed heavy hit did not render a stagger");
                action(c,p->{
                    var dummy=(Husk)p.serverLevel().getEntity(dummyId);
                    require(dummy!=null&&dummy.getHealth()==quarryHealth,"Interrupted attack cannot land later");
                    dummy.discard();
                });
                LOG.info("SAO_MOTION_STAGGER_OK");
                phase=22;ticks=0;
            }
            case 22->{
                LOG.info("SAO_MOTION_PROBE_PASS");phase=21;
            }
            default->{}
        }
    }
    private static void clickMenu(Minecraft c,String name,boolean action){
        require(c.screen instanceof AincradMenu,"Controls menu missing");
        var screen=(AincradMenu)c.screen;
        var button=action?screen.actionButton(name):screen.navigationButton(name);
        if(button!=null&&!button.visible){screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_END,0,0);button=screen.actionButton(name);}
        require(button!=null&&button.visible&&button.active,"Visible production menu control "+name);
        double x=button.getX()+button.getWidth()/2.0,y=button.getY()+button.getHeight()/2.0;
        require(screen.mouseClicked(x,y,0),"HUD Controls click "+name);screen.mouseReleased(x,y,0);
    }
    private static void requireSavedSize(String expected){
        var path=net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("sao-menu.properties");
        var properties=new java.util.Properties();
        try(var input=Files.newInputStream(path)){properties.load(input);}
        catch(Exception ex){throw new IllegalStateException(ex);}
        require(expected.equals(properties.getProperty("hudSize")),"HUD size persists");
    }
    private static void requireGaugeColor(Minecraft c,String name,int color){
        try{
            var image=javax.imageio.ImageIO.read(c.gameDirectory.toPath().resolve("motion-probe/"+name+".png").toFile());
            double sx=image.getWidth()/(double)c.getWindow().getGuiScaledWidth(),sy=image.getHeight()/(double)c.getWindow().getGuiScaledHeight();
            int count=0;
            var bounds=AincradHud.healthBounds(c.getWindow().getGuiScaledWidth());
            for(int y=(int)((bounds.bottom()-8)*sy);y<Math.min(image.getHeight(),(int)((bounds.bottom()-5)*sy));y++)
                for(int x=(int)((bounds.x()+7)*sx);x<Math.min(image.getWidth(),(int)((bounds.right()-7)*sx));x++){
                    int v=image.getRGB(x,y);
                    if(Math.abs((v>>16&255)-(color>>16&255))<=12&&Math.abs((v>>8&255)-(color>>8&255))<=12&&Math.abs((v&255)-(color&255))<=12)count++;
                }
            require(count>=10,"Actual "+name+" gauge color not rendered: "+count);
        }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
    }
    private static void release(Minecraft c){
        for(var key:new net.minecraft.client.KeyMapping[]{c.options.keyUp,c.options.keyDown,c.options.keyLeft,
            c.options.keyRight,c.options.keySprint,c.options.keyShift,c.options.keyJump})key.setDown(false);
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();level.setDayTime(4000);
        int x=CityPlan.half(1)+58,z=0;
        for(int cx=(x-12)>>4;cx<=(x+12)>>4;cx++)for(int cz=(z-4)>>4;cz<=(z+36)>>4;cz++)level.getChunk(cx,cz);
        var start=ExpeditionGround.walkable(level,1,x,z);
        require(start!=null,"Movement test ground");
        int y=start.getY();
        // Disposable test-only lane. No runtime world generation modifications.
        for(int dx=-12;dx<=12;dx++)for(int dz=-4;dz<=36;dz++){
            var at=new BlockPos(x+dx,y,z+dz);
            level.setBlock(at.below(),Blocks.STONE.defaultBlockState(),2);
            for(int dy=0;dy<3;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
        }
        require(p.teleportTo(level,x+.5,y,z+.5,Set.of(),0,0),"Place on movement lane");
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
        p.getFoodData().setFoodLevel(20);
    }
    @SubscribeEvent public static void rendered(RenderPlayerEvent.Post event){
        if(!ENABLED||event.getEntity()!=Minecraft.getInstance().player)return;
        if(phase>=15&&phase<=20){
            defensivePose(event);return;
        }
        if(phase<2||phase>=10)return;
        var mode=HumanoidMotionRenderer.mode(event.getEntity());
        if(mode==null)return;
        var m=event.getRenderer().getModel();
        // Verify rendered articulated-part rotations, not just an internal state label.
        boolean pose=switch(mode){
            case IDLE->m.rightArm.xRot<-.23f;
            case WALK,BACKPEDAL->Math.abs(m.rightLeg.xRot-m.leftLeg.xRot)>.20f;
            case RUN->m.body.xRot>.15f&&Math.abs(m.rightLeg.xRot-m.leftLeg.xRot)>.30f;
            case STRAFE->Math.abs(m.rightLeg.zRot-m.leftLeg.zRot)>.15f;
            case CROUCH->m.body.xRot>.23f;
            case JUMP->m.rightLeg.xRot<-.25f;
            case FALL->m.leftLeg.xRot>.15f;
            case LAND->m.body.xRot>.22f;
            default->true;
        };
        if(pose&&(mode==WALK||mode==RUN)){
            pose=ArticulatedRig.rendered(m.rightArm)&&ArticulatedRig.rendered(m.leftArm)
                &&ArticulatedRig.rendered(m.rightLeg)&&ArticulatedRig.rendered(m.leftLeg)
                &&ArticulatedRig.handAttached(event.getEntity().getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?m.rightArm:m.leftArm)
                &&Math.abs(ArticulatedRig.flexion(m.rightLeg)-ArticulatedRig.flexion(m.leftLeg))>.08f;
            if(pose&&!seen.contains(mode))LOG.info("SAO_MOTION_ARTICULATED_OK mode={}",mode);
        }
        if(pose&&seen.add(mode))LOG.info("SAO_MOTION_RENDERED mode={} torso={} legs={}/{}",mode,m.body.xRot,m.rightLeg.xRot,m.leftLeg.xRot);
    }
    private static void defensivePose(RenderPlayerEvent.Post event){
        var actor=event.getEntity();var model=event.getRenderer().getModel();
        var d=SwordPoseRenderer.dodgeDirection(actor);
        if(phase==16&&!dodgeVisual&&d==DefensiveMotion.Direction.LEFT&&model.body.zRot>.15f
            &&ArticulatedRig.rendered(model.rightLeg)&&ArticulatedRig.flexion(model.rightLeg)>.4f){
            dodgeVisual=true;capture(Minecraft.getInstance(),"11-left-dodge");
        }
        var hit=SwordPoseRenderer.reaction(actor);
        if(hit==null||hit.age()<2)return;
        var locomotion=HumanoidMotionRenderer.sample(actor,event.getPartialTick());
        float recoil=model.body.xRot-locomotion.body().x();
        if(phase==18&&!flinchVisual&&hit.reaction()==DefensiveMotion.Reaction.FLINCH
            &&recoil<-.04f){
            flinchVisual=true;capture(Minecraft.getInstance(),"12-light-flinch");
        }
        if(phase==20&&!staggerVisual&&hit.reaction()==DefensiveMotion.Reaction.STAGGER
            &&recoil<-.15f){
            staggerVisual=true;capture(Minecraft.getInstance(),"13-heavy-stagger");
        }
    }
    private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var uuid=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(uuid);require(p!=null,"Player missing");a.accept(p);},server::execute);
    }
    private static void capture(Minecraft c,String name){
        try{
            var dir=c.gameDirectory.toPath().resolve("motion-probe");Files.createDirectories(dir);
            try(var img=Screenshot.takeScreenshot(c.getMainRenderTarget())){img.writeToFile(dir.resolve(name+".png"));}
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
}
