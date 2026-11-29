package dev.anjo7778.sao.client;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.compat.EpicFightSaoAnimations;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.world.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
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
import net.neoforged.neoforge.client.event.*;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/** Animation/collider regression through production server intent and owned test
 * dummies. Does not certify keyboard, camera UI or ordinary progression. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class CombatAnimationProbe {
    private static final boolean ENABLED=Boolean.getBoolean("sao.combatAnimationProbe");
    private CombatAnimationProbe(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED)return;
        requireDependency();Run.tick(event);
    }
    @SubscribeEvent public static void rendered(RenderFrameEvent.Post event){
        if(!ENABLED)return;
        requireDependency();Run.rendered(event);
    }
    private static void requireDependency(){
        if(!net.neoforged.fml.ModList.get().isLoaded("epicfight"))
            throw new IllegalStateException("This opt-in animation probe requires -PepicFightIntegration=true");
    }
    // Keep optional API types out of the automatically scanned subscriber.
    private static final class Run {
        private static int stage,ticks,index,lastFrame=-1;
        private static CompletableFuture<?> pending;
        private static Vec3 origin;
        private static float staminaCost;
        private static int initialWear;
        private static final Set<Integer> strikes=new HashSet<>();
        private static final Set<String> poses=new HashSet<>();
        private static final List<Map<String,Object>> results=new ArrayList<>();
        private Run(){}
        public static void tick(ClientTickEvent.Post event){
            if(!ENABLED||stage==5)return;
            var c=Minecraft.getInstance();
            if(stage==0&&c.screen instanceof TitleScreen title){
                require(!Files.exists(c.gameDirectory.toPath().resolve("saves/sao-combat-animation-test")),"Fresh disposable world required");
                c.options.renderDistance().set(4);c.options.simulationDistance().set(4);c.options.hideGui=true;
                c.options.pauseOnLostFocus=false;c.options.framerateLimit().set(60);
                var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
                c.createWorldOpenFlows().createFreshLevel("sao-combat-animation-test",new LevelSettings("Combat animation regression",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L,true,false),a->a.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
                stage=1;return;
            }
            if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
            if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null)return;
            require(++ticks<1200,"Combat animation stage timeout "+stage);
            if(stage==1){
                var profile=ProfileNetwork.clientSnapshot();if(ticks<80||profile==null||!profile.available())return;
                c.options.setCameraType(CameraType.THIRD_PERSON_BACK);action(c,Run::setup);next(2);return;
            }
            var skill=Skill.values()[index];
            if(stage==2&&ticks>=24&&c.player.onGround()){
                strikes.clear();poses.clear();lastFrame=-1;
                action(c,p->{
                    var patch=EpicFightCapabilities.getServerPlayerPatch(p);require(patch!=null,"Actual Epic Fight player");
                    require(DeveloperSwordTest.enable(p),"Authorized disposable Creative test mode");
                    var session=DeveloperSwordTest.session(p);session.cooldown=true;session.stamina=true;
                    patch.setStamina(patch.getMaxStamina());patch.setStaminaRegenAwaitTicks(0);
                    var target=DeveloperSwordTest.dummy(p,skill==Skill.SONIC_LEAP?3.05:1.25);require(target!=null,"Actual owned test dummy");
                    initialWear=p.getMainHandItem().getDamageValue();float before=patch.getStamina();
                    EpicFightSkillBridge.intent(p,6,skill.ordinal());staminaCost=before-patch.getStamina();
                    require(staminaCost>0,"Production intent charged actual stamina for "+skill);
                });next(3);return;
            }
            if(stage==3){
                var patch=EpicFightCapabilities.getLocalPlayerPatch(c.player);
                if(patch!=null){
                    poses.add(patch.getAnimator().getPose(.5f).toString());
                    for(int n=0;n<skill.move.hits;n++)if(patch.getAnimator().getPlayer(EpicFightSaoAnimations.get(skill,n)).isPresent())strikes.add(n);
                }
                int clipTicks=0;
                for(int n=0;n<skill.move.hits;n++)clipTicks+=(int)Math.ceil(EpicFightSaoAnimations.get(skill,n).get().getTotalTime()*20)+12;
                if(ticks<Math.max(EpicSkillPlan.get(skill).deadlineTicks(),clipTicks)+45)return;
                action(c,p->{
                    var session=DeveloperSwordTest.session(p);var target=DeveloperSwordTest.target(p);
                    require(session!=null&&target!=null,"Actual combat fixture retained");
                    var r=new LinkedHashMap<String,Object>();r.put("skill",skill.name());r.put("expected_hits",skill.move.hits);r.put("confirmed_hits",session.hits());
                    r.put("real_damage",1000-target.getHealth());r.put("observed_strikes",strikes.size());r.put("distinct_poses",poses.size());
                    r.put("stamina_cost",staminaCost);r.put("weapon_wear",p.getMainHandItem().getDamageValue()-initialWear);
                    r.put("displacement",List.of(p.getX()-origin.x,p.getY()-origin.y,p.getZ()-origin.z));
                    boolean passed=session.lastSkill()==skill&&session.hits()==skill.move.hits&&target.getHealth()<1000&&strikes.size()==skill.move.hits&&poses.size()>4;
                    r.put("passed",passed);results.add(r);save(c,false);LogUtils.getLogger().info("SAO_COMBAT_ANIMATION_OBSERVED {}",r);
                    require(passed,"Actual collider/hit/pose regression failed: "+r);
                    require(p.teleportTo(p.serverLevel(),origin.x,origin.y,origin.z,Set.of(),0,0),"Reset actual fixture position");
                    p.setDeltaMovement(Vec3.ZERO);
                });next(4);return;
            }
            if(stage==4&&ticks>=20){
                if(++index<Skill.values().length){next(2);return;}
                save(c,true);LogUtils.getLogger().info("SAO_COMBAT_ANIMATION_COMPLETE count={}",results.size());stage=5;c.stop();
            }
        }
        public static void rendered(RenderFrameEvent.Post event){
            if(!ENABLED||stage!=3||ticks==lastFrame||ticks%3!=0||ticks>100)return;
            var c=Minecraft.getInstance();if(c.player==null||c.screen!=null||c.getOverlay()!=null)return;lastFrame=ticks;
            try{
                var folder=c.gameDirectory.toPath().resolve("combat-animation-probe/frames/"+Skill.values()[index].name().toLowerCase(Locale.ROOT));Files.createDirectories(folder);
                try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget());var reduced=new com.mojang.blaze3d.platform.NativeImage(960,540,false)){
                    image.resizeSubRectTo(0,0,image.getWidth(),image.getHeight(),reduced);reduced.writeToFile(folder.resolve(String.format(Locale.ROOT,"%04d.png",ticks)));
                }
            }catch(Exception ex){throw new IllegalStateException("Actual combat framebuffer capture",ex);}
        }
        private static void setup(ServerPlayer p){
            var level=p.serverLevel();level.setDayTime(6000);int x=CityPlan.half(1)+58;
            for(int cx=(x-16)>>4;cx<=(x+16)>>4;cx++)for(int cz=-1;cz<=2;cz++)level.getChunk(cx,cz);
            var at=ExpeditionGround.walkable(level,1,x,0);require(at!=null,"Actual fixture terrain");int y=at.getY();
            for(int dx=-12;dx<=12;dx++)for(int dz=-8;dz<=16;dz++){
                var block=new BlockPos(x+dx,y,dz);level.setBlock(block.below(),(dx%3==0&&dz%3==0?Blocks.SEA_LANTERN:Blocks.SMOOTH_STONE).defaultBlockState(),2);
                for(int dy=0;dy<4;dy++)level.setBlock(block.above(dy),Blocks.AIR.defaultBlockState(),2);
            }
            origin=new Vec3(x+.5,y,.5);p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
            p.getAbilities().flying=false;p.onUpdateAbilities();require(p.teleportTo(level,origin.x,origin.y,origin.z,Set.of(),0,0),"Place actual player");
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,20000,0,false,false));
        }
        private static void save(Minecraft c,boolean complete){
            try{var folder=c.gameDirectory.toPath().resolve("combat-animation-probe");Files.createDirectories(folder);
                Files.writeString(folder.resolve("runtime.json"),new GsonBuilder().setPrettyPrinting().create().toJson(Map.of("schema",1,"complete",complete,"scope","Actual animation, collider, damage and stamina in authorized Creative test mode. Weapon wear is observed (normally zero in Creative), not a Survival durability certification. Keyboard/camera/UI and ordinary progression are not certified.","skills",results)));
            }catch(Exception ex){throw new IllegalStateException(ex);}
        }
        private static void next(int value){stage=value;ticks=0;}
        private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> task){
            var server=c.getSingleplayerServer();var id=c.player.getUUID();pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(id);require(p!=null,"Actual server player");task.accept(p);},server::execute);
        }
        private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    }
}
