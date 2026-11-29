package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;

/** Integration boundary for generated dungeon content. The future authoritative
 * dungeon-clear service must authorize its exact generated cache. This class
 * never infers ownership from an arbitrary chest or creates treasure. */
final class NpcDungeonLoot {
    private static final String KEY="sao_dungeon_cache";
    private NpcDungeonLoot(){}
    static boolean markGenerated(BlockEntity cache,UUID dungeon){
        if(!(cache instanceof Container)||dungeon==null||cache.getPersistentData().contains(KEY))return false;
        var tag=new CompoundTag();tag.putUUID("dungeon",dungeon);cache.getPersistentData().put(KEY,tag);cache.setChanged();return true;
    }
    static boolean authorizeCleared(BlockEntity cache,UUID dungeon,Collection<UUID> contributors){
        if(!(cache instanceof Container)||dungeon==null||contributors==null||contributors.isEmpty()||contributors.size()>64)return false;
        var tag=cache.getPersistentData().getCompound(KEY);
        if(!tag.hasUUID("dungeon")||!tag.getUUID("dungeon").equals(dungeon)||tag.contains("contributors"))return false;
        var list=new ListTag();contributors.stream().distinct().sorted().forEach(id->list.add(StringTag.valueOf(id.toString())));
        tag.put("contributors",list);cache.getPersistentData().put(KEY,tag);cache.setChanged();return true;
    }
    static boolean matchesCache(BlockEntity cache,UUID dungeon){
        if(!(cache instanceof Container)||dungeon==null)return false;
        var tag=cache.getPersistentData().getCompound(KEY);
        return tag.hasUUID("dungeon")&&tag.getUUID("dungeon").equals(dungeon);
    }
    static ItemStack assign(ItemStack reward,UUID dungeon,UUID actor){
        var item=reward.copy();
        var custom=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var claim=new CompoundTag();claim.putUUID("dungeon",dungeon);claim.putUUID("actor",actor);
        custom.put("sao_dungeon_reward",claim);item.set(DataComponents.CUSTOM_DATA,CustomData.of(custom));return item;
    }
    private static boolean assigned(ItemStack stack,UUID dungeon,UUID actor){
        if(!NpcGearRules.equipment(stack))return false;
        var claim=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound("sao_dungeon_reward");
        return claim.hasUUID("dungeon")&&claim.hasUUID("actor")&&claim.getUUID("dungeon").equals(dungeon)&&claim.getUUID("actor").equals(actor);
    }
    static boolean pending(ServerLevel level,BlockPos position,UUID dungeon,UUID actor){
        if(!level.hasChunkAt(position))return false;
        var cache=level.getBlockEntity(position);
        if(!(cache instanceof Container stock)||!matchesCache(cache,dungeon))return false;
        for(int i=0;i<stock.getContainerSize();i++)if(assigned(stock.getItem(i),dungeon,actor))return true;
        return false;
    }
    static boolean collect(ServerLevel level,CityNpc actor,BlockPos position,UUID dungeon){
        if(actor==null||dungeon==null||!actor.isAlive()||!actor.boundAdventurer()||actor.level()!=level
            ||!level.hasChunkAt(position)||actor.distanceToSqr(position.getX()+.5,position.getY()+.5,position.getZ()+.5)>16
            ||CityRules.isSafeZone(level,position.getX(),position.getZ())
            ||FloorTravel.currentFloor(level,position.getX(),position.getZ())!=actor.originFloor()
            ||level.players().stream().anyMatch(p->p.containerMenu!=p.inventoryMenu&&p.distanceToSqr(actor)<400))return false;
        var cache=level.getBlockEntity(position);
        if(!(cache instanceof Container stock))return false;
        var tag=cache.getPersistentData().getCompound(KEY);
        if(!tag.hasUUID("dungeon")||!tag.getUUID("dungeon").equals(dungeon))return false;
        var ids=tag.getList("contributors",Tag.TAG_STRING);boolean permitted=false;
        for(int i=0;i<ids.size();i++)if(ids.getString(i).equals(actor.getUUID().toString()))permitted=true;
        if(!permitted)return false;
        if(!transferAssigned(NpcPopulationData.get(level.getServer()),actor.originFloor(),actor.getUUID(),stock,dungeon))return false;
        actor.updateDisplayItem();return true;
    }
    static boolean transferAssigned(NpcPopulationData pop,long floor,UUID actor,Container stock,UUID dungeon){
        for(int i=0;i<stock.getContainerSize();i++){
            var stack=stock.getItem(i);
            if(!assigned(stack,dungeon,actor)||!pop.acceptGearDrop(floor,actor,stack))continue;
            stock.removeItemNoUpdate(i);stock.setChanged();return true;
        }
        return false;
    }
    /** Test-only exact transfer fixture; gameplay uses the assigned path above. */
    static boolean transfer(NpcPopulationData pop,long floor,UUID actor,Container stock){
        for(int i=0;i<stock.getContainerSize();i++){
            ItemStack stack=stock.getItem(i);
            if(!NpcGearRules.equipment(stack)||!pop.acceptGearDrop(floor,actor,stack))continue;
            stock.removeItemNoUpdate(i);stock.setChanged();return true;
        }
        return false;
    }
}
