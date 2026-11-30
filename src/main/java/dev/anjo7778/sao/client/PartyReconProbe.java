package dev.anjo7778.sao.client;

import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.world.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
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
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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
    private static final boolean COMBAT=Boolean.getBoolean("sao.partyCombatProbe"),RETREAT=Boolean.getBoolean("sao.partyRetreatProbe"),DUNGEON=Boolean.getBoolean("sao.partyDungeonProbe");
    private static final String WORLD="sao-party-recon-test",DUNGEON_PHASE=System.getProperty("sao.partyDungeonPhase","live");
    private static final boolean WRITE_DUNGEON=DUNGEON&&DUNGEON_PHASE.equals("write"),REOPEN_DUNGEON=DUNGEON&&DUNGEON_PHASE.equals("resume");
    private static boolean backupConfirmed,checkpointWritten,reopenVerified;
    private static Properties expectedCheckpoint;
    private static DungeonEncounter.Site reopenedSite;
    private static UUID quarry;
    private static boolean actualHit,combatClosed,retaliated;
    private static long nextRetaliate;
    private static int combatFrames;
    private static long combatFrameAt;
    private static Vec3 surveyCenter;
    private static int stage,ticks,captureAge;
    private static CompletableFuture<Void> pending;
    private static NpcPartyBook.Party group;
    private static ScoutingTrip.Gate gate;
    private static final EnumSet<PartyRecon.Phase> seen=EnumSet.noneOf(PartyRecon.Phase.class);
    private static final Map<UUID,AdventurerMarket.Wallet> wallets=new HashMap<>();
    private static final Map<UUID,Vec3> originalPositions=new HashMap<>();
    private static final Map<UUID,CityNpc> originalActors=new HashMap<>();
    private static long observerPreparedAt;
    private static long began;
    private static int priorPartyCommissions;
    private static String capturePending;
    private static Vec3 expectedCamera;
    private static boolean finished;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!ENABLED||stage==3)return;
        var c=Minecraft.getInstance();
        if(stage==0&&c.screen instanceof TitleScreen title){
            c.options.renderDistance().set(6);c.options.simulationDistance().set(5);
            if(REOPEN_DUNGEON){
                require(Files.isRegularFile(c.gameDirectory.toPath().resolve("saves/"+WORLD+"/level.dat")),"Saved dungeon world must exist");
                expectedCheckpoint=readCheckpoint();
                c.createWorldOpenFlows().openWorld(WORLD,()->{throw new IllegalStateException("Dungeon reopen canceled");});
                stage=1;return;
            }
            require(!Files.exists(c.gameDirectory.toPath().resolve("saves/"+WORLD)),"Fresh disposable save");
            var rules=new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
            var preset=ResourceKey.create(Registries.WORLD_PRESET,ResourceLocation.fromNamespaceAndPath("sao","aincrad"));
            c.createWorldOpenFlows().createFreshLevel(WORLD,
                new LevelSettings("SAO group reconnaissance",GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                new WorldOptions(42L,true,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).createWorldDimensions(),title);
            stage=1;return;
        }
        if(REOPEN_DUNGEON&&!backupConfirmed&&c.screen instanceof BackupConfirmScreen screen
            &&(key(screen.getTitle(),"selectWorld.backupQuestion.experimental")||key(screen.getTitle(),"selectWorld.backupQuestion.customized"))){
            for(var child:screen.children())if(child instanceof Button button&&button.active&&button.visible&&key(button.getMessage(),"selectWorld.backupJoinSkipButton")){
                backupConfirmed=true;button.onPress();return;
            }
        }
        if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
        if(c.screen!=null||c.player==null||c.level==null||c.getSingleplayerServer()==null)return;
        ticks++;
        if(stage==1&&ticks>=80){
            c.options.setCameraType(CameraType.FIRST_PERSON);c.options.hideGui=true;
            action(c,REOPEN_DUNGEON?PartyReconProbe::reopenDungeon:PartyReconProbe::prepareObserver);
            stage=REOPEN_DUNGEON?2:4;ticks=0;return;
        }
        if(stage==4){
            require(ticks<600,"Initial observer gate chunks did not become entity-ticking");
            if(ticks%10==0)action(c,p->{
                if(observerReady(p)){setup(p);stage=2;ticks=0;}
            });
            return;
        }
        if(stage!=2)return;
        if(capturePending!=null){
            captureAge++;
            if(captureAge%80==0){
                LOG.info("SAO_PARTY_CAPTURE_WAIT {} ticks={} camera={} expected={}",capturePending,captureAge,c.player.position(),expectedCamera);
                action(c,p->{
                    if(REOPEN_DUNGEON){aim(p,new Vec3(reopenedSite.x()+.5,reopenedSite.y(),reopenedSite.z()+.5));return;}
                    Vec3 center=Vec3.ZERO;int count=0;
                    for(UUID id:group.members())if(p.serverLevel().getEntity(id) instanceof CityNpc npc){center=center.add(npc.position());count++;}
                    require(count==group.members().size(),"Both physical members remain for capture");
                    aim(p,center.scale(1.0/count));
                });
            }
            require(captureAge<400,"Camera did not receive real group projection "+capturePending);
            return;
        }
        if(finished){
            if(REOPEN_DUNGEON){
                if(!reopenVerified){action(c,p->{verifyCheckpoint(p);reopenVerified=true;});return;}
                LOG.info("SAO_DUNGEON_REOPEN_PASS id={} members={} separate_process=true",reopenedSite.id(),group.members().size());
                stage=3;c.stop();return;
            }
            if(WRITE_DUNGEON&&!checkpointWritten){action(c,PartyReconProbe::writeCheckpoint);return;}
            LOG.info("SAO_PARTY_LIVE_PROBE_PASS");stage=3;
            if(WRITE_DUNGEON){LOG.info("SAO_DUNGEON_WRITE_PASS graceful_shutdown=true");c.stop();}
            return;
        }
        if(ticks%10==0)action(c,PartyReconProbe::observe);
    }
    @SubscribeEvent public static void rendered(RenderFrameEvent.Post event){
        if(!ENABLED||stage!=2||capturePending==null||captureAge<40||pending!=null||group==null)return;
        var c=Minecraft.getInstance();
        if(c.player==null||c.level==null||c.screen!=null||expectedCamera==null
            ||c.player.position().distanceTo(expectedCamera)>3)return;
        if(REOPEN_DUNGEON){
            if(reopenedSite==null)return;
            var home=new BlockPos(reopenedSite.x(),reopenedSite.y(),reopenedSite.z());
            for(var cell:DungeonEncounter.masonry()){
                var at=home.offset(cell.x(),cell.y(),cell.z());
                if(!c.level.hasChunkAt(at)||!c.level.getBlockState(at).is(Blocks.CRACKED_STONE_BRICKS))return;
            }
            if(!c.level.getBlockState(cachePosition(reopenedSite)).is(Blocks.BARREL))return;
        }else{
            int found=0,ground=0;
            for(var entity:c.level.entitiesForRendering())if(entity instanceof CityNpc&&group.members().contains(entity.getUUID())
                &&entity.distanceTo(c.player)<35){
                found++;var feet=entity.blockPosition().below();
                if(c.level.hasChunkAt(feet)&&!c.level.getBlockState(feet).getCollisionShape(c.level,feet).isEmpty())ground++;
            }
            if(found!=group.members().size()||ground==0)return;
        }
        try{
            var dir=c.gameDirectory.toPath().resolve("party-recon-evidence");Files.createDirectories(dir);
            try(var image=Screenshot.takeScreenshot(c.getMainRenderTarget())){
                var samples=new HashSet<Integer>();
                for(int y=55;y<96;y+=5)for(int x=5;x<96;x+=5)
                    samples.add(image.getPixelRGBA(image.getWidth()*x/100,image.getHeight()*y/100)&0x00f0f0f0);
                if(samples.size()<12)return;
                image.writeToFile(dir.resolve(capturePending+".png"));
            }
        }catch(Exception e){throw new IllegalStateException("Actual group capture",e);}
        capturePending=null;captureAge=0;
    }
    private static boolean key(Component text,String expected){
        return text.getContents() instanceof TranslatableContents translated&&translated.getKey().equals(expected);
    }
    private static Path checkpointFile(){
        return Minecraft.getInstance().gameDirectory.toPath().resolve("party-recon-evidence/dungeon-checkpoint.properties");
    }
    private static BlockPos cachePosition(DungeonEncounter.Site site){
        var direction=ScoutingTrip.Gate.values()[site.gate()];
        int dx=direction==ScoutingTrip.Gate.EAST?1:direction==ScoutingTrip.Gate.WEST?-1:0;
        int dz=direction==ScoutingTrip.Gate.SOUTH?1:direction==ScoutingTrip.Gate.NORTH?-1:0;
        return new BlockPos(site.x()+2*dx,site.y(),site.z()+2*dz);
    }
    private static boolean assignedReward(ItemStack item,UUID site,UUID actor){
        var claim=item.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY)
            .copyTag().getCompound("sao_dungeon_reward");
        return claim.hasUUID("dungeon")&&claim.hasUUID("actor")&&claim.getUUID("dungeon").equals(site)&&claim.getUUID("actor").equals(actor);
    }
    /** Read-only receipt of actual world state. Never rebuild saved gameplay from this file. */
    private static Properties dungeonCheckpoint(ServerPlayer p){
        var level=p.serverLevel();var pop=NpcPopulationData.get(level.getServer());
        require(level.dimension().equals(Level.OVERWORLD)&&level.getServer().getWorldData().getLevelName().equals("SAO group reconnaissance"),"Exact disposable dungeon world");
        require(group!=null&&group.floor()==1&&group.members().size()==2&&group.equals(pop.party(group.leader())),"Persisted original party");
        var site=NpcFieldDungeon.site(level,1,gate);var mission=pop.partyRecon(group.leader());var hunt=pop.partyHunt(group.leader());
        require(site!=null&&site.status()==DungeonEncounter.Status.CLEARED&&site.guardian().equals(quarry),"Persisted cleared shrine and exact guardian");
        require(!mission.active()&&mission.completed()==1&&mission.observed()==1&&mission.aborted()==0&&mission.journal().observed(gate),"Persisted returned mission");
        require(hunt!=null&&hunt.status()==PartyHunt.Status.KILLED&&hunt.quarry().equals(quarry)&&hunt.completed()==1
            &&hunt.paidCol()==HuntContract.REWARD&&hunt.contributors().containsAll(group.members()),"Persisted single funded hunt");
        var home=new BlockPos(site.x(),site.y(),site.z());
        // Only the acceptance observer loads the saved footprint, never production generation.
        for(var cell:DungeonEncounter.masonry()){
            var at=home.offset(cell.x(),cell.y(),cell.z());level.getChunk(at.getX()>>4,at.getZ()>>4);
            require(level.getBlockState(at).is(Blocks.CRACKED_STONE_BRICKS),"Persisted shrine masonry "+at);
        }
        var be=level.getBlockEntity(cachePosition(site));
        require(be instanceof BarrelBlockEntity&&((BarrelBlockEntity)be).isEmpty(),"Persisted emptied treasure barrel");
        var marker=be.getPersistentData().getCompound("sao_dungeon_cache");
        require(marker.hasUUID("dungeon")&&marker.getUUID("dungeon").equals(site.id()),"Persisted exact cache identity");
        var allowed=marker.getList("contributors",net.minecraft.nbt.Tag.TAG_STRING);var owners=new HashSet<UUID>();
        for(int i=0;i<allowed.size();i++)owners.add(UUID.fromString(allowed.getString(i)));
        require(allowed.size()==group.members().size()&&owners.equals(new HashSet<>(group.members()))
            &&new HashSet<>(site.contributors()).equals(owners),"Persisted exact cache authorization");
        require(level.getEntity(quarry)==null,"Defeated guardian must not return after load");
        var bounds=new net.minecraft.world.phys.AABB(home.getX()-16,home.getY()-16,home.getZ()-16,home.getX()+17,home.getY()+17,home.getZ()+17);
        require(level.getEntitiesOfClass(net.minecraft.world.entity.monster.Husk.class,bounds).stream().noneMatch(NpcFieldDungeon::guardian),"No replacement shrine guardian");
        require(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds).stream()
            .noneMatch(drop->group.members().stream().anyMatch(id->assignedReward(drop.getItem(),site.id(),id))),"No duplicate assigned world loot");
        var proof=new Properties();
        proof.setProperty("schema","1");proof.setProperty("seed",Long.toString(level.getSeed()));
        proof.setProperty("gate",gate.name());proof.setProperty("leader",group.leader().toString());proof.setProperty("guardian",quarry.toString());
        proof.setProperty("group",group.toString());proof.setProperty("site",site.toString());proof.setProperty("hunt",hunt.toString());
        proof.setProperty("mission",mission.phase()+"|"+mission.gate()+"|"+mission.completed()+"|"+mission.observed()+"|"+mission.aborted()+"|"+mission.journal()+"|"+mission.nextStart());
        proof.setProperty("partyCommissions",Integer.toString(pop.treasury(1).partyCommissions()));proof.setProperty("cache.marker",marker.toString());
        for(UUID id:group.members()){
            var state=pop.state(1,id);require(state!=null&&group.equals(pop.party(id)),"Persisted contributor identity "+id);
            var owned=new ArrayList<ItemStack>();owned.add(pop.blade(id));owned.addAll(pop.spareBlades(id));
            owned.addAll(pop.spareArmor(id));owned.addAll(pop.extraGear(id));
            ItemStack reward=ItemStack.EMPTY;
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
                var item=pop.armor(id,slot);owned.add(item);
                if(assignedReward(item,site.id(),id))reward=item;
            }
            require(site.permits(id)&&!reward.isEmpty()&&reward.getCount()==1
                &&owned.stream().filter(item->assignedReward(item,site.id(),id)).mapToInt(ItemStack::getCount).sum()==1,"Exactly one owned, equipped contributor reward "+id);
            proof.setProperty("gear."+id,reward.save(level.registryAccess()).toString());
            proof.setProperty("wallet."+id,pop.wallet(state.profile()).toString());
        }
        return proof;
    }
    private static void writeCheckpoint(ServerPlayer p){
        var proof=dungeonCheckpoint(p);
        proof.setProperty("savedGameTime",Long.toString(p.serverLevel().getGameTime()));
        proof.setProperty("writerPid",Long.toString(ProcessHandle.current().pid()));
        try(var writer=Files.newBufferedWriter(checkpointFile(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
            proof.store(writer,"Expected observations only; resume must read the saved Minecraft world.");
        }catch(Exception e){throw new IllegalStateException("Dungeon checkpoint receipt",e);}
        checkpointWritten=true;
        LOG.info("SAO_DUNGEON_CHECKPOINT_WRITTEN guardian={} members={}",quarry,group.members().size());
    }
    private static Properties readCheckpoint(){
        var proof=new Properties();
        try(var reader=Files.newBufferedReader(checkpointFile())){proof.load(reader);}
        catch(Exception e){throw new IllegalStateException("Missing dungeon write receipt",e);}
        require("1".equals(proof.getProperty("schema")),"Supported dungeon receipt");
        require(Long.parseLong(proof.getProperty("writerPid"))!=ProcessHandle.current().pid(),"Dungeon reopen requires a different client process");
        return proof;
    }
    private static void verifyCheckpoint(ServerPlayer p){
        require(p.serverLevel().getGameTime()>=Long.parseLong(expectedCheckpoint.getProperty("savedGameTime")),"World clock persisted through shutdown");
        var actual=dungeonCheckpoint(p);var expected=new Properties();expected.putAll(expectedCheckpoint);
        expected.remove("writerPid");expected.remove("savedGameTime");
        require(actual.stringPropertyNames().equals(expected.stringPropertyNames()),"Complete persisted dungeon receipt");
        for(String name:expected.stringPropertyNames()){
            boolean equal;
            try{
                equal=name.startsWith("gear.")||name.equals("cache.marker")
                    ?TagParser.parseTag(expected.getProperty(name)).equals(TagParser.parseTag(actual.getProperty(name)))
                    :expected.getProperty(name).equals(actual.getProperty(name));
            }catch(Exception e){throw new IllegalStateException("Dungeon receipt field "+name,e);}
            require(equal,"Dungeon reopen changed "+name+": expected="+expected.getProperty(name)+" actual="+actual.getProperty(name));
        }
    }
    private static void reopenDungeon(ServerPlayer p){
        // No setup(), discovery, friendship, terrain edit, NPC spawn or reward injection.
        gate=ScoutingTrip.Gate.valueOf(expectedCheckpoint.getProperty("gate"));
        quarry=UUID.fromString(expectedCheckpoint.getProperty("guardian"));
        var pop=NpcPopulationData.get(p.serverLevel().getServer());
        group=pop.party(UUID.fromString(expectedCheckpoint.getProperty("leader")));
        verifyCheckpoint(p);
        require(!pop.finishPartyHunt(group.leader(),quarry),"Replayed completed hunt cannot pay after restart");
        verifyCheckpoint(p);
        reopenedSite=NpcFieldDungeon.site(p.serverLevel(),1,gate);
        aim(p,new Vec3(reopenedSite.x()+.5,reopenedSite.y(),reopenedSite.z()+.5));
        capturePending="06-reopened-shrine";finished=true;
        LOG.info("SAO_DUNGEON_REOPEN_STATE_OK id={} cache_empty=true exact_gear=true replay_rejected=true",reopenedSite.id());
    }
    /** Establish real player chunk tickets before creating any test actors.
     * A synchronous terrain read alone does not make a remote chunk entity-ticking. */
    private static void prepareObserver(ServerPlayer p){
        var level=p.serverLevel();
        require(CityRules.hasRegionalSettlements(level),"Generated Aincrad capital required");
        level.setDayTime(4000);gate=selectGate(level);
        require(gate!=null,"No safe natural gate route for both members");
        var point=ScoutingTrip.gatePoint(1,gate,-27);
        var at=ExpeditionGround.walkable(level,1,point.x(),point.z());require(at!=null,"Observer starting gate ground");
        p.getAbilities().flying=true;p.onUpdateAbilities();
        aim(p,new Vec3(at.getX()+.5,at.getY(),at.getZ()+.5));observerPreparedAt=level.getGameTime();
        LOG.info("SAO_PARTY_OBSERVER_PREPARE gate={} camera={} gameTime={}",gate,p.position(),observerPreparedAt);
    }
    private static boolean observerReady(ServerPlayer p){
        var level=p.serverLevel();
        if(level.getGameTime()-observerPreparedAt<40||p.position().distanceTo(expectedCamera)>3)return false;
        for(int slot=0;slot<2;slot++){
            var point=lane(gate,-27,slot);var at=ExpeditionGround.walkable(level,1,point.x(),point.z());
            if(at==null||!level.isPositionEntityTicking(at)||!level.areEntitiesLoaded(new ChunkPos(at).toLong()))return false;
        }
        return true;
    }
    private static String representation(ServerLevel level){
        return group.members().stream().map(id->{
            var current=level.getEntity(id);var original=originalActors.get(id);
            return id+"{current="+(current==null?"missing":current.position())+",same="+(current==original)
                +",initialRemoval="+(original==null?"none":original.getRemovalReason())
                +",initialTicks="+(original==null?-1:original.tickCount)
                +",entityTicking="+(original!=null&&level.isPositionEntityTicking(original.blockPosition()))+"}";
        }).toList().toString();
    }
    private static void setup(ServerPlayer p){
        var level=p.serverLevel();var server=level.getServer();
        require(CityRules.hasRegionalSettlements(level),"Generated Aincrad capital required");
        require(observerReady(p),"Observer must load actual entity-ticking gate chunks before actor placement");
        level.setDayTime(4000);
        var pop=NpcPopulationData.get(server);pop.discover(1,server.overworld().getSeed());
        var sim=AdventureSimulationData.get(server);
        var eligible=pop.roster(1).stream().filter(s->s.profile().occupation()==NpcRoster.Occupation.ADVENTURER
            &&(!COMBAT||HuntContract.melee(s.profile()))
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
        if(DUNGEON)prepareDungeonTerrain(level);
        long epoch=Math.max(1,server.overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        for(int i=0;i<group.members().size();i++){
            UUID id=group.members().get(i);var state=pop.state(1,id);
            var point=lane(gate,-27,i);var at=ExpeditionGround.walkable(level,1,point.x(),point.z());
            require(at!=null,"Real starting lane");
            sim.update(state.profile().birthFloor(),id,epoch,AdventureProgress.Mode.IDLE,false);
            var npc=SaoEntities.CITY_NPC.get().create(level);require(npc!=null,"Real NPC fixture");
            npc.bind(state);npc.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
            require(level.noCollision(npc)&&level.addFreshEntity(npc),"Live collision-free NPC placement");
            originalActors.put(id,npc);
            originalPositions.put(id,npc.position());wallets.put(id,pop.wallet(state.profile()));
        }
        // Seed only the rally invitation. All subsequent phase transitions,
        // deductions and navigation are exclusively production logic.
        require(pop.advancePartyRecon(group,epoch,gate,true,false,false,true),"Initial rendezvous plan");
        p.getAbilities().flying=true;p.onUpdateAbilities();
        priorPartyCommissions=pop.treasury(1).partyCommissions();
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
    /** Disposable graphical test only: supply one natural-material flat footprint.
     * Production placement, mob creation, NPC movement, damage, treasure and return are not injected. */
    private static void prepareDungeonTerrain(ServerLevel level){
        var anchor=ScoutingTrip.gatePoint(1,gate,24);
        var lane=ExpeditionGround.walkable(level,1,anchor.x(),anchor.z());
        require(lane!=null,"Dungeon fixture gate surface");
        int dx=gate==ScoutingTrip.Gate.EAST?1:gate==ScoutingTrip.Gate.WEST?-1:0;
        int dz=gate==ScoutingTrip.Gate.SOUTH?1:gate==ScoutingTrip.Gate.NORTH?-1:0;
        // Keep the shrine center opposite the observer camera.
        int side=gate==ScoutingTrip.Gate.EAST||gate==ScoutingTrip.Gate.NORTH?-6:6;
        int cx=anchor.x()+5*dx-dz*side,cz=anchor.z()+5*dz+dx*side;
        var center=new BlockPos(cx,lane.getY(),cz);
        // Controlled initial fixture geometry includes both approach lanes and
        // inward cover candidates; the old 7x7 footprint omitted withdrawal ground.
        // Shrine placement and all later navigation and combat remain production logic.
        for(int along=-11;along<=5;along++)for(int cross=-7;cross<=7;cross++){
            var pos=center.offset(dx*along-dz*cross,0,dz*along+dx*cross);
            level.getChunk(pos.getX()>>4,pos.getZ()>>4);
            require(!CityRules.isSafeZone(level,pos.getX(),pos.getZ()),"Test terrain outside capital");
            level.setBlockAndUpdate(pos.below(),net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
            for(int y=0;y<4;y++)level.setBlockAndUpdate(pos.above(y),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        LOG.info("SAO_DUNGEON_TEST_TERRAIN {}",center);
    }
    private static boolean ownsDungeonReward(NpcPopulationData pop,UUID actor,UUID site){
        for(var slot:List.of(net.minecraft.world.entity.EquipmentSlot.HEAD,net.minecraft.world.entity.EquipmentSlot.CHEST,
            net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET)){
            var item=pop.armor(actor,slot);
            var tag=item.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY)
                .copyTag().getCompound("sao_dungeon_reward");
            if(tag.hasUUID("dungeon")&&tag.hasUUID("actor")&&tag.getUUID("dungeon").equals(site)&&tag.getUUID("actor").equals(actor))return true;
        }
        return false;
    }
    private static void observe(ServerPlayer p){
        var level=p.serverLevel();var pop=NpcPopulationData.get(level.getServer());
        var m=pop.partyRecon(group.leader());
        require(level.getGameTime()-began<12000,"Actual group route timed out phase="+m.phase()+" evidence="+seen);
        require(!m.abstractLeg(),"A real-client group leg lost its physical representation: gameTime="+level.getGameTime()+" mission="+m+" members="+representation(level));
        require(group.equals(pop.party(group.leader())),"Membership remained stable during active journey");
        double x=0,y=0,z=0;
        var positions=new LinkedHashMap<UUID,Vec3>();
        for(UUID id:group.members()){
            require(level.getEntity(id) instanceof CityNpc,"Real group member vanished "+id);
            var npc=(CityNpc)level.getEntity(id);
            require(npc==originalActors.get(id),"Original adventurer was replaced during observed journey: "+representation(level));
            require(npc.isAlive(),"Live adventurer");
            var pos=npc.position();positions.put(id,pos);x+=pos.x;y+=pos.y;z+=pos.z;
            if(m.active()){
                var state=pop.state(1,id);
                verifyWallet(pop,id);
                int expected=m.phase()==PartyRecon.Phase.RALLY?100:100-PartyRecon.SUPPLY_COST;
                require(state.needs().supplies()==expected,"Exact single per-member expedition supply charge");
            }
        }
        Vec3 center=new Vec3(x/2,y/2,z/2);
        if(COMBAT&&m.phase()==PartyRecon.Phase.SURVEY){
            if(quarry==null){
                if(DUNGEON){
                    var site=NpcFieldDungeon.site(level,1,gate);
                    var h=pop.partyHunt(group.leader());
                    if(site!=null&&h!=null&&h.matches(group,m)){
                        require(site.guardian().equals(h.quarry()),"Actual generated dungeon guardian selected");
                        quarry=site.guardian();
                    }
                }else spawnQuarry(p,m);
            }
            if(quarry!=null)observeCombat(p,pop,m);
        }else if(COMBAT&&m.phase()==PartyRecon.Phase.RETURN&&!combatClosed){
            var h=pop.partyHunt(group.leader());var target=quarry==null?null:level.getEntity(quarry);
            require(actualHit&&h!=null&&h.quarry().equals(quarry),"Real shared hunt before return");
            require(RETREAT?retaliated&&h.status()==PartyHunt.Status.RETREATED&&target!=null&&target.isAlive():
                h.status()==PartyHunt.Status.KILLED&&h.contributors().containsAll(group.members())&&(target==null||!target.isAlive()),"Correct combat closure on return");
            combatClosed=true;LOG.info("SAO_GROUP_HUNT_RESULT status={} contributors={}",h.status(),h.contributors());
        }
        if(capturePending==null&&m.active()&&seen.add(m.phase())){
            if(m.phase()==PartyRecon.Phase.OUTBOUND)for(var entry:positions.entrySet())
                require(entry.getValue().distanceTo(originalPositions.get(entry.getKey()))>=5,"Each member actually walked to rally");
            LOG.info("SAO_PARTY_LIVE_{} positions={} mission={}",m.phase(),positions,m);
            capturePending=switch(m.phase()){case RALLY->"01-rally";case OUTBOUND->"02-outbound";case SURVEY->"03-survey";case RETURN->"04-return";default->throw new IllegalStateException();};
            aim(p,center);
        }else if(p.distanceToSqr(center)>18*18)aim(p,center);
        if(!m.active()){
            require(seen.containsAll(EnumSet.of(PartyRecon.Phase.RALLY,PartyRecon.Phase.OUTBOUND,PartyRecon.Phase.SURVEY,PartyRecon.Phase.RETURN)),
                "All live mission phases observed");
            if(RETREAT){
                require(combatClosed&&retaliated&&m.completed()==0&&m.observed()==0&&m.aborted()==1,"Real critical injury led to an aborted, returned mission");
            }else require(m.completed()==1&&m.observed()==1&&m.aborted()==0&&m.journal().observed(gate),"One fully observed completed expedition");
            if(COMBAT){
                var h=pop.partyHunt(group.leader());
                require(combatClosed&&h!=null&&h.quarry().equals(quarry)
                    &&(RETREAT?h.status()==PartyHunt.Status.RETREATED&&h.completed()==0&&h.retreated()==1:
                        h.status()==PartyHunt.Status.KILLED&&h.completed()==1&&h.contributors().containsAll(group.members())),
                    "Exact shared hunt closure");
            }
            for(var pos:positions.values())require(CityRules.isCity(level,BlockPos.containing(pos).getX(),BlockPos.containing(pos).getZ()),"Both members returned to city");
            var restored=NpcPopulationData.load(pop.save(new net.minecraft.nbt.CompoundTag(),level.registryAccess()),level.registryAccess());
            require(restored.party(group.leader()).equals(group)&&restored.partyRecon(group.leader()).equals(m),"Actual completed mission persistence");
            if(COMBAT){
                require(Objects.equals(restored.partyHunt(group.leader()),pop.partyHunt(group.leader())),"Real combat outcome survives NBT round trip");
                for(UUID id:group.members())verifyWallet(restored,id);
                int expected=RETREAT?0:1;
                require(restored.treasury(1).partyCommissions()==priorPartyCommissions+expected,"Exactly one treasury-funded bounty or zero after retreat");
                require(restored.partyHunt(group.leader()).paidCol()==expected*HuntContract.REWARD,"Persistent actual hunt receipt");
                if(!RETREAT){
                    require(!restored.finishPartyHunt(group.leader(),quarry),"Replay of completed hunt cannot pay again");
                    for(UUID id:group.members())verifyWallet(restored,id);
                    LOG.info("SAO_GROUP_BOUNTY_PASS total={} members={}",HuntContract.REWARD,group.members().size());
                }else LOG.info("SAO_GROUP_NO_RETREAT_REWARD_OK");
                LOG.info(RETREAT?"SAO_GROUP_RETREAT_PASS":"SAO_GROUP_COMBAT_PASS");
                if(DUNGEON){
                    var site=NpcFieldDungeon.site(level,1,gate);
                    require(site!=null&&site.status()==DungeonEncounter.Status.CLEARED&&site.guardian().equals(quarry),"Actual cleared shrine ledger");
                    for(UUID id:group.members())require(site.permits(id)&&ownsDungeonReward(restored,id,site.id()),"Exact contributor treasure persists after return: "+id);
                    LOG.info("SAO_DUNGEON_LIVE_PROBE_PASS id={} contributors={}",site.id(),site.contributors());
                }
            }
            LOG.info("SAO_PARTY_LIVE_RETURNED positions={} mission={}",positions,m);
            aim(p,center);capturePending="05-returned";finished=true;
        }
    }
    private static void verifyWallet(NpcPopulationData pop,UUID id){
        var original=wallets.get(id);var h=pop.partyHunt(group.leader());
        int earned=0;
        if(COMBAT&&!RETREAT&&h!=null&&h.status()==PartyHunt.Status.KILLED){
            require(h.paidCol()==HuntContract.REWARD,"Fixture's funded treasury pays one bounty");
            var ids=h.contributors().stream().sorted().toList();int index=ids.indexOf(id);
            if(index>=0)earned=h.paidCol()/ids.size()+(index<h.paidCol()%ids.size()?1:0);
        }
        var actual=pop.wallet(pop.state(1,id).profile());
        var expected=new AdventurerMarket.Wallet(original.supplyOrders(),original.repairOrders(),original.lastEpoch(),original.observedOrders(),
            original.earned(),original.claimedThrough(),original.huntKills(),original.paidHunts(),original.goodsOrders(),
            original.goodsSpent(),original.materialEarned(),original.partyEarned()+earned,original.resaleEarned());
        require(actual.equals(expected),"Only confirmed bounty shares, no duplicate solo kill credit: "+id+" "+actual);
    }
    /** Controlled hostile fixture; no direct damage, claimed kill, movement or
     * phase advance is injected by the success test. Retreat mode only sets
     * an initial wound and makes a real hostile attack through vanilla. */
    private static void spawnQuarry(ServerPlayer p,PartyRecon.Mission m){
        var level=p.serverLevel();var site=ScoutingTrip.gatePoint(1,gate,29);
        BlockPos at=null;
        for(int offset:new int[]{0,1,-1,2,-2}){
            boolean alongX=gate==ScoutingTrip.Gate.EAST||gate==ScoutingTrip.Gate.WEST;
            var q=ExpeditionGround.walkable(level,1,site.x()+(alongX?0:offset),site.z()+(alongX?offset:0));
            if(q!=null&&!CityRules.isSafeZone(level,q.getX(),q.getZ())){at=q;break;}
        }
        require(at!=null,"Existing outdoor quarry ground");
        var mob=net.minecraft.world.entity.EntityType.HUSK.create(level);require(mob!=null,"Real hostile fixture");
        mob.setNoAi(true);mob.setPersistenceRequired();
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(RETREAT?120:48);
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(4);
        mob.setHealth(mob.getMaxHealth());mob.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,180,0);
        require(level.noCollision(mob)&&level.addFreshEntity(mob),"Real spawned quarry");
        quarry=mob.getUUID();surveyCenter=mob.position();
        LOG.info("SAO_GROUP_COMBAT_FIXTURE {} at={}",quarry,at);
    }
    private static void observeCombat(ServerPlayer p,NpcPopulationData pop,PartyRecon.Mission m){
        var level=p.serverLevel();var h=pop.partyHunt(group.leader());
        if(h==null||!h.matches(group,m))return;
        require(h.quarry().equals(quarry),"Single actual selected quarry");
        var target=level.getEntity(quarry);
        if(h.active()){
            require(target instanceof net.minecraft.world.entity.Mob,"Claimed live quarry present");
            var mob=(net.minecraft.world.entity.Mob)target;
            if(mob.getHealth()<mob.getMaxHealth()&&!h.contributors().isEmpty())actualHit=true;
            if(RETREAT&&actualHit&&!retaliated&&level.getGameTime()>=nextRetaliate){
                var wounded=(CityNpc)level.getEntity(group.members().getLast());
                if(wounded!=null&&wounded.distanceTo(mob)<3.0&&wounded.hasLineOfSight(mob)){
                    if(nextRetaliate==0){
                        // Test a wounded member rather than wait for an
                        // uncontrolled low-probability damage history.
                        wounded.setHealth(wounded.getMaxHealth()*.4f);
                        var state=pop.state(1,wounded.getUUID());var n=state.needs();
                        pop.updateNeeds(1,wounded.getUUID(),new AdventurerMind.Needs(40,n.supplies(),n.equipment(),n.partyReadiness(),n.danger()));
                    }
                    float hp=wounded.getHealth();
                    mob.doHurtTarget(wounded);
                    retaliated=wounded.getHealth()<hp&&wounded.getHealth()/wounded.getMaxHealth()<.35f;
                    nextRetaliate=level.getGameTime()+12;
                    if(retaliated)LOG.info("SAO_GROUP_REAL_WOUND health={}",wounded.getHealth());
                }
            }
            if(actualHit&&combatFrames<2&&capturePending==null&&level.getGameTime()>=combatFrameAt){
                combatFrames++;combatFrameAt=level.getGameTime()+20;
                capturePending=String.format(Locale.ROOT,"combat-%02d",combatFrames);
                aim(p,mob.position());
            }
        }else if(!combatClosed){
            require(actualHit,"Real confirmed damage before hunt resolution");
            if(RETREAT)require(retaliated&&h.status()==PartyHunt.Status.RETREATED&&target instanceof net.minecraft.world.entity.Mob mob&&mob.isAlive(),
                "Critical physical injury caused retreat with quarry alive");
            else require(h.status()==PartyHunt.Status.KILLED&&h.completed()==1&&h.contributors().containsAll(group.members())
                &&(target==null||!target.isAlive()),"Real cooperative kill by both adventurers");
            combatClosed=true;
            LOG.info("SAO_GROUP_HUNT_RESULT status={} contributors={}",h.status(),h.contributors());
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


