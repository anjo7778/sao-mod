package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import dev.anjo7778.sao.simulation.CityPlan;
import dev.anjo7778.sao.simulation.FloorLayout;
import dev.anjo7778.sao.simulation.NpcDailyPlan;
import dev.anjo7778.sao.simulation.NpcMenuReview;
import dev.anjo7778.sao.simulation.NpcRoster;
import dev.anjo7778.sao.world.AdventureSimulationData;
import dev.anjo7778.sao.world.CityRules;
import dev.anjo7778.sao.world.FloorTravel;
import dev.anjo7778.sao.world.NpcPopulationData;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Disposable gallery fixture. The real NPC tick and world renderer produce every captured card.
 * No synchronized entity fields, renderer state, AI flags, progression or rewards are injected.
 * Excluded from release artifacts with the other UI-gallery helpers. */
final class UiGalleryWorld {
    private static final Logger LOG=LogUtils.getLogger();
    private static final Set<UUID> USED=new HashSet<>(); // server thread only
    private static volatile Fixture fixture;
    private static int viewportW,viewportH;
    private static long nextRequest;
    private static AincradWorldMenu.ProjectedBounds beforeViewport;
    private record Fixture(UUID owner,UUID actor,int entityId,long floor,NpcDailyPlan.Plan plan){}
    private record View(double x,double z,float actorYaw,float playerYaw,float pitch){}
    private UiGalleryWorld(){}

    /** Run on the integrated-server thread. Each viewport may prepare its own short-lived review. */
    static void prepare(ServerPlayer player){
        var level=player.serverLevel();var server=level.getServer();
        require(CityRules.hasRegionalSettlements(level),"NPC gallery requires the generated regional Aincrad world");
        require(player.isAlive()&&!player.isSpectator()&&!player.isCreative(),"NPC gallery uses a live survival observer");
        long floor=FloorTravel.currentFloor(level,player.getBlockX(),player.getBlockZ());
        require(FloorLayout.supported(floor),"Supported gallery capital");
        level.setDayTime(6000);
        var population=NpcPopulationData.get(server);population.discover(floor,server.overworld().getSeed());
        var simulation=AdventureSimulationData.get(server);
        var center=FloorLayout.center(floor);
        var candidates=population.roster(floor).stream().filter(state->{
            var profile=state.profile();
            var trip=simulation.trip(state);
            return profile.occupation()==NpcRoster.Occupation.ADVENTURER&&!USED.contains(profile.id())
                &&population.party(profile.id())==null&&!simulation.journey(state).active()
                &&(trip==null||!trip.active())&&level.getEntity(profile.id())==null
                &&AdventureSimulationData.plan(level,state).activity()==NpcDailyPlan.Activity.TRAIN;
        }).sorted(Comparator.comparingInt(state->{
            var point=AdventureSimulationData.plan(level,state).destination();
            return Math.abs(point.x())+Math.abs(point.z());
        })).toList();

        for(var state:candidates){
            var plan=AdventureSimulationData.plan(level,state);
            double x=center.x()+plan.destination().x()+.5,z=center.z()+plan.destination().z()+.5;
            int y=CityPlan.GROUND+1;
            if(!CityRules.isSafeZone(level,(int)Math.floor(x),(int)Math.floor(z)))continue;
            var at=BlockPos.containing(x,y,z);
            if(!walkable(level,at))continue;
            var npc=SaoEntities.CITY_NPC.get().create(level);
            require(npc!=null,"Production NPC entity type creates an actor");
            npc.bind(state);npc.moveTo(x,y,z,180,0);
            if(!level.noCollision(npc))continue;
            View view=findView(level,player,x,y,z);
            if(view==null)continue;
            npc.moveTo(x,y,z,view.actorYaw(),0);npc.yBodyRot=view.actorYaw();npc.yHeadRot=view.actorYaw();
            npc.getNavigation().stop();npc.setDeltaMovement(Vec3.ZERO);
            require(npc.matchesPlan(plan)&&npc.atScheduledDestination(),"Actual bound NPC is at its production scheduled destination");
            require(level.addFreshEntity(npc),"Real roster NPC enters the server level");
            require(player.teleportTo(level,view.x(),y,view.z(),Set.of(),view.playerYaw(),view.pitch()),"Observer faces the actual review from four blocks away");
            player.setDeltaMovement(Vec3.ZERO);player.fallDistance=0;
            require(player.hasLineOfSight(npc),"Observer has real line of sight to the NPC");
            // Exercise the public presentation request with the actor's current authoritative needs.
            // CityNpc.tickMenu still enforces safe zone, actual destination, stopped navigation,
            // combat/conversation exclusion, summon time and the ordinary review lifetime.
            npc.reviewMenu(review(state));
            USED.add(npc.getUUID());viewportW=viewportH=0;beforeViewport=null;nextRequest=0;
            fixture=new Fixture(player.getUUID(),npc.getUUID(),npc.getId(),floor,plan);
            LOG.info("SAO_UI_WORLD_PREPARED actor={} activity={} destination={} observerDistance={}",
                npc.getUUID(),npc.activity(),plan.destination(),npc.distanceTo(player));
            return;
        }
        throw new IllegalStateException("No unrepresented real adventurer has a safe TRAIN destination and a clear four-block observation lane");
    }

    private static NpcMenuReview review(NpcRoster.State state){
        var needs=state.needs();
        return new NpcMenuReview(NpcMenuReview.Kind.PREPARE,
            "Supplies "+needs.supplies()+"/100|Condition "+needs.equipment()+"/100");
    }
    private static boolean walkable(ServerLevel level,BlockPos at){
        return level.getFluidState(at).isEmpty()&&level.getFluidState(at.above()).isEmpty()
            &&level.getBlockState(at).getCollisionShape(level,at).isEmpty()
            &&level.getBlockState(at.above()).getCollisionShape(level,at.above()).isEmpty()
            &&!level.getBlockState(at.below()).getCollisionShape(level,at.below()).isEmpty();
    }
    private static View findView(ServerLevel level,ServerPlayer player,double x,int y,double z){
        for(float yaw:new float[]{180,0,90,-90}){
            double radians=Math.toRadians(yaw),forwardX=-Math.sin(radians),forwardZ=Math.cos(radians);
            double sideX=-Math.cos(radians),sideZ=-Math.sin(radians);
            double observerX=x+forwardX*4.05+sideX*.42,observerZ=z+forwardZ*4.05+sideZ*.42;
            var at=BlockPos.containing(observerX,y,observerZ);
            if(!CityRules.isSafeZone(level,at.getX(),at.getZ())||!walkable(level,at))continue;
            var body=new AABB(observerX-.31,y,observerZ-.31,observerX+.31,y+1.81,observerZ+.31);
            if(!level.noCollision(player,body))continue;
            var eye=new Vec3(observerX,y+player.getEyeHeight(),observerZ);
            var anchor=new Vec3(x+forwardX*.85+sideX*.42,y+AincradWorldMenu.ANCHOR_HEIGHT,z+forwardZ*.85+sideZ*.42);
            if(level.clip(new ClipContext(eye,anchor,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()!=HitResult.Type.MISS)continue;
            float playerYaw=(float)Math.toDegrees(Math.atan2(-(anchor.x-eye.x),anchor.z-eye.z));
            float pitch=(float)Math.toDegrees(Math.atan2(eye.y-anchor.y,Math.hypot(anchor.x-eye.x,anchor.z-eye.z)));
            return new View(observerX,observerZ,yaw,playerYaw,pitch);
        }
        return null;
    }

    /** Called from the client tick; readiness requires an actual completed world-render pass. */
    static boolean ready(Minecraft client){
        var selected=fixture;
        if(selected==null||client.player==null||client.level==null||client.screen!=null
            ||!client.player.getUUID().equals(selected.owner()))return false;
        require(client.options.getCameraType()==CameraType.FIRST_PERSON,"World-menu gallery needs the prepared first-person observer camera");
        require(MenuPreferences.npcMenus&&!client.options.hideGui,"NPC-menu presentation must be enabled for the gallery");
        var entity=client.level.getEntity(selected.entityId());
        if(!(entity instanceof CityNpc npc)||!npc.getUUID().equals(selected.actor())||!npc.isAlive())return false;
        int age=npc.menuAge();
        if(age<0){
            // Chunk delivery may outlast the first review. Retry the same public request;
            // its normal server cooldown still applies and no menu clock is overwritten.
            long now=client.level.getGameTime();
            if(now>=nextRequest){
                nextRequest=now+20;
                var server=client.getSingleplayerServer();
                if(server!=null)server.execute(()->requestAgain(server.getPlayerList().getPlayer(selected.owner()),selected));
            }
            return false;
        }
        if(age<NpcMenuReview.SUMMON+6||age>NpcMenuReview.DURATION-NpcMenuReview.CLOSE-6)return false;
        var bounds=AincradWorldMenu.bounds(selected.actor());
        if(bounds==null)return false;
        int w=client.getWindow().getGuiScaledWidth(),h=client.getWindow().getGuiScaledHeight();
        if(w!=viewportW||h!=viewportH){viewportW=w;viewportH=h;beforeViewport=bounds;return false;}
        // A stale record from before resize cannot certify the new viewport.
        return bounds!=beforeViewport&&finite(bounds)&&bounds.right()>bounds.left()&&bounds.bottom()>bounds.top();
    }
    private static void requestAgain(ServerPlayer player,Fixture selected){
        if(player==null||fixture!=selected)return;
        var level=player.serverLevel();var entity=level.getEntity(selected.actor());
        if(!(entity instanceof CityNpc npc)||!npc.isAlive()||npc.menuOpen()||!npc.atScheduledDestination())return;
        var state=NpcPopulationData.get(level.getServer()).state(selected.floor(),selected.actor());
        if(state==null||!npc.matchesPlan(AdventureSimulationData.plan(level,state)))return;
        npc.getNavigation().stop();npc.reviewMenu(review(state));
    }

    static void verify(Minecraft client){
        var selected=fixture;
        require(selected!=null&&client.level!=null&&client.player!=null,"Prepared world gallery still has a live world");
        var entity=client.level.getEntity(selected.entityId());
        require(entity instanceof CityNpc&&entity.getUUID().equals(selected.actor()),"Captured actor is the synchronized roster projection");
        var npc=(CityNpc)entity;int age=npc.menuAge();
        require(age>=NpcMenuReview.SUMMON+6&&age<=NpcMenuReview.DURATION-NpcMenuReview.CLOSE-3,"Actual server-synchronized menu is fully revealed");
        require(NpcMenuReview.kind(npc.menuSession())==NpcMenuReview.Kind.PREPARE&&!npc.menuDetail().isBlank(),"Real review kind and details arrived through entity synchronization");
        var bounds=AincradWorldMenu.bounds(selected.actor());
        require(bounds!=null&&bounds!=beforeViewport&&finite(bounds),"Current render produced finite projection bounds");
        int w=client.getWindow().getGuiScaledWidth(),h=client.getWindow().getGuiScaledHeight();
        require(w==viewportW&&h==viewportH,"Projection was observed at the current viewport");
        require(bounds.left()>=4&&bounds.top()>=4&&bounds.right()<=w-4&&bounds.bottom()<=h-4,"Whole NPC review fits inside the real viewport");
        float bw=bounds.right()-bounds.left(),bh=bounds.bottom()-bounds.top();
        float glyphHeight=bh/AincradMenu.NPC_H*client.font.lineHeight;
        require(glyphHeight>=6.3f,"Actual projected native glyphs remain readable at conversation distance: "+glyphHeight);
        require(bw<=w*.75f&&bh<=h*.60f,"Projection remains bounded rather than covering the screen");
        require(bw/bh>1.4f&&bw/bh<2.1f,"World card retains its intended aspect ratio");
        require(npc.distanceToSqr(client.player)>=3.5*3.5&&npc.distanceToSqr(client.player)<=5*5,"Observer remains near the prepared four-block conversation distance");
        require(AincradHud.active(),"World review uses the actual survival HUD for overlay checks");
        require(!bounds.overlaps(AincradHud.vitalsBounds(w)),"World review stays clear of live health and vitals");
        require(!bounds.overlaps(AincradHud.targetBounds(w)),"World review stays clear of the real target card");
        require(!bounds.overlaps(AincradHud.hotbarBounds(w,h)),"World review stays clear of the live hotbar");
        require(!bounds.overlaps(AdventureGuide.bounds(w,h)),"Optional guide yields to the actual rendered world review");
        int visible=0;
        for(var candidate:client.level.entitiesForRendering())if(candidate instanceof CityNpc other){
            var otherBounds=AincradWorldMenu.bounds(other.getUUID());
            if(otherBounds!=null){
                visible++;
                if(other!=npc)require(!bounds.overlaps(otherBounds),"Nearby projected reviews do not cover the captured card");
            }
        }
        require(visible>=1&&visible<=4,"Production world renderer retains its four-card budget");
        LOG.info("SAO_UI_WORLD_MENU_OK viewport={}x{} actor={} age={} bounds={},{},{},{} size={}x{} glyphHeight={} visible={}",
            w,h,npc.getUUID(),age,bounds.left(),bounds.top(),bounds.right(),bounds.bottom(),bw,bh,glyphHeight,visible);
    }
    private static boolean finite(AincradWorldMenu.ProjectedBounds bounds){
        return Float.isFinite(bounds.left())&&Float.isFinite(bounds.top())&&Float.isFinite(bounds.right())&&Float.isFinite(bounds.bottom());
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
