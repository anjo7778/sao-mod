package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import java.util.*;

/** Only the actual drop event of a successfully closed hunt is eligible.
 * Never scans player containers, synthesizes equipment, or claims player kills. */
public final class NpcGearLoot {
    private static final String KEY="sao_gear_drop_claim";
    private NpcGearLoot(){}
    static void mark(Mob mob,CityNpc killer,Collection<UUID> contributors){
        var tag=new CompoundTag();
        tag.putUUID("killer",killer.getUUID());tag.putLong("tick",mob.level().getGameTime());
        var list=new ListTag();
        contributors.stream().distinct().sorted().limit(4).forEach(id->list.add(StringTag.valueOf(id.toString())));
        tag.put("contributors",list);mob.getPersistentData().put(KEY,tag);
    }
    static boolean markedFor(Mob mob,CityNpc killer,ServerLevel level){
        var tag=mob.getPersistentData().getCompound(KEY);
        return tag.hasUUID("killer")&&tag.getUUID("killer").equals(killer.getUUID())&&tag.getLong("tick")==level.getGameTime();
    }
    public static void drops(LivingDropsEvent event){
        if(event.isCanceled()||!(event.getEntity() instanceof Mob mob)||!(mob.level() instanceof ServerLevel level)
            ||!(event.getSource().getEntity() instanceof CityNpc killer))return;
        var persistent=mob.getPersistentData();
        if(!persistent.contains(KEY,Tag.TAG_COMPOUND))return;
        var claim=persistent.getCompound(KEY);persistent.remove(KEY);
        if(!claim.hasUUID("killer")||!claim.getUUID("killer").equals(killer.getUUID())
            ||claim.getLong("tick")!=level.getGameTime())return;
        var ids=claim.getList("contributors",Tag.TAG_STRING);
        var actors=new ArrayList<CityNpc>();
        for(int i=0;i<ids.size();i++){
            try{
                var id=UUID.fromString(ids.getString(i));
                if(level.getEntity(id) instanceof CityNpc actor&&actor.isAlive()&&actor.boundAdventurer()
                    &&actor.originFloor()==killer.originFloor()&&actor.distanceToSqr(mob)<=144)actors.add(actor);
            }catch(IllegalArgumentException ignored){}
        }
        if(actors.isEmpty())return;
        var pop=NpcPopulationData.get(level.getServer());
        int cursor=0;
        for(var iterator=event.getDrops().iterator();iterator.hasNext();){
            var drop=iterator.next();
            if(!NpcGearRules.equipment(drop.getItem()))continue;
            for(int offset=0;offset<actors.size();offset++){
                int index=(cursor+offset)%actors.size();var actor=actors.get(index);
                if(pop.acceptGearDrop(actor.originFloor(),actor.getUUID(),drop.getItem())){
                    iterator.remove();drop.discard();actor.updateDisplayItem();cursor=(index+1)%actors.size();break;
                }
            }
        }
    }
}
