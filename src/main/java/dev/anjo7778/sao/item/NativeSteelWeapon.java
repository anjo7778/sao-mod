package dev.anjo7778.sao.item;

import dev.anjo7778.sao.simulation.MaterialRules;
import dev.anjo7778.sao.simulation.SteelWeaponSpec;
import dev.anjo7778.sao.simulation.WeaponRules;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.SimpleTier;
import java.util.List;

/** Additional craftable steel weapons. The original forged sword, NPC economy
 * and saved records are untouched. These initially use the standard quality tier. */
public final class NativeSteelWeapon extends SwordItem {
    private final SteelWeaponSpec spec;
    private static Tier tier(SteelWeaponSpec spec){
        var steel=new MaterialRules.EquipmentMaterial(MaterialRules.Material.STEEL,MaterialRules.Rarity.COMMON,MaterialRules.CraftQuality.STANDARD).effective();
        return new SimpleTier(BlockTags.INCORRECT_FOR_IRON_TOOL,spec.durability,6f,(float)(6*steel.edge()-4),14,
            ()->Ingredient.of(SaoItems.STEEL_INGOT.get()));
    }
    public NativeSteelWeapon(SteelWeaponSpec spec){this(spec,tier(spec));}
    private NativeSteelWeapon(SteelWeaponSpec spec,Tier tier){
        super(tier,new Item.Properties().attributes(SwordItem.createAttributes(tier,spec.bonusDamage,spec.speedModifier)));
        this.spec=spec;
    }
    public SteelWeaponSpec spec(){return spec;}
    public WeaponRules.Family family(){return spec.family;}
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flag){
        super.appendHoverText(stack,context,tooltip,flag);
        tooltip.add(Component.translatable("tooltip.sao.weapon_family."+spec.family.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sao.starter_weapon").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.sao.weapon_grip."+spec.family.grip.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
    }
}
