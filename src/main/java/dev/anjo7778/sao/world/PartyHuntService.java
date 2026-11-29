package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.simulation.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import java.util.*;

/** Physical cooperative melee encounters only. Both the solo hunt service
 * and sword controller retain their authority; no second damage engine. */
public final class PartyHuntService{
    private PartyHuntService(){}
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
        SwordCombat.npcStrike(npc,level,mob,HuntStyle.of(npc.boundProfile().combatClass()),pop);
        return true;
    }
    public static void afterDamage(LivingDamageEvent.Post event){
        if(!(event.getEntity() instanceof Mob mob)||!(mob.level() instanceof ServerLevel level)
            ||!(event.getSource().getEntity() instanceof CityNpc actor)||event.getSource().getDirectEntity()!=actor
            ||!Float.isFinite(event.getNewDamage())||event.getNewDamage()<=0||!authorized(level,actor,mob))return;
        NpcPopulationData.get(level.getServer()).recordPartyHit(actor.getUUID(),mob.getUUID());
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
