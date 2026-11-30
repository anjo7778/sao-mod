package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.world.HuntService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.HumanoidMobPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

/** Native Epic Fight execution for a represented adventurer. SAO's hunt
 * controller requests an attack; the native animation alone owns its movement,
 * phase, collider and damage delivery. No automatic attack/chasing goal is added. */
public final class EpicCityNpcPatch extends HumanoidMobPatch<CityNpc> {
    private Mob quarry;
    private ServerLevel attackLevel;
    private ItemStack attackItem = ItemStack.EMPTY;
    private ItemStack attackItemState = ItemStack.EMPTY;
    private AnimationAccessor<? extends AttackAnimation> attackAnimation;
    private boolean deliveryClaimed;
    private boolean revoked;
    private long attackSerial;

    // A real native delivery can synchronously cause death, settlement, item
    // replacement and Post listeners. Keep its identity through that whole call.
    private EpicFightDamageSource deliverySource;
    private ItemStack deliveryItem = ItemStack.EMPTY;

    public EpicCityNpcPatch(CityNpc original) {
        super(original, Factions.NEUTRAL);
    }

    @Override
    protected void initAnimator(Animator animator) {
        super.initAnimator(animator);
        commonMobAnimatorInit(animator);
    }

    @Override
    public void updateMotion(boolean considerInaction) {
        commonMobUpdateMotion(considerInaction);
    }

    @Override
    protected void initAI() {
        // Existing SAO navigation and party turns stay authoritative.
    }

    @Override
    public void setAIAsInfantry(boolean holdingRangedWeapon) {
    }

    @Override
    public void setAIAsMounted(Entity ridingEntity) {
    }

    @Override
    public boolean overrideRender() {
        // Keep accepted noncombat gestures, work poses and appearance previews.
        // Native animator state is already synchronized by Epic Fight.
        return getEntityState().inaction() || getEntityState().hurt();
    }

    public boolean busy() {
        return getEntityState().inaction() || getEntityState().hurt();
    }

    public long attackSerial() {
        return attackSerial;
    }

    public boolean startAttack(Mob victim) {
        if (!(original.level() instanceof ServerLevel server) || uninitialized()
                || busy() || !EpicNpcCombat.supportedSword(original, this)
                || !original.boundAdventurer() || !original.isAlive()
                || original.isPassenger() || victim == null || !victim.isAlive()
                || victim.level() != server || victim == original
                || !original.hasLineOfSight(victim)
                || !HuntService.authorizedMelee(server, original, victim)) return false;

        quarry = victim;
        attackLevel = server;
        attackItem = original.getMainHandItem();
        attackItemState = attackItem.copy();
        deliveryClaimed = false;
        revoked = false;
        attackAnimation = (attackSerial++ & 1L) == 0L
                ? Animations.BIPED_MOB_ONEHAND1 : Animations.BIPED_MOB_ONEHAND2;
        setAttakTargetSync(victim);
        playAnimationSynchronized(attackAnimation, 0.0F);
        return true;
    }

    @Override
    public void preTick() {
        if (!isLogicalClient() && attackAnimation != null) {
            if (!getServerAnimator().isPlaying(attackAnimation)) {
                clearAuthorization();
            } else if (!deliveryClaimed && !validWindup()) {
                cancelAttack();
            }
        }
        super.preTick();
    }

    private boolean validWindup() {
        return !revoked && original.isAlive() && original.boundAdventurer()
                && !original.isPassenger() && original.level() == attackLevel
                && quarry != null && quarry.isAlive() && quarry.level() == attackLevel
                && original.getTarget() == quarry
                && original.hasLineOfSight(quarry)
                && HuntService.authorizedMelee(attackLevel, original, quarry)
                && original.getMainHandItem() == attackItem
                && ItemStack.matches(attackItemState, attackItem)
                && EpicNpcCombat.supportedSword(original, this);
    }

    @Override
    public boolean isTargetInvulnerable(Entity entity) {
        return entity != quarry || deliveryClaimed || !validWindup()
                || super.isTargetInvulnerable(entity);
    }

    @Override
    public AttackResult attack(EpicFightDamageSource source, Entity target, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || target != quarry || deliveryClaimed
                || !validWindup() || source.getEntity() != original
                || source.getDirectEntity() != original
                || source.getUsedItem() != attackItem
                || source.getAnimation() != attackAnimation) return AttackResult.missed(0.0F);

        deliveryClaimed = true;
        deliverySource = source;
        deliveryItem = attackItem;
        try {
            // This is Epic Fight's own collider callback. Its MobPatch calls
            // doHurtTarget with the native damage source installed by EF's mixin.
            return super.attack(source, target, hand);
        } finally {
            deliverySource = null;
            deliveryItem = ItemStack.EMPTY;
        }
    }

    public boolean nativeDelivery(DamageSource source) {
        return source == deliverySource && deliverySource != null
                && source.getEntity() == original && source.getDirectEntity() == original
                && deliverySource.getUsedItem() == deliveryItem
                && !deliveryItem.isEmpty()
                && deliverySource.getAnimation() != null
                && deliverySource.getAnimation().get() instanceof AttackAnimation;
    }

    public ItemStack deliveryWeapon(DamageSource source) {
        // A death listener may already have replaced the visible mainhand.
        // Read the exact item captured by this collider delivery instead.
        return nativeDelivery(source) ? deliveryItem.copy() : ItemStack.EMPTY;
    }

    public void cancelAttack() {
        if (isLogicalClient()) return;
        revoked = true;
        if (deliveryClaimed && attackAnimation != null
                && getServerAnimator().isPlaying(attackAnimation)) {
            // A delivered attack keeps its native recovery even if settlement
            // removed the quarry or replaced the displayed, worn blade.
            return;
        }
        var animation = attackAnimation;
        clearAuthorization();
        if (animation != null && getServerAnimator().isPlaying(animation)) {
            // playAnimation replaces a pending transition too. stopPlaying
            // alone can leave ServerAnimator's queued native attack intact.
            playAnimationSynchronized(Animations.BIPED_IDLE, 0.0F);
        }
    }

    private void clearAuthorization() {
        if (quarry != null && original.getTarget() == quarry) setAttakTargetSync(null);
        quarry = null;
        attackLevel = null;
        attackItem = ItemStack.EMPTY;
        attackItemState = ItemStack.EMPTY;
        attackAnimation = null;
        deliveryClaimed = false;
        revoked = true;
    }
}
