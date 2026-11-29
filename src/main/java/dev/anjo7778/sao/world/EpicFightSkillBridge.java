package dev.anjo7778.sao.world;

import dev.anjo7778.sao.diagnostics.LocalActionTrace;

import dev.anjo7778.sao.compat.EpicFightPlayerBridge;
import dev.anjo7778.sao.compat.EpicFightSaoAnimations;
import dev.anjo7778.sao.compat.ImportedSwordPlan;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.EpicSkillLedger;
import dev.anjo7778.sao.simulation.EpicSkillPlan;
import dev.anjo7778.sao.simulation.EpicStrikeSequence;
import dev.anjo7778.sao.simulation.SwordTrailPlan;
import dev.anjo7778.sao.simulation.SwordActions;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import dev.anjo7778.sao.simulation.SonicLeapRules;
import dev.anjo7778.sao.simulation.SaoSwordMotion;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** SAO skill authorization around the real Epic Fight collider. Never calls
 * Player.attack, hurt, native SwordActions.claimHit or an independent damage timer. */
public final class EpicFightSkillBridge {
    private static final Map<ServerPlayer,Session> SESSIONS=new WeakHashMap<>();
    private EpicFightSkillBridge(){}
    private static final class Session{
        final EpicSkillLedger ledger;
        final DeveloperSwordTest.Session test;
        long lastIntent=-100,lastComplete=-100;
        PendingConnect connect;
        Active active;
        Preview preview;
        boolean shown;
        Session(SwordCombatData.Entry old,long now,DeveloperSwordTest.Session test){
            this.test=test;
            ledger=new EpicSkillLedger(old==null?null:old.clock(),old==null?null:old.selected(),now);
        }
    }
    private record PendingConnect(Skill skill,long requested,long trace,ServerLevel level,UUID target,ItemStack main,ItemStack off){}
    private static final class Preview {
        final Skill skill;final long deadline,trace;final ItemStack main,off;
        int strike;boolean ended,aborted;
        Preview(ServerPlayer p,Skill skill,long now){
            this.skill=skill;trace=LocalActionTrace.current();deadline=now+EpicSkillPlan.get(skill).deadlineTicks()+40;
            main=p.getMainHandItem().copy();off=p.getOffhandItem().copy();
        }
    }
    private static final class Active{
        final ServerLevel level;
        final UUID target;
        final Skill skill;
        ItemStack main;
        final ItemStack off;
        final long deadline,trace;
        double damage;
        final EpicStrikeSequence sequence;
        final double skillDamageMultiplier;
        final Vec3 leapStart,leapDirection;
        final double leapBudget;
        final long started;
        boolean wearVerified,leapDriving;
        Vec3 stepOrigin,stepDirection,stepVelocity;
        double stepBudget;
        long stepStarted;
        int stepTicks;
        Vec3 importedOrigin,importedLast,importedDirection;
        double importedMin,importedMax;
        Active(ServerPlayer p,LivingEntity victim,Skill skill,long now,Vec3 motion){
            level=p.serverLevel();target=victim.getUUID();this.skill=skill;trace=LocalActionTrace.current();
            main=p.getMainHandItem().copy();off=p.getOffhandItem().copy();
            leapStart=motion==null?null:p.position();leapDirection=motion==null?null:motion.normalize();
            leapBudget=motion==null?0:motion.horizontalDistance();started=now;
            var plan=EpicSkillPlan.get(skill);
            sequence=new EpicStrikeSequence(plan.strikes().size());
            skillDamageMultiplier=SwordSkillData.damageMultiplier(p,level,skill);
            deadline=now+plan.deadlineTicks();
        }
        int strike(){return sequence.index();}
        boolean matches(Skill skill,int strike){return this.skill==skill&&strike()==strike;}
    }
    private static long now(ServerPlayer p){return p.serverLevel().getServer().overworld().getGameTime();}
    private static SwordCombatData.Key key(ServerPlayer p){return new SwordCombatData.Key(false,p.getUUID());}
    private static SwordCombatData data(ServerPlayer p){return SwordCombatData.get(p.serverLevel().getServer());}
    private static Session session(ServerPlayer p){
        var test=DeveloperSwordTest.session(p);var old=SESSIONS.get(p);
        if(old==null||old.test!=test){
            boolean shown=old!=null&&old.shown;
            if(old!=null&&old.active!=null){
                stopImported(p,old.active);stopStep(p,old.active);stopLeap(p,old.active);
                LocalActionTrace.done(old.active.trace,"session_changed",old.active.skill,old.active.sequence.landed(),old.active.damage);
            }
            if(old!=null&&old.preview!=null)LocalActionTrace.done(old.preview.trace,"preview_interrupted",old.preview.skill,0,0);
            old=new Session(test==null?data(p).entry(key(p)):null,now(p),test);
            old.shown=shown;SESSIONS.put(p,old);
        }
        return old;
    }
    private static long mastery(ServerPlayer p){
        var test=DeveloperSwordTest.session(p);if(test!=null)return test.mastery;
        return CharacterProgressData.get(p.serverLevel().getServer())
        .state(new CharacterProgressData.Owner(CharacterProgressData.Kind.PLAYER,p.getUUID())).mastery(dev.anjo7778.sao.simulation.CharacterProgress.Mastery.SWORD);
    }
    private static boolean freeCooldown(Session s){return s.test!=null&&!s.test.cooldown;}
    private static boolean freeStamina(Session s){return s.test!=null&&!s.test.stamina;}
    private static int cooldown(Session s,Skill skill,long now){return freeCooldown(s)?0:s.ledger.cooldown(skill,now);}
    static float testStamina(ServerPlayer p){var patch=EpicFightCapabilities.getServerPlayerPatch(p);return patch==null?0:patch.getStamina();}
    static int testRegen(ServerPlayer p){var patch=EpicFightCapabilities.getServerPlayerPatch(p);return patch==null?0:patch.getStaminaRegenAwaitTicks();}
    static void restoreTestStamina(ServerPlayer p,float stamina,int regen){
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);if(patch!=null){patch.setStamina(Math.max(0,Math.min(patch.getMaxStamina(),stamina)));patch.setStaminaRegenAwaitTicks(regen);}
    }
    public static boolean enableTestBattle(ServerPlayer p){
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(patch==null)return false;
        if(!patch.isEpicFightMode())patch.toEpicFightMode(true);
        return true;
    }
    public static boolean isSkillDamage(net.minecraft.world.damagesource.DamageSource source){
        return source instanceof EpicFightDamageSource hit&&EpicFightSaoAnimations.owns(hit.getAnimation().registryName());
    }
    private static boolean available(ServerPlayer p,ServerPlayerPatch patch){
        return EpicFightPlayerBridge.eligible(p)&&(!p.isCreative()||DeveloperSwordTest.enabled(p))&&patch!=null&&patch.isEpicFightMode()
            &&SwordCombat.supports(p)&&patch.getHoldingItemCapability(net.minecraft.world.InteractionHand.MAIN_HAND).getWeaponCategory()==CapabilityItem.WeaponCategories.SWORD;
    }
    private static float percent(ServerPlayerPatch patch){
        return patch==null||patch.getMaxStamina()<=0?0:Math.max(0,Math.min(100,100*patch.getStamina()/patch.getMaxStamina()));
    }
    private static void persist(ServerPlayer p,Session s,ServerPlayerPatch patch){
        if(s.test!=null||p.isCreative())return;
        data(p).store(key(p),new SwordCombatData.Entry(s.ledger.save(now(p),(int)percent(patch)),s.ledger.selected()));
    }
    private static void sync(ServerPlayer p,Session s,ServerPlayerPatch patch,boolean available){
        Skill selected=s.ledger.selected();
        Skill active=s.active==null?selected:s.active.skill;
        var phase=s.active!=null&&!s.active.sequence.aborted()&&s.active.sequence.landed()<active.move.hits?SwordActions.Phase.WINDUP:
            s.active!=null||s.preview!=null||s.ledger.recovering(now(p))?SwordActions.Phase.RECOVERY:SwordActions.Phase.IDLE;
        long time=now(p);
        boolean context=available&&!patch.isHoldingAny()&&!patch.getEntityState().hurt()&&!p.isUsingItem()
            &&p.onGround()&&!p.isInWater()&&!CityRules.isSafeZone(p.serverLevel(),p.getBlockX(),p.getBlockZ());
        boolean immediate=context&&s.connect==null&&phase==SwordActions.Phase.IDLE
            &&!patch.getEntityState().inaction()&&patch.getEntityState().canUseSkill();
        // Shared target resolution only when a timing-eligible follow-up exists.
        var targets=new java.util.HashMap<Boolean,LivingEntity>();
        var wheel=dev.anjo7778.sao.simulation.SkillWheelStatus.of(skill->cooldown(s,skill,time),
            skill->available&&EpicSkillLedger.supported(skill)&&SwordSkillData.learned(p,p.serverLevel(),skill),
            skill->immediate&&(freeStamina(s)||percent(patch)>=skill.move.cost),
            skill->{
                if(!context||!canOfferConnect(p,s,patch,skill,time)||percent(patch)<skill.move.cost)return false;
                boolean leap=skill==Skill.SONIC_LEAP;
                if(!targets.containsKey(leap))targets.put(leap,connectTarget(p,patch,skill));
                return SwordCombat.validSkillApproach(p,targets.get(leap),skill);
            },s.connect==null?null:s.connect.skill());
        CombatNetwork.send(p,available,(int)percent(patch),phase,active.move,0,cooldown(s,selected,time),
            available&&EpicSkillLedger.supported(selected)&&SwordSkillData.learned(p,p.serverLevel(),selected),0,selected.ordinal(),s.active==null?0:s.active.sequence.landed(),0,wheel);
        s.shown=available;
    }
    private static void notice(ServerPlayer p,String reason,Object... args){
        LocalActionTrace.notice(reason);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sao.control."+reason,args),true);
    }
    public static void tick(ServerPlayer p){
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        boolean ready=available(p,patch);
        Session s=SESSIONS.get(p);
        if(s==null&&!ready)return;
        s=session(p);
        if(s.preview!=null){
            tickPreview(p,s,patch,ready);
            if(p.tickCount%4==0||!ready)sync(p,s,patch,ready);
            return;
        }
        if(s.active!=null){
            var a=s.active;var clip=EpicFightSaoAnimations.get(a.skill,a.strike());
            boolean alive=ready&&a.level==p.serverLevel()&&now(p)<a.deadline&&clip!=null;
            if(a.importedOrigin!=null){
                if(alive&&!validateImportedProgress(p,a))alive=false;
            }else if(a.leapStart!=null){
                if(alive&&!a.sequence.attempted()&&!a.sequence.aborted()&&!a.sequence.complete()
                    &&patch.getAnimator().getPlayer(clip).isPresent()&&valid(p,a)){
                    alive=driveLeap(p,a);
                }else stopLeap(p,a);
            }else if(a.stepOrigin!=null){
                if(alive&&!a.sequence.attempted()&&!a.sequence.aborted()&&!a.sequence.complete()&&valid(p,a)){
                    if(SaoSwordMotion.usesNativeStep(a.skill)){
                        // Wait through the link, then drive from the real
                        // backend clip clock rather than an independent timer.
                        var playing=patch.getAnimator().getPlayerFor(null);
                        if(playing!=null&&playing.getRealAnimation()==clip){
                            if(!playing.getAnimation().get().isLinkAnimation())driveStep(p,a,playing.getElapsedTime());
                        }else if(now(p)-a.stepStarted>4)stopStep(p,a);
                    }else if(patch.getAnimator().getPlayer(clip).isPresent())driveStep(p,a,-1);
                    else stopStep(p,a);
                }else stopStep(p,a);
            }
            if(!alive||a.sequence.aborted()||a.sequence.complete())finish(p,s,patch,ready);
            else if(a.sequence.readyNext()){
                // Natural end is necessary, but do not overwrite another action begun meanwhile.
                var current=patch.getAnimator().getPlayerFor(null);
                var playing=current==null?null:current.getRealAnimation();
                boolean previous=playing==clip||playing==yesman.epicfight.gameasset.Animations.EMPTY_ANIMATION;
                if(!previous||!a.wearVerified||!valid(p,a))finish(p,s,patch,ready);
                else if(!patch.getEntityState().inaction()){
                    a.sequence.advance();a.wearVerified=false;
                    var next=EpicFightSaoAnimations.get(a.skill,a.strike());
                    if(next==null)finish(p,s,patch,ready);
                    else{
                        patch.setAttackTarget((LivingEntity)a.level.getEntity(a.target));
                        if(next.get().imported())beginImported(p,a,next.get().importedPlan());
                        patch.playAnimationSynchronized(next,0);
                        if(!next.get().imported())beginStep(p,a);
                        LocalActionTrace.note(a.trace,"server","strike_dispatched",a.skill,a.strike()+1,-1);
                        sync(p,s,patch,true);
                    }
                }
            }else if(!patch.getAnimator().getPlayer(clip).isPresent()
                ||(!a.sequence.attempted()&&!valid(p,a)))finish(p,s,patch,ready);
        }
        tickConnect(p,s,patch,ready);
        if(ready&&(!s.shown||p.tickCount%4==0)||!ready&&s.shown)sync(p,s,patch,ready);
    }
    private static void finish(ServerPlayer p,Session s,ServerPlayerPatch patch,boolean ready){
        var a=s.active;
        if(a!=null){
            stopImported(p,a);
            stopStep(p,a);
            if(a.leapStart!=null){
                stopLeap(p,a);
                if(LocalActionTrace.enabled()||Boolean.getBoolean("sao.epicFightProbe")){
                    var moved=p.position().subtract(a.leapStart);
                    var target=a.level.getEntity(a.target);
                    com.mojang.logging.LogUtils.getLogger().info("SAO_LEAP_RESULT travel={} forward={} target_gap={} attempted={} confirmed={}",
                        moved.horizontalDistance(),moved.dot(a.leapDirection),target==null?-1:p.distanceTo(target),
                        a.sequence.attempted(),a.sequence.landed());
                }
            }
            LocalActionTrace.done(a.trace,a.sequence.complete()?"completed":"interrupted_or_missed",a.skill,a.sequence.landed(),a.damage);
        }
        if(a!=null){
            if(a.sequence.complete())s.lastComplete=now(p);
            else{
                s.lastComplete=-100;
                if(s.connect!=null){LocalActionTrace.done(s.connect.trace(),"connect_interrupted",s.connect.skill(),0,0);s.connect=null;}
            }
        }
        s.active=null;
        if(s.test!=null&&a!=null)DeveloperSwordTest.finishReport(p,a.skill,a.sequence.complete());
        persist(p,s,patch);sync(p,s,patch,ready);
    }
    private static LivingEntity connectTarget(ServerPlayer p,ServerPlayerPatch patch,Skill skill){
        var target=patch.getTarget();
        return SwordCombat.validSkillApproach(p,target,skill)?target:SwordCombat.aimedTarget(p,p.serverLevel(),skill);
    }
    private static boolean canOfferConnect(ServerPlayer p,Session s,ServerPlayerPatch patch,Skill skill,long time){
        boolean confirmed=s.active!=null?s.active.sequence.landed()==s.active.skill.move.hits&&!s.active.sequence.aborted()
            :time-s.lastComplete<=dev.anjo7778.sao.simulation.SkillConnectRules.WINDOW;
        if(s.test!=null||s.preview!=null||skill==null||!EpicSkillLedger.supported(skill)
            ||!SwordSkillData.learned(p,p.serverLevel(),skill)
            ||!dev.anjo7778.sao.simulation.SkillConnectRules.canQueue(confirmed,s.connect!=null,s.ledger.recoveryTicks(time),cooldown(s,skill,time))
            ||p.isUsingItem()||patch.isHoldingAny()||patch.getEntityState().hurt()||!p.onGround()||p.isInWater())return false;
        return true;
    }
    private static boolean offerConnect(ServerPlayer p,Session s,ServerPlayerPatch patch,Skill skill,long time){
        if(!canOfferConnect(p,s,patch,skill,time))return false;
        var target=connectTarget(p,patch,skill);if(!SwordCombat.validSkillApproach(p,target,skill))return false;
        s.connect=new PendingConnect(skill,time,LocalActionTrace.current(),p.serverLevel(),target.getUUID(),p.getMainHandItem().copy(),p.getOffhandItem().copy());
        LocalActionTrace.receipt("queued_skill_connect",skill);
        if(Boolean.getBoolean("sao.epicFightProbe"))com.mojang.logging.LogUtils.getLogger().info("SAO_EF_CONNECT_QUEUED {}",skill);
        notice(p,"skill_connect",SwordSkillData.skillName(skill));return true;
    }
    private static void tickConnect(ServerPlayer p,Session s,ServerPlayerPatch patch,boolean ready){
        var q=s.connect;if(q==null)return;
        long time=now(p);
        if(!ready||s.test!=null||s.preview!=null||q.level()!=p.serverLevel()
            ||!dev.anjo7778.sao.simulation.SkillConnectRules.live(q.requested(),time)
            ||p.isUsingItem()||patch.isHoldingAny()||patch.getEntityState().hurt()||!p.onGround()||p.isInWater()
            ||!ItemStack.matches(q.main(),p.getMainHandItem())||!ItemStack.matches(q.off(),p.getOffhandItem())){
            s.connect=null;LocalActionTrace.done(q.trace(),"connect_cancelled",q.skill(),0,0);return;
        }
        if(s.active!=null||s.ledger.recovering(time)||patch.getEntityState().inaction()||!patch.getEntityState().canUseSkill()
            ||cooldown(s,q.skill(),time)>0||time-s.lastIntent<2)return;
        s.connect=null;
        var target=connectTarget(p,patch,q.skill());
        if(target==null||!target.getUUID().equals(q.target())){
            LocalActionTrace.done(q.trace(),"connect_target_changed",q.skill(),0,0);return;
        }
        LocalActionTrace.resumeQueued(p,q.trace(),
            ()->intent(p,dev.anjo7778.sao.network.CombatNetwork.DIRECT_SKILL,q.skill().ordinal()));
    }
    public static void intent(ServerPlayer p,int action,int direction){
        boolean directTest=action==6&&DeveloperSwordTest.enabled(p);
        boolean direct=action==dev.anjo7778.sao.network.CombatNetwork.DIRECT_SKILL;
        if(action!=3&&action!=4&&action!=5&&!directTest&&!direct){notice(p,"epicfight_controls");return;}
        if(p.isCreative()&&!DeveloperSwordTest.enabled(p)){notice(p,"test_off");return;}
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(!available(p,patch)){notice(p,"epicfight_equip");return;}
        Session s=session(p);long time=now(p);
        if(time-s.lastIntent<2){notice(p,"recovering");return;}s.lastIntent=time;
        if(patch.isHoldingAny()){notice(p,"using");return;}
        if(s.connect!=null){notice(p,"skill_connect_pending");return;}
        if(s.active!=null||s.preview!=null||s.ledger.recovering(time)||patch.getEntityState().inaction()||!patch.getEntityState().canUseSkill()){
            if(direct&&offerConnect(p,s,patch,Skill.fromIndex(direction),time))return;
            notice(p,"recovering");sync(p,s,patch,true);return;
        }
        long mastery=mastery(p);
        if(action==3||action==5){
            Skill chosen=action==3?s.ledger.next(mastery,k->SwordSkillData.learned(p,p.serverLevel(),k)):Skill.fromIndex(direction);
            if(chosen==null){notice(p,"no_other_skill");return;}
            if(!EpicSkillLedger.supported(chosen)){notice(p,"epicfight_pending");return;}
            if(!SwordSkillData.learned(p,p.serverLevel(),chosen)||!s.ledger.select(chosen,mastery)){LocalActionTrace.receipt("rejected_skill_locked",chosen);p.displayClientMessage(SwordSkillData.lockedMessage(chosen,mastery),true);return;}
            LocalActionTrace.receipt("selected",chosen);
            persist(p,s,patch);sync(p,s,patch,true);
            notice(p,"selected",net.minecraft.network.chat.Component.translatable("skill.sao."+chosen.name().toLowerCase(java.util.Locale.ROOT)));return;
        }
        Skill selected=directTest||direct?Skill.fromIndex(direction):s.ledger.selected();
        if(selected==null){notice(p,"epicfight_pending");return;}
        if(!EpicSkillLedger.supported(selected)){notice(p,"epicfight_pending");return;}
        if(!SwordSkillData.learned(p,p.serverLevel(),selected)){LocalActionTrace.receipt("rejected_skill_locked",selected);p.displayClientMessage(SwordSkillData.lockedMessage(selected,mastery),true);return;}
        if(directTest&&!s.ledger.select(selected,mastery)){LocalActionTrace.receipt("rejected_skill_locked",selected);return;}
        // Test mode explicitly targets only its owned dummy. If no usable dummy
        // is in range, X is a targetless cosmetic preview, not a silent rejection.
        LivingEntity testTarget=s.test==null?null:DeveloperSwordTest.target(p);
        boolean trainingHit=s.test!=null&&SwordCombat.validSkillApproach(p,testTarget,selected)
            &&p.onGround()&&!p.isInWater()&&!p.isUsingItem()
            &&(selected!=Skill.SONIC_LEAP||SwordCombat.prepareSkillLeap(p,testTarget)!=null);
        if(s.test!=null&&!trainingHit){
            if(preview(p,selected)){
                String reason=testTarget==null?"no_dummy":!p.onGround()||p.isInWater()||p.isUsingItem()?"ground_or_item":
                    !SwordCombat.validSkillApproach(p,testTarget,selected)?"dummy_invalid":"leap_blocked";
                LocalActionTrace.note(LocalActionTrace.current(),"server","preview_"+reason,selected,-1,-1);
                LocalActionTrace.notice("test_preview");
                LocalActionTrace.notice("test_preview_"+reason);
                String shortReason=switch(reason){
                    case "no_dummy"->"No dummy";
                    case "ground_or_item"->"Need solid ground";
                    case "dummy_invalid"->"Dummy out of reach";
                    default->"Approach blocked";
                };
                p.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    selected.name().replace('_',' ')+"  |  Preview only  |  "+shortReason),true);
            }else notice(p,"recovering");
            return;
        }
        int wait=cooldown(s,selected,time);
        if(wait>0){if(direct&&offerConnect(p,s,patch,selected,time))return;
            notice(p,"cooldown",String.format(java.util.Locale.ROOT,"%.1f",wait/20.0));return;}
        if(!freeStamina(s)&&percent(patch)<selected.move.cost){notice(p,"stamina",selected.move.cost);return;}
        if(p.isUsingItem()){notice(p,"using");return;}
        if(!p.onGround()||p.isInWater()){notice(p,"skill_ground");return;}
        if(CityRules.isSafeZone(p.serverLevel(),p.getBlockX(),p.getBlockZ())){notice(p,"safe_zone");return;}
        var target=s.test!=null?testTarget:patch.getTarget();
        if(!SwordCombat.validSkillApproach(p,target,selected))target=SwordCombat.aimedTarget(p,p.serverLevel(),selected);
        if(!SwordCombat.validSkillApproach(p,target,selected)){notice(p,"target");return;}
        Vec3 leap=selected==Skill.SONIC_LEAP?SwordCombat.prepareSkillLeap(p,target):null;
        if(selected==Skill.SONIC_LEAP&&leap==null){notice(p,"leap");return;}
        var animation=EpicFightSaoAnimations.get(selected);
        if(animation==null){notice(p,"epicfight_pending");return;}
        // Commit cost/cooldown before starting the real animation; no refund on a miss.
        if(!s.ledger.beginSkill(selected,time,mastery,freeStamina(s)?100:percent(patch),freeCooldown(s))){LocalActionTrace.receipt("rejected_ledger",selected);return;}
        if(!freeStamina(s)){
            float cost=patch.getMaxStamina()*selected.move.cost/100f;
            patch.setStamina(Math.max(0,patch.getStamina()-cost));
            patch.setStaminaRegenAwaitTicks(Math.max(patch.getStaminaRegenAwaitTicks(),30));
        }
        if(s.test!=null)DeveloperSwordTest.beginReport(p,selected);
        s.active=new Active(p,target,selected,time,leap);
        persist(p,s,patch);
        patch.setAttackTarget(target);
        if(animation.get().imported())beginImported(p,s.active,animation.get().importedPlan());
        patch.playAnimationSynchronized(animation,0);
        LocalActionTrace.receipt("accepted_attack",selected);
        LocalActionTrace.visual(s.active.trace,selected);
        LocalActionTrace.note(s.active.trace,"server","strike_dispatched",selected,1,-1);
        // Real, bounded ground movement through vanilla velocity. The animated
        // root stays stationary relative to the entity. No teleport, extra
        // damage event, artificial contact or expanded sword hitbox.
        if(!animation.get().imported()){
            if(leap!=null){if(!driveLeap(p,s.active))s.active.sequence.abort();}
            else beginStep(p,s.active);
        }
        sync(p,s,patch,true);
    }
    /** Independent, short, paid-strike movement. A blocked or crowded
     * step falls back to an in-place strike, never extends acquisition range
     * or grants a hit. Each strike is planned only once. */
    private static void beginImported(ServerPlayer p,Active a,ImportedSwordPlan.Clip clip){
        // Stop the prior strike's allowance before starting the new one.
        stopImported(p,a);stopStep(p,a);stopLeap(p,a);
        if(!(a.level.getEntity(a.target) instanceof LivingEntity victim))return;
        Vec3 delta=victim.position().subtract(p.position());
        double gap=delta.horizontalDistance();
        Vec3 direction=gap>.001?new Vec3(delta.x/gap,0,delta.z/gap):new Vec3(0,0,1);
        double max=a.skill==Skill.SONIC_LEAP?a.leapBudget:Math.min(clip.maxForward(),Math.max(0,gap-SaoSwordMotion.MIN_GAP));
        max=Math.max(0,Math.min(2.05,max));
        double scale=a.skill==Skill.SONIC_LEAP?Math.min(2,max/Math.max(.01,clip.impactForward())):
            clip.maxForward()>.001?Math.min(1,max/clip.maxForward()):1;
        double min=Math.max(-.12,clip.minForward()*scale);
        // Ground, wall, floor and safe-zone checks are server-side before
        // any actual native movement. Shorten blocked normal attacks to zero.
        if(!SwordCombat.clearSkillLeapStep(p,direction.scale(max))
            ||!SwordCombat.clearSkillLeapStep(p,direction.scale(min))){max=0;min=0;scale=0;}
        a.importedOrigin=p.position();a.importedLast=p.position();a.importedDirection=direction;
        a.importedMin=min;a.importedMax=max;
        CombatNetwork.sendImportedMotion(p,new CombatNetwork.ImportedMotion(p.getUUID(),a.skill.ordinal(),a.strike(),
            true,direction.x,direction.z,scale,min,max));
        if(Boolean.getBoolean("sao.epicFightProbe"))com.mojang.logging.LogUtils.getLogger().info(
            "SAO_IMPORTED_ROOT_GRANT {} strike={} min={} max={} scale={}",a.skill,a.strike()+1,min,max,scale);
    }
    private static boolean importedWithin(ServerPlayer p,Active a){
        if(a.importedOrigin==null)return true;
        if(p.serverLevel()!=a.level||!p.onGround()||p.isInWater()||p.getAbilities().flying||p.isPassenger())return false;
        var displacement=p.position().subtract(a.importedOrigin);
        double along=displacement.dot(a.importedDirection);
        double sideways=Math.abs(displacement.x*a.importedDirection.z-displacement.z*a.importedDirection.x);
        return Math.abs(displacement.y)<=.14&&along>=a.importedMin-.12&&along<=a.importedMax+.12&&sideways<=.18;
    }
    private static boolean validateImportedProgress(ServerPlayer p,Active a){
        if(!importedWithin(p,a))return false;
        var current=p.position();
        var back=a.importedLast.subtract(current);
        if(back.horizontalDistance()>1.25||!SwordCombat.clearSkillLeapStep(p,new Vec3(back.x,0,back.z)))return false;
        a.importedLast=current;return true;
    }
    private static void stopImported(ServerPlayer p,Active a){
        if(a.importedOrigin==null)return;
        if(Boolean.getBoolean("sao.epicFightProbe")&&p.serverLevel()==a.level)
            com.mojang.logging.LogUtils.getLogger().info("SAO_IMPORTED_ROOT_RESULT {} strike={} displacement={}",
                a.skill,a.strike()+1,p.position().subtract(a.importedOrigin));
        CombatNetwork.stopImportedMotion(p);
        a.importedOrigin=null;a.importedLast=null;a.importedDirection=null;
    }
    private static void beginStep(ServerPlayer p,Active a){
        stopStep(p,a);
        if(a.skill==Skill.SONIC_LEAP||!p.onGround()||p.isInWater()||p.isPassenger()
            ||!(a.level.getEntity(a.target) instanceof LivingEntity victim)||!valid(p,a)
            ||Math.abs(p.getY()-victim.getY())>.6)return;
        var profile=SaoSwordMotion.profile(a.skill,a.strike());
        var delta=victim.position().subtract(p.position());
        double gap=delta.horizontalDistance();
        var offset=SaoSwordMotion.plan(profile,gap);
        if(gap<.001)return;
        Vec3 forward=new Vec3(delta.x/gap,0,delta.z/gap);
        Vec3 right=new Vec3(-forward.z,0,forward.x);
        Vec3 travel=forward.scale(offset.forward()).add(right.scale(offset.lateral()));
        double distance=travel.horizontalDistance();
        if(distance<.04||distance>SaoSwordMotion.MAX_STEP
            ||!SwordCombat.clearSkillLeapStep(p,travel))return;
        a.stepOrigin=p.position();a.stepDirection=travel.normalize();a.stepBudget=distance;
        a.stepTicks=profile.ticks();a.stepStarted=now(p);
        if(!SaoSwordMotion.usesNativeStep(a.skill))driveStep(p,a,-1);
    }
    private static void driveStep(ServerPlayer p,Active a,double phase){
        if(a.stepOrigin==null)return;
        if(!p.onGround()||p.isInWater()||p.isPassenger()
            ||!(a.level.getEntity(a.target) instanceof LivingEntity victim)||!valid(p,a)){
            stopStep(p,a);return;
        }
        Vec3 moved=p.position().subtract(a.stepOrigin);
        double advanced=moved.dot(a.stepDirection);
        double sideways=moved.x*a.stepDirection.z-moved.z*a.stepDirection.x;
        long elapsed=now(p)-a.stepStarted;
        if(Math.abs(moved.y)>.12||elapsed<0||elapsed>=(SaoSwordMotion.usesNativeStep(a.skill)?12:a.stepTicks)){stopStep(p,a);return;}
        double speed=SaoSwordMotion.usesNativeStep(a.skill)?
            SaoSwordMotion.nativeSpeed(a.skill,a.strike(),a.stepBudget,advanced,sideways,phase):
            SaoSwordMotion.speed(a.stepBudget,advanced,sideways,(int)elapsed,a.stepTicks);
        if(speed<=0){stopStep(p,a);return;}
        Vec3 step=a.stepDirection.scale(speed);
        double before=victim.position().subtract(p.position()).horizontalDistance();
        double after=victim.position().subtract(p.position().add(step)).horizontalDistance();
        // Validate each actual upcoming segment as well as the original route.
        if(!SaoSwordMotion.safeGap(before,after)||!SwordCombat.clearSkillLeapStep(p,step)){
            stopStep(p,a);return;
        }
        a.stepVelocity=step;
        p.setDeltaMovement(step.x,p.getDeltaMovement().y,step.z);p.hurtMarked=true;
    }
    private static void stopStep(ServerPlayer p,Active a){
        if(a.stepVelocity!=null){
            Vec3 v=p.getDeltaMovement();
            // Do not erase unrelated knockback or a new traversal action.
            double magnitude=v.horizontalDistance();
            // A ServerPlayer may already report zero horizontal velocity
            // while the client still retains our last motion packet. Send
            // the explicit stop in that case too. Preserve unrelated faster
            // or differently directed motion rather than resetting it.
            boolean ownedOrZero=magnitude<.001||
                (magnitude<=SaoSwordMotion.MAX_SPEED+.03
                &&(v.x*a.stepVelocity.x+v.z*a.stepVelocity.z)>
                    magnitude*a.stepVelocity.horizontalDistance()*.9);
            if(p.serverLevel()==a.level&&p.onGround()&&ownedOrZero){
                p.setDeltaMovement(0,v.y,0);
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
                p.hurtMarked=true;
            }
            if(a.stepOrigin!=null&&p.serverLevel()==a.level){
                Vec3 observed=p.position().subtract(a.stepOrigin);
                com.mojang.logging.LogUtils.getLogger().debug(
                    "SAO_STEP_STOP skill={} strike={} planned={} observed={} stopSent={}",
                    a.skill,a.strike()+1,a.stepBudget,observed,ownedOrZero&&p.onGround());
            }
        }
        a.stepVelocity=null;a.stepOrigin=null;a.stepDirection=null;a.stepBudget=0;a.stepTicks=0;
    }
    private static void stopLeap(ServerPlayer p,Active a){
        if(!a.leapDriving)return;
        a.leapDriving=false;
        Vec3 velocity=p.getDeltaMovement();
        p.setDeltaMovement(0,velocity.y,0);p.hurtMarked=true;
    }
    /** Refresh a bounded impulse during the early attack, using real measured
     * progress so ground friction cannot leave the new short blade out of reach.
     * A newly blocked corridor, invalid approach or overshoot aborts the paid
     * action; the collider remains the sole source of health loss. */
    private static boolean driveLeap(ServerPlayer p,Active a){
        if(a.leapStart==null)return true;
        if(!leapProgress(p,a,false)||!p.onGround()||p.isInWater()
            ||!(a.level.getEntity(a.target) instanceof LivingEntity victim)
            ||!SwordCombat.validSkillApproach(p,victim,a.skill)){
            stopLeap(p,a);return false;
        }
        Vec3 moved=p.position().subtract(a.leapStart);
        double forward=moved.dot(a.leapDirection);
        double gap=victim.position().subtract(p.position()).dot(a.leapDirection);
        double speed=now(p)-a.started>=SonicLeapRules.DRIVE_TICKS?0:
            SonicLeapRules.approachSpeed(a.leapBudget,forward,gap);
        if(speed<=0){stopLeap(p,a);return true;}
        Vec3 step=a.leapDirection.scale(speed);
        if(Math.hypot(moved.x+step.x,moved.z+step.z)>SonicLeapRules.MAX_TRAVEL
            ||!SwordCombat.clearSkillLeapStep(p,step)){
            LocalActionTrace.note(a.trace,"server","leap_step_blocked");
            stopLeap(p,a);return false;
        }
        p.setDeltaMovement(step.x,p.getDeltaMovement().y,step.z);
        p.hurtMarked=true;a.leapDriving=true;
        return true;
    }
    private static boolean valid(ServerPlayer p,Active a){
        return a.level==p.serverLevel()&&now(p)<a.deadline&&p.isAlive()&&SwordCombat.supports(p)
            &&ItemStack.matches(a.main,p.getMainHandItem())&&ItemStack.matches(a.off,p.getOffhandItem())
            &&a.level.getEntity(a.target) instanceof LivingEntity victim&&SwordCombat.validSkillApproach(p,victim,a.skill)
            &&leapProgress(p,a,false)&&importedWithin(p,a);
    }
    private static boolean leapProgress(ServerPlayer p,Active a,boolean impact){
        if(a.leapStart==null)return a.skill!=Skill.SONIC_LEAP;
        Vec3 moved=p.position().subtract(a.leapStart);
        return SonicLeapRules.validDisplacement(moved.x,moved.y,moved.z,a.leapDirection.x,a.leapDirection.z,impact);
    }
    public static boolean canCollide(ServerPlayer p,Skill skill,int strike){
        var s=SESSIONS.get(p);
        return s!=null&&s.test==DeveloperSwordTest.session(p)&&s.active!=null&&s.active.matches(skill,strike)&&s.active.sequence.canAttempt(strike)
            &&available(p,EpicFightCapabilities.getServerPlayerPatch(p))&&valid(p,s.active)
            &&s.active.level.getEntity(s.active.target) instanceof LivingEntity victim
            &&SwordCombat.validSkillTarget(p,victim)&&leapProgress(p,s.active,true);
    }
    /** Called after the actual attack transaction returns, including native weapon wear.
     * Only an unchanged stack with normal 0/1 durability loss can continue the chain. */
    public static void afterCollider(ServerPlayer p,Skill skill,int strike){
        var s=SESSIONS.get(p);var a=s==null?null:s.active;
        if(a==null||!a.matches(skill,strike)||!a.sequence.confirmed()||a.wearVerified)return;
        ItemStack held=p.getMainHandItem();
        if(held.isEmpty()||!ItemStack.matches(a.off,p.getOffhandItem())){
            if(strike+1<skill.move.hits)a.sequence.abort();
            return;
        }
        int delta=held.getDamageValue()-a.main.getDamageValue();
        ItemStack expected=a.main.copy();expected.setDamageValue(held.getDamageValue());
        if(delta<0||delta>1||!ItemStack.matches(expected,held)){
            if(strike+1<skill.move.hits)a.sequence.abort();
            return;
        }
        a.main=held.copy();a.wearVerified=true;
    }
    public static void animationEnded(ServerPlayer p,Skill skill,int strike,boolean natural){
        var s=SESSIONS.get(p);var a=s==null?null:s.active;
        if(a!=null&&a.matches(skill,strike)){
            a.sequence.end(strike,natural);
            LocalActionTrace.note(a.trace,"server",natural?"strike_ended":"strike_interrupted",skill,strike+1,-1);
        }
        if(s!=null&&s.preview!=null&&s.preview.skill==skill&&s.preview.strike==strike){
            s.preview.ended=natural;s.preview.aborted=!natural;
            LocalActionTrace.note(s.preview.trace,"server",natural?"preview_strike_ended":"preview_strike_interrupted",skill,strike+1,-1);
        }
    }
    /** Animation-only test: no damage authorization, no cost or movement. */
    /** Separate harmless authored-motion lab: never enters the paid strike ledger. */
    public static boolean canStartImportedPreview(ServerPlayer p){return canStartImportedPreview(p,true);}
    public static boolean canStartImportedPreview(ServerPlayer p,boolean requireSword){
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(!DeveloperSwordTest.enabled(p)||patch==null||!patch.isEpicFightMode()||!EpicFightPlayerBridge.eligible(p)
            ||(requireSword&&!available(p,patch)))return false;
        var s=session(p);
        return s.active==null&&s.preview==null&&s.connect==null&&!s.ledger.recovering(now(p))
            &&!patch.getEntityState().inaction();
    }
    public static boolean preview(ServerPlayer p,Skill skill){
        var patch=EpicFightCapabilities.getServerPlayerPatch(p);
        if(!DeveloperSwordTest.enabled(p)||!available(p,patch)||skill==null||!EpicSkillLedger.supported(skill))return false;
        var s=session(p);
        if(s.active!=null||s.preview!=null||s.ledger.recovering(now(p))||patch.getEntityState().inaction())return false;
        var clip=EpicFightSaoAnimations.get(skill);if(clip==null)return false;
        s.preview=new Preview(p,skill,now(p));
        patch.setAttackTarget(null);patch.playAnimationSynchronized(clip,0);
        LocalActionTrace.receipt("preview_accepted",skill);
        LocalActionTrace.visual(s.preview.trace,skill);
        LocalActionTrace.note(s.preview.trace,"server","preview_strike_dispatched",skill,1,-1);
        sync(p,s,patch,true);return true;
    }
    private static void tickPreview(ServerPlayer p,Session s,ServerPlayerPatch patch,boolean ready){
        var a=s.preview;var clip=EpicFightSaoAnimations.get(a.skill,a.strike);
        if(!ready||s.test==null||a.aborted||now(p)>=a.deadline||clip==null
            ||!ItemStack.matches(a.main,p.getMainHandItem())||!ItemStack.matches(a.off,p.getOffhandItem())){
            LocalActionTrace.done(a.trace,"preview_interrupted",a.skill,0,0);s.preview=null;return;
        }
        if(a.ended){
            if(a.strike+1>=a.skill.move.hits){LocalActionTrace.done(a.trace,"preview_completed",a.skill,0,0);s.preview=null;return;}
            if(!patch.getEntityState().inaction()){
                var current=patch.getAnimator().getPlayerFor(null);
                var playing=current==null?null:current.getRealAnimation();
                if(playing!=clip&&playing!=yesman.epicfight.gameasset.Animations.EMPTY_ANIMATION){LocalActionTrace.done(a.trace,"preview_interrupted",a.skill,0,0);s.preview=null;return;}
                a.strike++;a.ended=false;
                patch.playAnimationSynchronized(EpicFightSaoAnimations.get(a.skill,a.strike),0);
                LocalActionTrace.note(a.trace,"server","preview_strike_dispatched",a.skill,a.strike+1,-1);
            }
        }else if(!patch.getAnimator().getPlayer(clip).isPresent()){LocalActionTrace.done(a.trace,"preview_interrupted",a.skill,0,0);s.preview=null;}
    }
    /** The alias is invalid without a matching server-paid action and exact quarry. */
    public static void incoming(LivingIncomingDamageEvent event){
        if(!(event.getSource() instanceof EpicFightDamageSource hit)||!EpicFightSaoAnimations.owns(hit.getAnimation().registryName()))return;
        if(!(hit.getEntity() instanceof ServerPlayer p)||hit.getDirectEntity()!=p){event.setCanceled(true);return;}
        var s=SESSIONS.get(p);var a=s==null?null:s.active;
        var clip=a==null?null:EpicFightSaoAnimations.get(a.skill,a.strike());
        if(a==null||clip==null||!clip.registryName().equals(hit.getAnimation().registryName())||!a.target.equals(event.getEntity().getUUID())
            ||!canCollide(p,a.skill,a.strike())||!a.sequence.attempt(a.strike()))event.setCanceled(true);
        else event.setAmount((float)(event.getAmount()*a.skillDamageMultiplier));
    }
    public static void afterDamage(LivingDamageEvent.Post event){
        if(!(event.getSource() instanceof EpicFightDamageSource hit)||!(hit.getEntity() instanceof ServerPlayer p))return;
        var s=SESSIONS.get(p);var a=s==null?null:s.active;
        var clip=a==null?null:EpicFightSaoAnimations.get(a.skill,a.strike());
        if(a!=null&&clip!=null&&clip.registryName().equals(hit.getAnimation().registryName())
            &&a.target.equals(event.getEntity().getUUID())&&event.getNewDamage()>0&&a.sequence.confirm(a.strike())){
            var level=p.serverLevel();
            a.damage+=event.getNewDamage();
            LocalActionTrace.note(a.trace,"hit","confirmed",a.skill,a.sequence.landed(),event.getNewDamage());
            if(s.test!=null)DeveloperSwordTest.hit(p,a.skill,event.getNewDamage());
            else if(a.sequence.landed()==a.skill.move.hits)SwordSkillData.complete(p,level,a.skill);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT,event.getEntity().getX(),
                event.getEntity().getY()+event.getEntity().getBbHeight()*.55,event.getEntity().getZ(),7,.25,.25,.25,.04);
            var delta=event.getEntity().position().subtract(p.position());
            double distance=Math.hypot(delta.x,delta.z);
            if(distance>.001&&!clip.get().imported()){
                double fx=delta.x/distance,fz=delta.z/distance;
                var tint=SwordTrailPlan.color(a.skill.move);
                var dust=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(tint.r(),tint.g(),tint.b()),.8f);
                for(var point:SwordTrailPlan.points(a.skill.move,a.strike(),distance)){
                    level.sendParticles(dust,p.getX()+fx*point.forward()-fz*point.right(),
                        p.getY()+p.getBbHeight()*.62+point.up(),p.getZ()+fz*point.forward()+fx*point.right(),1,0,0,0,0);
                }
            }
            sync(p,s,EpicFightCapabilities.getServerPlayerPatch(p),true);
        }
    }
}
