package dev.anjo7778.sao.world;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.item.NativeSteelSword;
import dev.anjo7778.sao.item.SaoItems;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.NpcRoster.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.Container;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import java.util.*;

/** Only a physically present buyer and working local smith can transfer actual goods.
 * Existing Col wallet funds it; sale proceeds are persisted separately from repair receipts.
 * No abstract stock or offscreen gear awards. */
public final class NpcEquipmentService {
    private NpcEquipmentService(){}
    private record Offer(Profile seller,int slot,ItemStack item,int price,NpcDailyPlan.Plan destination,boolean repair){}
    private record ResaleOffer(Profile smith,NpcPopulationData.ResaleItem item,int price,NpcDailyPlan.Plan destination){}
    private static int price(ItemStack item){
        return item.is(SaoItems.STEEL_SWORD.get())?32+8*NativeSteelSword.quality(item).ordinal():12;
    }
    private static Item desired(ServerLevel level,State s,NpcPopulationData pop){
        var cargo=NpcSupplyData.get(level.getServer()).cargo(s.profile().id());
        if(cargo!=null){
            if(cargo.size()!=0)return null;
            if(cargo.pickUses()<=NpcSupplyData.REPLACE_AT)return Items.IRON_PICKAXE;
            if(cargo.axeUses()<=NpcSupplyData.REPLACE_AT)return Items.IRON_AXE;
        }
        if(!HuntContract.melee(s.profile()))return null;
        var blade=pop.blade(s.profile().id());
        if(blade.isEmpty())return SaoItems.STEEL_SWORD.get();
        return NativeSteelSword.needsNpcRepair(blade)?SaoItems.STEEL_INGOT.get():SaoItems.STEEL_SWORD.get();
    }
    private static Offer offer(ServerLevel level,State s){
        if(s.profile().occupation()!=Occupation.ADVENTURER||s.needs().health()<35||s.needs().supplies()<35
            ||NpcRoutine.resting(s.profile(),level.getDayTime()))return null;
        var pop=NpcPopulationData.get(level.getServer());var want=desired(level,s,pop);
        var cargo=NpcSupplyData.get(level.getServer()).cargo(s.profile().id());
        if(cargo!=null&&cargo.size()!=0||pop.wallet(s.profile()).col()<12)return null;
        boolean considerArmor=want==null||want==SaoItems.STEEL_SWORD.get()&&!pop.blade(s.profile().id()).isEmpty();
        // Scan only loaded actual smith workshops. Never generate chunks or plan fake stock.
        var choices=pop.roster(s.profile().currentFloor()).stream().filter(v->v.profile().occupation()==Occupation.BLACKSMITH)
            .filter(v->NpcDailyPlan.at(v,level.getDayTime()).activity()==NpcDailyPlan.Activity.WORK)
            .sorted(Comparator.<State>comparingLong(v->{long dx=v.profile().workX()-s.profile().homeX(),dz=v.profile().workZ()-s.profile().homeZ();return dx*dx+dz*dz;})
                .thenComparing(v->v.profile().id())).toList();
        Offer best=null,bestArmor=null,bestShield=null,bestAccessory=null;
        double bestArmorValue=0;
        for(var smith:choices){
            var fixtures=NpcForgeWorkshop.fixtures(smith.profile());
            boolean repair=want==SaoItems.STEEL_INGOT.get();
            var pos=repair?fixtures.stock():fixtures.output();
            if(repair&&(!level.hasChunkAt(fixtures.anvil())||!level.getBlockState(fixtures.anvil()).is(BlockTags.ANVIL)))continue;
            if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof BarrelBlockEntity stock))continue;
            var dest=NpcDailyPlan.at(smith,level.getDayTime()).destination();
            for(int i=0;i<stock.getContainerSize();i++){
                var item=stock.getItem(i);
                if(considerArmor&&item.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem accessory){
                    if(bestAccessory==null&&pop.canBuyAccessory(s.profile(),item,accessory.price()))bestAccessory=new Offer(smith.profile(),i,item.copy(),accessory.price(),new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,dest),false);
                    continue;
                }
                if(considerArmor&&item.getItem() instanceof ShieldItem){
                    if(bestShield==null&&pop.canBuyShield(s.profile(),item,20))bestShield=new Offer(smith.profile(),i,item.copy(),20,new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,dest),false);
                    continue;
                }
                if(considerArmor&&NpcArmorChoice.slot(item)!=null){
                    int armorPrice=NpcArmorChoice.price(item);
                    if(pop.canBuyArmor(s.profile(),item,armorPrice)){
                        var current=pop.armor(s.profile().id(),NpcArmorChoice.slot(item));
                        double score=(NpcArmorChoice.value(item)-NpcArmorChoice.value(current))/armorPrice;
                        if(score>bestArmorValue){bestArmorValue=score;bestArmor=new Offer(smith.profile(),i,item.copy(),armorPrice,new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,dest),false);}
                    }
                    continue;
                }
                if(want==null||!item.is(want)||item.isEmpty()||(!repair&&(item.getCount()!=1||item.getDamageValue()!=0)))continue;
                int price=repair?NativeSteelSword.NPC_REPAIR_PRICE:price(item);
                if(pop.wallet(s.profile()).col()<price+12)continue;
                if(want==SaoItems.STEEL_SWORD.get()&&!pop.canUpgradeBlade(s.profile(),item,price))continue;
                var candidate=new Offer(smith.profile(),i,item.copy(),price,new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,dest),repair);
                if(want!=SaoItems.STEEL_SWORD.get())return candidate;
                if(best==null||NativeSteelSword.quality(item).ordinal()>NativeSteelSword.quality(best.item()).ordinal())best=candidate;
            }
        }
        return best!=null?best:bestArmor!=null?bestArmor:bestShield!=null?bestShield:bestAccessory;
    }
    private static ResaleOffer resale(ServerLevel level,State s){
        if(s.profile().occupation()!=Occupation.ADVENTURER||s.needs().health()<35||NpcRoutine.resting(s.profile(),level.getDayTime()))return null;
        var pop=NpcPopulationData.get(level.getServer());
        long epoch=Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        var item=pop.resaleCandidate(s.profile(),epoch);if(item==null)return null;
        int price=NpcGearRules.resalePrice(item.stack());
        for(var smith:pop.roster(s.profile().currentFloor()).stream().filter(v->v.profile().occupation()==Occupation.BLACKSMITH)
            .filter(v->NpcDailyPlan.at(v,level.getDayTime()).activity()==NpcDailyPlan.Activity.WORK)
            .sorted(Comparator.<State>comparingLong(v->{long dx=v.profile().workX()-s.profile().homeX(),dz=v.profile().workZ()-s.profile().homeZ();return dx*dx+dz*dz;}).thenComparing(v->v.profile().id())).toList()){
            if(pop.supplierBudget(smith.profile().id())<price)continue;
            var pos=NpcForgeWorkshop.fixtures(smith.profile()).output();
            if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof BarrelBlockEntity stock)||!NpcForgeWorkshop.insert(NpcForgeWorkshop.copy(stock),item.stack()))continue;
            var dest=NpcDailyPlan.at(smith,level.getDayTime()).destination();
            return new ResaleOffer(smith.profile(),item,price,new NpcDailyPlan.Plan(NpcDailyPlan.Activity.PREPARE,dest));
        }
        return null;
    }
    public static NpcDailyPlan.Plan plan(ServerLevel level,State s){
        var offer=offer(level,s);
        if(urgent(s,level,offer))return offer.destination();
        var special=NpcSpecialEquipmentService.offer(level,s,offer==null);
        if(special!=null)return special.destination();
        var sale=resale(level,s);if(sale!=null)return sale.destination();
        return offer==null?null:offer.destination();
    }
    private static boolean urgent(State s,ServerLevel level,Offer offer){
        if(offer==null)return false;
        return offer.repair()||offer.item().is(Items.IRON_PICKAXE)||offer.item().is(Items.IRON_AXE)
            ||offer.item().is(SaoItems.STEEL_SWORD.get())&&NpcPopulationData.get(level.getServer()).blade(s.profile().id()).isEmpty();
    }
    private static boolean sell(CityNpc actor,ServerLevel level,ResaleOffer sale,NpcPopulationData pop){
        if(!actor.matchesPlan(sale.destination())||!actor.atScheduledDestination())return false;
        if(!(level.getEntity(sale.smith().id()) instanceof CityNpc smith)||!smith.isAlive()||smith.originFloor()!=actor.originFloor()
            ||!smith.atScheduledDestination()||!smith.matchesPlan(new NpcDailyPlan.Plan(NpcDailyPlan.Activity.WORK,sale.destination().destination()))
            ||actor.distanceToSqr(smith)>36||!actor.hasLineOfSight(smith))return false;
        var pos=NpcForgeWorkshop.fixtures(sale.smith()).output();
        if(!level.hasChunkAt(pos)||!CityRules.isSafeZone(level,pos.getX(),pos.getZ())||!(level.getBlockEntity(pos) instanceof BarrelBlockEntity stock)
            ||level.players().stream().anyMatch(p->p.containerMenu!=p.inventoryMenu&&p.distanceToSqr(smith)<400))return false;
        var updated=NpcForgeWorkshop.copy(stock);
        if(!NpcForgeWorkshop.insert(updated,sale.item().stack()))return false;
        long epoch=Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        if(!pop.settleResale(actor.originFloor(),actor.getUUID(),smith.getUUID(),sale.item(),sale.price(),level.getDayTime(),epoch))return false;
        NpcForgeWorkshop.apply(stock,updated);
        actor.reviewMenu(new NpcMenuReview(NpcMenuReview.Kind.PURCHASE,"Sold "+sale.item().stack().getHoverName().getString()+"|"+sale.price()+" Col"));
        return true;
    }
    public static boolean tick(CityNpc buyer,ServerLevel level){
        if(!buyer.boundAdventurer()||!buyer.isAlive()||!CityRules.hasRegionalSettlements(level))return false;
        var pop=NpcPopulationData.get(level.getServer());var s=pop.state(buyer.originFloor(),buyer.getUUID());
        var sim=AdventureSimulationData.get(level.getServer());
        if(s==null||sim.journey(s).active()||sim.trip(s)!=null&&sim.trip(s).active())return false;
        var offer=offer(level,s);
        if(!urgent(s,level,offer)){
            var special=NpcSpecialEquipmentService.offer(level,s,offer==null);
            if(special!=null)return NpcSpecialEquipmentService.perform(buyer,level,special);
            var sale=resale(level,s);if(sale!=null)return sell(buyer,level,sale,pop);
        }
        if(offer==null||!buyer.matchesPlan(offer.destination())||!buyer.atScheduledDestination())return false;
        if(!(level.getEntity(offer.seller().id()) instanceof CityNpc smith)||!smith.isAlive()
            ||smith.originFloor()!=buyer.originFloor()||!smith.atScheduledDestination()
            ||!smith.matchesPlan(new NpcDailyPlan.Plan(NpcDailyPlan.Activity.WORK,offer.destination().destination()))
            ||buyer.distanceToSqr(smith)>36||!buyer.hasLineOfSight(smith))return false;
        var fixtures=NpcForgeWorkshop.fixtures(offer.seller());
        var pos=offer.repair()?fixtures.stock():fixtures.output();
        if(offer.repair()&&(!level.hasChunkAt(fixtures.anvil())||!CityRules.isSafeZone(level,fixtures.anvil().getX(),fixtures.anvil().getZ())
            ||!level.getBlockState(fixtures.anvil()).is(BlockTags.ANVIL)))return false;
        if(!level.hasChunkAt(pos)||!CityRules.isSafeZone(level,pos.getX(),pos.getZ())
            ||!(level.getBlockEntity(pos) instanceof BarrelBlockEntity stock)
            ||!ItemStack.matches(stock.getItem(offer.slot()),offer.item())
            ||level.players().stream().anyMatch(p->p.containerMenu!=p.inventoryMenu&&p.distanceToSqr(smith)<400))return false;
        long epoch=Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        if(offer.repair()){
            if(!repairFromStock(pop,buyer.originFloor(),buyer.getUUID(),smith.getUUID(),stock,offer.slot(),offer.item(),level.getDayTime(),epoch))return false;
            smith.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            buyer.updateDisplayItem();
            buyer.reviewMenu(new NpcMenuReview(NpcMenuReview.Kind.PURCHASE,"Sword repaired|"+offer.price()+" Col"));
            return true;
        }
        var supplies=NpcSupplyData.get(level.getServer());var cargo=supplies.cargo(buyer.getUUID());
        NpcSupplyData.Cargo replacement=null;
        if(offer.item().is(Items.IRON_PICKAXE)||offer.item().is(Items.IRON_AXE)){
            if(cargo==null||cargo.size()!=0)return false;
            var r=offer.item().is(Items.IRON_AXE)?GateProspects.Resource.DEADWOOD:GateProspects.Resource.IRON;
            int remaining=offer.item().getMaxDamage()-offer.item().getDamageValue();
            try{replacement=cargo.replacement(r,remaining);}catch(IllegalArgumentException noNeed){return false;}
        }
        if(!pop.buyGoods(buyer.originFloor(),buyer.getUUID(),smith.getUUID(),offer.item(),offer.price(),level.getDayTime(),epoch))return false;
        stock.removeItemNoUpdate(offer.slot());stock.setChanged();
        if(replacement!=null)supplies.store(buyer.getUUID(),replacement);
        buyer.updateDisplayItem();
        buyer.reviewMenu(new NpcMenuReview(NpcMenuReview.Kind.PURCHASE,offer.item().getHoverName().getString()+"|"+offer.price()+" Col"));
        return true;
    }
    /** Avoid consuming the final steel ingot for other production while a qualified,
     * physically present repair customer can transact this epoch. No distant reservation. */
    static boolean readyRepairCustomer(CityNpc smith,ServerLevel level){
        var pop=NpcPopulationData.get(level.getServer());
        long epoch=Math.max(0,level.getServer().overworld().getGameTime()/AdventureProgress.EPOCH_TICKS);
        var sim=AdventureSimulationData.get(level.getServer());
        for(var buyer:level.getEntitiesOfClass(CityNpc.class,smith.getBoundingBox().inflate(6),n->n.boundAdventurer()&&n.isAlive())){
            if(buyer.originFloor()!=smith.originFloor()||buyer.distanceToSqr(smith)>36||!buyer.hasLineOfSight(smith)
                ||!buyer.atScheduledDestination())continue;
            var s=pop.state(buyer.originFloor(),buyer.getUUID());
            if(s==null||!NativeSteelSword.needsNpcRepair(pop.blade(buyer.getUUID()))
                ||pop.wallet(s.profile()).lastEpoch()>=epoch||sim.journey(s).active()
                ||sim.trip(s)!=null&&sim.trip(s).active())continue;
            var offer=offer(level,s);
            if(offer!=null&&offer.repair()&&offer.seller().id().equals(smith.getUUID())&&buyer.matchesPlan(offer.destination()))return true;
        }
        return false;
    }
    /** Server-thread transaction on the designated workshop input stock.
     * The caller establishes physical presence, fixtures and exclusive access. */
    static boolean repairFromStock(NpcPopulationData pop,long floor,UUID buyer,UUID seller,Container stock,int slot,ItemStack expected,long time,long epoch){
        if(slot<0||slot>=stock.getContainerSize()||expected==null||expected.isEmpty()
            ||!expected.is(SaoItems.STEEL_INGOT.get())||!ItemStack.matches(stock.getItem(slot),expected))return false;
        var after=expected.copy();after.shrink(1);
        var blade=pop.blade(buyer);
        if(!pop.repairBlade(floor,buyer,seller,blade,time,epoch))return false;
        stock.setItem(slot,after);stock.setChanged();return true;
    }
}
