package dev.anjo7778.sao.client;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.compat.MocapLibrary;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.world.DeveloperSwordTest;
import dev.anjo7778.sao.world.ExpeditionGround;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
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
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/** Opt-in actual Minecraft capture. Playback observations are evidence, never
 * automatic visual, weapon, combat or performance acceptance.
 */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class MocapClientProbe {
    private static final boolean ENABLED=Boolean.getBoolean("sao.mocapProbe");
    private MocapClientProbe(){}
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
        private static int phase,ticks,index,frame,lastCapturedTick=-1,observedTicks;
        private static long lastFrame,frameNanos,maxFrameNanos,frameCount;
        private static long capturedBytes;
        private static long clipBytes;
        private static boolean previousCaptured;
        private static final List<Double> uncapturedFrameMs=new ArrayList<>();
        private static final List<Map<String,Object>> frameRecords=new ArrayList<>();
        private static final List<Map<String,Object>> footSamples=new ArrayList<>();
        private static CompletableFuture<Void> pending;
        private static List<String> ids=List.of();
        private static final List<Map<String,Object>> results=new ArrayList<>();
        private static final Set<String> poses=new HashSet<>();
        private static Vec3 origin,fixture;
        private Run(){}

        public static void tick(ClientTickEvent.Post event){
            if(!ENABLED||phase==5)return;
            var c=Minecraft.getInstance();
            if(phase==0&&c.screen instanceof TitleScreen title){
                require(!Files.exists(c.gameDirectory.toPath().resolve("saves/sao-mocap-test")),"Fresh disposable world required");
                ids=MocapLibrary.ids();require(!ids.isEmpty()&&ids.size()<=16,"Select 1–16 candidates for an evidence run");
                c.options.renderDistance().set(4);c.options.simulationDistance().set(4);c.options.hideGui=true;
                var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
                c.createWorldOpenFlows().createFreshLevel("sao-mocap-test",
                    new LevelSettings("SAO mocap candidate review",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
                phase=1;return;
            }
            if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
            if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null)return;
            ticks++;
            if(phase==1){
                var profile=ProfileNetwork.clientSnapshot();
                if(ticks<80||profile==null||!profile.available())return;
                c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                action(c,Run::setup);phase=2;ticks=0;return;
            }
            if(phase==2){
                if(ticks<30||!c.player.onGround())return;
                poses.clear();uncapturedFrameMs.clear();frameRecords.clear();footSamples.clear();previousCaptured=false;
                frame=0;clipBytes=0;lastCapturedTick=-1;observedTicks=0;frameNanos=0;maxFrameNanos=0;frameCount=0;lastFrame=0;
                action(c,p->{
                    require(p.teleportTo(p.serverLevel(),fixture.x,fixture.y,fixture.z,Set.of(),0,0),"Reset candidate fixture");
                    p.setDeltaMovement(Vec3.ZERO);p.setSprinting(false);
                    p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
                    require(DeveloperSwordTest.enable(p),"Existing Creative test authorization");
                    String message=MocapLibrary.play(p,ids.get(index));require(message.startsWith("Playing"),message);
                    if(!MocapLibrary.spec(ids.get(index)).category().equals("combat"))p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                });
                // The server resets the fixture before dispatching playback. The
                // old client position still includes the previous clip's travel
                // until its teleport packet arrives, so measure from the fixture.
                origin=fixture;phase=3;ticks=0;return;
            }
            if(phase==3){
                String id=ids.get(index);var patch=EpicFightCapabilities.getLocalPlayerPatch(c.player);
                var animation=MocapLibrary.accessor(id);
                if(patch!=null&&animation!=null&&patch.getAnimator().getPlayer(animation).isPresent()){
                    observedTicks++;poses.add(patch.getAnimator().getPose(.5f).toString());
                    var pose=patch.getAnimator().getPose(1);var rig=patch.getArmature();
                    var left=ankle(rig,pose,"Leg_L");
                    var right=ankle(rig,pose,"Leg_R");
                    var clock=patch.getAnimator().getPlayer(animation).get().getElapsedTime();
                    footSamples.add(Map.of("seconds",clock,"left",worldFoot(c,patch.getYRot(),left.x,left.y,left.z),
                        "right",worldFoot(c,patch.getYRot(),right.x,right.y,right.z)));
                }
                if(ticks<Math.ceil(MocapLibrary.spec(id).duration()*20)+16)return;
                var result=new LinkedHashMap<String,Object>();
                result.put("id",id);result.put("result",observedTicks>=3&&poses.size()>=3&&frame>=3?"playback_observed":"failed");
                result.put("observed_animation_ticks",observedTicks);result.put("distinct_pose_samples",poses.size());result.put("captured_frames",frame);
                result.put("actual_displacement",List.of(c.player.getX()-origin.x,c.player.getY()-origin.y,c.player.getZ()-origin.z));
                var spec=MocapLibrary.spec(id);
                double error=Math.hypot(c.player.getX()-origin.x-spec.endX(),c.player.getZ()-origin.z+spec.endZ());
                result.put("expected_displacement",List.of(spec.endX(),0,-spec.endZ()));
                result.put("root_endpoint_error_blocks",error);result.put("root_endpoint_within_tolerance",error<.08);
                result.put("render_frames",frameCount);result.put("mean_frame_ms",frameCount==0?0:frameNanos/1e6/frameCount);
                result.put("worst_frame_ms",maxFrameNanos/1e6);result.put("visual_review","pending");
                var sorted=uncapturedFrameMs.stream().sorted().toList();
                result.put("uncaptured_frame_samples",sorted.size());
                result.put("uncaptured_median_frame_ms",sorted.isEmpty()?0:sorted.get(sorted.size()/2));
                result.put("uncaptured_p95_frame_ms",sorted.isEmpty()?0:sorted.get(Math.min(sorted.size()-1,(int)(sorted.size()*.95))));
                result.put("frames",List.copyOf(frameRecords));
                result.put("foot_samples",List.copyOf(footSamples));
                result.put("combat_tested",false);result.put("npc_tested",false);results.add(result);
                LogUtils.getLogger().info("SAO_MOCAP_OBSERVED id={} result={} root_error={} poses={} frames={}",id,result.get("result"),error,poses.size(),frame);
                save(c,false);phase=4;ticks=0;return;
            }
            if(phase==4&&ticks>=24){
                if(++index<ids.size()){phase=2;ticks=0;return;}
                save(c,true);LogUtils.getLogger().info("SAO_MOCAP_CAPTURE_COMPLETE count={}",results.size());phase=5;c.stop();
            }
        }
        public static void rendered(RenderFrameEvent.Post event){
            if(!ENABLED||phase!=3)return;
            var c=Minecraft.getInstance();if(c.player==null||c.screen!=null||c.getOverlay()!=null)return;
            long now=System.nanoTime();
            if(lastFrame!=0){long delta=now-lastFrame;frameNanos+=delta;maxFrameNanos=Math.max(maxFrameNanos,delta);frameCount++;
                if(!previousCaptured)uncapturedFrameMs.add(delta/1e6);}
            lastFrame=now;
            previousCaptured=false;
            var patch=EpicFightCapabilities.getLocalPlayerPatch(c.player);var animation=MocapLibrary.accessor(ids.get(index));
            int interval=Math.max(2,(int)Math.ceil(MocapLibrary.spec(ids.get(index)).duration()*20/36));
            if(ticks==lastCapturedTick||ticks%interval!=0||frame>=48||patch==null)return;
            if(capturedBytes>=192L*1024*1024||clipBytes>=(192L*1024*1024/ids.size())-512*1024)return;
            lastCapturedTick=ticks;
            try{
                var folder=c.gameDirectory.toPath().resolve("mocap-probe/frames").resolve(ids.get(index).replace('/','_'));
                Files.createDirectories(folder);var file=folder.resolve(String.format(java.util.Locale.ROOT,"%04d.png",frame));
                try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget());
                    var reduced=new com.mojang.blaze3d.platform.NativeImage(960,540,false)){
                    image.resizeSubRectTo(0,0,image.getWidth(),image.getHeight(),reduced);reduced.writeToFile(file);
                }
                long size=Files.size(file);capturedBytes+=size;clipBytes+=size;frame++;
                previousCaptured=true;
                frameRecords.add(Map.of("file",file.getFileName().toString(),"tick",ticks,
                    "seconds",ticks/20.0,"candidate_active",patch.getAnimator().getPlayer(animation).isPresent()));
            }catch(Exception ex){throw new IllegalStateException("Minecraft framebuffer capture failed",ex);}
        }
        private static void setup(ServerPlayer p){
            var level=p.serverLevel();level.setDayTime(6000);int x=CityPlan.half(1)+58,z=0;
            for(int cx=(x-16)>>4;cx<=(x+16)>>4;cx++)for(int cz=-1;cz<=2;cz++)level.getChunk(cx,cz);
            var start=ExpeditionGround.walkable(level,1,x,z);require(start!=null,"Mocap fixture ground");int y=start.getY();
            for(int dx=-16;dx<=16;dx++)for(int dz=-8;dz<=36;dz++){
                var at=new BlockPos(x+dx,y,z+dz);level.setBlock(at.below(),(dx%3==0&&dz%3==0?Blocks.SEA_LANTERN:Blocks.SMOOTH_STONE).defaultBlockState(),2);
                for(int dy=0;dy<4;dy++)level.setBlock(at.above(dy),Blocks.AIR.defaultBlockState(),2);
            }
            fixture=new Vec3(x+.5,y,z+.5);p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(SaoItems.STEEL_SWORD.get()));
            p.getFoodData().setFoodLevel(20);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,20000,0,false,false));
            require(p.teleportTo(level,fixture.x,fixture.y,fixture.z,Set.of(),0,0),"Place mocap observer");
            require(DeveloperSwordTest.enable(p),"Enable Creative test");
        }
        private static void action(Minecraft c,java.util.function.Consumer<ServerPlayer> action){
            var server=c.getSingleplayerServer();var uuid=c.player.getUUID();
            pending=CompletableFuture.runAsync(()->{var p=server.getPlayerList().getPlayer(uuid);require(p!=null,"Missing server player");action.accept(p);},server::execute);
        }
        private static org.joml.Vector3f ankle(yesman.epicfight.api.model.Armature rig,yesman.epicfight.api.animation.Pose pose,String name){
            var joint=rig.searchJointByName(name);var m=rig.getBoundTransformFor(pose,joint);
            float length=Math.abs(joint.getLocalTransform().toTranslationVector().y);
            return new org.joml.Vector3f(m.m30,m.m31,m.m32).add(m.m10*length,m.m11*length,m.m12*length);
        }
        private static List<Double> worldFoot(Minecraft c,float yaw,float x,float y,float z){
            double angle=Math.toRadians(yaw);
            return List.of(c.player.getX()+x*Math.cos(angle)+z*Math.sin(angle),c.player.getY()+y,
                c.player.getZ()+x*Math.sin(angle)-z*Math.cos(angle));
        }
        private static void save(Minecraft c,boolean complete){
            try{
                var folder=c.gameDirectory.toPath().resolve("mocap-probe");Files.createDirectories(folder);
                var result=Map.of("schema",1,"complete",complete,"evidence_kind","actual Minecraft framebuffer and animator",
                    "in_game_validated",false,"animations",results);
                Files.writeString(folder.resolve("runtime-evidence.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));
            }catch(Exception ex){throw new IllegalStateException(ex);}
        }
        private static void require(boolean ok,String reason){if(!ok)throw new IllegalStateException(reason);}
    }
}
