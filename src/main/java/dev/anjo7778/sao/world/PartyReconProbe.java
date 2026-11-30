package dev.anjo7778.sao.world;

import dev.anjo7778.sao.item.SaoItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.UUID;

/** Development-only access for the explicitly declared initial equipment
 * fixture. The PartyReconProbe class family is excluded from the shipped JAR. */
public final class PartyReconProbe {
    private PartyReconProbe(){}
    public static boolean initialEquipment(ServerLevel level,UUID actor,ItemStack blade,ItemStack armor){
        if(!Boolean.getBoolean("sao.partyReconProbe")||!Boolean.getBoolean("sao.partyDungeonProbe")
            ||!Boolean.getBoolean("sao.nativeNpcProbe")||!"1".equals(System.getenv("SAO_NATIVE_NPC_PROBE"))
            ||!"write".equals(System.getProperty("sao.partyDungeonPhase"))
            ||!"SAO group reconnaissance".equals(level.getServer().getWorldData().getLevelName())
            ||level.getEntity(actor)!=null||!blade.is(SaoItems.STEEL_SWORD.get())||blade.getCount()!=1||blade.getDamageValue()!=0
            ||!armor.is(Items.LEATHER_CHESTPLATE)||armor.getCount()!=1||armor.getDamageValue()!=0)return false;
        var pop=NpcPopulationData.get(level.getServer());var hunt=pop.partyHunt(actor);
        if(pop.state(1,actor)==null||pop.partyRecon(actor).active()||hunt!=null&&hunt.active()
            ||!pop.blade(actor).isEmpty()||!pop.armor(actor,EquipmentSlot.CHEST).isEmpty())return false;
        return pop.acceptGearDrop(1,actor,blade)&&pop.acceptGearDrop(1,actor,armor);
    }
}
