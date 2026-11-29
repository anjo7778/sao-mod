package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.NpcRoster.*;
import dev.anjo7778.sao.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.*;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sao")
@PrefixGameTestTemplate(false)
public final class NpcEquipmentGameTests {
    @GameTest(template="empty")
    public static void actualCacheTransferAndUniqueClaims(GameTestHelper helper){
        var pop=new NpcPopulationData();pop.discover(1,42);
        var p=pop.roster(1).stream().filter(s->HuntContract.melee(s.profile())).findFirst().orElseThrow().profile();
        var chest=new net.minecraft.world.SimpleContainer(3);
        var dungeon=java.util.UUID.randomUUID();var guardian=java.util.UUID.randomUUID();
        var reward=NpcDungeonLoot.assign(NamedGearRewards.reward(helper.getLevel(),true),dungeon,p.id());
        chest.setItem(0,reward);chest.setItem(1,new ItemStack(Items.IRON_CHESTPLATE));
        chest.setItem(2,NpcDungeonLoot.assign(new ItemStack(Items.IRON_HELMET),dungeon,guardian));
        helper.assertTrue(!NpcDungeonLoot.transferAssigned(pop,1,p.id(),chest,java.util.UUID.randomUUID()),"Wrong cache rejected");
        helper.assertTrue(NpcDungeonLoot.transferAssigned(pop,1,p.id(),chest,dungeon),"Exact contributor treasure transferred");
        helper.assertTrue(chest.getItem(0).isEmpty()&&!chest.getItem(1).isEmpty()&&!chest.getItem(2).isEmpty()&&ItemStack.matches(pop.blade(p.id()),reward),"Other equipment untouched; components intact");
        helper.assertTrue(!NpcDungeonLoot.transferAssigned(pop,1,p.id(),chest,dungeon),"No replay or theft of other contributors' gear");
        var sites=new DungeonSiteData();
        var sealed=new DungeonEncounter.Site(dungeon,1,0,310,96,6,guardian,DungeonEncounter.Status.SEALED,java.util.List.of());
        helper.assertTrue(sites.register(sealed)&&!sites.register(sealed),"One site per gate");
        var cleared=sealed.clear(guardian,java.util.List.of(p.id()));
        helper.assertTrue(sites.resolve(sealed,cleared)&&!sites.resolve(sealed,cleared),"Exactly one clear receipt");
        var saved= DungeonSiteData.load(sites.save(new CompoundTag(),helper.getLevel().registryAccess()),helper.getLevel().registryAccess());
        helper.assertTrue(cleared.equals(saved.site(1,0))&&saved.site(1,0).permits(p.id())&&!saved.register(sealed),"Floor-one site, ownership and clear persist");
        var claims=new UniqueGearData();var id=GearIdentity.design(reward);
        helper.assertTrue(claims.claim(id)&&!claims.claim(id),"Unique ID issued at most once");
        var regs=helper.getLevel().registryAccess();
        var restored=UniqueGearData.load(claims.save(new CompoundTag(),regs),regs);
        helper.assertTrue(restored.issued(id)&&!restored.claim(id),"Unique claim persisted");
        helper.succeed();
    }
    @GameTest(template="empty")
    public static void actualGearOwnershipAndResale(GameTestHelper helper){
        var pop=new NpcPopulationData();pop.discover(1,42);
        var buyer=pop.roster(1).stream().filter(s->HuntContract.melee(s.profile())).findFirst().orElseThrow();
        var smith=pop.roster(1).stream().filter(s->s.profile().occupation()==Occupation.BLACKSMITH).findFirst().orElseThrow();
        var id=buyer.profile().id();var seller=smith.profile().id();
        pop.updateNeeds(1,id,new AdventurerMind.Needs(100,100,100,0,0));
        long time=-1;
        for(int t=0;t<24000;t+=100)if(!NpcRoutine.resting(buyer.profile(),t)&&NpcDailyPlan.at(smith,t).activity()==NpcDailyPlan.Activity.WORK){time=t;break;}
        helper.assertTrue(time>=0,"Both NPCs available");
        var iron=new ItemStack(Items.IRON_CHESTPLATE);
        var diamond=new ItemStack(Items.DIAMOND_CHESTPLATE);
        helper.assertTrue(pop.acceptGearDrop(1,id,iron),"Test fixture: real looted iron armor");
        helper.assertTrue(pop.acceptGearDrop(1,id,diamond),"Test fixture: better looted diamond armor");
        helper.assertTrue(ItemStack.matches(pop.armor(id,EquipmentSlot.CHEST),diamond)&&pop.spareArmor(id).size()==1,"Better armor equipped; old armor preserved");
        var standard=NativeSteelSword.forged(MaterialRules.CraftQuality.STANDARD,seller,smith.profile().name());
        helper.assertTrue(pop.buyGoods(1,id,seller,standard,40,time,1),"A real paid sword fixture");
        helper.assertTrue(pop.wallet(buyer.profile()).col()==60&&pop.goodsReceipts(seller)==40,"Exact price conserved");
        var named=NativeSteelSword.forged(MaterialRules.CraftQuality.EXCELLENT,seller,smith.profile().name());
        var custom=named.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var design=new CompoundTag();design.putString("id","sao:test_unique");design.putString("rarity","UNIQUE");custom.put("sao_design",design);
        named.set(DataComponents.CUSTOM_DATA,CustomData.of(custom));
        helper.assertTrue(GearIdentity.rarity(named)==MaterialRules.Rarity.UNIQUE&&NativeSteelSword.equipment(named).rarity()==MaterialRules.Rarity.UNIQUE,"Authored rarity is separate from craft quality");
        helper.assertTrue(pop.acceptGearDrop(1,id,named)&&ItemStack.matches(pop.blade(id),named)&&pop.spareBlades(id).size()==1,"Actual rare weapon preserved with prior sword");
        var bow=new ItemStack(Items.BOW);helper.assertTrue(pop.acceptGearDrop(1,id,bow),"Actual alternative weapon retained");
        var order=new NpcPopulationData.ResaleItem("extra",0,bow);
        int quote=NpcGearRules.resalePrice(bow);
        helper.assertTrue(pop.settleResale(1,id,seller,order,quote,time,2),"Funded exact inventory transfer");
        helper.assertTrue(!pop.settleResale(1,id,seller,order,quote,time,2),"No duplicate sale");
        helper.assertTrue(pop.wallet(buyer.profile()).resaleEarned()==quote&&pop.supplierBudget(seller)==40-quote,"No minted money");
        var regs=helper.getLevel().registryAccess();
        var protection=regs.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        var enchantments=new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(protection,1);
        var book=new ItemStack(Items.ENCHANTED_BOOK);book.set(DataComponents.STORED_ENCHANTMENTS,enchantments.toImmutable());
        helper.assertTrue(pop.acceptGearDrop(1,id,book),"Real enchanted book owned");
        var enchant=pop.enchantOrder(buyer.profile());helper.assertTrue(enchant!=null,"Compatible affordable anvil order");
        helper.assertTrue(pop.settleEnchant(1,id,seller,enchant,time,3),"Actual book consumed for paid enchantment");
        helper.assertTrue(!pop.settleEnchant(1,id,seller,enchant,time,3),"No replay of consumed book");
        var restored=NpcPopulationData.load(pop.save(new CompoundTag(),regs),regs);
        helper.assertTrue(GearIdentity.rarity(restored.blade(id))==MaterialRules.Rarity.UNIQUE&&restored.spareBlades(id).size()==1,"Weapon identity and spare persist");
        helper.assertTrue(restored.armor(id,EquipmentSlot.CHEST).getOrDefault(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY).getLevel(protection)==1,"Actual enchantment persists");
        helper.assertTrue(restored.wallet(buyer.profile()).resaleEarned()==quote&&restored.extraGear(id).isEmpty(),"Resale and consumed book persist");
        helper.succeed();
    }
}
