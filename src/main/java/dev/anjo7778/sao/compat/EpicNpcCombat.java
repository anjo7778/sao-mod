package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.entity.SaoEntities;
import dev.anjo7778.sao.simulation.WeaponRules;
import dev.anjo7778.sao.world.WeaponItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

/** Optional-mod boundary. Call only after CombatBackend.epicFightLoaded().
 * This bridge registers native execution and accepts requests from SAO's actual
 * hunt controller; it never damages a target or debits inventory itself. */
public final class EpicNpcCombat {
    private static boolean initialized;
    private EpicNpcCombat() {}

    public static void init(IEventBus modBus) {
        if (initialized) return;
        initialized = true;
        modBus.addListener(EpicNpcCombat::attributes);
        EpicFightEventHooks.Registry.ENTITY_PATCH.registerEvent(event -> {
            Armatures.registerEntityTypeArmature(SaoEntities.CITY_NPC.get(), Armatures.BIPED);
            event.registerEntityPatch(SaoEntities.CITY_NPC.get(), EpicCityNpcPatch::new);
        }, "sao:native_adventurer");
    }

    private static void attributes(EntityAttributeModificationEvent event) {
        var type = SaoEntities.CITY_NPC.get();
        event.add(type, EpicFightAttributes.WEIGHT);
        event.add(type, EpicFightAttributes.ARMOR_NEGATION);
        event.add(type, EpicFightAttributes.IMPACT);
        event.add(type, EpicFightAttributes.MAX_STRIKES);
        event.add(type, EpicFightAttributes.STUN_ARMOR);
        event.add(type, EpicFightAttributes.OFFHAND_ATTACK_SPEED);
        event.add(type, EpicFightAttributes.OFFHAND_MAX_STRIKES);
        event.add(type, EpicFightAttributes.OFFHAND_ARMOR_NEGATION);
        event.add(type, EpicFightAttributes.OFFHAND_IMPACT);
    }

    public static EpicCityNpcPatch patch(CityNpc npc) {
        return EpicFightCapabilities.getEntityPatch(npc, EpicCityNpcPatch.class);
    }

    static boolean supportedSword(CityNpc npc, EpicCityNpcPatch patch) {
        if (WeaponItems.classify(npc.getMainHandItem()) != WeaponRules.Family.SWORD) return false;
        var capability = EpicFightCapabilities.getItemStackCapability(npc.getMainHandItem());
        // A shield may remain equipped when the native sword capability selects
        // ONE_HAND. Never force an offhand item to disappear or change its style.
        return capability.getWeaponCategory() == CapabilityItem.WeaponCategories.SWORD
                && capability.getStyle(patch) == CapabilityItem.Styles.ONE_HAND;
    }

    public static boolean ready(CityNpc npc) {
        var patch = patch(npc);
        return npc.level() instanceof ServerLevel && npc.isAlive() && npc.boundAdventurer()
                && !npc.isPassenger() && patch != null && !patch.uninitialized()
                && supportedSword(npc, patch);
    }

    public static boolean busy(CityNpc npc) {
        var patch = patch(npc);
        return patch != null && patch.busy();
    }

    public static boolean startAttack(CityNpc npc, Mob victim) {
        var patch = patch(npc);
        return patch != null && ready(npc) && patch.startAttack(victim);
    }

    public static void cancel(CityNpc npc) {
        var patch = patch(npc);
        if (patch != null) patch.cancelAttack();
    }

    public static boolean nativeAttack(CityNpc npc, DamageSource source) {
        var patch = patch(npc);
        return patch != null && patch.nativeDelivery(source);
    }

    public static ItemStack usedWeapon(CityNpc npc, DamageSource source) {
        var patch = patch(npc);
        return patch == null ? ItemStack.EMPTY : patch.deliveryWeapon(source);
    }

    /** Transient observation only; it grants no XP, damage, item or reward. */
    public static long attackSerial(CityNpc npc) {
        var patch = patch(npc);
        return patch == null ? 0L : patch.attackSerial();
    }
}
