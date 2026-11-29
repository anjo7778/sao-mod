package dev.anjo7778.sao.simulation;

import java.util.List;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Latest server snapshot for all wheel slots. READY describes resources and
 * combat timing, not a client-side promise that a moving target can be hit. */
public record SkillWheelStatus(List<Integer> cooldowns,int learnedMask,int readyMask,int connectMask,int queued) {
    public static final int ALL=(1<<Skill.values().length)-1;
    public SkillWheelStatus{
        cooldowns=List.copyOf(cooldowns);
        if(cooldowns.size()!=Skill.values().length||(learnedMask&~ALL)!=0
            ||(readyMask&~learnedMask)!=0||(connectMask&~learnedMask)!=0||(readyMask&connectMask)!=0
            ||queued< -1||queued>=Skill.values().length)
            throw new IllegalArgumentException("Invalid skill wheel state");
        for(int i=0;i<cooldowns.size();i++){
            int value=cooldowns.get(i);
            if(value<0||value>SwordActions.MAX_SKILL_COOLDOWN||((readyMask&(1<<i))!=0&&value!=0))
                throw new IllegalArgumentException("Invalid skill cooldown");
        }
    }
    public int cooldown(Skill s){return cooldowns.get(s.ordinal());}
    public boolean learned(Skill s){return s!=null&&(learnedMask&(1<<s.ordinal()))!=0;}
    public boolean ready(Skill s){return s!=null&&(readyMask&(1<<s.ordinal()))!=0;}
    public boolean connects(Skill s){return s!=null&&(connectMask&(1<<s.ordinal()))!=0;}
    public boolean queued(Skill s){return s!=null&&queued==s.ordinal();}
    public static SkillWheelStatus of(java.util.function.ToIntFunction<Skill> cooldown,
        java.util.function.Predicate<Skill> learned,java.util.function.Predicate<Skill> ready,
        java.util.function.Predicate<Skill> connect,Skill queued){
        var times=new java.util.ArrayList<Integer>();int known=0,immediate=0,chain=0;
        for(var s:Skill.values()){
            int n=cooldown.applyAsInt(s);times.add(n);
            if(!learned.test(s))continue;
            int bit=1<<s.ordinal();known|=bit;
            if(n==0&&ready.test(s))immediate|=bit;
            else if(connect.test(s))chain|=bit;
        }
        return new SkillWheelStatus(times,known,immediate,chain,queued==null?-1:queued.ordinal());
    }
}
