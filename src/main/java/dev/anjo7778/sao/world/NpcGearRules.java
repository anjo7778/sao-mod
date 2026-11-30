package dev.anjo7778.sao.world;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Actual stack components remain authoritative; rarity is not a stat multiplier. */
final class NpcGearRules {
    private NpcGearRules(){}
    static boolean equipment(ItemStack stack){
        if(stack.isEmpty()||stack.getCount()!=1)return false;
        if(stack.isDamageableItem()&&stack.getDamageValue()>=stack.getMaxDamage())return false;
        return NpcArmorChoice.slot(stack)!=null||stack.getItem() instanceof SwordItem
            ||stack.getItem() instanceof BowItem||stack.getItem() instanceof CrossbowItem
            ||stack.getItem() instanceof ShieldItem||stack.getItem() instanceof TridentItem
            ||stack.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem||stack.getItem() instanceof dev.anjo7778.sao.item.NativeSteelWeapon||stack.is(Items.ENCHANTED_BOOK);
    }
    static int enchantmentWeight(ItemStack stack){
        var enchantments=stack.getOrDefault(stack.is(Items.ENCHANTED_BOOK)?DataComponents.STORED_ENCHANTMENTS:DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        int weight=0;
        for(var entry:enchantments.entrySet())weight+=(entry.getKey().is(net.minecraft.tags.EnchantmentTags.CURSE)?-1:1)*Math.min(10,Math.max(0,entry.getIntValue()));
        return Math.max(-24,Math.min(24,weight));
    }
    static int resalePrice(ItemStack stack){
        if(!equipment(stack))return 0;
        double remaining=stack.isDamageableItem()?1.0-(double)stack.getDamageValue()/stack.getMaxDamage():1.0;
        int base=stack.getItem() instanceof dev.anjo7778.sao.item.AccessoryItem accessory?accessory.price():NpcArmorChoice.slot(stack)!=null?NpcArmorChoice.price(stack):24;
        if(stack.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get()))base=32+8*dev.anjo7778.sao.item.NativeSteelSword.quality(stack).ordinal();
        return Math.max(1,(int)((base+2*enchantmentWeight(stack)+2*dev.anjo7778.sao.item.GearIdentity.rarity(stack).ordinal())*remaining/3));
    }
}
