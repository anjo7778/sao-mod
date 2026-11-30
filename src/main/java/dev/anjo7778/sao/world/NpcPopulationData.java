package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.AdventurerMind.*;
import dev.anjo7778.sao.simulation.NpcRoster.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.*;

/** Persistent authoritative profiles of visited capitals; nearby entities are temporary projections. */
public final class NpcPopulationData extends SavedData {
    private static final Factory<NpcPopulationData> FACTORY=new Factory<>(NpcPopulationData::new,NpcPopulationData::load,null);
    private final NavigableMap<Long,LinkedHashMap<UUID,State>> floors=new TreeMap<>();
    private record Region(long floor,RegionalSettlements.Kind kind){}
    private final Map<Region,LinkedHashMap<UUID,State>> regions=new LinkedHashMap<>();
    private final Map<UUID,AdventurerMarket.Wallet> wallets=new HashMap<>();
    private final Map<UUID,AdventurerMarket.Shop> shops=new HashMap<>();
    private final Map<UUID,net.minecraft.world.item.ItemStack> blades=new HashMap<>();
    private final Map<UUID,List<net.minecraft.world.item.ItemStack>> spareBlades=new HashMap<>();
    private static final int MAX_SPARE_BLADES=4;
    private final Map<UUID,EnumMap<EquipmentSlot,ItemStack>> ownedArmor=new HashMap<>();
    private final Map<UUID,List<ItemStack>> spareArmor=new HashMap<>();
    private static final int MAX_SPARE_ARMOR=12;
    private static final int MAX_EXTRA_GEAR=24;
    private final Map<UUID,List<ItemStack>> extraGear=new HashMap<>();
    private final Map<UUID,Integer> lootedGear=new HashMap<>();
    private final Map<UUID,Integer> goodsReceipts=new HashMap<>();
    private final Map<UUID,Integer> supplierPayments=new HashMap<>();
    private final Map<UUID,Integer> resalePayments=new HashMap<>();
    private final Map<UUID,Long> lastResaleEpoch=new HashMap<>();
    private final Map<UUID,String> appearances=new HashMap<>();
    private final NpcPartyBook parties=new NpcPartyBook();
    private final Map<UUID,PartyRecon.Mission> partyRecons=new HashMap<>();
    private final Map<UUID,PartyHunt> partyHunts=new HashMap<>();
    private final Map<UUID,UUID> partyQuarryClaims=new HashMap<>();
    public PartyHunt partyHunt(UUID actor){
        var group=party(actor);return group==null?null:partyHunts.get(group.id());
    }
    public boolean openPartyHunt(NpcPartyBook.Party group,UUID quarry,long epoch){
        if(group==null||!group.equals(party(group.leader()))||quarryClaims.containsKey(quarry)||partyQuarryClaims.containsKey(quarry))return false;
        var mission=partyRecon(group.leader());var old=partyHunt(group.leader());
        var states=new ArrayList<State>();
        for(UUID member:group.members()){
            var solo=hunt(member);
            if(solo!=null&&solo.active())return false;
            states.add(state(group.floor(),member));
        }
        if(!PartyHunt.canOpen(group,mission,old,quarry,states,epoch))return false;
        partyHunts.put(group.id(),PartyHunt.open(group,mission,old,quarry));
        partyQuarryClaims.put(quarry,group.id());setDirty();return true;
    }
    public boolean ownsPartyQuarry(UUID actor,UUID quarry){
        var group=party(actor);var h=partyHunt(actor);
        return group!=null&&h!=null&&h.active()&&h.matches(group,partyRecon(actor))&&!partyRecon(actor).abstractLeg()
            &&h.quarry().equals(quarry)&&group.id().equals(partyQuarryClaims.get(quarry));
    }
    public boolean recordPartyHit(UUID actor,UUID quarry){
        if(!ownsPartyQuarry(actor,quarry))return false;
        var group=party(actor);var old=partyHunt(actor);var next=old.contribute(group,actor,quarry);
        if(next==old)return false;
        partyHunts.put(group.id(),next);setDirty();return true;
    }
    /** The service checks the real lethal entity event; no second kill credit
     * or reward for duplicate callbacks, absent actors or unrelated quarry. */
    public boolean finishPartyHunt(UUID actor,UUID quarry){
        if(!ownsPartyQuarry(actor,quarry))return false;
        var group=party(actor);var old=partyHunt(actor);var next=old.finish(group,actor,quarry);
        if(next==old)return false;
        // Close and settle in the same authoritative SavedData transaction.
        // Historical kills are never back-paid, nor can replayed death events
        // get here after the active claim was removed.
        var participants=new LinkedHashMap<UUID,AdventurerMarket.Wallet>();
        for(UUID id:next.contributors()){
            State s=state(group.floor(),id);
            if(s==null||!group.members().contains(id)||s.profile().occupation()!=Occupation.ADVENTURER)return false;
            participants.put(id,wallet(s.profile()));
        }
        var reward=AdventurerMarket.partyCommission(participants,treasury(group.floor()));
        var settled=next.withPaidCol(reward.paid());
        if(reward.paid()>0){
            wallets.putAll(reward.wallets());treasuries.put(group.floor(),reward.treasury());
        }
        partyHunts.put(group.id(),settled);partyQuarryClaims.remove(quarry,group.id());setDirty();return true;
    }
    public boolean closePartyHunt(UUID actor,PartyHunt.Status reason){
        var group=party(actor);var h=partyHunt(actor);
        if(group==null||h==null||!h.active())return false;
        var next=h.close(reason);if(next==h)return false;
        partyHunts.put(group.id(),next);partyQuarryClaims.remove(h.quarry(),group.id());setDirty();return true;
    }
    public NpcPartyBook.Party party(UUID actor){return parties.party(actor);}
    public List<NpcPartyBook.Party> parties(long floor){return parties.onFloor(floor);}
    public PartyRecon.Mission partyRecon(UUID actor){
        var group=party(actor);return group==null?PartyRecon.EMPTY:partyRecons.getOrDefault(group.id(),PartyRecon.EMPTY);
    }
    public boolean groupTravel(UUID actor){return partyRecon(actor).active();}
    public NpcDailyPlan.Plan partyPlan(UUID actor){
        var group=party(actor);return group==null?null:PartyRecon.plan(group,partyRecon(actor),actor);
    }
    public ScoutingTrip.Trip partyNavigation(UUID actor){return PartyRecon.navigation(partyRecon(actor));}
    public void markPartyProjection(UUID actor){
        var group=party(actor);if(group==null)return;
        var before=partyRecon(actor);var after=before.asAbstract();
        if(after!=before){closePartyHunt(actor,PartyHunt.Status.EXPIRED);partyRecons.put(group.id(),after);setDirty();}
    }
    /** Same SavedData owns supply deductions and mission phase. A duplicate
     * epoch cannot charge a second departure or complete a second survey. */
    public boolean advancePartyRecon(NpcPartyBook.Party group,long epoch,ScoutingTrip.Gate chosen,
                                     boolean ready,boolean reached,boolean anyAbsent,boolean safe){
        if(group==null||!group.equals(party(group.leader())))return false;
        var roster=floors.get(group.floor());if(roster==null)return false;
        var before=partyRecon(group.leader());
        if(!before.active()||before.phase()==PartyRecon.Phase.RALLY){
            for(UUID id:group.members()){
                var s=roster.get(id);
                if(s==null||s.needs().health()<50||s.needs().supplies()<35||s.needs().equipment()<40)safe=false;
            }
        }
        var transition=PartyRecon.advance(before,epoch,chosen,ready,reached,anyAbsent,safe);
        if(transition.mission().equals(before))return false;
        if(transition.chargeSupplies()){
            for(UUID id:group.members()){
                var s=roster.get(id);var n=s.needs();
                roster.put(id,s.withNeeds(new Needs(n.health(),n.supplies()-PartyRecon.SUPPLY_COST,n.equipment(),n.partyReadiness(),n.danger())));
            }
        }
        if(before.phase()==PartyRecon.Phase.SURVEY&&(transition.mission().phase()!=PartyRecon.Phase.SURVEY||transition.mission().abstractLeg()))
            closePartyHunt(group.leader(),PartyHunt.Status.EXPIRED);
        partyRecons.put(group.id(),transition.mission());setDirty();return true;
    }
    /** Saved visual identity survives relocation and temporary entity recreation. */
    public String appearanceCode(Profile profile){
        String saved=appearances.get(profile.id());
        return saved!=null?saved:AvatarProfileCodec.toWire(NpcAvatarDefaults.v1(profile.id()));
    }
    private void initializeAppearance(Profile p){
        appearances.putIfAbsent(p.id(),AvatarProfileCodec.toWire(NpcAvatarDefaults.v1(p.id())));
    }
    private void readAppearance(CompoundTag tag,Profile p,int schema){
        if(schema>=9&&tag.contains("appearance",Tag.TAG_STRING)){
            String saved=tag.getString("appearance");
            // Keep bounded unknown IDs so a future catalog can restore them.
            // The renderer safely falls back, without rewriting the identity.
            if(!saved.isEmpty()&&saved.length()<=AvatarProfileCodec.MAX_WIRE){appearances.put(p.id(),saved);return;}
        }
        initializeAppearance(p);setDirty();
    }
    public net.minecraft.world.item.ItemStack blade(UUID id){
        var stack=blades.get(id);return stack==null?net.minecraft.world.item.ItemStack.EMPTY:stack.copy();
    }
    public boolean canUpgradeBlade(Profile profile,net.minecraft.world.item.ItemStack candidate,int price){
        if(!HuntContract.melee(profile)||!candidate.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get())||candidate.getCount()!=1||candidate.getDamageValue()!=0)return false;
        var owned=blade(profile.id());if(owned.isEmpty())return wallet(profile).col()>=price+12;
        if(spareBlades.getOrDefault(profile.id(),List.of()).size()>=MAX_SPARE_BLADES)return false;
        if(NpcEquipmentChoice.upgrade(dev.anjo7778.sao.item.NativeSteelSword.quality(owned),dev.anjo7778.sao.item.NativeSteelSword.quality(candidate),wallet(profile).col(),price,profile.ambition()))return true;
        return wallet(profile).col()-price>=NpcEquipmentChoice.reserve(profile.ambition())
            &&(dev.anjo7778.sao.item.NativeSteelSword.quality(candidate).ordinal()<=dev.anjo7778.sao.item.NativeSteelSword.quality(owned).ordinal()
                ||NpcGearRules.enchantmentWeight(candidate)>NpcGearRules.enchantmentWeight(owned)||dev.anjo7778.sao.item.GearIdentity.rarity(candidate).ordinal()>dev.anjo7778.sao.item.GearIdentity.rarity(owned).ordinal())
            &&bladePotential(candidate)>bladePotential(owned)+3;
    }
    public List<net.minecraft.world.item.ItemStack> spareBlades(UUID id){return spareBlades.getOrDefault(id,List.of()).stream().map(net.minecraft.world.item.ItemStack::copy).toList();}
    public ItemStack armor(UUID id,EquipmentSlot slot){
        var pieces=ownedArmor.get(id);return pieces==null?ItemStack.EMPTY:pieces.getOrDefault(slot,ItemStack.EMPTY).copy();
    }
    public boolean canBuyArmor(Profile profile,ItemStack candidate,int price){
        var slot=NpcArmorChoice.slot(candidate);if(slot==null||profile.occupation()!=Occupation.ADVENTURER)return false;
        var current=armor(profile.id(),slot);
        return (current.isEmpty()||spareArmor.getOrDefault(profile.id(),List.of()).size()<MAX_SPARE_ARMOR)
            &&NpcArmorChoice.wants(profile,current,candidate,wallet(profile).col(),price);
    }
    /** Update only the exact projected piece after native durability damage. */
    public void recordArmorWear(UUID id,EquipmentSlot slot,ItemStack before,ItemStack after){
        var pieces=ownedArmor.get(id);
        if(pieces==null||before.isEmpty()||!ItemStack.matches(pieces.getOrDefault(slot,ItemStack.EMPTY),before)||ItemStack.matches(before,after))return;
        if(after.isEmpty()){
            pieces.remove(slot);
            var spares=spareArmor.get(id);
            if(spares!=null){
                int best=-1;
                for(int i=0;i<spares.size();i++)if(NpcArmorChoice.slot(spares.get(i))==slot&&(best<0||NpcArmorChoice.value(spares.get(i))>NpcArmorChoice.value(spares.get(best))))best=i;
                if(best>=0)pieces.put(slot,spares.remove(best));
                if(spares.isEmpty())spareArmor.remove(id);
            }
            if(pieces.isEmpty())ownedArmor.remove(id);
        }else{
            if(NpcArmorChoice.slot(after)!=slot||after.getDamageValue()<before.getDamageValue())return;
            var expected=before.copy();expected.setDamageValue(after.getDamageValue());
            if(!ItemStack.matches(expected,after))return;
            pieces.put(slot,after.copy());
        }
        setDirty();
    }
    public List<ItemStack> spareArmor(UUID id){return spareArmor.getOrDefault(id,List.of()).stream().map(ItemStack::copy).toList();}
    private static boolean prefersShield(Profile profile){
        return HuntContract.melee(profile)&&profile.personality().courage()<75
            &&(profile.personality().courage()<45||Math.floorMod(profile.id().hashCode(),3)==0);
    }
    public ItemStack shield(Profile profile){
        if(!prefersShield(profile))return ItemStack.EMPTY;
        return extraGear.getOrDefault(profile.id(),List.of()).stream().filter(NpcPopulationData::usableShield)
            .max(Comparator.comparingDouble(NpcPopulationData::shieldValue)).map(ItemStack::copy).orElse(ItemStack.EMPTY);
    }
    private static boolean usableShield(ItemStack stack){return stack.getItem() instanceof net.minecraft.world.item.ShieldItem&&NpcGearRules.equipment(stack)&&stack.getMaxDamage()>0;}
    private static double shieldValue(ItemStack stack){return 10.0*(stack.getMaxDamage()-stack.getDamageValue())/stack.getMaxDamage()+NpcGearRules.enchantmentWeight(stack);}
    public boolean canBuyShield(Profile profile,ItemStack stack,int price){
        return prefersShield(profile)&&usableShield(stack)&&stack.getDamageValue()==0&&price==20
            &&extraGear.getOrDefault(profile.id(),List.of()).size()<MAX_EXTRA_GEAR
            &&wallet(profile).col()-price>=NpcEquipmentChoice.reserve(profile.ambition())
            &&(shield(profile).isEmpty()||shieldValue(stack)>shieldValue(shield(profile))+2);
    }
    /** Only the actual successful SAO block consumes shield durability. */
    public boolean wearShield(Profile profile,ItemStack expected,int amount,net.minecraft.server.level.ServerLevel level){
        var bag=extraGear.get(profile.id());
        if(amount<1||bag==null||!usableShield(expected)||!ItemStack.matches(shield(profile),expected))return false;
        for(int i=0;i<bag.size();i++)if(ItemStack.matches(bag.get(i),expected)){
            var after=expected.copy();after.hurtAndBreak(amount,level,null,item->{});
            if(after.isEmpty()||after.getDamageValue()>=after.getMaxDamage())bag.remove(i);else bag.set(i,after);
            setDirty();return true;
        }
        return false;
    }
    public ItemStack accessory(Profile p,dev.anjo7778.sao.item.AccessoryItem.Kind kind){
        return extraGear.getOrDefault(p.id(),List.of()).stream()
            .filter(s->s.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem a&&a.kind()==kind)
            .max(Comparator.comparingInt(NpcGearRules::resalePrice)).map(ItemStack::copy).orElse(ItemStack.EMPTY);
    }
    public boolean canBuyAccessory(Profile p,ItemStack stack,int price){
        return p.occupation()==Occupation.ADVENTURER&&stack.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem a
            &&stack.getCount()==1&&price==a.price()&&extraGear.getOrDefault(p.id(),List.of()).size()<MAX_EXTRA_GEAR
            &&wallet(p).col()-price>=NpcEquipmentChoice.reserve(p.ambition())
            &&accessory(p,a.kind()).isEmpty()&&Math.floorMod(p.id().hashCode()+a.kind().ordinal(),4)!=0;
    }
    public List<ItemStack> extraGear(UUID id){return extraGear.getOrDefault(id,List.of()).stream().map(ItemStack::copy).toList();}
    /** Called only by a validated actual drops event. Caller consumes the exact drop after success. */
    boolean acceptGearDrop(long floor,UUID id,ItemStack stack){
        var s=state(floor,id);
        if(s==null||s.profile().occupation()!=Occupation.ADVENTURER||!NpcGearRules.equipment(stack)||lootedGear.getOrDefault(id,0)>=AdventurerMarket.MAX)return false;
        var slot=NpcArmorChoice.slot(stack);
        if(slot!=null){
            var current=armor(id,slot);
            if(NpcArmorChoice.value(stack)>NpcArmorChoice.value(current)+0.5&&(current.isEmpty()||spareArmor.getOrDefault(id,List.of()).size()<MAX_SPARE_ARMOR)){
                var old=ownedArmor.computeIfAbsent(id,k->new EnumMap<>(EquipmentSlot.class)).put(slot,stack.copy());
                if(old!=null&&!old.isEmpty())spareArmor.computeIfAbsent(id,k->new ArrayList<>()).add(old);
                return creditedLoot(id);
            }
        }
        if(stack.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get())&&HuntContract.melee(s.profile())){
            var current=blade(id);
            boolean better=current.isEmpty()||bladeValue(stack)>bladeValue(current);
            if(better&&(current.isEmpty()||spareBlades.getOrDefault(id,List.of()).size()<MAX_SPARE_BLADES)){
                var old=blades.put(id,stack.copy());
                if(old!=null&&!old.isEmpty())spareBlades.computeIfAbsent(id,k->new ArrayList<>()).add(old);
                return creditedLoot(id);
            }
        }
        var bag=extraGear.computeIfAbsent(id,k->new ArrayList<>());
        if(bag.size()>=MAX_EXTRA_GEAR)return false;
        bag.add(stack.copy());return creditedLoot(id);
    }
    static double bladePotential(ItemStack s){
        return s.isEmpty()?0:20+4*dev.anjo7778.sao.item.NativeSteelSword.quality(s).ordinal()+NpcGearRules.enchantmentWeight(s)*1.5+dev.anjo7778.sao.item.GearIdentity.rarity(s).ordinal();
    }
    private static double bladeValue(ItemStack s){
        if(s.isEmpty())return 0;
        double remaining=1.0-(double)s.getDamageValue()/s.getMaxDamage();
        return bladePotential(s)*(0.5+0.5*remaining);
    }
    private boolean creditedLoot(UUID id){lootedGear.merge(id,1,Integer::sum);setDirty();return true;}
    private long gearAcquisitions(Profile p){return (long)wallet(p).goodsOrders()+lootedGear.getOrDefault(p.id(),0);}
    public int goodsReceipts(UUID id){return goodsReceipts.getOrDefault(id,0);}
    public int supplierPayments(UUID id){return supplierPayments.getOrDefault(id,0);}
    public int supplierBudget(UUID id){return goodsReceipts(id)-supplierPayments(id)-resalePayments.getOrDefault(id,0);}
    record EnchantOrder(int bookIndex,ItemStack book,EquipmentSlot slot,ItemStack original,NpcEnchantChoice.Result result){}
    EnchantOrder enchantOrder(Profile p){
        if(p.occupation()!=Occupation.ADVENTURER)return null;
        var bag=extraGear.get(p.id());if(bag==null)return null;
        EnchantOrder best=null;
        var slots=new ArrayList<EquipmentSlot>(NpcArmorChoice.SLOTS);slots.add(EquipmentSlot.MAINHAND);
        for(int i=0;i<bag.size();i++){
            var book=bag.get(i);
            if(!book.is(net.minecraft.world.item.Items.ENCHANTED_BOOK))continue;
            for(var slot:slots){
                var original=slot==EquipmentSlot.MAINHAND?blade(p.id()):armor(p.id(),slot);
                var result=NpcEnchantChoice.apply(original,book);
                if(result==null||wallet(p).col()-result.price()<NpcEquipmentChoice.reserve(p.ambition()))continue;
                if(best==null||result.price()<best.result().price())best=new EnchantOrder(i,book.copy(),slot,original,result);
            }
        }
        return best;
    }
    boolean settleEnchant(long floor,UUID buyer,UUID smith,EnchantOrder order,long time,long epoch){
        var b=state(floor,buyer);var s=state(floor,smith);
        if(order==null||b==null||s==null||buyer.equals(smith)||b.profile().occupation()!=Occupation.ADVENTURER
            ||s.profile().occupation()!=Occupation.BLACKSMITH||NpcRoutine.resting(b.profile(),time)
            ||NpcDailyPlan.at(s,time).activity()!=NpcDailyPlan.Activity.WORK||b.needs().health()<35||b.needs().supplies()<35)return false;
        var bag=extraGear.get(buyer);
        if(bag==null||order.bookIndex()<0||order.bookIndex()>=bag.size()||!ItemStack.matches(bag.get(order.bookIndex()),order.book()))return false;
        var actual=order.slot()==EquipmentSlot.MAINHAND?blade(buyer):armor(buyer,order.slot());
        if(!ItemStack.matches(actual,order.original()))return false;
        var result=NpcEnchantChoice.apply(actual,order.book());
        if(result==null||result.price()!=order.result().price()||!ItemStack.matches(result.item(),order.result().item())
            ||wallet(b.profile()).col()-result.price()<NpcEquipmentChoice.reserve(b.profile().ambition()))return false;
        var paid=AdventurerMarket.buyGoods(wallet(b.profile()),result.price(),epoch);
        int received=goodsReceipts(smith);
        if(paid==null||received>AdventurerMarket.MAX-result.price())return false;
        bag.remove(order.bookIndex());
        if(order.slot()==EquipmentSlot.MAINHAND)blades.put(buyer,result.item());
        else ownedArmor.get(buyer).put(order.slot(),result.item());
        wallets.put(buyer,paid);goodsReceipts.put(smith,received+result.price());setDirty();return true;
    }
    record ResaleItem(String bag,int index,ItemStack stack){}
    private List<ItemStack> resaleBag(UUID id,String bag){
        return switch(bag){case "extra"->extraGear.get(id);case "armor"->spareArmor.get(id);case "blade"->spareBlades.get(id);default->null;};
    }
    ResaleItem resaleCandidate(Profile p,long epoch){
        if(p.occupation()!=Occupation.ADVENTURER||lastResaleEpoch.getOrDefault(p.id(),-1L)>=epoch)return null;
        var id=p.id();int balance=wallet(p).col();
        if(balance>NpcEquipmentChoice.reserve(p.ambition())+24
            &&extraGear.getOrDefault(id,List.of()).size()<MAX_EXTRA_GEAR-2
            &&spareArmor.getOrDefault(id,List.of()).size()<MAX_SPARE_ARMOR-1
            &&spareBlades.getOrDefault(id,List.of()).size()<MAX_SPARE_BLADES)return null;
        for(String kind:List.of("extra","armor","blade")){
            var bag=resaleBag(id,kind);if(bag==null||bag.isEmpty())continue;
            if(kind.equals("blade")&&bag.size()==1)continue;
            int best=-1;
            for(int i=0;i<bag.size();i++){
                var item=bag.get(i);
                if(NpcGearRules.resalePrice(item)<=0||usableShield(item)&&ItemStack.matches(item,shield(p))||item.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem a&&ItemStack.matches(item,accessory(p,a.kind())))continue;
                if(best<0||NpcGearRules.resalePrice(item)<NpcGearRules.resalePrice(bag.get(best)))best=i;
            }
            if(best>=0)return new ResaleItem(kind,best,bag.get(best).copy());
        }
        return null;
    }
    boolean settleResale(long floor,UUID seller,UUID smith,ResaleItem expected,int price,long time,long epoch){
        var a=state(floor,seller);var b=state(floor,smith);
        if(a==null||b==null||seller.equals(smith)||a.profile().occupation()!=Occupation.ADVENTURER
            ||b.profile().occupation()!=Occupation.BLACKSMITH||NpcRoutine.resting(a.profile(),time)
            ||NpcDailyPlan.at(b,time).activity()!=NpcDailyPlan.Activity.WORK||lastResaleEpoch.getOrDefault(seller,-1L)>=epoch
            ||expected==null||price!=NpcGearRules.resalePrice(expected.stack()))return false;
        var bag=resaleBag(seller,expected.bag());
        if(bag==null||expected.index()<0||expected.index()>=bag.size()||!ItemStack.matches(bag.get(expected.index()),expected.stack()))return false;
        var paid=AdventurerMarket.creditResale(wallet(a.profile()),price,supplierBudget(smith));
        if(paid==null)return false;
        bag.remove(expected.index());wallets.put(seller,paid);
        resalePayments.merge(smith,price,Integer::sum);lastResaleEpoch.put(seller,epoch);setDirty();return true;
    }
    /** Finish one actual barrel transfer on the server thread. Replays with old cargo are rejected.
     * Only real equipment-sale receipts fund payments; no treasury withdrawal or free currency. */
    boolean settleDelivery(NpcSupplyData supplies,long floor,UUID buyer,NpcSupplyData.Cargo cargo){
        if(cargo==null||cargo.floor()!=floor||cargo.size()==0||cargo.delivered()==Long.MAX_VALUE
            ||buyer.equals(cargo.smith())||!cargo.equals(supplies.cargo(buyer)))return false;
        var b=state(floor,buyer);var s=state(floor,cargo.smith());
        if(b==null||s==null||b.profile().occupation()!=Occupation.ADVENTURER||s.profile().occupation()!=Occupation.BLACKSMITH)return false;
        var payment=AdventurerMarket.payMaterials(wallet(b.profile()),
            AdventurerMarket.materialQuote(cargo.iron(),cargo.coal(),cargo.logs()),supplierBudget(cargo.smith()));
        supplies.store(buyer,cargo.emptied());
        if(payment.paid()>0){
            wallets.put(buyer,payment.wallet());
            supplierPayments.put(cargo.smith(),supplierPayments(cargo.smith())+payment.paid());
            setDirty();
        }
        return true;
    }
    /** Exact stock, price and physical presence are checked by NpcEquipmentService. */
    boolean buyGoods(long floor,UUID buyer,UUID seller,net.minecraft.world.item.ItemStack item,int price,long time,long epoch){
        var capital=floors.get(floor);
        if(capital==null||buyer.equals(seller)||item.isEmpty()||item.getCount()!=1)return false;
        var b=capital.get(buyer);var s=capital.get(seller);
        if(b==null||s==null||b.profile().occupation()!=Occupation.ADVENTURER||s.profile().occupation()!=Occupation.BLACKSMITH
            ||NpcRoutine.resting(b.profile(),time)||b.needs().health()<35||NpcDailyPlan.at(s,time).activity()!=NpcDailyPlan.Activity.WORK)return false;
        boolean blade=item.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get());
        boolean armor=NpcArmorChoice.slot(item)!=null;
        boolean accessory=item.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem;
        if(accessory&&!canBuyAccessory(b.profile(),item,price))return false;
        boolean shield=usableShield(item);
        if(shield&&!canBuyShield(b.profile(),item,price))return false;
        if(armor&&!canBuyArmor(b.profile(),item,price))return false;
        if(!blade&&!armor&&!shield&&!accessory&&!item.is(net.minecraft.world.item.Items.IRON_PICKAXE)&&!item.is(net.minecraft.world.item.Items.IRON_AXE))return false;
        if(blade&&!canUpgradeBlade(b.profile(),item,price))return false;
        var w=AdventurerMarket.buyGoods(wallet(b.profile()),price,epoch);
        int received=goodsReceipts(seller);
        if(w==null||received>AdventurerMarket.MAX-price)return false;
        wallets.put(buyer,w);goodsReceipts.put(seller,received+price);
        if(shield||accessory)extraGear.computeIfAbsent(buyer,k->new ArrayList<>()).add(item.copy());
        if(armor){
            var slot=NpcArmorChoice.slot(item);
            var old=ownedArmor.computeIfAbsent(buyer,k->new EnumMap<>(EquipmentSlot.class)).put(slot,item.copy());
            if(old!=null&&!old.isEmpty())spareArmor.computeIfAbsent(buyer,k->new ArrayList<>()).add(old);
        }
        if(blade){
            var old=blades.put(buyer,item.copy());
            if(old!=null&&!old.isEmpty())spareBlades.computeIfAbsent(buyer,k->new ArrayList<>()).add(old);
            var n=b.needs();capital.put(buyer,b.withNeeds(new Needs(n.health(),n.supplies(),100,n.partyReadiness(),n.danger())));
        }
        setDirty();return true;
    }
    /** Real blade repair; the equipment service establishes physical presence and steel stock.
     * Compare the authoritative pre-repair stack so a stale or repeated request cannot charge twice. */
    boolean repairBlade(long floor,UUID buyer,UUID seller,net.minecraft.world.item.ItemStack expected,long time,long epoch){
        var capital=floors.get(floor);
        if(capital==null||buyer.equals(seller)||expected==null||expected.isEmpty())return false;
        var b=capital.get(buyer);var s=capital.get(seller);
        if(b==null||s==null||b.profile().occupation()!=Occupation.ADVENTURER||!HuntContract.melee(b.profile())
            ||s.profile().occupation()!=Occupation.BLACKSMITH||NpcRoutine.resting(b.profile(),time)
            ||b.needs().health()<35||b.needs().supplies()<35||NpcDailyPlan.at(s,time).activity()!=NpcDailyPlan.Activity.WORK)return false;
        var actual=blades.get(buyer);
        if(actual==null||!net.minecraft.world.item.ItemStack.matches(actual,expected))return false;
        var repaired=dev.anjo7778.sao.item.NativeSteelSword.npcRepaired(actual);
        if(repaired.isEmpty())return false;
        int price=dev.anjo7778.sao.item.NativeSteelSword.NPC_REPAIR_PRICE;
        var current=wallet(b.profile());
        if(current.col()<price+12)return false; // retain one supply purchase
        var paid=AdventurerMarket.buyGoods(current,price,epoch);
        int received=goodsReceipts(seller);
        if(paid==null||received>AdventurerMarket.MAX-price)return false;
        wallets.put(buyer,paid);goodsReceipts.put(seller,received+price);blades.put(buyer,repaired);
        // General equipment readiness is a separate service; never silently reset it here.
        setDirty();return true;
    }
    public boolean wearBlade(UUID id,net.minecraft.world.item.ItemStack held){return wearBlade(id,held,null);}
    public boolean wearBlade(UUID id,net.minecraft.world.item.ItemStack held,net.minecraft.server.level.ServerLevel level){
        var stack=blades.get(id);
        if(stack==null||!net.minecraft.world.item.ItemStack.matches(stack,held))return false;
        var next=stack.copy();
        if(level==null)next.setDamageValue(next.getDamageValue()+1);else next.hurtAndBreak(1,level,null,item->{});
        if(next.isEmpty()||next.getDamageValue()>=next.getMaxDamage()){
            blades.remove(id);
            var spares=spareBlades.get(id);
            if(spares!=null&&!spares.isEmpty()){
                int best=0;
                for(int i=1;i<spares.size();i++){
                    var a=spares.get(i);var b=spares.get(best);
                    if(dev.anjo7778.sao.item.NativeSteelSword.quality(a).ordinal()>dev.anjo7778.sao.item.NativeSteelSword.quality(b).ordinal())best=i;
                }
                blades.put(id,spares.remove(best));
                if(spares.isEmpty())spareBlades.remove(id);
            }
        }else blades.put(id,next);
        setDirty();return true;
    }
    private final Map<Long,AdventurerMarket.Treasury> treasuries=new HashMap<>();
    private final Map<UUID,HuntContract> hunts=new HashMap<>();
    private final Map<UUID,UUID> quarryClaims=new HashMap<>();
    public HuntContract hunt(UUID actor){return hunts.get(actor);}
    /** Called only from the real loaded survey encounter service. No extra mob spawn or chunk ticket. */
    public boolean openHunt(long floor,UUID actor,long surveySince,UUID quarry){
        var capital=floors.get(floor);var state=capital==null?null:capital.get(actor);
        var old=hunts.get(actor);
        if(state==null||!HuntContract.ready(state)||quarry==null||actor.equals(quarry)||surveySince<0
            ||groupTravel(actor)||treasury(floor).col()<HuntContract.REWARD||quarryClaims.containsKey(quarry)||partyQuarryClaims.containsKey(quarry)
            ||old!=null&&old.surveySince()>=surveySince)return false;
        if(old!=null&&old.active())quarryClaims.remove(old.quarry(),actor);
        hunts.put(actor,new HuntContract(floor,surveySince,quarry,HuntContract.Status.ACTIVE));
        quarryClaims.put(quarry,actor);setDirty();return true;
    }
    public boolean expireHunt(long floor,UUID actor,long surveySince){
        var h=hunts.get(actor);
        if(h==null||!h.active()||h.floor()!=floor||h.surveySince()!=surveySince)return false;
        hunts.put(actor,h.close(HuntContract.Status.EXPIRED));quarryClaims.remove(h.quarry(),actor);setDirty();return true;
    }
    /** Exact live death attribution is checked by HuntService before this atomic transaction. */
    public boolean finishHunt(long floor,UUID actor,long surveySince,UUID quarry){
        var h=hunts.get(actor);var capital=floors.get(floor);var state=capital==null?null:capital.get(actor);
        if(state==null||!HuntContract.supported(state.profile())||h==null||!h.active()||h.floor()!=floor
            ||h.surveySince()!=surveySince||!h.quarry().equals(quarry)||!actor.equals(quarryClaims.get(quarry)))return false;
        var reward=AdventurerMarket.huntReward(wallet(state.profile()),treasury(floor));
        wallets.put(actor,reward.wallet());treasuries.put(floor,reward.treasury());
        capital.put(actor,state.withNeeds(AdventurerMarket.wear(state.needs(),2)));
        hunts.put(actor,h.close(HuntContract.Status.KILLED));quarryClaims.remove(quarry,actor);setDirty();return true;
    }
    /** A real launched arrow consumes one existing abstract supply unit. No new collectible items. */
    public boolean spendHuntArrow(long floor,UUID id,long since,UUID quarry){
        var state=state(floor,id);var h=hunts.get(id);
        if(state==null||state.profile().combatClass()!=CombatClass.ARCHER||h==null||!h.active()||h.floor()!=floor
            ||h.surveySince()!=since||!h.quarry().equals(quarry)||!id.equals(quarryClaims.get(quarry))
            ||state.needs().supplies()<=HuntStyle.ARROW_RESERVE)return false;
        var n=state.needs();
        return updateNeeds(floor,id,new Needs(n.health(),n.supplies()-HuntStyle.ARROW_SUPPLY_COST,n.equipment(),n.partyReadiness(),n.danger()));
    }
    public void recordHuntHealth(long floor,UUID id,int health){
        var state=state(floor,id);if(state==null||!HuntContract.supported(state.profile()))return;
        var n=state.needs();
        updateNeeds(floor,id,new Needs(Math.max(1,Math.min(n.health(),health)),n.supplies(),n.equipment(),n.partyReadiness(),n.danger()));
    }
    public AdventurerMarket.Treasury treasury(long floor){return treasuries.getOrDefault(floor,AdventurerMarket.NEW_TREASURY);}
    /** Settlement of a newly completed authoritative scouting trip, not an arbitrary quest reward. */
    public int settleScouting(long floor,UUID id,int before,int after){
        var capital=floors.get(floor);if(capital==null)return 0;
        var state=capital.get(id);
        if(state==null||state.profile().occupation()!=Occupation.ADVENTURER)return 0;
        var c=AdventurerMarket.commission(wallet(state.profile()),treasury(floor),before,after);
        if(c==null)return 0;
        wallets.put(id,c.wallet());treasuries.put(floor,c.treasury());
        capital.put(id,state.withNeeds(AdventurerMarket.wear(state.needs(),4)));
        setDirty();return c.paid();
    }
    public AdventurerMarket.Wallet wallet(Profile p){
        if(p.occupation()!=Occupation.ADVENTURER)throw new IllegalArgumentException("Not an adventurer");
        return wallets.getOrDefault(p.id(),AdventurerMarket.NEW_WALLET);
    }
    public AdventurerMarket.Shop shop(Profile p){
        var service=AdventurerMarket.forRole(p.occupation());
        if(service==null)throw new IllegalArgumentException("Not a shopkeeper");
        return shops.getOrDefault(p.id(),new AdventurerMarket.Shop(service,0));
    }
    /** Server-thread atomic update; MarketService establishes physical presence or an abstract local visit. */
    public boolean purchase(long floor,UUID buyer,UUID seller,RegionalSettlements.Kind region,NpcDailyPlan.Point destination,long time,long epoch,boolean observed){
        var capital=floors.get(floor);
        var local=region==null?capital:regions.get(new Region(floor,region));
        if(capital==null||local==null||epoch<0)return false;
        var b=capital.get(buyer);var s=local.get(seller);
        if(b==null||s==null||b.profile().occupation()!=Occupation.ADVENTURER||buyer.equals(seller)
            ||NpcRoutine.resting(b.profile(),time)||AdventurerMarket.forRole(s.profile().occupation())==null)return false;
        var sellerPlan=NpcDailyPlan.at(s,time);
        if(sellerPlan.activity()!=NpcDailyPlan.Activity.WORK||!sellerPlan.destination().equals(destination))return false;
        var w=wallet(b.profile());var stock=shop(s.profile());var treasury=treasury(floor);
        if(epoch<=w.lastEpoch()||!AdventurerMarket.canOffer(b.needs(),w,stock,treasury))return false;
        AdventurerMarket.Restock restock=stock.remaining()==0?AdventurerMarket.restock(stock,treasury):null;
        if(restock!=null)stock=restock.shop();
        var sale=AdventurerMarket.buy(b.needs(),w,stock,epoch,observed);
        if(sale==null)return false;
        capital.put(buyer,b.withNeeds(sale.needs()));
        wallets.put(buyer,sale.wallet());shops.put(seller,sale.shop());
        if(restock!=null)treasuries.put(floor,restock.treasury());
        setDirty();return true;
    }
    public boolean discoverRegional(long floor,RegionalSettlements.Kind kind,long seed){
        var key=new Region(floor,kind);
        if(regions.containsKey(key))return false;
        var roster=new LinkedHashMap<UUID,State>();
        for(var s:NpcRoster.generateRegional(seed,floor,kind)){roster.put(s.profile().id(),s);initializeAppearance(s.profile());}
        regions.put(key,roster);setDirty();return true;
    }
    public List<State> regionalRoster(long floor,RegionalSettlements.Kind kind){
        var r=regions.get(new Region(floor,kind));return r==null?List.of():List.copyOf(r.values());
    }
    private LinkedHashMap<UUID,State> rosterContaining(long floor,UUID id){
        var capital=floors.get(floor);
        if(capital!=null&&capital.containsKey(id))return capital;
        for(var kind:RegionalSettlements.Kind.values()){
            var r=regions.get(new Region(floor,kind));if(r!=null&&r.containsKey(id))return r;
        }
        return null;
    }
    public static NpcPopulationData get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"sao_population");
    }
    public static void onPlayerTick(PlayerTickEvent.Post event){
        if(!(event.getEntity() instanceof ServerPlayer p)||p.tickCount%100!=0)return;
        var level=p.serverLevel();
        if(p.isSpectator()||!p.isAlive()||!CityRules.hasCities(level))return;
        long floor=FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ());
        var server=level.getServer();
        if(!FloorLayout.supported(floor)||!SaoWorldData.get(server).isUnlocked(floor))return;
        if(CityRules.isCity(level,p.getBlockX(),p.getBlockZ()))get(server).discover(floor,server.overworld().getSeed());
        else if(CityRules.hasRegionalSettlements(level)){
            var c=FloorLayout.center(floor);
            var site=RegionalSettlements.at(floor,p.getBlockX()-c.x(),p.getBlockZ()-c.z());
            if(site!=null)get(server).discoverRegional(floor,site.kind(),server.overworld().getSeed());
        }
    }
    public boolean discover(long floor,long seed){
        if(floors.containsKey(floor))return false;
        LinkedHashMap<UUID,State> roster=new LinkedHashMap<>();
        for(State s:NpcRoster.generate(seed,floor)){
            if(roster.put(s.profile().id(),s)!=null)throw new IllegalStateException("Duplicate identity");
            initializeAppearance(s.profile());
        }
        floors.put(floor,roster);setDirty();return true;
    }
    public List<State> roster(long floor){
        var r=floors.get(floor);
        return r==null?List.of():List.copyOf(r.values());
    }
    public State state(long floor,UUID id){var r=rosterContaining(floor,id);return r==null?null:r.get(id);}
    public long nextDiscoveredFloor(long after){var next=floors.higherKey(after);return next!=null?next:floors.isEmpty()?0:floors.firstKey();}
    public int discoveredCapitals(){return floors.size();}
    /** Location is authoritative here. The lifetime ledger stays under birthFloor. */
    public boolean relocate(long from,long to,UUID id,long epoch,long highestUnlocked){
        if(to!=from+1||to>highestUnlocked||epoch<=0)return false;
        var a=floors.get(from);var b=floors.get(to);
        if(a==null||b==null||b.containsKey(id))return false;
        var s=a.get(id);
        if(s==null||s.profile().occupation()!=Occupation.ADVENTURER||s.profile().birthFloor()!=from||s.profile().relocatedAt()!=0)return false;
        long source=a.values().stream().filter(v->v.profile().occupation()==Occupation.ADVENTURER).count();
        long dest=b.values().stream().filter(v->v.profile().occupation()==Occupation.ADVENTURER).count();
        if(source<=FloorMigration.MIN_SOURCE_ADVENTURERS||dest>=FloorMigration.MAX_DEST_ADVENTURERS||b.size()>=512)return false;
        State moved=FloorMigration.relocate(s,to,epoch);
        // Current groups are local, not an automatic cross-floor travel
        // contract. Membership ends before a solo migration is committed.
        var group=parties.party(id);
        if(group!=null){
            if(groupTravel(id))return false;
            var departure=parties.leave(id,Math.max(group.changedDay(),epoch/(24000/AdventureProgress.EPOCH_TICKS)));
            if(departure.kind()==NpcPartyBook.Kind.DISBANDED){partyRecons.remove(group.id());partyHunts.remove(group.id());}
        }
        a.remove(id);b.put(id,moved);setDirty();return true;
    }
    public boolean remember(long floor,UUID npc,Memory event){
        var r=rosterContaining(floor,npc);if(r==null)return false;
        var before=r.get(npc);var after=before.remember(event);
        if(after==before)return false;
        r.put(npc,after);setDirty();return true;
    }
    /** Commit both perspectives together on the server thread. No one-sided social event. */
    public Optional<NpcSocial.Encounter> converse(long floor,UUID first,UUID second,long day){
        var r=rosterContaining(floor,first);
        if(r==null||!r.containsKey(second))return Optional.empty();
        var a=r.get(first);var b=r.get(second);
        var result=NpcSocial.offer(a,b,day);
        if(result.isEmpty())return result;
        var e=result.get();
        State na=a.remember(e.first()),nb=b.remember(e.second());
        if(na==a||nb==b)return Optional.empty();
        r.put(first,na);r.put(second,nb);setDirty();
        if(groupTravel(first)||groupTravel(second))return result;
        var change=parties.encounter(na,nb,e);
        if(change.kind()==NpcPartyBook.Kind.DISBANDED){partyRecons.remove(change.before().id());partyHunts.remove(change.before().id());}
        // Both invitation and acceptance originate in the committed encounter.
        // No fake combat memories, supplies, money or experience are added.
        if(change.kind()==NpcPartyBook.Kind.FORMED||change.kind()==NpcPartyBook.Kind.JOINED){
            UUID proposer=change.kind()==NpcPartyBook.Kind.FORMED?change.actor():change.counterpart();
            String invite=change.kind()==NpcPartyBook.Kind.FORMED?"Would you like to form an adventuring party?":"Would you like to join our party?";
            String accept="Yes. Let's travel together when we're ready.";
            boolean firstInvites=first.equals(proposer);
            return Optional.of(new NpcSocial.Encounter(e.first(),e.second(),e.topic(),true,
                firstInvites?invite:accept,firstInvites?accept:invite));
        }
        if(change.kind()==NpcPartyBook.Kind.LEFT||change.kind()==NpcPartyBook.Kind.DISBANDED){
            boolean firstLeaves=first.equals(change.actor());
            return Optional.of(new NpcSocial.Encounter(e.first(),e.second(),e.topic(),false,
                firstLeaves?"I'd rather go my own way.":"I understand.",
                firstLeaves?"I understand.":"I'd rather go my own way."));
        }
        return result;
    }
    public boolean updateNeeds(long floor,UUID npc,Needs needs){
        var r=rosterContaining(floor,npc);if(r==null)return false;
        var before=r.get(npc);
        if(before.needs().equals(needs))return false;
        r.put(npc,before.withNeeds(needs));setDirty();return true;
    }

    public static NpcPopulationData load(CompoundTag root,HolderLookup.Provider registries){
        int schema=root.getInt("schema");
        if((schema!=1&&schema!=2&&schema!=3&&schema!=4&&schema!=5&&schema!=6&&schema!=7&&schema!=8&&schema!=9&&schema!=10&&schema!=11&&schema!=12&&schema!=13&&schema!=14&&schema!=15&&schema!=16&&schema!=17)||!root.contains("capitals",Tag.TAG_LIST))throw new IllegalArgumentException("Unknown population schema");
        var d=new NpcPopulationData();var all=root.getList("capitals",Tag.TAG_COMPOUND);var identities=new HashSet<UUID>();
        for(int i=0;i<all.size();i++){
            var entry=all.getCompound(i);long floor=entry.getLong("floor");
            if(!FloorLayout.supported(floor)||d.floors.containsKey(floor))throw new IllegalArgumentException("Invalid capital record");
            var list=entry.getList("npcs",Tag.TAG_COMPOUND);
            if(list.isEmpty()||list.size()>512)throw new IllegalArgumentException("Invalid capital population");
            var roster=new LinkedHashMap<UUID,State>();
            for(int k=0;k<list.size();k++){
                var s=readState(list.getCompound(k),floor,schema);
                if(s.profile().regionalHome()!=null||!identities.add(s.profile().id())||roster.put(s.profile().id(),s)!=null)throw new IllegalArgumentException("Invalid capital identity");
                if(schema>=4)d.readEconomy(list.getCompound(k),s.profile(),registries);
                d.readAppearance(list.getCompound(k),s.profile(),schema);
            }
            d.floors.put(floor,roster);
            if(schema>=5&&entry.contains("treasury",Tag.TAG_COMPOUND)){
                var t=entry.getCompound("treasury");d.treasuries.put(floor,new AdventurerMarket.Treasury(t.getInt("supplies"),t.getInt("repairs"),t.getInt("commissions"),schema>=13?t.getInt("partyCommissions"):0));
            }
        }
        if(schema>=3){
            var regional=root.getList("regions",Tag.TAG_COMPOUND);
            for(int i=0;i<regional.size();i++){
                var entry=regional.getCompound(i);long floor=entry.getLong("floor");
                var kind=RegionalSettlements.Kind.valueOf(entry.getString("kind"));
                var key=new Region(floor,kind);
                if(!FloorLayout.supported(floor)||d.regions.containsKey(key))throw new IllegalArgumentException("Invalid regional record");
                var list=entry.getList("npcs",Tag.TAG_COMPOUND);
                var site=RegionalSettlements.site(floor,kind);
                if(list.size()!=RegionalSettlements.buildings(site).size())throw new IllegalArgumentException("Invalid regional population");
                var roster=new LinkedHashMap<UUID,State>();
                var homes=new HashSet<List<Integer>>();
                for(int k=0;k<list.size();k++){
                    var s=readState(list.getCompound(k),floor,schema);var p=s.profile();
                    if(!site.equals(p.regionalHome())||!homes.add(List.of(p.homeX(),p.homeZ()))||!identities.add(p.id())||roster.put(p.id(),s)!=null)
                        throw new IllegalArgumentException("Invalid regional identity");
                    if(schema>=4)d.readEconomy(list.getCompound(k),p,registries);
                    d.readAppearance(list.getCompound(k),p,schema);
                }
                d.regions.put(key,roster);
            }
        }
        if(schema>=10){
            var groups=root.getList("parties",Tag.TAG_COMPOUND);
            if(groups.size()>identities.size()/2)throw new IllegalArgumentException("Party count exceeds population");
            for(int i=0;i<groups.size();i++){
                var n=groups.getCompound(i);long floor=n.getLong("floor");
                var roster=d.floors.get(floor);if(roster==null)throw new IllegalArgumentException("Unknown party capital");
                var list=n.getList("members",Tag.TAG_COMPOUND);
                if(list.size()<2||list.size()>NpcPartyBook.CAPACITY)throw new IllegalArgumentException("Party size");
                var ids=new ArrayList<UUID>();
                for(int k=0;k<list.size();k++){
                    UUID id=list.getCompound(k).getUUID("id");State s=roster.get(id);
                    if(s==null||s.profile().occupation()!=Occupation.ADVENTURER)throw new IllegalArgumentException("Unknown party adventurer");
                    ids.add(id);
                }
                var group=new NpcPartyBook.Party(n.getUUID("id"),floor,n.getLong("formed"),n.getLong("changed"),ids);
                d.parties.restore(group);
                if(schema>=11&&n.contains("recon",Tag.TAG_COMPOUND)){
                    var q=n.getCompound("recon");int[] counts=q.getIntArray("counts"),journal=q.getIntArray("journal");
                    if(counts.length!=3||journal.length!=2)throw new IllegalArgumentException("Invalid party recon counters");
                    var mission=new PartyRecon.Mission(PartyRecon.Phase.valueOf(q.getString("phase")),ScoutingTrip.Gate.valueOf(q.getString("gate")),
                        q.getLong("last"),q.getLong("since"),q.getLong("next"),counts[0],counts[1],counts[2],q.getBoolean("abstract"),
                        q.getBoolean("surveyed"),new SurveyJournal(journal[0],journal[1],0));
                    // Projections do not persist. A resumed active journey is
                    // necessarily mixed/abstract evidence, never wholly observed.
                    d.partyRecons.put(group.id(),mission.asAbstract());
                }
                if(schema>=12&&n.contains("hunt",Tag.TAG_COMPOUND)){
                    var q=n.getCompound("hunt");var listHits=q.getList("contributors",Tag.TAG_COMPOUND);
                    if(listHits.size()>NpcPartyBook.CAPACITY)throw new IllegalArgumentException("Too many group contributors");
                    var contributors=new ArrayList<UUID>();
                    for(int k=0;k<listHits.size();k++){UUID hit=listHits.getCompound(k).getUUID("id");if(!identities.contains(hit))throw new IllegalArgumentException("Unknown group contributor");contributors.add(hit);}
                    var h=new PartyHunt(floor,q.getLong("since"),q.getUUID("quarry"),PartyHunt.Status.valueOf(q.getString("status")),contributors,q.getInt("completed"),q.getInt("retreated"),schema>=13?q.getInt("paidCol"):0);
                    if(h.active()&&(!h.matches(group,d.partyRecon(group.leader()))||!group.members().containsAll(h.contributors())))throw new IllegalArgumentException("Invalid active party hunt");
                    // No continuous physical encounter survives the absence of its projections on reload.
                    d.partyHunts.put(group.id(),h.close(PartyHunt.Status.EXPIRED));
                }
            }
        }
        long paid=d.supplierPayments.values().stream().mapToLong(Integer::longValue).sum();
        long received=d.wallets.values().stream().mapToLong(AdventurerMarket.Wallet::materialEarned).sum();
        if(paid!=received)throw new IllegalArgumentException("Unbalanced material trade ledger");
        long resalePaid=d.resalePayments.values().stream().mapToLong(Integer::longValue).sum();
        long resaleReceived=d.wallets.values().stream().mapToLong(AdventurerMarket.Wallet::resaleEarned).sum();
        if(resalePaid!=resaleReceived)throw new IllegalArgumentException("Unbalanced resale ledger");
        long groupPaid=d.treasuries.values().stream().mapToLong(t->(long)t.partyCommissions()*HuntContract.REWARD).sum();
        long groupReceived=d.wallets.values().stream().mapToLong(AdventurerMarket.Wallet::partyEarned).sum();
        if(groupPaid!=groupReceived)throw new IllegalArgumentException("Unbalanced party bounty ledger");
        return d;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider registries){
        root.putInt("schema",17);ListTag capitals=new ListTag();
        floors.forEach((floor,roster)->{
            CompoundTag entry=new CompoundTag();entry.putLong("floor",floor);
            ListTag npcs=new ListTag();roster.values().forEach(s->npcs.add(writeState(s,registries)));
            entry.put("npcs",npcs);
            var treasury=treasuries.get(floor);
            if(treasury!=null){
                var t=new CompoundTag();t.putInt("supplies",treasury.supplyReleased());t.putInt("repairs",treasury.repairReleased());
                t.putInt("commissions",treasury.commissions());t.putInt("partyCommissions",treasury.partyCommissions());entry.put("treasury",t);
            }
            capitals.add(entry);
        });
        root.put("capitals",capitals);
        ListTag regional=new ListTag();
        regions.forEach((key,roster)->{
            CompoundTag entry=new CompoundTag();entry.putLong("floor",key.floor());entry.putString("kind",key.kind().name());
            ListTag npcs=new ListTag();roster.values().forEach(s->npcs.add(writeState(s,registries)));
            entry.put("npcs",npcs);regional.add(entry);
        });
        root.put("regions",regional);
        ListTag groups=new ListTag();
        for(long floor:floors.keySet())for(var party:parties.onFloor(floor)){
            var n=new CompoundTag();n.putUUID("id",party.id());n.putLong("floor",party.floor());
            n.putLong("formed",party.formedDay());n.putLong("changed",party.changedDay());
            var list=new ListTag();for(UUID id:party.members()){var member=new CompoundTag();member.putUUID("id",id);list.add(member);}
            n.put("members",list);
            var mission=partyRecons.get(party.id());
            if(mission!=null){
                var q=new CompoundTag();q.putString("phase",mission.phase().name());q.putString("gate",mission.gate().name());
                q.putLong("last",mission.lastEpoch());q.putLong("since",mission.since());q.putLong("next",mission.nextStart());
                q.putIntArray("counts",new int[]{mission.completed(),mission.observed(),mission.aborted()});
                q.putIntArray("journal",new int[]{mission.journal().surveyed(),mission.journal().observed()});
                q.putBoolean("abstract",mission.abstractLeg());q.putBoolean("surveyed",mission.surveyed());n.put("recon",q);
            }
            var hunt=partyHunts.get(party.id());
            if(hunt!=null){
                var h=new CompoundTag();h.putLong("since",hunt.surveySince());h.putUUID("quarry",hunt.quarry());h.putString("status",hunt.status().name());
                h.putInt("completed",hunt.completed());h.putInt("retreated",hunt.retreated());h.putInt("paidCol",hunt.paidCol());
                var hits=new ListTag();for(UUID id:hunt.contributors()){var q=new CompoundTag();q.putUUID("id",id);hits.add(q);}h.put("contributors",hits);n.put("hunt",h);
            }
            groups.add(n);
        }
        root.put("parties",groups);return root;
    }
    private CompoundTag writeState(State s,HolderLookup.Provider registries){
        var p=s.profile();var n=s.needs();var t=p.personality();
        CompoundTag b=new CompoundTag();b.putUUID("id",p.id());b.putString("name",p.name());
        b.putLong("birthFloor",p.birthFloor());b.putLong("relocatedAt",p.relocatedAt());
        b.putString("appearance",appearanceCode(p));
        b.putString("job",p.occupation().name());b.putString("class",p.combatClass().name());b.putString("ambition",p.ambition().name());
        b.putIntArray("destinations",new int[]{p.homeX(),p.homeZ(),p.workX(),p.workZ()});
        b.putIntArray("traits",new int[]{t.courage(),t.loyalty(),t.sociability(),t.ambition()});
        b.putIntArray("needs",new int[]{n.health(),n.supplies(),n.equipment(),n.partyReadiness(),n.danger()});
        ListTag memories=new ListTag();
        for(var m:s.memories()){
            CompoundTag q=new CompoundTag();q.putUUID("event",m.eventId());q.putUUID("actor",m.actor());q.putLong("day",m.day());q.putString("type",m.type().name());memories.add(q);
        }
        b.put("memories",memories);
        var wallet=wallets.get(p.id());
        if(wallet!=null){
            var w=new CompoundTag();w.putInt("supply",wallet.supplyOrders());w.putInt("repair",wallet.repairOrders());
            w.putLong("lastEpoch",wallet.lastEpoch());w.putInt("observed",wallet.observedOrders());w.putInt("earned",wallet.earned());w.putInt("claimed",wallet.claimedThrough());w.putInt("huntKills",wallet.huntKills());w.putInt("paidHunts",wallet.paidHunts());w.putInt("goodsOrders",wallet.goodsOrders());w.putInt("goodsSpent",wallet.goodsSpent());w.putInt("materialEarned",wallet.materialEarned());w.putInt("partyEarned",wallet.partyEarned());w.putInt("resaleEarned",wallet.resaleEarned());b.put("wallet",w);
        }
        var hunt=hunts.get(p.id());
        if(hunt!=null){
            var h=new CompoundTag();h.putLong("floor",hunt.floor());h.putLong("since",hunt.surveySince());h.putUUID("quarry",hunt.quarry());
            h.putString("status",hunt.status().name());b.put("hunt",h);
        }
        var blade=blades.get(p.id());if(blade!=null&&!blade.isEmpty())b.put("blade",blade.save(registries));
        var spares=spareBlades.get(p.id());if(spares!=null&&!spares.isEmpty()){var list=new ListTag();for(var spare:spares)list.add(spare.save(registries));b.put("spareBlades",list);}
        var pieces=ownedArmor.get(p.id());if(pieces!=null&&!pieces.isEmpty()){var list=new ListTag();for(var piece:pieces.values())list.add(piece.save(registries));b.put("armor",list);}
        var armorSpare=spareArmor.get(p.id());if(armorSpare!=null&&!armorSpare.isEmpty()){var list=new ListTag();for(var piece:armorSpare)list.add(piece.save(registries));b.put("spareArmor",list);}
        var extra=extraGear.get(p.id());if(extra!=null&&!extra.isEmpty()){var list=new ListTag();for(var gear:extra)list.add(gear.save(registries));b.put("extraGear",list);}
        int loot=lootedGear.getOrDefault(p.id(),0);if(loot>0)b.putInt("lootedGear",loot);
        int receipts=goodsReceipts(p.id());if(receipts>0)b.putInt("goodsReceipts",receipts);
        int resalePaid=resalePayments.getOrDefault(p.id(),0);if(resalePaid>0)b.putInt("resalePayments",resalePaid);
        if(lastResaleEpoch.containsKey(p.id()))b.putLong("lastResaleEpoch",lastResaleEpoch.get(p.id()));
        int supplierPaid=supplierPayments(p.id());if(supplierPaid>0)b.putInt("supplierPayments",supplierPaid);
        var shop=shops.get(p.id());if(shop!=null){b.putInt("sold",shop.sold());b.putInt("restocked",shop.restocked());}
        return b;
    }
    private void readEconomy(CompoundTag b,Profile p,HolderLookup.Provider registries){
        if(b.contains("wallet",Tag.TAG_COMPOUND)){
            if(p.occupation()!=Occupation.ADVENTURER)throw new IllegalArgumentException("Wallet role mismatch");
            var w=b.getCompound("wallet");
            wallets.put(p.id(),new AdventurerMarket.Wallet(w.getInt("supply"),w.getInt("repair"),w.getLong("lastEpoch"),w.getInt("observed"),w.getInt("earned"),w.getInt("claimed"),w.getInt("huntKills"),w.getInt("paidHunts"),w.getInt("goodsOrders"),w.getInt("goodsSpent"),w.getInt("materialEarned"),w.getInt("partyEarned"),w.getInt("resaleEarned")));
        }
        if(b.contains("lootedGear",Tag.TAG_INT)){
            int count=b.getInt("lootedGear");
            if(p.occupation()!=Occupation.ADVENTURER||count<=0||count>AdventurerMarket.MAX)throw new IllegalArgumentException("Invalid gear acquisition count");
            lootedGear.put(p.id(),count);
        }
        if(b.contains("extraGear",Tag.TAG_LIST)){
            var list=b.getList("extraGear",Tag.TAG_COMPOUND);
            if(p.occupation()!=Occupation.ADVENTURER||list.size()>MAX_EXTRA_GEAR||gearAcquisitions(p)<list.size())throw new IllegalArgumentException("Invalid gear inventory");
            var bag=new ArrayList<ItemStack>();
            for(int i=0;i<list.size();i++){var item=ItemStack.parse(registries,list.getCompound(i)).orElseThrow();if(!NpcGearRules.equipment(item))throw new IllegalArgumentException("Invalid gear item");bag.add(item);}
            if(!bag.isEmpty())extraGear.put(p.id(),bag);
        }
        if(b.contains("blade")){
            var blade=net.minecraft.world.item.ItemStack.parse(registries,b.get("blade")).orElseThrow();
            if(!HuntContract.melee(p)||!blade.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get())||blade.getCount()!=1
                ||blade.getDamageValue()>=blade.getMaxDamage()||gearAcquisitions(p)==0)throw new IllegalArgumentException("Invalid purchased blade");
            blades.put(p.id(),blade);
        }
        if(b.contains("spareBlades",Tag.TAG_LIST)){
            var list=b.getList("spareBlades",Tag.TAG_COMPOUND);
            if(!HuntContract.melee(p)||list.size()>MAX_SPARE_BLADES||gearAcquisitions(p)<list.size())throw new IllegalArgumentException("Invalid spare blades");
            var spares=new ArrayList<net.minecraft.world.item.ItemStack>();
            for(int i=0;i<list.size();i++){
                var spare=net.minecraft.world.item.ItemStack.parse(registries,list.getCompound(i)).orElseThrow();
                if(!spare.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get())||spare.getCount()!=1||spare.getDamageValue()>=spare.getMaxDamage())throw new IllegalArgumentException("Invalid spare blade");
                spares.add(spare);
            }
            if(!spares.isEmpty())spareBlades.put(p.id(),spares);
        }
        if(b.contains("armor",Tag.TAG_LIST)){
            var list=b.getList("armor",Tag.TAG_COMPOUND);
            if(p.occupation()!=Occupation.ADVENTURER||list.size()>4||gearAcquisitions(p)<list.size())throw new IllegalArgumentException("Invalid owned armor");
            var pieces=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
            for(int i=0;i<list.size();i++){
                var piece=ItemStack.parse(registries,list.getCompound(i)).orElseThrow();var slot=NpcArmorChoice.slot(piece);
                if(slot==null||pieces.putIfAbsent(slot,piece)!=null)throw new IllegalArgumentException("Invalid armor slot");
            }
            if(!pieces.isEmpty())ownedArmor.put(p.id(),pieces);
        }
        if(b.contains("spareArmor",Tag.TAG_LIST)){
            var list=b.getList("spareArmor",Tag.TAG_COMPOUND);
            if(p.occupation()!=Occupation.ADVENTURER||list.size()>MAX_SPARE_ARMOR||gearAcquisitions(p)<list.size())throw new IllegalArgumentException("Invalid spare armor");
            var pieces=new ArrayList<ItemStack>();
            for(int i=0;i<list.size();i++){
                var piece=ItemStack.parse(registries,list.getCompound(i)).orElseThrow();
                if(NpcArmorChoice.slot(piece)==null)throw new IllegalArgumentException("Invalid spare armor piece");
                pieces.add(piece);
            }
            if(!pieces.isEmpty())spareArmor.put(p.id(),pieces);
        }
        if(b.contains("goodsReceipts",Tag.TAG_INT)){
            int n=b.getInt("goodsReceipts");
            if(p.occupation()!=Occupation.BLACKSMITH||n<=0||n>AdventurerMarket.MAX)throw new IllegalArgumentException("Invalid goods receipts");
            goodsReceipts.put(p.id(),n);
        }
        if(b.contains("supplierPayments",Tag.TAG_INT)){
            int paid=b.getInt("supplierPayments");
            if(p.occupation()!=Occupation.BLACKSMITH||paid<0||paid>goodsReceipts(p.id()))throw new IllegalArgumentException("Invalid supplier payments");
            if(paid>0)supplierPayments.put(p.id(),paid);
        }
        if(b.contains("resalePayments",Tag.TAG_INT)){
            int amount=b.getInt("resalePayments");
            if(p.occupation()!=Occupation.BLACKSMITH||amount<=0||amount>goodsReceipts(p.id())-supplierPayments(p.id()))throw new IllegalArgumentException("Invalid resale payout");
            resalePayments.put(p.id(),amount);
        }
        if(b.contains("lastResaleEpoch",Tag.TAG_LONG)){
            long epoch=b.getLong("lastResaleEpoch");
            if(p.occupation()!=Occupation.ADVENTURER||epoch<0||wallet(p).resaleEarned()<=0)throw new IllegalArgumentException("Invalid resale epoch");
            lastResaleEpoch.put(p.id(),epoch);
        }
        if(b.contains("hunt",Tag.TAG_COMPOUND)){
            if(!HuntContract.supported(p))throw new IllegalArgumentException("Invalid hunt profile");
            var h=b.getCompound("hunt");
            var hunt=new HuntContract(h.getLong("floor"),h.getLong("since"),h.getUUID("quarry"),HuntContract.Status.valueOf(h.getString("status")));
            if(hunt.quarry().equals(p.id())||hunt.floor()>p.currentFloor()||hunt.floor()<p.birthFloor()
                ||hunt.active()&&hunt.floor()!=p.currentFloor())throw new IllegalArgumentException("Invalid hunt floor");
            hunts.put(p.id(),hunt);
            if(hunt.active()&&quarryClaims.put(hunt.quarry(),p.id())!=null)throw new IllegalArgumentException("Duplicate active quarry");
        }
        if(p.occupation()==Occupation.ADVENTURER){
            long ownedCount=(blade(p.id()).isEmpty()?0:1)+spareBlades.getOrDefault(p.id(),List.of()).size()+spareArmor.getOrDefault(p.id(),List.of()).size()+extraGear.getOrDefault(p.id(),List.of()).size();
            var armor=ownedArmor.get(p.id());if(armor!=null)ownedCount+=armor.size();
            if(ownedCount>gearAcquisitions(p))throw new IllegalArgumentException("Gear exceeds recorded acquisitions");
        }
        if(b.contains("sold",Tag.TAG_INT)){
            var service=AdventurerMarket.forRole(p.occupation());
            if(service==null)throw new IllegalArgumentException("Shop role mismatch");
            shops.put(p.id(),new AdventurerMarket.Shop(service,b.getInt("sold"),b.getInt("restocked")));
        }
    }
    private static State readState(CompoundTag b,long floor,int schema){
        int[] pos=b.getIntArray("destinations"),t=b.getIntArray("traits"),n=b.getIntArray("needs");
        if(pos.length!=4||t.length!=4||n.length!=5)throw new IllegalArgumentException("Invalid NPC vectors");
        var p=new Profile(b.getUUID("id"),b.getString("name"),floor,Occupation.valueOf(b.getString("job")),
            CombatClass.valueOf(b.getString("class")),Ambition.valueOf(b.getString("ambition")),pos[0],pos[1],pos[2],pos[3],new Personality(t[0],t[1],t[2],t[3]),schema>=2?b.getLong("birthFloor"):floor,schema>=2?b.getLong("relocatedAt"):0);
        List<Memory> mem=new ArrayList<>();
        var a=b.getList("memories",Tag.TAG_COMPOUND);
        if(a.size()>128)throw new IllegalArgumentException("Too many memories");
        for(int i=0;i<a.size();i++){
            var q=a.getCompound(i);mem.add(new Memory(q.getUUID("event"),q.getUUID("actor"),q.getLong("day"),EventType.valueOf(q.getString("type"))));
        }
        return new State(p,new Needs(n[0],n[1],n[2],n[3],n[4]),mem);
    }
}
