package dev.anjo7778.sao.simulation;

import java.util.ArrayList;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Only SAO selection and cooldowns are owned here. Epic Fight supplies actual
 * stamina and strike execution. No autonomous hit timer or stamina regeneration. */
public final class EpicSkillLedger {
    private Skill selected=Skill.HORIZONTAL;
    private final long[] ready=new long[Skill.values().length];
    private long global, recovery;
    public EpicSkillLedger(SwordActions.Saved previous,Skill chosen,long now){
        if(chosen!=null)selected=chosen;
        if(previous==null)return;
        long elapsed=Math.max(0,now-previous.tick());
        for(var skill:Skill.values())ready[skill.ordinal()]=now+Math.max(0,previous.cooldowns().get(skill.ordinal())-elapsed);
        global=now+Math.max(0,previous.globalCooldown()-elapsed);
        recovery=now+Math.max(0,previous.recovery()-elapsed);
    }
    /** A skill is executable only when a complete authored plan is registered. */
    public static boolean supported(Skill skill){return EpicSkillPlan.get(skill)!=null;}
    public Skill selected(){return selected;}
    public boolean select(Skill skill,long mastery){
        if(!supported(skill)||!skill.unlocked(mastery))return false;
        selected=skill;return true;
    }
    public Skill next(long mastery){return next(mastery,k->true);}
    public Skill next(long mastery,java.util.function.Predicate<Skill> learned){
        for(int i=1;i<Skill.values().length;i++){
            Skill candidate=Skill.values()[(selected.ordinal()+i)%Skill.values().length];
            if(supported(candidate)&&candidate.unlocked(mastery)&&learned.test(candidate))return candidate;
        }
        return null;
    }
    public int cooldown(Skill skill,long now){return (int)Math.max(0,Math.min(SwordActions.MAX_SKILL_COOLDOWN,Math.max(global,ready[skill.ordinal()])-now));}
    public boolean recovering(long now){return now<recovery;}
    public int recoveryTicks(long now){return (int)Math.max(0,Math.min(SwordActions.MAX_SKILL_COOLDOWN,recovery-now));}
    public boolean canStart(long now,long mastery,float percent){
        return supported(selected)&&selected.unlocked(mastery)&&!recovering(now)&&cooldown(selected,now)==0
            &&Float.isFinite(percent)&&percent>=selected.move.cost;
    }
    /** Called once by the server immediately before the paid Epic Fight animation. */
    public boolean begin(long now,long mastery,float percent){return begin(now,mastery,percent,false);}
    /** Isolated developer ledger may ignore cooldown, never action recovery. */
    public boolean begin(long now,long mastery,float percent,boolean ignoreCooldown){
        return beginSkill(selected,now,mastery,percent,ignoreCooldown);
    }
    /** Atomic selection and paid action: rejection cannot change the active preference. */
    public boolean beginSkill(Skill skill,long now,long mastery,float percent,boolean ignoreCooldown){
        if(skill==null||!supported(skill)||!skill.unlocked(mastery)||recovering(now)||!ignoreCooldown&&cooldown(skill,now)>0
            ||!Float.isFinite(percent)||percent<skill.move.cost)return false;
        if(!ignoreCooldown){
            ready[skill.ordinal()]=now+skill.cooldown;
            global=now+SwordActions.GLOBAL_SKILL_DELAY;
        }
        recovery=now+EpicSkillPlan.get(skill).reserveTicks();
        selected=skill;
        return true;
    }
    public SwordActions.Saved save(long now,int actualStaminaPercent){
        var timers=new ArrayList<Integer>(ready.length);
        for(var skill:Skill.values())timers.add((int)Math.max(0,Math.min(skill.cooldown,ready[skill.ordinal()]-now)));
        return new SwordActions.Saved(Math.max(0,Math.min(100,actualStaminaPercent)),now,
            (int)Math.max(0,Math.min(SwordActions.MAX_SKILL_COOLDOWN,recovery-now)),
            (int)Math.max(0,Math.min(SwordActions.GLOBAL_SKILL_DELAY,global-now)),timers);
    }
}
