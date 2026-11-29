package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.DungeonEncounter.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.*;

/** Optional single-room wilderness ruins, generated only for physically present parties.
 * Never clears terrain, replaces a block, loads a chunk, or credits offscreen victories. */
public final class NpcFieldDungeon {
    private static final String KEY="sao_field_dungeon_guard";
    private static final int LOOT_WINDOW=5;
    private NpcFieldDungeon(){}
    public static Site site(ServerLevel level,long floor,ScoutingTrip.Gate gate){return DungeonSiteData.get(level.getServer()).site(floor,gate.ordinal());}
    public static boolean guardian(Entity mob){return mob.getPersistentData().contains(KEY);}
    private static int dx(int gate){return gate==0?1:gate==2?-1:0;}
    private static int dz(int gate){return gate==1?1:gate==3?-1:0;}
    private static BlockPos cache(Site s){return new BlockPos(s.x()+2*dx(s.gate()),s.y(),s.z()+2*dz(s.gate()));}
    private static BlockPos home(Site s){return new BlockPos(s.x(),s.y(),s.z());}
    private static Site fromGuard(ServerLevel level,Entity guard){
        var tag=guard.getPersistentData().getCompound(KEY);
        if(!tag.hasUUID("id"))return null;
        var s=DungeonSiteData.get(level.getServer()).site(tag.getLong("floor"),tag.getInt("gate"));
        return s!=null&&s.id().equals(tag.getUUID("id"))&&s.guardian().equals(guard.getUUID())?s:null;
    }
    private static long epoch(ServerLevel level){return Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);}
    private static boolean clearFootprint(ServerLevel level,long floor,BlockPos center){
        if(!level.getWorldBorder().isWithinBounds(center.offset(-3,0,-3))||!level.getWorldBorder().isWithinBounds(center.offset(3,2,3)))return false;
        // Establish loaded neighboring columns before any block reads.
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            var p=center.offset(x,0,z);
            if(!level.hasChunkAt(p)||CityRules.isSafeZone(level,p.getX(),p.getZ())||FloorTravel.currentFloor(level,p.getX(),p.getZ())!=floor)return false;
        }
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            var p=center.offset(x,0,z);
            var ground=level.getBlockState(p.below());
            if(!(ground.is(BlockTags.DIRT)||ground.is(Blocks.STONE)||ground.is(Blocks.GRAVEL)||ground.is(Blocks.SAND))
                ||!ground.isFaceSturdy(level,p.below(),Direction.UP)||!level.getFluidState(p.below()).isEmpty())return false;
            for(int y=0;y<3;y++)if(!level.getBlockState(p.above(y)).isAir())return false;
        }
        return level.getEntitiesOfClass(LivingEntity.class,new AABB(center.getX()-3,center.getY(),center.getZ()-3,center.getX()+4,center.getY()+3,center.getZ()+4)).isEmpty();
    }
    /** Called only after the existing party readiness, presence and survey checks. */
    static Mob offer(ServerLevel level,CityNpc leader,NpcPartyBook.Party group,PartyRecon.Mission mission){
        if(level.getDifficulty()==Difficulty.PEACEFUL||!CityRules.hasRegionalSettlements(level))return null;
        if(Boolean.getBoolean("sao.partyReconProbe")&&!Boolean.getBoolean("sao.partyDungeonProbe"))return null;
        if(Boolean.getBoolean("sao.partyCombatProbe")&&!Boolean.getBoolean("sao.partyDungeonProbe"))return null;
        int gate=mission.gate().ordinal();long floor=group.floor();
        var data=DungeonSiteData.get(level.getServer());var old=data.site(floor,gate);
        if(old!=null){
            if(old.status()!=Status.SEALED||!(level.getEntity(old.guardian()) instanceof Mob mob)||!mob.isAlive()||!leader.hasLineOfSight(mob))return null;
            return mob;
        }
        if(!data.room())return null;
        var anchor=ScoutingTrip.gatePoint(floor,mission.gate(),24);var c=FloorLayout.center(floor);
        // Offset sideways from the main gate road and preserve the existing survey lanes.
        for(int side:new int[]{6,-6,8,-8})for(int forward:new int[]{5,7}){
            int x=c.x()+anchor.x()+dx(gate)*forward-dz(gate)*side;
            int z=c.z()+anchor.z()+dz(gate)*forward+dx(gate)*side;
            var pos=ExpeditionGround.walkable(level,floor,x,z);
            if(pos==null||leader.distanceToSqr(x+.5,pos.getY(),z+.5)>144||!clearFootprint(level,floor,pos))continue;
            var guard=EntityType.HUSK.create(level);if(guard==null)return null;
            guard.moveTo(x+.5,pos.getY(),z+.5,0,0);guard.restrictTo(pos,7);guard.setPersistenceRequired();
            guard.setCustomName(Component.literal("Ruined Shrine Guardian"));guard.setCustomNameVisible(true);
            var hp=guard.getAttribute(Attributes.MAX_HEALTH);if(hp!=null)hp.setBaseValue(Math.min(60,28+group.members().size()*4));
            guard.setHealth(guard.getMaxHealth());
            var id=UUID.nameUUIDFromBytes(("sao:field_ruin:"+floor+":"+gate).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var site=new Site(id,floor,gate,x,pos.getY(),z,guard.getUUID(),Status.SEALED,List.of());
            var marker=new CompoundTag();marker.putUUID("id",id);marker.putLong("floor",floor);marker.putInt("gate",gate);
            guard.getPersistentData().put(KEY,marker);
            if(!level.noCollision(guard)||!leader.hasLineOfSight(guard))continue;
            var placed=new ArrayList<BlockPos>();
            boolean built=true;
            for(var cell:DungeonEncounter.masonry()){
                var at=pos.offset(cell.x(),cell.y(),cell.z());
                if(!level.setBlockAndUpdate(at,Blocks.CRACKED_STONE_BRICKS.defaultBlockState())){built=false;break;}
                placed.add(at);
            }
            var treasure=cache(site);
            if(built&&level.setBlockAndUpdate(treasure,Blocks.BARREL.defaultBlockState())){
                placed.add(treasure);
                var be=level.getBlockEntity(treasure);
                if(be instanceof BarrelBlockEntity&&NpcDungeonLoot.markGenerated(be,id)&&level.addFreshEntity(guard)&&data.register(site)){
                    com.mojang.logging.LogUtils.getLogger().info("SAO_DUNGEON_GENERATED id={} floor={} gate={} guardian={}",id,floor,gate,guard.getUUID());return guard;
                }
            }
            guard.discard();
            // Only roll back blocks that were air at preflight and that this attempt placed.
            for(var at:placed.reversed())if(level.getBlockState(at).is(Blocks.CRACKED_STONE_BRICKS)||level.getBlockState(at).is(Blocks.BARREL))level.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        }
        return null;
    }
    private static ItemStack reward(Site site,int index){
        var choices=site.floor()>=30?List.of(Items.DIAMOND_HELMET,Items.DIAMOND_BOOTS,Items.DIAMOND_LEGGINGS,Items.DIAMOND_CHESTPLATE)
            :List.of(Items.IRON_HELMET,Items.IRON_BOOTS,Items.IRON_LEGGINGS,Items.IRON_CHESTPLATE);
        return new ItemStack(choices.get(Math.floorMod(site.gate()+index,choices.size())));
    }
    public static void death(LivingDeathEvent event){
        if(event.isCanceled()||!(event.getEntity() instanceof Husk guard)||!(guard.level() instanceof ServerLevel level)||!guardian(guard))return;
        var data=DungeonSiteData.get(level.getServer());var site=fromGuard(level,guard);
        if(site==null||site.status()!=Status.SEALED)return;
        List<UUID> actors=List.of();
        var killer=event.getSource().getEntity();
        if(FloorTravel.currentFloor(level,guard.getBlockX(),guard.getBlockZ())==site.floor()&&guard.distanceToSqr(site.x()+.5,site.y(),site.z()+.5)<=196){
            if(killer instanceof CityNpc npc&&NpcGearLoot.markedFor(guard,npc,level)){
                var h=NpcPopulationData.get(level.getServer()).partyHunt(npc.getUUID());
                if(h!=null&&h.status()==PartyHunt.Status.KILLED&&h.quarry().equals(guard.getUUID()))actors=h.contributors();
            }else if(killer instanceof ServerPlayer player&&!player.isCreative()&&!player.isSpectator()
                &&FloorTravel.currentFloor(level,player.getBlockX(),player.getBlockZ())==site.floor())actors=List.of(player.getUUID());
        }
        var at=cache(site);var be=level.hasChunkAt(at)?level.getBlockEntity(at):null;
        if(actors.isEmpty()||!(be instanceof BarrelBlockEntity stock)||!NpcDungeonLoot.matchesCache(be,site.id())||!stock.isEmpty()){
            data.resolve(site,site.lost(guard.getUUID()));return;
        }
        var cleared=site.clear(guard.getUUID(),actors);
        if(!data.resolve(site,cleared)||!NpcDungeonLoot.authorizeCleared(be,site.id(),cleared.contributors()))return;
        for(int i=0;i<cleared.contributors().size();i++)stock.setItem(i,NpcDungeonLoot.assign(reward(site,i),site.id(),cleared.contributors().get(i)));
        stock.setChanged();
        com.mojang.logging.LogUtils.getLogger().info("SAO_DUNGEON_CLEARED id={} guardian={} contributors={}",site.id(),guard.getUUID(),cleared.contributors());
    }
    public static void guardTick(EntityTickEvent.Post event){
        if(!(event.getEntity() instanceof Husk guard)||!(guard.level() instanceof ServerLevel level)||!guard.isAlive()||guard.tickCount%40!=0||!guardian(guard))return;
        var site=fromGuard(level,guard);
        if(site==null||site.status()!=Status.SEALED){guard.discard();return;}
        if(FloorTravel.currentFloor(level,guard.getBlockX(),guard.getBlockZ())!=site.floor()||guard.distanceToSqr(site.x()+.5,site.y(),site.z()+.5)>196){
            DungeonSiteData.get(level.getServer()).resolve(site,site.lost(guard.getUUID()));guard.discard();return;
        }
        guard.restrictTo(home(site),7);
        var pop=NpcPopulationData.get(level.getServer());
        if(guard.getTarget() instanceof CityNpc npc&&!pop.ownsPartyQuarry(npc.getUUID(),guard.getUUID()))guard.setTarget(null);
        if(guard.getLastHurtByMob() instanceof CityNpc npc&&!pop.ownsPartyQuarry(npc.getUUID(),guard.getUUID()))guard.setLastHurtByMob(null);
    }
    private static Site eligible(ServerLevel level,NpcPartyBook.Party group,PartyRecon.Mission m,PartyHunt h){
        if(h==null||!h.matches(group,m)||h.status()!=PartyHunt.Status.KILLED||m.abstractLeg()||epoch(level)-m.since()>=LOOT_WINDOW)return null;
        var site=DungeonSiteData.get(level.getServer()).site(group.floor(),m.gate().ordinal());
        return site!=null&&site.status()==Status.CLEARED&&site.guardian().equals(h.quarry())?site:null;
    }
    static boolean holding(ServerLevel level,NpcPartyBook.Party group,PartyRecon.Mission m,PartyHunt h){
        var site=eligible(level,group,m,h);if(site==null)return false;
        for(var id:site.contributors())if(level.getEntity(id) instanceof CityNpc npc&&npc.isAlive()
            &&NpcDungeonLoot.pending(level,cache(site),site.id(),id))return true;
        return false;
    }
    static boolean collect(CityNpc npc,ServerLevel level,NpcPartyBook.Party group,PartyRecon.Mission m,PartyHunt h){
        var site=eligible(level,group,m,h);
        if(site==null||!site.permits(npc.getUUID())||!NpcDungeonLoot.pending(level,cache(site),site.id(),npc.getUUID()))return false;
        var at=cache(site);
        if(NpcDungeonLoot.collect(level,npc,at,site.id())){
            npc.getNavigation().stop();npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            com.mojang.logging.LogUtils.getLogger().info("SAO_DUNGEON_LOOT actor={} id={}",npc.getUUID(),site.id());return true;
        }
        if(npc.tickCount%20==0){
            var dest=home(site);
            if(level.hasChunkAt(dest))npc.getNavigation().moveTo(dest.getX()+.5,dest.getY(),dest.getZ()+.5,1.0);
        }
        return true;
    }
}
