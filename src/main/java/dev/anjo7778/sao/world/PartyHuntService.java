package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import java.util.*;

/** Physical cooperative melee encounters only. Both the solo hunt service
 * and sword controller retain their authority; no second damage engine. */
public final class PartyHuntService{
    private PartyHuntService(){}
    /** Transient timing, keyed by real leader projection. Durable quarry and
     * contributions remain in SavedData. */
    private record Opening(UUID quarry,long survey,PartyCombatTactics.Turn turn){}
    private static final Map<CityNpc,Opening> OPENINGS=new WeakHashMap<>();
    private static Opening opening(ServerLevel level,NpcPartyBook.Party group,PartyHunt h){
        if(!(level.getEntity(group.leader()) instanceof CityNpc leader))return null;
        var old=OPENINGS.get(leader);
        if(old==null||!old.quarry().equals(h.quarry())||old.survey()!=h.surveySince()){
            old=new Opening(h.quarry(),h.surveySince(),PartyCombatTactics.first(level.getGameTime()));OPENINGS.put(leader,old);
        }
        return old;
    }
    private static void storeOpening(ServerLevel level,NpcPartyBook.Party group,PartyHunt h,PartyCombatTactics.Turn turn){
        if(level.getEntity(group.leader()) instanceof CityNpc leader)OPENINGS.put(leader,new Opening(h.quarry(),h.surveySince(),turn));
    }
    private static Vec3 direction(PartyRecon.Mission m){
        return switch(m.gate()){case EAST->new Vec3(-1,0,0);case WEST->new Vec3(1,0,0);case SOUTH->new Vec3(0,0,-1);case NORTH->new Vec3(0,0,1);};
    }
    private record Cover(UUID wounded,UUID protector){}
    private static Cover cover(ServerLevel level,NpcPopulationData pop,NpcPartyBook.Party group,Mob quarry){
        UUID hurt=null,guard=null;int low=101,best=Integer.MIN_VALUE;
        for(UUID id:group.members()){
            var state=pop.state(group.floor(),id);if(state==null)continue;
            int hp=state.needs().health();
            if(PartyCombatTactics.needsCover(hp)&&hp<low){hurt=id;low=hp;}
            if(PartyCombatTactics.canCover(hp)&&level.getEntity(id) instanceof CityNpc npc&&npc.isAlive()){
                int score=hp+(state.profile().combatClass()==NpcRoster.CombatClass.KNIGHT?25:0)
                    -(int)Math.min(30,npc.distanceTo(quarry)*2);
                if(score>best){guard=id;best=score;}
            }
        }
        return hurt==null||guard==null?null:new Cover(hurt,guard);
    }
    /** Bounded, per-projection cache. Replan on moved quarry, changed role
     * or elapsed retry window, not once for every candidate on every tick. */
    private record Approach(UUID quarry,long survey,Vec3 quarryAt,int role,long retryAt,Vec3 position){}
    private static final Map<CityNpc,Approach> APPROACHES=new WeakHashMap<>();
    private static final double MELEE=WeaponRules.Family.SWORD.reach;
    private static Vec3 footing(ServerLevel level,CityNpc npc,NpcPartyBook.Party group,PartyRecon.Mission m,
                                Mob mob,double x,double z,boolean withdrawn){
        var at=ExpeditionGround.walkable(level,group.floor(),(int)Math.floor(x),(int)Math.floor(z));
        if(at==null)return null;
        Vec3 pos=new Vec3(at.getX()+.5,at.getY(),at.getZ()+.5);
        if(CityRules.isSafeZone(level,at.getX(),at.getZ())||Math.abs(pos.y-mob.getY())>1.5
            ||(!withdrawn&&pos.distanceToSqr(mob.position())>(MELEE-.20)*(MELEE-.20)))return null;
        var center=FloorLayout.center(group.floor());var anchor=ScoutingTrip.gatePoint(group.floor(),m.gate(),24);
        if(Math.hypot(pos.x-center.x()-anchor.x(),pos.z-center.z()-anchor.z())>16)return null;
        if(!level.noCollision(npc,npc.getBoundingBox().move(pos.subtract(npc.position()))))return null;
        if(!withdrawn){
            var ray=level.clip(new ClipContext(pos.add(0,npc.getEyeHeight(),0),
                mob.position().add(0,mob.getBbHeight()*.55,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,npc));
            if(ray.getType()!=HitResult.Type.MISS)return null;
        }
        return pos;
    }
    private static Vec3 position(ServerLevel level,CityNpc npc,NpcPartyBook.Party group,PartyRecon.Mission m,Mob mob,Cover cover){
        var inward=direction(m);int slot=group.members().indexOf(npc.getUUID());
        int role=cover==null?0:cover.wounded().equals(npc.getUUID())?1:cover.protector().equals(npc.getUUID())?2:0;
        long tick=level.getGameTime();var cached=APPROACHES.get(npc);
        if(cached!=null&&cached.quarry().equals(mob.getUUID())&&cached.survey()==m.since()&&cached.role()==role
            &&cached.quarryAt().distanceToSqr(mob.position())<=1&&tick<cached.retryAt())return cached.position();
        var offsets=new ArrayList<PartyCombatTactics.Offset>();
        if(role==1){
            for(double radius:new double[]{5,4,3.5})for(double side:new double[]{0,1,-1}){
                offsets.add(new PartyCombatTactics.Offset(inward.x*radius-inward.z*side,inward.z*radius+inward.x*side));
            }
        }else{
            if(role==2)offsets.add(new PartyCombatTactics.Offset(inward.x*1.8,inward.z*1.8));
            offsets.addAll(PartyCombatTactics.candidates(slot,group.members().size(),inward.x,inward.z));
        }
        // Distinct real columns, bounded path searches. Reuse this assignment
        // until its retry window expires. No forced chunks or terrain edits.
        Set<BlockPos> columns=new HashSet<>();Vec3 result=null;int attempts=0;
        for(var offset:offsets){
            var pos=footing(level,npc,group,m,mob,mob.getX()+offset.x(),mob.getZ()+offset.z(),role==1);
            if(pos==null||!columns.add(BlockPos.containing(pos)))continue;
            boolean reserved=false;
            for(UUID id:group.members()){
                if(id.equals(npc.getUUID())||!(level.getEntity(id) instanceof CityNpc peer))continue;
                var other=APPROACHES.get(peer);
                if(other!=null&&other.quarry().equals(mob.getUUID())&&other.survey()==m.since()&&other.position()!=null
                    &&other.position().subtract(pos).horizontalDistanceSqr()<1.0){reserved=true;break;}
            }
            if(reserved)continue;
            if(npc.position().distanceToSqr(pos)<=.6){result=pos;break;}
            if(++attempts>6)break;
            var path=npc.getNavigation().createPath(BlockPos.containing(pos),0);
            if(path!=null&&path.canReach()){result=pos;break;}
        }
        APPROACHES.put(npc,new Approach(mob.getUUID(),m.since(),mob.position(),role,tick+40,result));
        if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info(
            "SAO_GROUP_APPROACH actor={} slot={} role={} actual={} quarry={} candidate={} paths={}",
            npc.getUUID(),slot,role,npc.position(),mob.position(),result,attempts);
        return result;
    }
    private static long epoch(ServerLevel level){return Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);}
    private static boolean arena(ServerLevel level,NpcPartyBook.Party group,PartyRecon.Mission mission,Entity e){
        if(e.level()!=level||!CityRules.hasRegionalSettlements(level)||CityRules.isSafeZone(level,e.getBlockX(),e.getBlockZ())
            ||FloorTravel.currentFloor(level,e.getBlockX(),e.getBlockZ())!=group.floor())return false;
        var center=FloorLayout.center(group.floor());var gate=ScoutingTrip.gatePoint(group.floor(),mission.gate(),24);
        int x=e.getBlockX()-center.x(),z=e.getBlockZ()-center.z();
        return ScoutingTrip.inRange(group.floor(),x,z)&&Math.hypot(x-gate.x(),z-gate.z())<=18;
    }
    private static boolean unclaimedByOutsider(NpcPartyBook.Party group,Mob mob){
        return (mob.getTarget()==null||group.members().contains(mob.getTarget().getUUID()))
            &&(mob.getLastHurtByMob()==null||group.members().contains(mob.getLastHurtByMob().getUUID()));
    }
    private static boolean validMob(ServerLevel level,NpcPartyBook.Party group,PartyRecon.Mission mission,Mob mob){
        return !DeveloperSwordTest.isDummy(mob)&&HuntService.allowedType(mob.getType())&&arena(level,group,mission,mob)&&unclaimedByOutsider(group,mob);
    }
    private static boolean allPresent(ServerLevel level,NpcPopulationData pop,NpcPartyBook.Party group,PartyRecon.Mission m,boolean rally){
        for(UUID id:group.members()){
            var s=pop.state(group.floor(),id);
            if(s==null||!(level.getEntity(id) instanceof CityNpc npc)||!npc.isAlive()||npc.originFloor()!=group.floor()
                ||!HuntContract.melee(s.profile())||!SwordCombat.supports(npc)||!arena(level,group,m,npc)
                ||s.needs().health()<35||s.needs().equipment()<20)return false;
            if(rally&&(!PartyHunt.ready(s)||!npc.matchesPlan(PartyRecon.plan(group,m,id))||!npc.atScheduledDestination()))return false;
        }
        return true;
    }
    /** Called for both outgoing authorized damage and the same quarry's
     * retaliation. Dead quarry is allowed for the final death callback. */
    public static boolean authorized(ServerLevel level,CityNpc actor,Mob mob){
        var pop=NpcPopulationData.get(level.getServer());var group=pop.party(actor.getUUID());var m=pop.partyRecon(actor.getUUID());
        return group!=null&&actor.isAlive()&&pop.ownsPartyQuarry(actor.getUUID(),mob.getUUID())
            &&epoch(level)-m.since()<PartyHunt.WINDOW_EPOCHS&&level.getDifficulty()!=Difficulty.PEACEFUL
            &&validMob(level,group,m,mob)&&allPresent(level,pop,group,m,false);
    }
    public static boolean tick(CityNpc npc,ServerLevel level){
        var pop=NpcPopulationData.get(level.getServer());var group=pop.party(npc.getUUID());var m=pop.partyRecon(npc.getUUID());
        if(group==null||m.phase()!=PartyRecon.Phase.SURVEY||m.abstractLeg()||level.getDifficulty()==Difficulty.PEACEFUL)return false;
        var h=pop.partyHunt(npc.getUUID());long now=epoch(level);
        if(h==null||!h.matches(group,m)){
            if(!group.leader().equals(npc.getUUID())||npc.tickCount%20!=0||now-m.since()>=PartyHunt.WINDOW_EPOCHS
                ||!allPresent(level,pop,group,m,true))return false;
            Mob quarry=NpcFieldDungeon.offer(level,npc,group,m);
            if(quarry!=null&&(!validMob(level,group,m,quarry)||!pop.openPartyHunt(group,quarry.getUUID(),now)))quarry=null;
            if(quarry==null)quarry=level.getEntitiesOfClass(Mob.class,npc.getBoundingBox().inflate(10),
                e->e.isAlive()&&validMob(level,group,m,e)&&npc.hasLineOfSight(e))
                .stream().sorted(Comparator.comparingDouble(npc::distanceToSqr)).limit(6)
                .filter(e->pop.openPartyHunt(group,e.getUUID(),now)).findFirst().orElse(null);
            if(quarry==null)return false;
            h=pop.partyHunt(npc.getUUID());
            if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_HUNT_OPEN group={} quarry={}",group.id(),quarry.getUUID());
        }
        if(!h.active())return NpcFieldDungeon.collect(npc,level,group,m,h);
        if(!(level.getEntity(h.quarry()) instanceof Mob mob)||!mob.isAlive()||!authorized(level,npc,mob)){
            var state=pop.state(group.floor(),npc.getUUID());
            boolean wounded=group.members().stream().map(id->pop.state(group.floor(),id)).anyMatch(s->s!=null&&s.needs().health()<35);
            pop.closePartyHunt(npc.getUUID(),wounded?PartyHunt.Status.RETREATED:PartyHunt.Status.EXPIRED);
            npc.getNavigation().stop();return false;
        }
        npc.focusPartyCombat(mob);
        var opening=opening(level,group,h);if(opening==null)return false;
        long tick=level.getGameTime();int slot=group.members().indexOf(npc.getUUID());
        var turn=PartyCombatTactics.expire(opening.turn(),group.members().size(),tick);
        var cover=cover(level,pop,group,mob);
        if(cover!=null&&group.members().get(turn.member()).equals(cover.wounded()))
            turn=PartyCombatTactics.yield(turn,group.members().size(),tick);
        if(turn!=opening.turn())storeOpening(level,group,h,turn);
        if(dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(npc)
            &&(dev.anjo7778.sao.compat.EpicNpcCombat.busy(npc)
                ||!(npc.onGround()||npc.isInLiquid()||npc.isPassenger()))){
            // Native action/hurt owns movement. EF can suspend serverAiStep
            // while this custom tick still runs; a temporary path failure here
            // is not evidence that the wounded member has no withdrawal route.
            // The live quarry, arena, deadline and critical-health checks above
            // still apply, and a wounded member has already yielded the turn.
            npc.getNavigation().stop();
            if(Boolean.getBoolean("sao.partyCombatProbe")&&npc.tickCount%20==0)
                com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_NATIVE_MOVEMENT_WAIT actor={} health={} busy={} onGround={} liquid={} passenger={}",
                    npc.getUUID(),npc.getHealth(),dev.anjo7778.sao.compat.EpicNpcCombat.busy(npc),npc.onGround(),npc.isInLiquid(),npc.isPassenger());
            return true;
        }
        boolean withdrawn=cover!=null&&cover.wounded().equals(npc.getUUID());
        var pos=position(level,npc,group,m,mob,cover);
        if(withdrawn&&pos==null){
            // Cannot safely cover a wounded member here. Use the existing
            // group retreat instead of falling back to pursuit.
            if(Boolean.getBoolean("sao.partyCombatProbe"))
                com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_COVER_UNREACHABLE actor={} health={} onGround={} liquid={} passenger={} position={} quarry={}",
                    npc.getUUID(),npc.getHealth(),npc.onGround(),npc.isInLiquid(),npc.isPassenger(),npc.position(),mob.position());
            pop.closePartyHunt(npc.getUUID(),PartyHunt.Status.RETREATED);
            npc.getNavigation().stop();return false;
        }
        boolean permit=!withdrawn&&turn.permits(slot,tick);
        if(Boolean.getBoolean("sao.partyCombatProbe")&&npc.tickCount%40==0)com.mojang.logging.LogUtils.getLogger().info(
            "SAO_GROUP_TURN actor={} owner={} permit={} distance={} los={} position={} formation={}",
            npc.getUUID(),group.members().get(turn.member()),permit,npc.distanceTo(mob),npc.hasLineOfSight(mob),npc.position(),pos);
        SwordCombat.npcStrike(npc,level,mob,HuntStyle.of(npc.boundProfile().combatClass()),pop,permit,pos,true,withdrawn);
        return true;
    }
    public static void afterDamage(LivingDamageEvent.Post event){
        if(!(event.getEntity() instanceof Mob mob)||!(mob.level() instanceof ServerLevel level)
            ||!(event.getSource().getEntity() instanceof CityNpc actor)||event.getSource().getDirectEntity()!=actor
            ||!Float.isFinite(event.getNewDamage())||event.getNewDamage()<=0||!authorized(level,actor,mob))return;
        if(dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(actor)
            &&!dev.anjo7778.sao.compat.EpicNpcCombat.nativeAttack(actor,event.getSource()))return;
        var pop=NpcPopulationData.get(level.getServer());var group=pop.party(actor.getUUID());var h=pop.partyHunt(actor.getUUID());
        if(group==null||h==null)return;
        boolean first=pop.recordPartyHit(actor.getUUID(),mob.getUUID());
        var opening=opening(level,group,h);
        if(opening!=null){
            var next=PartyCombatTactics.hit(opening.turn(),group.members().indexOf(actor.getUUID()),group.members().size(),level.getGameTime());
            if(next!=opening.turn())storeOpening(level,group,h,next);
        }
        if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info(
            "SAO_GROUP_REAL_HIT actor={} first={} damage={} quarryHealth={}",actor.getUUID(),first,event.getNewDamage(),mob.getHealth());
    }
    /** Fatal source and exact shared quarry have already been validated by
     * the death dispatcher. No simulated loot or currency is produced here. */
    public static void death(ServerLevel level,CityNpc actor,Mob mob,DamageSource source){
        if(source.getDirectEntity()!=actor||!authorized(level,actor,mob))return;
        var pop=NpcPopulationData.get(level.getServer());
        // Keep the genuine fatal contributor in the receipt before closing.
        // Post normally records this first; recordPartyHit is idempotent.
        pop.recordPartyHit(actor.getUUID(),mob.getUUID());
        if(pop.finishPartyHunt(actor.getUUID(),mob.getUUID())){
            var h=pop.partyHunt(actor.getUUID());
            NpcGearLoot.mark(mob,actor,h.contributors());
            if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_HUNT_KILLED quarry={} contributors={}",mob.getUUID(),h.contributors());
        }
    }
}
