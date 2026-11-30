package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.world.CityRules;
import dev.anjo7778.sao.world.FloorTravel;
import dev.anjo7778.sao.world.SaoWorldData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import java.util.Map;
import java.util.WeakHashMap;

/** Only called after presence of the optional mod was checked. Epic Fight owns
 * movement, its stamina, attack resolution, guard, dodge and damage reactions.
 * SAO does not start any scheduled native player hit when this backend is active. */
public final class EpicFightPlayerBridge {
    private static final Map<ServerPlayer,ServerLevel> ENTERED=new WeakHashMap<>();
    private EpicFightPlayerBridge(){}
    public static boolean eligible(ServerPlayer p){
        var level=p.serverLevel();
        return p.isAlive()&&!p.isSpectator()&&!p.isPassenger()
            &&CityRules.hasRegionalSettlements(level)
            &&SaoWorldData.get(level.getServer()).isUnlocked(FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ()));
    }
    public static void tick(ServerPlayer p){
        if(!eligible(p)){ENTERED.remove(p);return;}
        var level=p.serverLevel();
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(patch==null)return;
        if(!p.isCreative()&&!level.getServer().isDedicatedServer())EpicDefenseBootstrap.initialize(p,patch);
        if(p.tickCount%4==0){
            // Read-only compatibility snapshot. No SAO move, technique cooldown,
            // or attack clock is restored while Epic Fight owns player combat.
            int stamina=patch.getMaxStamina()<=0?0:(int)Math.max(0,Math.min(100,100*patch.getStamina()/patch.getMaxStamina()));
            var none=dev.anjo7778.sao.simulation.SkillWheelStatus.of(k->0,k->false,k->false,k->false,null);
            dev.anjo7778.sao.network.CombatNetwork.send(p,patch.isEpicFightMode()&&dev.anjo7778.sao.world.SwordCombat.supports(p),
                stamina,dev.anjo7778.sao.simulation.SwordActions.Phase.IDLE,
                dev.anjo7778.sao.simulation.SwordActions.Skill.HORIZONTAL.move,0,0,false,0,0,0,0,none);
        }
        if(ENTERED.get(p)==level)return;
        // Once per world entry, not every tick: players retain Epic Fight's mode toggle.
        patch.toEpicFightMode(true);
        ENTERED.put(p,level);
    }
    /** A delayed animated strike can use a different item from the current hand.
     * Return null for an unattributed animated hit instead of granting false mastery. */
    public static ItemStack killingWeapon(ServerPlayer p,DamageSource source){
        if(source instanceof EpicFightDamageSource hit){
            ItemStack used=hit.getUsedItem();
            if(!used.isEmpty())return used;
            return p.getMainHandItem().isEmpty()?ItemStack.EMPTY:null;
        }
        return p.getMainHandItem();
    }
    /** Native direct attack qualification for the isolated Creative training target. */
    public static boolean nativeAttack(ServerPlayer p,DamageSource source){
        return source instanceof EpicFightDamageSource hit&&source.getEntity()==p&&source.getDirectEntity()==p
            &&!source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)&&hit.getAnimation()!=null
            &&hit.getAnimation().get() instanceof yesman.epicfight.api.animation.types.AttackAnimation;
    }
}
