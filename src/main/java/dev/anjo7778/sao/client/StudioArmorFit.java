package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;

/** Experimental stock armor fitting only. Never interpret arbitrary modded
 * models as vanilla cuboids, or alter item stacks, protection, or collision. */
public final class StudioArmorFit {
    private StudioArmorFit(){}
    public static boolean optedIn(LivingEntity actor){
        var c=Minecraft.getInstance();
        return actor==c.player&&HdAvatarSkins.allowed(c)&&HdAvatarSkins.baseTexture()!=null
            &&!actor.isInvisible()&&!actor.isSpectator()
            &&AvatarLooks.current().studio().shape().enabled()&&AvatarLooks.current().studio().armorFit();
    }
    public static boolean stock(LivingEntity actor,EquipmentSlot slot){
        var item=actor.getItemBySlot(slot).getItem();
        return item.getClass()==ArmorItem.class&&item instanceof ArmorItem armor&&armor.getEquipmentSlot()==slot
            &&"minecraft".equals(BuiltInRegistries.ITEM.getKey(item).getNamespace());
    }
    static boolean region(LivingEntity actor,EquipmentSlot slot){
        return actor.getItemBySlot(slot).isEmpty()||(optedIn(actor)&&stock(actor,slot));
    }
}
