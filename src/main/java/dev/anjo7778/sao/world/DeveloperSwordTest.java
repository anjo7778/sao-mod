package dev.anjo7778.sao.world;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.simulation.SwordSkillProgress;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.*;

/** Explicit, transient local Creative combat lab. No progression writes,
 * permanent test mastery, real monster/guardian targeting, or client authority. */
public final class DeveloperSwordTest {
    private static final String MARK="sao_dev_training_owner";
    private static final Map<ServerPlayer,Session> SESSIONS=new WeakHashMap<>();
    private DeveloperSwordTest(){}
    public static final class Session {
        final ServerLevel level;
        public int mastery=100;
        public boolean cooldown=false,stamina=false;
        final EnumMap<Skill,Integer> ranks=new EnumMap<>(Skill.class);
        UUID dummy;
        float savedStamina;
        int savedRegen;
        Skill lastSkill;
        int hits;
        float damage;
        Session(ServerLevel level){this.level=level;}
        public int hits(){return hits;}
        public float damage(){return damage;}
        public Skill lastSkill(){return lastSkill;}
        public int rank(Skill skill){return skill.unlocked(mastery)?ranks.getOrDefault(skill,1):0;}
        public List<Integer> rankList(){return Arrays.stream(Skill.values()).map(this::rank).toList();}
        void clearReport(Skill skill){lastSkill=skill;hits=0;damage=0;}
    }
    private static boolean permitted(ServerPlayer p){
        var server=p.serverLevel().getServer();
        return !server.isDedicatedServer()&&server.isSingleplayerOwner(p.getGameProfile())&&server.getPlayerList().getPlayerCount()==1
            &&p.hasPermissions(2)&&p.isCreative()&&p.isAlive()&&!p.isPassenger()&&CombatBackend.epicFightLoaded()
            &&CityRules.hasRegionalSettlements(p.serverLevel())
            &&SaoWorldData.get(server).isUnlocked(FloorTravel.currentFloor(p.serverLevel(),p.getBlockX(),p.getBlockZ()));
    }
    public static Session session(ServerPlayer p){
        var s=SESSIONS.get(p);
        if(s!=null&&(!permitted(p)||s.level!=p.serverLevel())){disable(p);return null;}
        return s;
    }
    public static boolean enable(ServerPlayer p){
        if(!permitted(p))return false;
        if(session(p)==null){
            var s=new Session(p.serverLevel());
            s.savedStamina=EpicFightSkillBridge.testStamina(p);
            s.savedRegen=EpicFightSkillBridge.testRegen(p);
            SESSIONS.put(p,s);
        }
        if(!EpicFightSkillBridge.enableTestBattle(p)){disable(p);return false;}
        return true;
    }
    public static void disable(ServerPlayer p){
        var s=SESSIONS.remove(p);
        if(s!=null){removeDummy(s);if(CombatBackend.epicFightLoaded())EpicFightSkillBridge.restoreTestStamina(p,s.savedStamina,s.savedRegen);}
    }
    public static boolean enabled(ServerPlayer p){return session(p)!=null;}
    public static boolean isDummy(Entity e){return e!=null&&e.getPersistentData().hasUUID(MARK);}
    public static boolean owns(ServerPlayer p,Entity e){
        var s=session(p);
        return s!=null&&isDummy(e)&&e.level()==s.level&&Objects.equals(s.dummy,e.getUUID())
            &&e.getPersistentData().getUUID(MARK).equals(p.getUUID());
    }
    private static void removeDummy(Session s){
        if(s.dummy!=null){
            var e=s.level.getEntity(s.dummy);
            if(isDummy(e))e.discard();
            s.dummy=null;
        }
    }
    public static Husk dummy(ServerPlayer p,double distance){
        var s=session(p);
        if(s==null||!Double.isFinite(distance)||distance<1||distance>3.7||!p.onGround()
            ||s.level.getDifficulty()==Difficulty.PEACEFUL||CityRules.isSafeZone(s.level,p.getBlockX(),p.getBlockZ()))return null;
        double yaw=Math.toRadians(p.getYRot());
        Vec3 at=p.position().add(-Math.sin(yaw)*distance,0,Math.cos(yaw)*distance);
        BlockPos pos=BlockPos.containing(at);
        long floor=FloorTravel.currentFloor(s.level,p.getBlockX(),p.getBlockZ());
        if(!s.level.hasChunkAt(pos)||CityRules.isSafeZone(s.level,pos.getX(),pos.getZ())
            ||FloorTravel.currentFloor(s.level,pos.getX(),pos.getZ())!=floor
            ||!s.level.getFluidState(pos).isEmpty()||!s.level.getBlockState(pos.below()).isFaceSturdy(s.level,pos.below(),Direction.UP))return null;
        var mob=EntityType.HUSK.create(s.level);if(mob==null)return null;
        mob.moveTo(at.x,at.y,at.z,p.getYRot()+180,0);
        if(!s.level.noCollision(mob)||!p.hasLineOfSight(mob))return null;
        mob.setNoAi(true);mob.setSilent(true);mob.setPersistenceRequired();
        mob.setCustomNameVisible(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(mob.getMaxHealth());dummyName(mob,0);mob.getPersistentData().putUUID(MARK,p.getUUID());
        if(!s.level.addFreshEntity(mob))return null;
        removeDummy(s);s.dummy=mob.getUUID();return mob;
    }
    public static Husk target(ServerPlayer p){
        var s=session(p);
        if(s==null||s.dummy==null)return null;
        return s.level.getEntity(s.dummy) instanceof Husk h&&owns(p,h)&&h.isAlive()?h:null;
    }
    private static void dummyName(Husk dummy,float damage){
        dummy.setCustomName(Component.literal(String.format(Locale.ROOT,"TRAINING | HP %.1f/%.0f | Damage %.1f",
            dummy.getHealth(),dummy.getMaxHealth(),damage)));
    }
    public static void reset(ServerPlayer p){
        var s=session(p);if(s==null||s.dummy==null)return;
        if(s.level.getEntity(s.dummy) instanceof Husk h&&owns(p,h)){h.setHealth(h.getMaxHealth());h.setDeltaMovement(Vec3.ZERO);dummyName(h,0);}
    }
    public static void beginReport(ServerPlayer p,Skill skill){var s=session(p);if(s!=null){reset(p);s.clearReport(skill);}}
    public static void hit(ServerPlayer p,Skill skill,float damage){
        var s=session(p);if(s==null||s.lastSkill!=skill||!Float.isFinite(damage)||damage<=0)return;
        s.hits++;s.damage+=damage;
        var dummy=target(p);if(dummy!=null)dummyName(dummy,s.damage);
        p.displayClientMessage(Component.literal(String.format(Locale.ROOT,"[TEST] %s | hit %d/%d | %.2f damage | total %.2f",
            skill.name(),s.hits,skill.move.hits,damage,s.damage)),false);
    }
    public static void finishReport(ServerPlayer p,Skill skill,boolean complete){
        var s=session(p);if(s==null||s.lastSkill!=skill)return;
        var dummy=target(p);
        if(dummy!=null){dummy.setDeltaMovement(Vec3.ZERO);dummyName(dummy,s.damage);}
        p.displayClientMessage(Component.literal(String.format(Locale.ROOT,
            "[TEST] %s %s | %d/%d hits | %.2f total damage%s. Health retained until next cast/reset.",
            skill.name(),complete?"COMPLETE":"MISSED/INTERRUPTED",s.hits,skill.move.hits,s.damage,
            dummy==null?"":String.format(Locale.ROOT," | Dummy HP %.1f/%.0f",dummy.getHealth(),dummy.getMaxHealth()))),false);
    }
    public static String report(ServerPlayer p){
        var s=session(p);if(s==null)return "Developer test mode OFF";
        return String.format(Locale.ROOT,"[TEST] mastery %d | cooldown %s | stamina %s | last %s | hits %d | damage %.2f",
            s.mastery,s.cooldown?"ON":"OFF",s.stamina?"ON":"OFF",s.lastSkill==null?"none":s.lastSkill.name(),s.hits,s.damage);
    }
    /** Tagged dummies cannot become persistent combat resources or NPC hunt targets.
     * Stale targets are removed when the owner disconnects, changes mode/floor, or reloads. */
    public static void tick(EntityTickEvent.Post event){
        var e=event.getEntity();if(!(e.level() instanceof ServerLevel level)||!isDummy(e))return;
        var p=level.getServer().getPlayerList().getPlayer(e.getPersistentData().getUUID(MARK));
        if(p==null||!owns(p,e)||e.distanceToSqr(p)>64*64)e.discard();
    }
    public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)disable(p);
    }
    public static void death(LivingDeathEvent event){
        if(event.getEntity().level() instanceof ServerLevel&&isDummy(event.getEntity())){
            event.setCanceled(true);event.getEntity().setHealth(event.getEntity().getMaxHealth());
        }
    }
    private static int reply(ServerPlayer p,String message){p.sendSystemMessage(Component.literal(message));return 1;}
    private static Skill parse(String value){try{return Skill.valueOf(value.toUpperCase(Locale.ROOT));}catch(IllegalArgumentException e){return null;}}
    private static Session requireSession(ServerPlayer p){
        var s=session(p);if(s==null)reply(p,"Use /sao test on in Creative in a local Aincrad world with cheats and Epic Fight.");return s;
    }
    public static LiteralArgumentBuilder<CommandSourceStack> commands(){
        return Commands.literal("test").requires(s->s.hasPermission(2))
            .then(Commands.literal("on").executes(ctx->{var p=ctx.getSource().getPlayerOrException();
                if(!enable(p)){reply(p,"Test mode requires the lone local owner, Creative, cheats, an unlocked Aincrad floor and Epic Fight.");return 0;}
                dev.anjo7778.sao.network.ProfileNetwork.push(p);
                return reply(p,"[TEST] ON: Epic Fight battle mode enabled. Equip a single sword; X previews the selected skill or attacks your valid training dummy. No saved progression.");
            }))
            .then(Commands.literal("off").executes(ctx->{var p=ctx.getSource().getPlayerOrException();disable(p);dev.anjo7778.sao.network.ProfileNetwork.push(p);return reply(p,"[TEST] OFF. Temporary overrides discarded.");}))
            .then(Commands.literal("status").executes(ctx->reply(ctx.getSource().getPlayerOrException(),report(ctx.getSource().getPlayerOrException()))))
            .then(Commands.literal("mastery").then(Commands.argument("level",IntegerArgumentType.integer(1,1000)).executes(ctx->{
                var p=ctx.getSource().getPlayerOrException();var s=requireSession(p);if(s==null)return 0;
                s.mastery=IntegerArgumentType.getInteger(ctx,"level");dev.anjo7778.sao.network.ProfileNetwork.push(p);return reply(p,report(p));
            })))
            .then(Commands.literal("rank").then(Commands.argument("skill",StringArgumentType.word())
                .suggests((ctx,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(Arrays.stream(Skill.values()).map(k->k.name().toLowerCase(Locale.ROOT)),b))
                .then(Commands.argument("rank",IntegerArgumentType.integer(1,SwordSkillProgress.MAX_RANK)).executes(ctx->{
                    var p=ctx.getSource().getPlayerOrException();var s=requireSession(p);if(s==null)return 0;
                    var skill=parse(StringArgumentType.getString(ctx,"skill"));if(skill==null)return reply(p,"Unknown sword skill.");
                    s.ranks.put(skill,IntegerArgumentType.getInteger(ctx,"rank"));dev.anjo7778.sao.network.ProfileNetwork.push(p);return reply(p,"[TEST] "+skill+" rank "+s.ranks.get(skill));
                }))))
            .then(Commands.literal("cooldown").then(Commands.argument("enabled",BoolArgumentType.bool()).executes(ctx->{
                var p=ctx.getSource().getPlayerOrException();var s=requireSession(p);if(s==null)return 0;
                s.cooldown=BoolArgumentType.getBool(ctx,"enabled");return reply(p,report(p));
            })))
            .then(Commands.literal("stamina").then(Commands.argument("enabled",BoolArgumentType.bool()).executes(ctx->{
                var p=ctx.getSource().getPlayerOrException();var s=requireSession(p);if(s==null)return 0;
                s.stamina=BoolArgumentType.getBool(ctx,"enabled");return reply(p,report(p));
            })))
            .then(Commands.literal("dummy")
                .executes(ctx->spawnReply(ctx.getSource().getPlayerOrException(),1.5))
                .then(Commands.argument("distance",DoubleArgumentType.doubleArg(1,3.7)).executes(ctx->
                    spawnReply(ctx.getSource().getPlayerOrException(),DoubleArgumentType.getDouble(ctx,"distance")))))
            .then(Commands.literal("reset").executes(ctx->{var p=ctx.getSource().getPlayerOrException();if(requireSession(p)==null)return 0;
                reset(p);return reply(p,"[TEST] Dummy health restored.");}))
            .then(Commands.literal("clear").executes(ctx->{var p=ctx.getSource().getPlayerOrException();var s=requireSession(p);if(s==null)return 0;
                removeDummy(s);return reply(p,"[TEST] Dummy removed.");}))
            .then(Commands.literal("cast").then(Commands.argument("skill",StringArgumentType.word())
                .suggests((ctx,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(Arrays.stream(Skill.values()).map(k->k.name().toLowerCase(Locale.ROOT)),b))
                .executes(ctx->{var p=ctx.getSource().getPlayerOrException();if(requireSession(p)==null)return 0;
                    Skill skill=parse(StringArgumentType.getString(ctx,"skill"));
                    if(skill==null){reply(p,"Unknown sword skill.");return 0;}
                    EpicFightSkillBridge.intent(p,6,skill.ordinal());return 1;
                })))
            .then(Commands.literal("imported").then(Commands.argument("clip",StringArgumentType.word())
                .suggests((ctx,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(
                    java.util.List.of("attack_a","attack_b","heavy_cut","dash","regular_combo","heavy_combo","block"),b))
                .executes(ctx->{var p=ctx.getSource().getPlayerOrException();if(requireSession(p)==null)return 0;
                    String result=dev.anjo7778.sao.compat.ImportedMotionLab.play(p,StringArgumentType.getString(ctx,"clip"));
                    reply(p,result);return result.startsWith("[TEST] Playing")?1:0;
                })))
            .then(Commands.literal("play").then(Commands.argument("skill",StringArgumentType.word())
                .suggests((ctx,b)->net.minecraft.commands.SharedSuggestionProvider.suggest(Arrays.stream(Skill.values()).map(k->k.name().toLowerCase(Locale.ROOT)),b))
                .executes(ctx->{var p=ctx.getSource().getPlayerOrException();if(requireSession(p)==null)return 0;
                    Skill skill=parse(StringArgumentType.getString(ctx,"skill"));
                    if(skill==null||!EpicFightSkillBridge.preview(p,skill))return reply(p,"[TEST] Preview unavailable: equip a single sword, stand still and enter battle mode.");
                    return reply(p,"[TEST] Animation-only preview: "+skill.name()+" (no hit, movement or cost).");
                })));
    }
    private static int spawnReply(ServerPlayer p,double distance){
        if(requireSession(p)==null)return 0;
        if(dummy(p,distance)==null){reply(p,"[TEST] Stand on clear ground outside town, non-Peaceful difficulty, facing an open spot.");return 0;}
        return reply(p,"[TEST] Training dummy ready. Face it and press X. Actual health and cumulative damage stay visible until your next cast or /sao test reset.");
    }
}
