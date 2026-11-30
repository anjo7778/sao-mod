package dev.anjo7778.sao.world;

import dev.anjo7778.sao.diagnostics.LocalActionTrace;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.network.CombatNetwork;
import dev.anjo7778.sao.simulation.*;
import dev.anjo7778.sao.simulation.SwordActions.Phase;
import dev.anjo7778.sao.simulation.SwordActions.Move;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.*;

/** Authoritative one-handed sword vertical slice. Vanilla damage, loot and durability
 * remain in the actual attack path; the shared clock owns action timing and stamina. */
public final class SwordCombat {
    private static final Map<LivingEntity,Session> SESSIONS=new WeakHashMap<>();
    private static final double REACH=WeaponRules.Family.SWORD.reach;
    private static final class Session {
        final SwordActions clock;
        ServerLevel level;
        ItemStack main=ItemStack.EMPTY,off=ItemStack.EMPTY;
        UUID target,comboTarget,resolvingTarget;
        double resolvingDamage=1,skillDamageMultiplier=1;
        boolean resolvingHitSeen;
        Skill selected=Skill.HORIZONTAL;
        Vec3 leapStart;
        Vec3 dodgeStart,dodgeVector;
        int reaction;
        ServerLevel reactionLevel;
        DamageSource defendedSource;
        long defendedAt=-1;
        boolean resolving,shown;
        long lastIntent=-100,trace;
        double traceDamage;
        int lastPose;
        Session(SwordCombatData.Entry saved,long now){
            clock=SwordActions.restore(saved==null?null:saved.clock(),now);
            if(saved!=null)selected=saved.selected();
        }
        void capture(LivingEntity actor,ServerLevel world){
            level=world;main=actor.getMainHandItem().copy();off=actor.getOffhandItem().copy();
        }
        boolean same(LivingEntity actor,ServerLevel world){
            return level==world&&ItemStack.matches(main,actor.getMainHandItem())&&ItemStack.matches(off,actor.getOffhandItem());
        }
    }
    private SwordCombat(){}
    private static long now(ServerLevel level){return level.getServer().overworld().getGameTime();}
    /** The common mixin must never grant charge to an ordinary attack or a client animation. */
    public static boolean authorizedPlayerHit(net.minecraft.world.entity.player.Player player){
        if(!(player instanceof ServerPlayer p)||dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(p))return false;
        var s=SESSIONS.get(p);
        return s!=null&&s.resolving&&s.resolvingTarget!=null&&eligible(p)&&supports(p);
    }
    public static boolean supports(LivingEntity e){
        var style=WeaponItems.resolve(e.getMainHandItem(),e.getOffhandItem()).style();
        return WeaponItems.classify(e.getMainHandItem())==WeaponRules.Family.SWORD
            &&(style==WeaponRules.Style.SINGLE||style==WeaponRules.Style.SHIELD
                &&dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(e));
    }
    private static boolean scope(LivingEntity e,ServerLevel level){
        return e.isAlive()&&CityRules.hasRegionalSettlements(level)
            &&SaoWorldData.get(level.getServer()).isUnlocked(FloorTravel.currentFloor(level,e.getBlockX(),e.getBlockZ()));
    }
    private static boolean outside(LivingEntity e,ServerLevel level){
        return scope(e,level)&&!CityRules.isSafeZone(level,e.getBlockX(),e.getBlockZ());
    }
    private static boolean eligible(ServerPlayer p){
        return (!p.isCreative()||DeveloperSwordTest.enabled(p))&&!p.isSpectator()&&!p.isPassenger()&&scope(p,p.serverLevel());
    }
    private static SwordCombatData.Key key(LivingEntity e){return new SwordCombatData.Key(e instanceof CityNpc,e.getUUID());}
    private static Session session(LivingEntity e){
        var level=(ServerLevel)e.level();
        return SESSIONS.computeIfAbsent(e,k->new Session(SwordCombatData.get(level.getServer()).entry(key(e)),now(level)));
    }
    private static void persist(Session s,LivingEntity e,ServerLevel level){
        SwordCombatData.get(level.getServer()).store(key(e),new SwordCombatData.Entry(s.clock.save(now(level)),s.selected));
    }
    private static void advance(Session s,LivingEntity actor,ServerLevel level){
        long time=now(level);s.clock.advance(time);
        if(s.level!=null&&!s.same(actor,level)){
            if(s.clock.phase()!=Phase.RECOVERY)s.clock.cancel(time);
            else s.clock.breakCombo();
            s.capture(actor,level);
        }
        if(s.clock.phase()!=Phase.WINDUP){
            if(s.trace!=0){LocalActionTrace.done(s.trace,"interrupted_or_missed",SwordSkillProgress.skillFor(s.clock.move()),s.clock.landedHits(),s.traceDamage);s.trace=0;}
            s.target=null;s.leapStart=null;
        }
        if(s.clock.phase()!=Phase.DODGE){s.dodgeStart=null;s.dodgeVector=null;}
        if(s.clock.combo()==0)s.comboTarget=null;
    }
    private static boolean facing(LivingEntity actor,LivingEntity other,double threshold){
        double yaw=Math.toRadians(actor instanceof CityNpc?actor.getYHeadRot():actor.getYRot());
        Vec3 delta=other.position().subtract(actor.position());
        double b=Math.hypot(delta.x,delta.z);
        return b>.001&&(-Math.sin(yaw)*delta.x+Math.cos(yaw)*delta.z)/b>=threshold;
    }
    private static boolean target(LivingEntity actor,LivingEntity victim,ServerLevel level){
        return target(actor,victim,level,REACH);
    }
    private static boolean target(LivingEntity actor,LivingEntity victim,ServerLevel level,double reach){
        if(actor instanceof ServerPlayer p&&DeveloperSwordTest.enabled(p)){
            if(!DeveloperSwordTest.owns(p,victim))return false;
        }else if(DeveloperSwordTest.isDummy(victim))return false;
        return actor!=victim&&victim instanceof Enemy&&victim.level()==level&&outside(actor,level)&&outside(victim,level)
            &&FloorTravel.currentFloor(level,actor.getBlockX(),actor.getBlockZ())==FloorTravel.currentFloor(level,victim.getBlockX(),victim.getBlockZ())
            &&actor.distanceToSqr(victim)<=reach*reach&&actor.hasLineOfSight(victim)&&facing(actor,victim,.20);
    }
    private static long mastery(LivingEntity actor,ServerLevel level){
        var kind=actor instanceof ServerPlayer?CharacterProgressData.Kind.PLAYER:CharacterProgressData.Kind.NPC;
        var owner=new CharacterProgressData.Owner(kind,actor.getUUID());
        return CharacterProgressData.get(level.getServer()).state(owner).mastery(CharacterProgress.Mastery.SWORD);
    }
    /** Small ground-level advancing thrust, never a teleport or automatic hit at extended reach. */
    private static Vec3 leapMotion(LivingEntity actor,LivingEntity victim,ServerLevel level){
        if(!actor.onGround()||actor.isInWater()||actor.isPassenger()
            ||Math.abs(actor.getY()-victim.getY())>.6)return null;
        Vec3 delta=victim.position().subtract(actor.position());
        double length=Math.hypot(delta.x,delta.z);
        if(length<2.4||length>4.1)return null;
        double travel=Math.min(1.55,Math.max(.6,length-2.15));
        Vec3 dir=new Vec3(delta.x/length,0,delta.z/length);
        long floor=FloorTravel.currentFloor(level,actor.getBlockX(),actor.getBlockZ());
        if(!clearLeapCorridor(actor,level,dir.scale(travel),floor))return null;
        return dir.scale(Math.min(.62,travel*.40));
    }
    /** Sample the complete player footprint and collision box, including chunk
     * boundaries. A missing chunk, cliff, liquid, obstruction or safe zone
     * invalidates the route without forcing new terrain to load. */
    private static boolean clearLeapCorridor(LivingEntity actor,ServerLevel level,Vec3 delta,long floor){
        if(floor<1||delta.lengthSqr()>2.2*2.2||Math.abs(delta.y)>.001)return false;
        int samples=Math.max(1,(int)Math.ceil(delta.length()/.15));
        for(int i=0;i<=samples;i++){
            var box=actor.getBoundingBox().move(delta.scale(i/(double)samples));
            if(!level.getWorldBorder().isWithinBounds(box))return false;
            for(double x:new double[]{box.minX+.01,(box.minX+box.maxX)*.5,box.maxX-.01})
                for(double z:new double[]{box.minZ+.01,(box.minZ+box.maxZ)*.5,box.maxZ-.01}){
                    BlockPos at=BlockPos.containing(x,box.minY+.01,z);
                    if(!level.hasChunkAt(at)||!level.getFluidState(at).isEmpty()
                        ||!level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)
                        ||CityRules.isSafeZone(level,at.getX(),at.getZ())
                        ||FloorTravel.currentFloor(level,at.getX(),at.getZ())!=floor)return false;
                }
            if(!level.noCollision(actor,box))return false;
        }
        return true;
    }
    /** Guard a bounded next velocity segment during an Epic Fight advance. */
    public static boolean clearSkillLeapStep(ServerPlayer p,Vec3 delta){
        var level=p.serverLevel();
        return eligible(p)&&clearLeapCorridor(p,level,new Vec3(delta.x,0,delta.z),
            FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ()));
    }
    /** Shared real movement, with a supported, loaded corridor and no floor/safe-zone crossing. */
    private static boolean tryDodge(Session s,LivingEntity actor,ServerLevel level,int direction){
        if(DefensiveMotion.direction(direction)==null||!actor.onGround()||actor.isInWater()||actor.isPassenger()
            ||!outside(actor,level)||!supports(actor))return false;
        double yaw=Math.toRadians(actor instanceof CityNpc?actor.getYHeadRot():actor.getYRot());
        double x=-Math.sin(yaw),z=Math.cos(yaw);
        double dx=direction==0?-x:direction==1?z:direction==2?-z:x;
        double dz=direction==0?-z:direction==1?-x:direction==2?x:z;
        Vec3 vector=new Vec3(dx,0,dz);
        long floor=FloorTravel.currentFloor(level,actor.getBlockX(),actor.getBlockZ());
        for(double distance:new double[]{.30,.60,.90,1.20,1.50}){
            Vec3 step=vector.scale(distance);
            BlockPos p=BlockPos.containing(actor.position().add(step));
            if(!level.hasChunkAt(p)||!level.noCollision(actor,actor.getBoundingBox().move(step))
                ||!level.getFluidState(p).isEmpty()||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP)
                ||CityRules.isSafeZone(level,p.getX(),p.getZ())||FloorTravel.currentFloor(level,p.getX(),p.getZ())!=floor)return false;
        }
        if(!s.clock.dodge(now(level),direction))return false;
        s.capture(actor,level);s.dodgeStart=actor.position();s.dodgeVector=vector;s.target=null;
        if(actor instanceof CityNpc npc)npc.getNavigation().stop();
        actor.setDeltaMovement(dx*.55,Math.max(0,actor.getDeltaMovement().y),dz*.55);actor.hurtMarked=true;
        return true;
    }
    private static boolean actualEvade(Session s,LivingEntity actor){
        if(s.dodgeStart==null||s.dodgeVector==null)return false;
        Vec3 moved=actor.position().subtract(s.dodgeStart);
        double distance=Math.hypot(moved.x,moved.z);
        return distance>=.25&&distance<=2.2&&(moved.x*s.dodgeVector.x+moved.z*s.dodgeVector.z)>=distance*.5;
    }
    private static int reactionCode(Session s,ServerLevel level){
        return s.reactionLevel==level&&DefensiveMotion.decode(s.reaction,level.getGameTime())!=null?s.reaction:0;
    }
    private static boolean begin(Session s,LivingEntity actor,LivingEntity victim,ServerLevel level,Skill skill){
        if(skill!=null&&!SwordSkillData.learned(actor,level,skill))return false;
        boolean leap=skill==Skill.SONIC_LEAP;
        if(!target(actor,victim,level,leap?4.1:REACH)||!supports(actor)||s.clock.phase()!=Phase.IDLE)return false;
        Vec3 motion=leap?leapMotion(actor,victim,level):null;
        if(leap&&motion==null)return false;
        if(!victim.getUUID().equals(s.comboTarget))s.clock.breakCombo();
        boolean accepted=skill==null?s.clock.attack(now(level)):s.clock.skill(now(level),mastery(actor,level),skill);
        if(!accepted)return false;
        if(actor instanceof ServerPlayer&&skill!=null){
            s.trace=LocalActionTrace.current();s.traceDamage=0;
            LocalActionTrace.receipt("accepted_attack",skill);
        }
        s.capture(actor,level);s.target=victim.getUUID();s.leapStart=leap?actor.position():null;
        s.skillDamageMultiplier=SwordSkillData.damageMultiplier(actor,level,skill);
        if(leap){
            if(actor instanceof CityNpc npc)npc.getNavigation().stop();
            actor.setDeltaMovement(motion);actor.hurtMarked=true;
        }
        return true;
    }
    private static boolean impact(Session s,LivingEntity actor,LivingEntity victim,ServerLevel level){
        if(!target(actor,victim,level))return false;
        if(s.clock.move()!=Move.SONIC_LEAP)return true;
        if(s.leapStart==null)return false;
        Vec3 moved=actor.position().subtract(s.leapStart),toward=victim.position().subtract(s.leapStart);
        double distance=Math.hypot(moved.x,moved.z),direction=Math.hypot(toward.x,toward.z);
        return distance>=.30&&distance<=2.2&&direction>.001
            &&(moved.x*toward.x+moved.z*toward.z)/(distance*direction)>=.5;
    }
    private static float remainingHealth(LivingEntity victim){
        return victim.getHealth()+victim.getAbsorptionAmount();
    }
    private static void confirm(Session s,LivingEntity actor,LivingEntity victim,ServerLevel level,float before){
        boolean landed=remainingHealth(victim)<before;
        if(landed&&SwordTrailPlan.skill(s.clock.move())){
            Vec3 delta=victim.position().subtract(actor.position());
            double distance=Math.hypot(delta.x,delta.z);
            if(distance>.001){
                double fx=delta.x/distance,fz=delta.z/distance;
                var tint=SwordTrailPlan.color(s.clock.move());
                var particle=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(tint.r(),tint.g(),tint.b()),.8f);
                for(var point:SwordTrailPlan.points(s.clock.move(),s.clock.landedHits(),distance)){
                    double x=actor.getX()+fx*point.forward()-fz*point.right();
                    double z=actor.getZ()+fz*point.forward()+fx*point.right();
                    double y=actor.getY()+actor.getBbHeight()*.62+point.up();
                    // Visual feedback only; no new hit source or terrain mutation.
                    level.sendParticles(particle,x,y,z,1,0,0,0,0);
                }
            }
        }
        if(landed&&s.clock.move().hits>1){
            // Cosmetic feedback only after real health/absorption loss, once per confirmed strike.
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK,
                victim.getX(),victim.getY()+victim.getBbHeight()*.55,victim.getZ(),1,0,0,0,0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT,
                victim.getX(),victim.getY()+victim.getBbHeight()*.55,victim.getZ(),4,.2,.25,.2,.04);
        }
        boolean confirmed=s.clock.confirmHit(now(level),landed);
        if(confirmed&&s.trace!=0){
            Skill traced= SwordSkillProgress.skillFor(s.clock.move());
            if(landed){double damage=before-remainingHealth(victim);s.traceDamage+=damage;LocalActionTrace.note(s.trace,"hit","confirmed",traced,s.clock.landedHits(),damage);}
            if(!landed||s.clock.landedHits()==s.clock.move().hits){LocalActionTrace.done(s.trace,landed?"completed":"interrupted_or_missed",traced,s.clock.landedHits(),s.traceDamage);s.trace=0;}
        }
        if(confirmed&&landed&&s.clock.landedHits()==s.clock.move().hits){
            Skill skill=SwordSkillProgress.skillFor(s.clock.move());
            if(skill!=null)SwordSkillData.complete(actor,level,skill);
        }
        if(!supports(actor)||!victim.isAlive()){
            if(s.clock.phase()==Phase.WINDUP)s.clock.cancel(now(level));
            s.clock.breakCombo();
        }
        s.comboTarget=s.clock.combo()>0&&victim.isAlive()?victim.getUUID():null;
        if(s.comboTarget==null)s.clock.breakCombo();
    }
    private static void startResolve(Session s,LivingEntity victim){
        s.resolvingDamage=s.clock.claimedDamage()*s.skillDamageMultiplier;
        s.resolvingHitSeen=false;s.resolving=true;s.resolvingTarget=victim.getUUID();
    }
    private static void endResolve(Session s){s.resolving=false;s.resolvingTarget=null;s.resolvingHitSeen=false;}
    private static void sync(ServerPlayer p,Session s,boolean available){
        int pose=available?s.clock.visualCode(now(p.serverLevel()),p.serverLevel().getGameTime()):0;
        long time=now(p.serverLevel());
        var wheel=dev.anjo7778.sao.simulation.SkillWheelStatus.of(skill->s.clock.skillCooldown(skill,time),
            skill->available&&SwordSkillData.learned(p,p.serverLevel(),skill),
            skill->s.clock.phase()==Phase.IDLE&&outside(p,p.serverLevel())&&!p.isUsingItem()&&s.clock.stamina()>=skill.move.cost,
            skill->false,null);
        CombatNetwork.send(p,available,s.clock.stamina(),s.clock.phase(),s.clock.move(),
            s.clock.combo(),s.clock.skillCooldown(s.selected,time),available&&SwordSkillData.learned(p,p.serverLevel(),s.selected),pose,s.selected.ordinal(),s.clock.landedHits(),reactionCode(s,p.serverLevel()),wheel);
        s.shown=available;s.lastPose=pose;
    }
    public static void attack(AttackEntityEvent event){
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(event.getEntity()))return;
        if(event.isCanceled()||!(event.getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        var s=SESSIONS.get(p);
        if(s!=null&&s.resolving)return;
        if(s!=null){
            advance(s,p,p.serverLevel());
            if(s.clock.phase()!=Phase.IDLE){event.setCanceled(true);return;}
        }
        if(!supports(p)||!(event.getTarget() instanceof LivingEntity victim)||!(victim instanceof Enemy))return;
        if(s==null)s=session(p);
        event.setCanceled(true);
        if(!p.isUsingItem())begin(s,p,victim,p.serverLevel(),null);
        persist(s,p,p.serverLevel());sync(p,s,true);
    }
    public static void playerTick(PlayerTickEvent.Post event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(p)){
            dev.anjo7778.sao.compat.EpicFightPlayerBridge.tick(p);return;
        }
        var level=p.serverLevel();var s=SESSIONS.get(p);
        boolean available=eligible(p)&&supports(p);
        if(s==null){if(!available)return;s=session(p);}
        advance(s,p,level);
        if(s.clock.heldGuard()&&(p.isUsingItem()||p.isShiftKeyDown()||!p.onGround()))s.clock.releaseGuard(now(level));
        if(!available||!outside(p,level)){
            if(s.clock.phase()!=Phase.RECOVERY)s.clock.cancel(now(level));
            else s.clock.breakCombo();
            s.target=null;s.dodgeStart=null;s.leapStart=null;
        }
        if(available&&s.target!=null&&s.clock.claimHit(now(level))){
            var id=s.target;
            if(s.same(p,level)&&level.getEntity(id) instanceof LivingEntity victim&&impact(s,p,victim,level)&&!p.isUsingItem()){
                float before=remainingHealth(victim);
                startResolve(s,victim);
                try{p.swing(InteractionHand.MAIN_HAND);p.attack(victim);}finally{endResolve(s);}
                confirm(s,p,victim,level,before);
            }else{
                s.clock.confirmHit(now(level),false);
                if(s.trace!=0){LocalActionTrace.done(s.trace,"interrupted_or_missed",SwordSkillProgress.skillFor(s.clock.move()),s.clock.landedHits(),s.traceDamage);s.trace=0;}
            }
            // The native hit may have changed real durability. Recovery still applies.
            s.capture(p,level);
            if(s.clock.phase()!=Phase.WINDUP)s.target=null;
        }
        persist(s,p,level);
        if(available&&(p.tickCount%5==0||!s.shown||s.lastPose!=s.clock.visualCode(now(level),level.getGameTime()))||!available&&s.shown){
            sync(p,s,available);
        }
    }
    /** A skill can select the real hostile intersected by the server's view ray.
     * This lets Sonic Leap aim beyond vanilla crosshair entity range without accepting a client hit claim. */
    public static boolean validSkillTarget(ServerPlayer p,LivingEntity victim){return eligible(p)&&victim!=null&&target(p,victim,p.serverLevel());}
    /** Extended selection is not extended damage reach. Only a paid advancing skill
     * may acquire the more distant hostile; the actual collider still uses normal reach. */
    public static boolean validSkillApproach(ServerPlayer p,LivingEntity victim,Skill skill){
        return eligible(p)&&victim!=null&&target(p,victim,p.serverLevel(),skill==Skill.SONIC_LEAP?4.1:REACH);
    }
    /** Full collision-checked approach displacement for Epic Fight's paid
     * advancing animation. Native NPC movement retains its existing impulse. */
    public static Vec3 prepareSkillLeap(ServerPlayer p,LivingEntity victim){
        if(!validSkillApproach(p,victim,Skill.SONIC_LEAP)||!p.onGround()||p.isInWater()
            ||p.isPassenger()||Math.abs(p.getY()-victim.getY())>.6)return null;
        var level=p.serverLevel();
        var delta=victim.position().subtract(p.position());
        double gap=Math.hypot(delta.x,delta.z),distance=dev.anjo7778.sao.simulation.SonicLeapRules.approachDistance(gap);
        if(distance<=0)return null;
        var movement=new Vec3(delta.x/gap*distance,0,delta.z/gap*distance);
        long floor=FloorTravel.currentFloor(level,p.getBlockX(),p.getBlockZ());
        return clearLeapCorridor(p,level,movement,floor)?movement:null;
    }
    public static LivingEntity aimedTarget(ServerPlayer p,ServerLevel level,Skill skill){
        double reach=skill==Skill.SONIC_LEAP?4.1:REACH;
        Vec3 eye=p.getEyePosition(),delta=p.getViewVector(1).scale(reach),end=eye.add(delta);
        var block=level.clip(new net.minecraft.world.level.ClipContext(eye,end,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        double limit=block.getType()==net.minecraft.world.phys.HitResult.Type.MISS?reach*reach:eye.distanceToSqr(block.getLocation());
        LivingEntity best=null;
        for(var other:level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().expandTowards(delta).inflate(1),
                e->e!=p&&e.isAlive()&&e.isPickable()&&!e.isSpectator())){
            var contact=other.getBoundingBox().inflate(.1).clip(eye,end);
            if(contact.isEmpty())continue;
            double dist=eye.distanceToSqr(contact.get());
            if(dist>=limit)continue;
            limit=dist;best=other;
        }
        return best!=null&&target(p,best,level,reach)?best:null;
    }
    private static void notice(ServerPlayer p,String reason,Object... args){
        LocalActionTrace.notice(reason);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sao.control."+reason,args),true);
    }
    /** Only these explicit, bounded intents can be used by the local controls.
     * Action 2 is reserved for the existing server-side acceptance fixture. */
    public static void intent(ServerPlayer p,int action,int direction){
        // Player techniques were replaced by the mastery tree. Reject the old
        // packet/command routes before touching a combat session or saved clock.
        if(action==2||action==3||action==4||action==5||action==6||action==dev.anjo7778.sao.network.CombatNetwork.DIRECT_SKILL)return;
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(p))return;
        var level=p.serverLevel();
        if(action==dev.anjo7778.sao.network.CombatNetwork.GUARD_RELEASE){
            var s=SESSIONS.get(p);if(s!=null){s.clock.releaseGuard(now(level));persist(s,p,level);sync(p,s,eligible(p)&&supports(p));}return;
        }
        if(action==dev.anjo7778.sao.network.CombatNetwork.GUARD_HOLD){
            if(!eligible(p)||!supports(p)||!outside(p,level)||p.isUsingItem()||p.isShiftKeyDown()||!p.onGround())return;
            var s=session(p);advance(s,p,level);long t=now(level);
            boolean changed=direction==0?s.clock.startHeldGuard(t):direction==1&&s.clock.renewHeldGuard(t);
            if(changed){if(direction==0){s.capture(p,level);s.target=null;LocalActionTrace.receipt("guard_started",null);}persist(s,p,level);sync(p,s,true);}
            return;
        }
        boolean direct=action==dev.anjo7778.sao.network.CombatNetwork.DIRECT_SKILL;
        if(!direct&&(action<0||action>5))return;
        if(!eligible(p)){notice(p,scope(p,level)?"survival":"world");return;}
        if(!supports(p)){notice(p,"equip");return;}
        var s=session(p);advance(s,p,level);
        long time=now(level);if(time-s.lastIntent<2)return;s.lastIntent=time;
        if(p.isUsingItem()){notice(p,"using");return;}
        if(action!=3&&action!=5&&!outside(p,level)){notice(p,"safe_zone");return;}
        if(s.clock.phase()!=Phase.IDLE){notice(p,"recovering");sync(p,s,true);return;}
        if(action==3||action==5){
            long skillLevel=mastery(p,level);
            Skill selected=null;
            if(action==5)selected=Skill.fromIndex(direction);
            else for(int i=1;i<Skill.values().length;i++){
                var next=Skill.values()[(s.selected.ordinal()+i)%Skill.values().length];
                if(SwordSkillData.learned(p,level,next)){selected=next;break;}
            }
            if(selected==null){notice(p,"no_other_skill");return;}
            if(!SwordSkillData.learned(p,level,selected)){LocalActionTrace.receipt("rejected_skill_locked",selected);p.displayClientMessage(SwordSkillData.lockedMessage(selected,skillLevel),true);return;}
            // Selection is a saved preference, not a new cooldown or an attack.
            s.selected=selected;LocalActionTrace.receipt("selected",selected);notice(p,"selected",net.minecraft.network.chat.Component.translatable("skill.sao."+selected.name().toLowerCase(java.util.Locale.ROOT)));
        }else if(action==0){
            if(s.clock.stamina()<SwordActions.GUARD_COST){notice(p,"stamina",SwordActions.GUARD_COST);return;}
            if(s.clock.guard(time)){s.capture(p,level);s.target=null;LocalActionTrace.receipt("guard_started",null);}
        }else if(action==4||action==2||direct){
            var selected=direct?Skill.fromIndex(direction):s.selected;
            if(selected==null){notice(p,"target");return;}
            if(!SwordSkillData.learned(p,level,selected)){LocalActionTrace.receipt("rejected_skill_locked",selected);p.displayClientMessage(SwordSkillData.lockedMessage(selected,mastery(p,level)),true);return;}
            int wait=s.clock.skillCooldown(selected,time);
            if(wait>0){notice(p,"cooldown",String.format(java.util.Locale.ROOT,"%.1f",wait/20.0));return;}
            if(s.clock.stamina()<selected.move.cost){notice(p,"stamina",selected.move.cost);return;}
            LivingEntity victim=action==4||direct?aimedTarget(p,level,selected)
                :level.getEntity(direction) instanceof LivingEntity e?e:null;
            if(victim==null){notice(p,"target");return;}
            if(!begin(s,p,victim,level,selected)){notice(p,selected==Skill.SONIC_LEAP?"leap":"target");return;}
            if(direct)s.selected=selected;
        }else if(action==1&&direction>=0&&direction<=3){
            if(s.clock.stamina()<SwordActions.DODGE_COST){notice(p,"stamina",SwordActions.DODGE_COST);return;}
            if(!p.onGround()||p.isInWater()){notice(p,"ground");return;}
            if(!tryDodge(s,p,level,direction)){notice(p,"blocked");return;}
            LocalActionTrace.receipt("dodge_started",null);
        }
        persist(s,p,level);sync(p,s,true);
    }
    /** Called by the existing actual NPC quarry controller, not a second source of damage. */
    public static void npcStrike(CityNpc npc,ServerLevel level,Mob victim,HuntStyle style,NpcPopulationData pop){
        npcStrike(npc,level,victim,style,pop,true,null,false,false);
    }
    /** Tactics delay new attacks only; already paid actions retain the
     * original clock, hit validation, timing and stamina costs. */
    public static void npcStrike(CityNpc npc,ServerLevel level,Mob victim,HuntStyle style,NpcPopulationData pop,
                                 boolean mayStart,Vec3 formation,boolean group,boolean withdrawing){
        if(dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(npc)){
            NativeNpcCombat.tick(npc,level,victim,style,pop,mayStart,formation,group,withdrawing);
            return;
        }
        var s=session(npc);advance(s,npc,level);
        long time=now(level);
        if(s.target!=null&&s.clock.claimHit(time)){
            var id=s.target;
            if(id.equals(victim.getUUID())&&s.same(npc,level)&&impact(s,npc,victim,level)){
                npc.getNavigation().stop();npc.swing(InteractionHand.MAIN_HAND);
                var attack=npc.getAttribute(Attributes.ATTACK_DAMAGE);
                var held=npc.getMainHandItem().copy();
                boolean owned=held.is(dev.anjo7778.sao.item.SaoItems.STEEL_SWORD.get())&&ItemStack.matches(held,pop.blade(npc.getUUID()));
                if(attack!=null)attack.setBaseValue(owned?1.0:style.baseAttack);
                float before=remainingHealth(victim);boolean hurt;
                startResolve(s,victim);
                try{hurt=npc.doHurtTarget(victim);}finally{endResolve(s);}
                if(hurt){
                    if(owned&&pop.wearBlade(npc.getUUID(),held,level))npc.updateDisplayItem();
                    if(victim.isAlive()&&victim.getTarget()==null)victim.setTarget(npc);
                }
                confirm(s,npc,victim,level,before);
            }else{
                s.clock.confirmHit(time,false);
                if(group&&Boolean.getBoolean("sao.partyCombatProbe"))com.mojang.logging.LogUtils.getLogger().info(
                    "SAO_GROUP_STRIKE_MISSED actor={} distance={} facing={} los={} equipment={}",npc.getUUID(),
                    npc.distanceTo(victim),facing(npc,victim,.20),npc.hasLineOfSight(victim),s.same(npc,level));
            }
            s.capture(npc,level);
            if(s.clock.phase()!=Phase.WINDUP)s.target=null;
            return;
        }
        if(s.clock.phase()==Phase.WINDUP||s.clock.phase()==Phase.GUARD||s.clock.phase()==Phase.DODGE){
            npc.getNavigation().stop();return;
        }
        boolean inReach=npc.distanceToSqr(victim)<=REACH*REACH&&npc.hasLineOfSight(victim);
        // A legal live attack point wins over a theoretical formation point.
        // When waiting for a companion, still move toward the assigned lane.
        // Wounded members always withdraw, never use this fallback to attack.
        if(group&&formation!=null&&npc.position().distanceToSqr(formation)>1.0&&(withdrawing||!mayStart||!inReach)){
            moveGroupApproach(npc,formation,style.speed);return;
        }
        if(withdrawing){npc.getNavigation().stop();return;}
        if(group&&inReach&&!target(npc,victim,level)){
            // Stop and allow real LookControl to align the head, rather than
            // issuing a new path toward the target on each facing failure.
            npc.getNavigation().stop();return;
        }
        if(!target(npc,victim,level)){
            if(!group&&s.clock.phase()==Phase.IDLE&&npc.tickCount%12==0&&s.clock.stamina()>=45
                &&Skill.SONIC_LEAP.unlocked(mastery(npc,level))&&begin(s,npc,victim,level,Skill.SONIC_LEAP))return;
            if(npc.tickCount%10==0){
                if(group&&formation!=null)moveGroupApproach(npc,formation,style.speed);
                else npc.getNavigation().moveTo(victim,style.speed);
            }
            return;
        }
        npc.getNavigation().stop();
        // Imperfect reaction to a visible melee swing, not knowledge of a future damage event.
        if(s.clock.phase()==Phase.IDLE&&victim.swinging&&victim.getTarget()==npc&&npc.tickCount%7==0){
            // Occasional lateral evasions, only after a visible hostile swing, never omniscient damage prediction.
            int choice=Math.floorMod(npc.getUUID().hashCode()+npc.tickCount/7,4);
            if(choice==0&&s.clock.stamina()>=40&&tryDodge(s,npc,level,1))return;
            if(choice==1&&s.clock.stamina()>=40&&tryDodge(s,npc,level,2))return;
            if(s.clock.guard(time)){s.capture(npc,level);return;}
        }
        if(mayStart&&s.clock.phase()==Phase.IDLE&&npc.tickCount%4==0){
            // Prefer to finish an earned chain; trained adventurers sometimes choose Horizontal.
            boolean skill=s.clock.combo()==0&&s.clock.stamina()>=40&&npc.tickCount%12==0;
            if(!skill){begin(s,npc,victim,level,null);return;}
            var choices=java.util.Arrays.stream(Skill.values()).filter(k->k!=Skill.SONIC_LEAP
                &&(!group||k.move.hits==1)&&SwordSkillData.learned(npc,level,k)&&s.clock.stamina()>=k.move.cost+8
                &&s.clock.skillCooldown(k,now(level))==0).toList();
            Skill chosen=choices.isEmpty()?null:choices.get(Math.floorMod(npc.getUUID().hashCode()+npc.tickCount/12,choices.size()));
            if(!skill||chosen==null||!begin(s,npc,victim,level,chosen))begin(s,npc,victim,level,null);
        }
    }
    private static void moveGroupApproach(CityNpc npc,Vec3 formation,double speed){
        if(npc.tickCount%10!=0)return;
        var nav=npc.getNavigation();var goal=BlockPos.containing(formation);
        var existing=nav.getPath();
        if(existing!=null&&!nav.isDone()&&existing.getTarget().equals(goal))return;
        var path=nav.createPath(goal,0);
        if(path!=null&&path.canReach())nav.moveTo(path,speed);
    }
    /** Restore stamina during ordinary represented NPC rest, not only while in combat. */
    public static void npcTick(EntityTickEvent.Post event){
        if(!(event.getEntity() instanceof CityNpc npc)||!(npc.level() instanceof ServerLevel level))return;
        if(dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(npc)){
            // Historical clocks remain saved, but cannot advance, strike or
            // supply a second animation/resource authority in native mode.
            SESSIONS.remove(npc);
            if(npc.combatPose()!=0)npc.setCombatPose(0);
            if(npc.reactionPose()!=0)npc.setReactionPose(0);
            return;
        }
        var s=SESSIONS.get(npc);if(s==null){if(npc.combatPose()!=0)npc.setCombatPose(0);return;}
        advance(s,npc,level);
        if(s.clock.phase()==Phase.WINDUP||s.clock.phase()==Phase.GUARD||s.clock.phase()==Phase.DODGE){
            var population=NpcPopulationData.get(level.getServer());var contract=population.hunt(npc.getUUID());
            var groupHunt=population.partyHunt(npc.getUUID());
            boolean validHunt=population.groupTravel(npc.getUUID())?groupHunt!=null&&population.ownsPartyQuarry(npc.getUUID(),groupHunt.quarry()):
                contract!=null&&contract.active();
            if(!supports(npc)||!outside(npc,level)||!validHunt){
                s.clock.cancel(now(level));s.target=null;s.dodgeStart=null;
            }
        }
        persist(s,npc,level);
        npc.setCombatPose(s.clock.visualCode(now(level),level.getGameTime()));
        npc.setReactionPose(reactionCode(s,level));
    }
    public static void damage(LivingIncomingDamageEvent event){
        if(event.isCanceled()||!(event.getEntity().level() instanceof ServerLevel level))return;
        if(DeveloperSwordTest.isDummy(event.getEntity())){
            if(!(event.getSource().getEntity() instanceof ServerPlayer owner)||!DeveloperSwordTest.owns(owner,event.getEntity())
                ||!dev.anjo7778.sao.compat.CombatBackend.epicFightLoaded()||!dev.anjo7778.sao.compat.EpicFightPlayerBridge.nativeAttack(owner,event.getSource())){
                event.setCanceled(true);return;
            }
        }
        if(event.isCanceled())return;
        var actor=event.getEntity();var source=event.getSource();
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(actor)
            ||dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(actor))return;
        if(source.getEntity() instanceof LivingEntity attacker&&source.getDirectEntity()==attacker
            &&!dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(attacker)
            &&(source.is(DamageTypes.MOB_ATTACK)||source.is(DamageTypes.PLAYER_ATTACK))){
            var attack=SESSIONS.get(attacker);
            if(attack!=null&&attack.resolving){
                // Only the selected hostile target receives this authored hit, never vanilla sweeping collateral.
                if(attack.resolvingHitSeen||!actor.getUUID().equals(attack.resolvingTarget)||!target(attacker,actor,level)){event.setCanceled(true);return;}
                attack.resolvingHitSeen=true;
                event.setAmount((float)(event.getAmount()*attack.resolvingDamage));
            }
        }
        if(!(actor instanceof ServerPlayer||actor instanceof CityNpc)||!outside(actor,level)||!supports(actor)
            ||!(source.getEntity() instanceof LivingEntity attacker)||source.getDirectEntity()!=attacker
            ||!(source.is(DamageTypes.MOB_ATTACK)||source.is(DamageTypes.PLAYER_ATTACK))
            ||!outside(attacker,level)||FloorTravel.currentFloor(level,actor.getBlockX(),actor.getBlockZ())!=FloorTravel.currentFloor(level,attacker.getBlockX(),attacker.getBlockZ()))return;
        var s=SESSIONS.get(actor);if(s==null)return;
        advance(s,actor,level);
        if(!s.same(actor,level))return;
        boolean moved=actualEvade(s,actor);
        var result=s.clock.defend(now(level),facing(actor,attacker,.25),moved);
        if(result!=SwordActions.Defense.NONE){
            s.defendedSource=source;s.defendedAt=now(level);persist(s,actor,level);
        }
        switch(result){
            case PARRY->event.setCanceled(true);
            case BLOCK->{
                float multiplier=.4f;
                if(actor instanceof CityNpc npc&&npc.boundAdventurer()){
                    var shield=npc.getOffhandItem().copy();
                    var pop=NpcPopulationData.get(level.getServer());
                    if(pop.wearShield(npc.boundProfile(),shield,Math.max(1,(int)Math.ceil(event.getAmount()/3)),level)){
                        multiplier=.25f;npc.refreshOwnedArmor();
                    }
                }
                event.setAmount(event.getAmount()*multiplier);
            }
            case EVADE->event.setAmount(event.getAmount()*.5f);
            default->{}
        }
    }

    /** NeoForge's final health-loss event, after armor, shields and absorption. */
    public static void afterDamage(LivingDamageEvent.Post event){
        var actor=event.getEntity();
        if(actor.level() instanceof ServerLevel&&DeveloperSwordTest.isDummy(actor)
            &&event.getSource().getEntity() instanceof ServerPlayer owner&&DeveloperSwordTest.owns(owner,actor)
            &&dev.anjo7778.sao.compat.CombatBackend.epicFightLoaded()
            &&dev.anjo7778.sao.compat.EpicFightPlayerBridge.nativeAttack(owner,event.getSource()))
            DeveloperSwordTest.nativeHit(owner,event.getNewDamage());
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(actor)
            ||dev.anjo7778.sao.compat.CombatBackend.npcUsesEpicFight(actor))return;
        if(!(actor.level() instanceof ServerLevel level)||!scope(actor,level)
            ||!(actor instanceof CityNpc||actor instanceof ServerPlayer p&&eligible(p)))return;
        float damage=event.getNewDamage();
        if(!Float.isFinite(damage)||damage<=0)return;
        var source=event.getSource();
        var s=session(actor);long time=now(level);advance(s,actor,level);
        // Successful SAO guard/evade already owns the response to this exact hit.
        if(s.defendedAt==time&&s.defendedSource==source){s.defendedSource=null;return;}
        boolean hostile=source.getEntity() instanceof Enemy&&source.getEntity()==source.getDirectEntity()
            &&source.is(DamageTypes.MOB_ATTACK)&&outside(actor,level);
        var reaction=DefensiveMotion.classify(damage,actor.getMaxHealth(),hostile);
        if(reaction==null)return;
        Vec3 from=source.getSourcePosition();
        Vec3 delta=from==null?Vec3.ZERO:from.subtract(actor.position());
        double yaw=Math.toRadians(actor instanceof CityNpc?actor.getYHeadRot():actor.getYRot());
        var direction=DefensiveMotion.fromSource(-Math.sin(yaw)*delta.x+Math.cos(yaw)*delta.z,
            Math.cos(yaw)*delta.x+Math.sin(yaw)*delta.z);
        s.reaction=DefensiveMotion.encode(reaction,direction,level.getGameTime());s.reactionLevel=level;
        if(reaction==DefensiveMotion.Reaction.STAGGER&&supports(actor)){
            s.clock.stagger(time);s.target=null;s.comboTarget=null;s.dodgeStart=null;s.dodgeVector=null;s.leapStart=null;
            if(actor instanceof CityNpc npc)npc.getNavigation().stop();
        }
        persist(s,actor,level);
        if(actor instanceof ServerPlayer p)sync(p,s,supports(p));
        else if(actor instanceof CityNpc npc){
            npc.setReactionPose(s.reaction);npc.setCombatPose(s.clock.visualCode(time,level.getGameTime()));
        }
    }
}
