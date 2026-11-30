package dev.anjo7778.sao.world;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** A conservative anvil service: use the entire book only if every effect is compatible. */
final class NpcEnchantChoice {
    record Result(ItemStack item,int price){}
    private NpcEnchantChoice(){}
    static Result apply(ItemStack gear,ItemStack book){
        if(gear.isEmpty()||!gear.isDamageableItem()||!book.is(Items.ENCHANTED_BOOK)||book.getCount()!=1)return null;
        var old=gear.getOrDefault(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        var stored=book.getOrDefault(DataComponents.STORED_ENCHANTMENTS,ItemEnchantments.EMPTY);
        var next=new ItemEnchantments.Mutable(old);
        int cost=8;boolean changed=false;
        for(var entry:stored.entrySet()){
            var enchant=entry.getKey();int level=entry.getIntValue();
            if(enchant.is(EnchantmentTags.CURSE)||!enchant.value().canEnchant(gear)||level<1||level>enchant.value().getMaxLevel())return null;
            for(var existing:next.keySet())if(!existing.equals(enchant)&&!Enchantment.areCompatible(existing,enchant))return null;
            int current=next.getLevel(enchant);
            int target=Math.min(enchant.value().getMaxLevel(),current==level?current+1:Math.max(current,level));
            if(target>current){
                next.set(enchant,target);changed=true;
                cost+=Math.min(64,enchant.value().getAnvilCost()*target*2);
            }
        }
        if(!changed||cost>128)return null;
        var output=gear.copy();output.set(DataComponents.ENCHANTMENTS,next.toImmutable());
        return new Result(output,cost);
    }
}
