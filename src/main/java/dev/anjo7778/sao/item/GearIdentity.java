package dev.anjo7778.sao.item;

import dev.anjo7778.sao.simulation.MaterialRules.Rarity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Rarity is authored on actual gear by loot/crafting content.
 * A master's craftsmanship alone never invents a legendary or unique design. */
public final class GearIdentity {
    private GearIdentity(){}
    public static ResourceLocation design(ItemStack item){
        var tag=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound("sao_design");
        String raw=tag.getString("id");
        return raw.isEmpty()||raw.length()>160||!raw.contains(":")?null:ResourceLocation.tryParse(raw);
    }
    public static ResourceLocation set(ItemStack item){
        var tag=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound("sao_design");
        String raw=tag.getString("set");
        return raw.isEmpty()||raw.length()>160||!raw.contains(":")?null:ResourceLocation.tryParse(raw);
    }
    public static Rarity rarity(ItemStack item){
        var tag=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getCompound("sao_design");
        try{
            var rarity=Rarity.valueOf(tag.getString("rarity"));
            if((rarity==Rarity.LEGENDARY||rarity==Rarity.UNIQUE)&&design(item)==null)return Rarity.COMMON;
            return rarity;
        }catch(IllegalArgumentException ignored){
            return switch(item.getRarity()){
                case COMMON->Rarity.COMMON;case UNCOMMON->Rarity.UNCOMMON;
                case RARE->Rarity.RARE;case EPIC->Rarity.EPIC;
            };
        }
    }
}
