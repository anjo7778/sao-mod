package dev.anjo7778.sao.world;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.compat.EpicNpcCombat;
import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.simulation.HuntStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import java.util.Map;
import java.util.WeakHashMap;

/** Existing hunt decisions feed Epic Fight's native humanoid sword executor.
 * Navigation chooses an actual attack position; no SAO timer, synthetic damage,
 * attack movement, animation or stamina controller participates in this path. */
public final class NativeNpcCombat {
    // Same approach threshold as the pinned HUMANOID_ONEHAND_TOOLS behavior.
    // This is an AI decision distance, not a replacement for the native collider.
    private static final double APPROACH_DISTANCE = 2.0;
    public record Observation(long starts,long hits,long wearTransactions,double damage) {}
    private static final Observation EMPTY=new Observation(0,0,0,0);
    private static final Map<CityNpc,Observation> OBSERVED=new WeakHashMap<>();
    private static final Map<CityNpc,Long> LAST_PAID_ATTACK=new WeakHashMap<>();
    private NativeNpcCombat() {}

    /** Read-only, bounded by represented NPC lifetime; never grants progression. */
    public static Observation observation(CityNpc npc){return OBSERVED.getOrDefault(npc,EMPTY);}

    public static void tick(CityNpc npc,ServerLevel level,Mob victim,HuntStyle style,NpcPopulationData pop,
                            boolean mayStart,Vec3 formation,boolean group,boolean withdrawing){
        if(!CombatBackend.npcUsesEpicFight(npc))return;
        if(style==null||style.ranged||!SwordCombat.supports(npc)
            ||!HuntService.authorizedMelee(level,npc,victim)||!EpicNpcCombat.ready(npc)){
            EpicNpcCombat.cancel(npc);npc.getNavigation().stop();return;
        }
        // An accepted native action retains its own windup/recovery. Party
        // turns and withdrawal only decide whether another action may begin.
        if(EpicNpcCombat.busy(npc)){npc.getNavigation().stop();return;}
        npc.getLookControl().setLookAt(victim,30,30);
        boolean inReach=npc.distanceToSqr(victim)<=APPROACH_DISTANCE*APPROACH_DISTANCE
            &&Math.abs(npc.getY()-victim.getY())<=npc.getEyeHeight()&&npc.hasLineOfSight(victim);
        if(group&&formation!=null&&npc.position().distanceToSqr(formation)>1.0
            &&(withdrawing||!mayStart||!inReach)){
            approach(npc,formation,style.speed);return;
        }
        if(withdrawing){npc.getNavigation().stop();return;}
        if(!inReach){
            if(npc.tickCount%10==0){
                if(group&&formation!=null&&npc.position().distanceToSqr(formation)>0.25)
                    approach(npc,formation,style.speed);
                else npc.getNavigation().moveTo(victim,style.speed);
            }
            return;
        }
        npc.getNavigation().stop();
        if(!mayStart||npc.tickCount%4!=0)return;
        var held=npc.getMainHandItem();
        boolean owned=held.is(SaoItems.STEEL_SWORD.get())&&ItemStack.matches(held,pop.blade(npc.getUUID()));
        var attack=npc.getAttribute(Attributes.ATTACK_DAMAGE);
        if(attack!=null)attack.setBaseValue(owned?1.0:style.baseAttack);
        if(EpicNpcCombat.startAttack(npc,victim)){
            var old=observation(npc);
            OBSERVED.put(npc,new Observation(old.starts()+1,old.hits(),old.wearTransactions(),old.damage()));
        }
    }

    private static void approach(CityNpc npc,Vec3 formation,double speed){
        if(npc.tickCount%10!=0)return;
        var navigation=npc.getNavigation();var goal=BlockPos.containing(formation);
        var existing=navigation.getPath();
        if(existing!=null&&!navigation.isDone()&&existing.getTarget().equals(goal))return;
        var path=navigation.createPath(goal,0);
        if(path!=null&&path.canReach())navigation.moveTo(path,speed);
    }

    /** Persist one durability transaction only after actual positive native
     * health loss. Fatal hits are included even if death already settled a hunt. */
    public static void afterDamage(LivingDamageEvent.Post event){
        if(!(event.getEntity() instanceof Mob victim)||!(victim.level() instanceof ServerLevel level)
            ||!(event.getSource().getEntity() instanceof CityNpc npc)
            ||!CombatBackend.npcUsesEpicFight(npc)
            ||!EpicNpcCombat.nativeAttack(npc,event.getSource())
            ||!Float.isFinite(event.getNewDamage())||event.getNewDamage()<=0)return;
        long serial=EpicNpcCombat.attackSerial(npc);
        if(serial<=LAST_PAID_ATTACK.getOrDefault(npc,0L))return;
        LAST_PAID_ATTACK.put(npc,serial);
        var held=EpicNpcCombat.usedWeapon(npc,event.getSource());
        var pop=NpcPopulationData.get(level.getServer());
        boolean worn=held.is(SaoItems.STEEL_SWORD.get())&&ItemStack.matches(held,pop.blade(npc.getUUID()))
            &&pop.wearBlade(npc.getUUID(),held,level);
        if(worn)npc.updateDisplayItem();
        if(victim.isAlive()&&victim.getTarget()==null)victim.setTarget(npc);
        var old=observation(npc);
        OBSERVED.put(npc,new Observation(old.starts(),old.hits()+1,old.wearTransactions()+(worn?1:0),old.damage()+event.getNewDamage()));
        if(Boolean.getBoolean("sao.nativeNpcProbe"))com.mojang.logging.LogUtils.getLogger().info(
            "SAO_NATIVE_NPC_REAL_HIT actor={} serial={} damage={} owned_wear={}",npc.getUUID(),serial,event.getNewDamage(),worn);
    }
}
