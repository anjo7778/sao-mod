package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.world.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Controlled initial party/rally fixture only. Every later phase must be
 * reached through the ordinary server coordinator and actual NPC navigation.
 * Only the observer camera is repositioned after the initial actor placement. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class PartyReconProbe {
    private static final Logger LOG=LogUtils.getLogger();
    private static final boolean ENABLED=Boolean.getBoolean("sao.partyReconProbe");
    private static int stage,ticks,captureAge;
    private static CompletableFuture<Void> pending;
    private static NpcPartyBook.Party group;
    private static ScoutingTrip.Gate gate;
    private static final EnumSet<PartyRecon.Phase> seen=EnumSet.noneOf(PartyRecon.Phase.class);
    private static final Map<UUID,AdventurerMarket.Wallet> wallets=new HashMap<>();
    private static final Map<UUID,Vec3> originalPositions=new HashMap<>();
    private static long began;
    private static String capturePending;
    private static Vec3 expectedCamera;
    private static boolean finished;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||stage==3)return;
        var c=Minecraft.getInstance();
        if(stage==0&&c.screen instanceof TitleScreen title){
            require(!Files.exists(c.gameDirectory.toPath().resolve("saves/sao-party-recon-test")),"Fresh disposable save");
            c.options.renderDistance().set(6);c.options.simulationDistance().set(5);
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
            var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
            c.createWorldOpenFlows().createFreshLevel("sao-party-recon-test",
                new LevelSettings("SAO group reconnaissance",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            stage=1;return;
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.screen!=null||c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        ticks++;
        if(stage==1&&ticks>=80){
            c.options.setCameraType(CameraType.FIRST_PERSON);c.options.hideGui=true;
            action(c,PartyReconProbe::setup);stage=2;ticks=0;return;
        }
        if(stage!=2)return;
        if(capturePending!=null){
            captureAge++;
            require(captureAge<400,"Camera did not receive real group projection "+capturePending);
            return;
        }
        if(finished){LOG.info("SAO_PARTY_LIVE_PROBE_PASS");stage=3;return;}
        if(ticks%10==0)action(c,PartyReconProbe::observe);
    }
    @SubscribeEvent public static void rendered(RenderFrameEvent.Post event){
        if(!ENABLED||stage!=2||capturePending==null||captureAge<12||pending!=null||group==null)return;
        var c=Minecraft.getInstance();
        if(c.player==null||c.level==null||c.screen!=null||expectedCamera==null
            ||c.player.position().distanceTo(expectedCamera)>1)return;
        int found=0;
        for(var entity:c.level.entitiesForRendering())if(entity instanceof CityNpc&&group.members().contains(entity.getUUID())
            &&entity.distanceTo(c.player)<35)found++;
        if(found!=group.members().size())return;
        try{
            var dir=c.gameDirectory.toPath().resolve("party-recon-evidence");Files.createDirectories(dir);
            try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){image.writeToFile(dir.resolve(capturePending+".png"));}
        }catch(Exception e){throw new IllegalStateException("Actual group capture",e);}
        capturePending=null;captureAge=0;
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();var server=level.getServer();
        require(CityRules.hasRegionalSettlements(level),"Generated Aincrad capital required");
        level.setDayTime(4000);
        var pop=NpcPopulationData.get(server);pop.discover(1,server.overworld().getSeed());
        var sim=AdventureSimulationData.get(server);
        var eligible=pop.roster(1).stream().filter(s->s.profile().occupation()==NpcRoster.Occupation.ADVENTURER
            &&s.profile().personality().sociability()>=60
            &&s.profile().personality().sociability()+s.profile().personality().loyalty()/3>=65
            &&pop.party(s.profile().id())==null&&level.getEntity(s.profile().id())==null
            &&!sim.journey(s).active()&&(sim.trip(s)==null||!sim.trip(s).active())).toList();
        NpcRoster.State first=null,second=null;
        outer:for(var a:eligible)for(var b:eligible)if(!a.profile().id().equals(b.profile().id())
            &&Math.abs(a.profile().personality().ambition()-b.profile().personality().ambition())<=30){
            first=a;second=b;break outer;
        }
        require(first!=null&&second!=null,"Willing compatible real roster members");
        UUID x=first.profile().id(),y=second.profile().id();
        var needs=new AdventurerMind.Needs(100,100,100,0,0);
        pop.updateNeeds(1,x,needs);pop.updateNeeds(1,y,needs);
        // Prior relationship fixture: exercise genuine reciprocal acceptance
        // and membership, rather than writing synthetic party IDs into NBT.
        long day=Math.max(0,level.getGameTime()/24000);
        for(int i=1;i<=8&&pop.party(x)==null;i++)pop.converse(1,x,y,day+i);
        group=pop.party(x);
        require(group!=null&&group.equals(pop.party(y))&&group.members().size()==2,"Real reciprocal membership");
        gate=selectGate(level);
        require(gate!=null,"No safe natural gate route for both members");
        long epoch=Math.max(1,server.overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        for(int i=0;i<group.members().size();i++){
            UUID id=group.members().get(i);var state=pop.state(1,id);
            var point=lane(gate,-27,i);var at=ExpeditionGround.walkable(level,1,point.x(),point.z());
            require(at!=null,"Real starting lane");
            sim.update(state.profile().birthFloor(),id,epoch,AdventureProgress.Mode.IDLE,false);
            var npc=SaoEntities.CITY_NPC.get().create(level);require(npc!=null,"Real NPC fixture");
            npc.bind(state);npc.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
            require(level.noCollision(npc)&&level.addFreshEntity(npc),"Live collision-free NPC placement");
            originalPositions.put(id,npc.position());wallets.put(id,pop.wallet(state.profile()));
        }
        // Seed only the rally invitation. All subsequent phase transitions,
        // deductions and navigation are exclusively production logic.
        require(pop.advancePartyRecon(group,epoch,gate,true,false,false,true),"Initial rendezvous plan");
        p.getAbilities().flying=true;p.onUpdateAbilities();
        began=level.getGameTime();
        LOG.info("SAO_PARTY_LIVE_FIXTURE group={} gate={} initial={}",group.id(),gate,originalPositions);
        observe(p);
    }
    private static NpcDailyPlan.Point lane(ScoutingTrip.Gate gate,int distance,int slot){
        var p=ScoutingTrip.gatePoint(1,gate,distance);int cross=slot==0?-1:1;
        boolean alongX=gate==ScoutingTrip.Gate.EAST||gate==ScoutingTrip.Gate.WEST;
        return new NpcDailyPlan.Point(p.x()+(alongX?0:cross),p.z()+(alongX?cross:0));
    }
    private static ScoutingTrip.Gate selectGate(ServerLevel level){
        for(var candidate:new ScoutingTrip.Gate[]{ScoutingTrip.Gate.SOUTH,ScoutingTrip.Gate.EAST,ScoutingTrip.Gate.WEST,ScoutingTrip.Gate.NORTH}){
            boolean good=true;
            for(int slot=0;slot<2&&good;slot++){
                BlockPos prev=null;
                for(int d=-28;d<=25;d++){
                    var point=lane(candidate,d,slot);
                    // Load only the disposable probe's short corridor, not a
                    // production simulation ticket or generated terrain edit.
                    level.getChunk(point.x()>>4,point.z()>>4);
                    var at=ExpeditionGround.walkable(level,1,point.x(),point.z());
                    if(at==null||prev!=null&&Math.abs(at.getY()-prev.getY())>1){good=false;break;}
                    if(d>=12&&CityRules.isSafeZone(level,point.x(),point.z())){good=false;break;}
                    prev=at;
                }
            }
            if(good)return candidate;
        }
        return null;
    }
    private static void observe(ServerPlayer p){
        var level=p.serverLevel();var pop=NpcPopulationData.get(level.getServer());
        var m=pop.partyRecon(group.leader());
        require(level.getGameTime()-began<12000,"Actual group route timed out phase="+m.phase()+" evidence="+seen);
        require(!m.abstractLeg(),"A real-client group leg lost its physical representation");
        require(group.equals(pop.party(group.leader())),"Membership remained stable during active journey");
        double x=0,y=0,z=0;
        var positions=new LinkedHashMap<UUID,Vec3>();
        for(UUID id:group.members()){
            require(level.getEntity(id) instanceof CityNpc,"Real group member vanished "+id);
            var npc=(CityNpc)level.getEntity(id);
            require(npc.isAlive(),"Live adventurer");
            var pos=npc.position();positions.put(id,pos);x+=pos.x;y+=pos.y;z+=pos.z;
            if(m.active()){
                var state=pop.state(1,id);
                require(pop.wallet(state.profile()).equals(wallets.get(id)),"Reconnaissance cannot invent individual rewards");
                int expected=m.phase()==PartyRecon.Phase.RALLY?100:100-PartyRecon.SUPPLY_COST;
                require(state.needs().supplies()==expected,"Exact single per-member expedition supply charge");
            }
        }
        Vec3 center=new Vec3(x/2,y/2,z/2);
        if(m.active()&&seen.add(m.phase())){
            if(m.phase()==PartyRecon.Phase.OUTBOUND)for(var entry:positions.entrySet())
                require(entry.getValue().distanceTo(originalPositions.get(entry.getKey()))>=5,"Each member actually walked to rally");
            LOG.info("SAO_PARTY_LIVE_{} positions={} mission={}",m.phase(),positions,m);
            capturePending=switch(m.phase()){case RALLY->"01-rally";case OUTBOUND->"02-outbound";case SURVEY->"03-survey";case RETURN->"04-return";default->throw new IllegalStateException();};
            aim(p,center);
        }else if(p.distanceToSqr(center)>18*18)aim(p,center);
        if(!m.active()){
            require(seen.containsAll(EnumSet.of(PartyRecon.Phase.RALLY,PartyRecon.Phase.OUTBOUND,PartyRecon.Phase.SURVEY,PartyRecon.Phase.RETURN)),
                "All live mission phases observed");
            require(m.completed()==1&&m.observed()==1&&m.aborted()==0&&m.journal().observed(gate),"One fully observed completed expedition");
            for(var pos:positions.values())require(CityRules.isCity(level,BlockPos.containing(pos).getX(),BlockPos.containing(pos).getZ()),"Both members returned to city");
            var restored=NpcPopulationData.load(pop.save(new net.minecraft.nbt.CompoundTag(),level.registryAccess()),level.registryAccess());
            require(restored.party(group.leader()).equals(group)&&restored.partyRecon(group.leader()).equals(m),"Actual completed mission persistence");
            LOG.info("SAO_PARTY_LIVE_RETURNED positions={} mission={}",positions,m);
            aim(p,center);capturePending="05-returned";finished=true;
        }
    }
    private static void aim(ServerPlayer p,Vec3 center){
        // Camera only; never reposition either adventurer after initial setup.
        double dx=gate==ScoutingTrip.Gate.EAST||gate==ScoutingTrip.Gate.WEST?3:9;
        double dz=gate==ScoutingTrip.Gate.EAST||gate==ScoutingTrip.Gate.WEST?9:3;
        Vec3 at=center.add(dx,3,dz);double tx=center.x-at.x,tz=center.z-at.z;
        float yaw=(float)(Math.toDegrees(Math.atan2(tz,tx))-90);
        float pitch=(float)Math.toDegrees(Math.atan2(at.y-center.y-1,Math.hypot(tx,tz)));
        require(p.teleportTo(p.serverLevel(),at.x,at.y,at.z,Set.of(),yaw,pitch),"Observer camera");
        expectedCamera=p.position();
    }
    private static void action(Minecraft c,Consumer<ServerPlayer> a){
        var server=c.getSingleplayerServer();var id=c.player.getUUID();
        pending=CompletableFuture.runAsync(()->{
            var p=server.getPlayerList().getPlayer(id);require(p!=null,"Real player");a.accept(p);
        },server::execute);
    }
    private static void require(boolean b,String m){if(!b)throw new IllegalStateException(m);}
}
