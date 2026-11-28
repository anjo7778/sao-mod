package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.HumanoidMotion;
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
    private static boolean airborne,landed;
    private MotionClientProbe(){}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||phase==10)return;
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
        if(c.player==null||c.level==null||c.getSingleplayerServer()==null||c.screen!=null)return;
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
                origin=c.player.position();capture(c,"01-idle-sword");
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
                capture(c,"06-first-person");
                LOG.info("SAO_MOTION_PROBE_PASS");phase=10;
            }
            default->{}
        }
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
        if(!ENABLED||phase<2||phase>=10||event.getEntity()!=Minecraft.getInstance().player)return;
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
        if(pose&&seen.add(mode))LOG.info("SAO_MOTION_RENDERED mode={} torso={} legs={}/{}",mode,m.body.xRot,m.rightLeg.xRot,m.leftLeg.xRot);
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
