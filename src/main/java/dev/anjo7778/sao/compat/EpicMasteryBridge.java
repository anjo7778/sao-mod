package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.CharacterProgress.Mastery;
import dev.anjo7778.sao.simulation.WeaponMasteryTree;
import dev.anjo7778.sao.simulation.WeaponRules.Family;
import dev.anjo7778.sao.world.CharacterProgressData;
import dev.anjo7778.sao.world.FloorTravel;
import dev.anjo7778.sao.world.WeaponItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.api.event.types.entity.DealDamageEvent;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import java.util.Map;
import java.util.WeakHashMap;

/** Optional integration: only loaded after Epic Fight's presence was checked.
 * Native Epic Fight still owns animations, collision, hit timing, defense and damage delivery. */
public final class EpicMasteryBridge {
    private static volatile boolean initialized;
    // A source can be reused across targets. Remember this bridge's factor, not the native total.
    // Weak keys release completed attacks; no player attribute or permanent combat state is modified.
    private static final Map<EpicFightDamageSource,Float> APPLIED=new WeakHashMap<>();
    private EpicMasteryBridge(){}

    public static synchronized void init(){
        if(initialized)return;
        EpicFightEventHooks.Entity.DELIVER_DAMAGE_PRE.registerEvent(EpicMasteryBridge::onNativeDamage,"sao:sword_mastery");
        initialized=true;
    }
    public static boolean ready(ServerPlayer player){
        return initialized&&EpicFightCapabilities.getServerPlayerPatch(player)!=null;
    }
    /** Source-aware qualification is necessary: MODIFY_ATTACK_DAMAGE also runs for unrelated damage
     * and carries neither a damage source nor a hand. Never infer an old strike from a newly held sword. */
    public static double damageBonus(ServerPlayer player,EpicFightDamageSource source){
        if(!ready(player)||source.getEntity()!=player||source.getDirectEntity()!=player
            ||source.is(DamageTypeTags.IS_PROJECTILE)||!(source.getAnimation().get() instanceof AttackAnimation)
            ||!FloorTravel.isAincrad(player.serverLevel().getServer())||!EpicFightPlayerBridge.eligible(player)
            ||!player.getOffhandItem().isEmpty())return 0;
        var used=source.getUsedItem();
        // Epic Fight 21.17.3.1 records the actual hand's ItemStack reference in PlayerPatch.getDamageSource.
        // Requiring that reference and an empty offhand confines this first slice to mainhand native swords.
        if(used.isEmpty()||used!=player.getMainHandItem()||WeaponItems.classify(used)!=Family.SWORD)return 0;
        var patch=EpicFightCapabilities.getServerPlayerPatch(player);
        var capability=EpicFightCapabilities.getItemStackCapability(used);
        if(capability.getWeaponCategory()!=CapabilityItem.WeaponCategories.SWORD
            ||capability.getStyle(patch)!=CapabilityItem.Styles.ONE_HAND)return 0;
        var owner=new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,player.getUUID());
        var data=CharacterProgressData.get(player.serverLevel().getServer());
        double maximumHealth=player.getMaxHealth();
        if(maximumHealth<=0)return 0;
        return WeaponMasteryTree.bonus(data.masteryAllocation(owner),data.state(owner).mastery(Mastery.SWORD),
            Math.min(1,player.getHealth()/maximumHealth));
    }
    private static void onNativeDamage(DealDamageEvent.Pre event){
        if(!(event.getEntityPatch().getOriginal() instanceof ServerPlayer player))return;
        var source=event.getDamageSource();
        float next=(float)(1+damageBonus(player,source));
        float before=APPLIED.getOrDefault(source,1.0F);
        if(Float.compare(next,before)==0)return;
        // Adjust our existing factor if health or equipment changed, instead of adding another copy.
        source.attachDamageModifier(ValueModifier.multiplier(next/before));
        if(next==1.0F)APPLIED.remove(source);else APPLIED.put(source,next);
    }
    /** Read-only acceptance evidence. This is only this bridge's multiplier, not total attack damage. */
    public static float appliedMultiplier(EpicFightDamageSource source){return APPLIED.getOrDefault(source,1.0F);}
}
