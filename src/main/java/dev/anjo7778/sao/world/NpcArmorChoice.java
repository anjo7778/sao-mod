package dev.anjo7778.sao.world;

import dev.anjo7778.sao.simulation.NpcEquipmentChoice;
import dev.anjo7778.sao.simulation.NpcRoster.Profile;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Actual armor items only. No class restrictions or free equipment. */
final class NpcArmorChoice {
    static final List<EquipmentSlot> SLOTS=List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);
    private NpcArmorChoice(){}
    static EquipmentSlot slot(ItemStack stack){
        if(stack.isEmpty()||stack.getCount()!=1||!(stack.getItem() instanceof ArmorItem armor)
            ||stack.getMaxDamage()<=0||stack.getDamageValue()>=stack.getMaxDamage())return null;
        var slot=armor.getType().getSlot();
        return SLOTS.contains(slot)?slot:null;
    }
    static int protection(ItemStack stack){
        return slot(stack)==null?0:((ArmorItem)stack.getItem()).getDefense();
    }
    static int price(ItemStack stack){
        return Math.max(12,8+protection(stack)*6);
    }
    static double value(ItemStack stack){
        if(slot(stack)==null)return 0;
        double remaining=1.0-(double)stack.getDamageValue()/stack.getMaxDamage();
        return Math.max(0,(protection(stack)*4+((ArmorItem)stack.getItem()).getToughness()*2+NpcGearRules.enchantmentWeight(stack)*1.5)*(0.4+0.6*remaining));
    }
    static boolean wants(Profile profile,ItemStack current,ItemStack candidate,int balance,int price){
        return slot(candidate)!=null&&candidate.getDamageValue()==0&&price==price(candidate)
            &&balance-price>=NpcEquipmentChoice.reserve(profile.ambition())
            &&value(candidate)>value(current)+0.5;
    }
}
