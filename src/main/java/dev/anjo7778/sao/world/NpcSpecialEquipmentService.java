package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.item.NativeSteelSword;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.NpcRoster.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import java.util.*;

final class NpcSpecialEquipmentService {
    record Order(Profile smith,NpcDailyPlan.Plan destination,NpcPopulationData.EnchantOrder enchant,ItemStack commissioned,int price){}
    private NpcSpecialEquipmentService(){}
    private static long epoch(ServerLevel level){return Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);}
    private static boolean available(ServerLevel level,Profile smith){
        var f=NpcForgeWorkshop.fixtures(smith);
        return level.hasChunkAt(f.anvil())&&CityRules.isSafeZone(level,f.anvil().getX(),f.anvil().getZ())
            &&level.getBlockState(f.anvil()).is(BlockTags.ANVIL);
    }
    private static ItemStack commissioned(ServerLevel level,Profile smith){
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,smith.id());
        var quality=MaterialRules.steelQuality(CharacterProgressData.get(level.getServer()).state(owner).mastery(CharacterProgress.Mastery.BLACKSMITHING));
        return NativeSteelSword.forged(quality,smith.id(),smith.name());
    }
    private static int quote(ItemStack sword){return 40+8*NativeSteelSword.quality(sword).ordinal();}
    private static boolean ingredients(List<ItemStack> stock){
        return ForgeService.take(stock,s->s.is(SaoItems.STEEL_INGOT.get()),2)&&ForgeService.take(stock,s->s.is(Items.STICK),1)
            &&ForgeService.take(stock,s->s.is(Items.COAL)||s.is(Items.CHARCOAL),1);
    }
    static Order offer(ServerLevel level,State buyer,boolean allowCommission){
        var p=buyer.profile();
        if(p.occupation()!=Occupation.ADVENTURER||buyer.needs().health()<35||buyer.needs().supplies()<35||NpcRoutine.resting(p,level.getDayTime()))return null;
        var pop=NpcPopulationData.get(level.getServer());
        if(pop.wallet(p).lastEpoch()>=epoch(level))return null;
        var cargo=NpcSupplyData.get(level.getServer()).cargo(p.id());
        if(cargo!=null&&(cargo.size()!=0||cargo.pickUses()<=NpcSupplyData.REPLACE_AT||cargo.axeUses()<=NpcSupplyData.REPLACE_AT))return null;
        var enchant=pop.enchantOrder(p);
        if(enchant==null&&!allowCommission)return null;
        for(var s:pop.roster(p.currentFloor()).stream().filter(v->v.profile().occupation()==Occupation.BLACKSMITH)
            .filter(v->NpcDailyPlan.at(v,level.getDayTime()).activity()==NpcDailyPlan.Activity.WORK)
            .sorted(Comparator.<State>comparingLong(v->{long dx=v.profile().workX()-p.homeX(),dz=v.profile().workZ()-p.homeZ();return dx*dx+dz*dz;}).thenComparing(v->v.profile().id())).toList()){
            var smith=s.profile();if(!available(level,smith))continue;
            var dest=new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,NpcDailyPlan.at(s,level.getDayTime()).destination());
            if(enchant!=null)return new Order(smith,dest,enchant,ItemStack.EMPTY,enchant.result().price());
            if(!allowCommission||!HuntContract.melee(p)||NativeSteelSword.needsNpcRepair(pop.blade(p.id())))continue;
            var f=NpcForgeWorkshop.fixtures(smith);
            if(!level.hasChunkAt(f.stock())||!level.hasChunkAt(f.furnace())||!(level.getBlockEntity(f.stock()) instanceof BarrelBlockEntity stock)
                ||!(level.getBlockEntity(f.furnace()) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity))continue;
            var sword=commissioned(level,smith);int price=quote(sword);
            if(pop.canUpgradeBlade(p,sword,price)&&ingredients(NpcForgeWorkshop.copy(stock)))return new Order(smith,dest,null,sword,price);
        }
        return null;
    }
    static boolean perform(CityNpc buyer,ServerLevel level,Order order){
        if(!buyer.matchesPlan(order.destination())||!buyer.atScheduledDestination()||!available(level,order.smith()))return false;
        if(!(level.getEntity(order.smith().id()) instanceof CityNpc smith)||!smith.isAlive()||smith.originFloor()!=buyer.originFloor()
            ||!smith.atScheduledDestination()||!smith.matchesPlan(new NpcDailyPlan.Plan(NpcDailyPlan.Activity.WORK,order.destination().destination()))
            ||buyer.distanceToSqr(smith)>36||!buyer.hasLineOfSight(smith)
            ||level.players().stream().anyMatch(p->p.containerMenu!=p.inventoryMenu&&p.distanceToSqr(smith)<400))return false;
        var pop=NpcPopulationData.get(level.getServer());boolean done;
        if(order.enchant()!=null){
            done=pop.settleEnchant(buyer.originFloor(),buyer.getUUID(),smith.getUUID(),order.enchant(),level.getDayTime(),epoch(level));
        }else{
            var f=NpcForgeWorkshop.fixtures(order.smith());
            if(!level.hasChunkAt(f.stock())||!CityRules.isSafeZone(level,f.stock().getX(),f.stock().getZ())
                ||!(level.getBlockEntity(f.stock()) instanceof BarrelBlockEntity stock)
                ||!level.hasChunkAt(f.furnace())||!(level.getBlockEntity(f.furnace()) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity))return false;
            var sword=commissioned(level,order.smith());
            if(!ItemStack.matches(sword,order.commissioned())||quote(sword)!=order.price())return false;
            var materials=NpcForgeWorkshop.copy(stock);
            if(!ingredients(materials)||!pop.buyGoods(buyer.originFloor(),buyer.getUUID(),smith.getUUID(),sword,order.price(),level.getDayTime(),epoch(level)))return false;
            NpcForgeWorkshop.apply(stock,materials);
            var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.NPC,smith.getUUID());
            CharacterProgressData.get(level.getServer()).craft(owner,Math.max(0,level.getServer().overworld().getGameTime()/24000),CharacterProgress.Mastery.BLACKSMITHING);
            done=true;
        }
        if(done){
            smith.swing(net.minecraft.world.InteractionHand.MAIN_HAND);buyer.updateDisplayItem();
            buyer.reviewMenu(new NpcMenuReview(NpcMenuReview.Kind.PURCHASE,(order.enchant()!=null?"Enchanted equipment":"Commissioned sword")+"|"+order.price()+" Col"));
        }
        return done;
    }
}
