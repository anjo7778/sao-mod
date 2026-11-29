package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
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
    private static Vec3 footing(ServerLevel level,CityNpc npc,NpcPartyBook.Party group,PartyRecon.Mission m,
                                Mob mob,double x,double z,boolean withdrawn){
        var at=ExpeditionGround.walkable(level,group.floor(),(int)Math.floor(x),(int)Math.floor(z));
        if(at==null)return null;
        Vec3 pos=new Vec3(at.getX()+.5,at.getY(),at.getZ()+.5);
        if(CityRules.isSafeZone(level,at.getX(),at.getZ())||Math.abs(pos.y-mob.getY())>1.25
            ||(!withdrawn&&pos.distanceToSqr(mob.position())>2.85*2.85))return null;
        var center=FloorLayout.center(group.floor());var anchor=ScoutingTrip.gatePoint(group.floor(),m.gate(),24);
        if(Math.hypot(pos.x-center.x()-anchor.x(),pos.z-center.z()-anchor.z())>16)return null;
        if(!level.noCollision(npc,npc.getBoundingBox().move(pos.subtract(npc.position()))))return null;
        return pos;
    }
    private static Vec3 position(ServerLevel level,CityNpc npc,NpcPartyBook.Party group,PartyRecon.Mission m,Mob mob,Cover cover){
        var inward=direction(m);int slot=group.members().indexOf(npc.getUUID());
        if(cover!=null&&cover.wounded().equals(npc.getUUID())){
            // Withdraw behind a healthy ally, without forced targeting or immunity.
            for(double radius:new double[]{5,4,3.5}){
                var pos=footing(level,npc,group,m,mob,mob.getX()+inward.x*radius,mob.getZ()+inward.z*radius,true);
                if(pos!=null)return pos;
            }
        }
        if(cover!=null&&cover.protector().equals(npc.getUUID())){
            var pos=footing(level,npc,group,m,mob,mob.getX()+inward.x*1.8,mob.getZ()+inward.z*1.8,false);
            if(pos!=null)return pos;
        }
        var offset=PartyCombatTactics.flank(slot,group.members().size(),inward.x,inward.z);
        for(double scale:new double[]{1,.8,1.2}){
            var pos=footing(level,npc,group,m,mob,mob.getX()+offset.x()*scale,mob.getZ()+offset.z()*scale,false);
            if(pos!=null)return pos;
        }
        return null;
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
            var quarry=level.getEntitiesOfClass(Mob.class,npc.getBoundingBox().inflate(10),
                e->e.isAlive()&&validMob(level,group,m,e)&&npc.hasLineOfSight(e))
                .stream().sorted(Comparator.comparingDouble(npc::distanceToSqr)).limit(6)
                .filter(e->pop.openPartyHunt(group,e.getUUID(),now)).findFirst().orElse(null);
            if(quarry==null)return false;
            h=pop.partyHunt(npc.getUUID());
            if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_HUNT_OPEN group={} quarry={}",group.id(),quarry.getUUID());
        }
        if(!h.active())return false;
        if(!(level.getEntity(h.quarry()) instanceof Mob mob)||!mob.isAlive()||!authorized(level,npc,mob)){
            var state=pop.state(group.floor(),npc.getUUID());
            boolean wounded=group.members().stream().map(id->pop.state(group.floor(),id)).anyMatch(s->s!=null&&s.needs().health()<35);
            pop.closePartyHunt(npc.getUUID(),wounded?PartyHunt.Status.RETREATED:PartyHunt.Status.EXPIRED);
            npc.getNavigation().stop();return false;
        }
        npc.getLookControl().setLookAt(mob,30,30);
        var opening=opening(level,group,h);if(opening==null)return false;
        long tick=level.getGameTime();int slot=group.members().indexOf(npc.getUUID());
        var turn=PartyCombatTactics.expire(opening.turn(),group.members().size(),tick);
        var cover=cover(level,pop,group,mob);
        if(cover!=null&&group.members().get(turn.member()).equals(cover.wounded()))
            turn=PartyCombatTactics.yield(turn,group.members().size(),tick);
        if(turn!=opening.turn())storeOpening(level,group,h,turn);
        boolean withdrawn=cover!=null&&cover.wounded().equals(npc.getUUID());
        var pos=position(level,npc,group,m,mob,cover);
        boolean permit=!withdrawn&&turn.permits(slot,tick);
        SwordCombat.npcStrike(npc,level,mob,HuntStyle.of(npc.boundProfile().combatClass()),pop,permit,pos,true);
        return true;
    }
    public static void afterDamage(LivingDamageEvent.Post event){
        if(!(event.getEntity() instanceof Mob mob)||!(mob.level() instanceof ServerLevel level)
            ||!(event.getSource().getEntity() instanceof CityNpc actor)||event.getSource().getDirectEntity()!=actor
            ||!Float.isFinite(event.getNewDamage())||event.getNewDamage()<=0||!authorized(level,actor,mob))return;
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
        if(pop.finishPartyHunt(actor.getUUID(),mob.getUUID())){
            var h=pop.partyHunt(actor.getUUID());
            if(Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info("SAO_GROUP_HUNT_KILLED quarry={} contributors={}",mob.getUUID(),h.contributors());
        }
    }
}
