package dev.anjo7778.sao.simulation;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import java.util.*;
public final class SkillWheelVisualChecks{
    public static void main(String[] args){
        var plans=new HashSet<List<SkillIconPlan.Segment>>();var names=new HashSet<String>();
        for(var s:Skill.values()){
            var icon=SkillIconPlan.of(s);
            if(!plans.add(icon.lines())||!names.add(icon.shortName()))throw new AssertionError("Each technique needs a distinct icon/name");
        }
        var state=SkillWheelStatus.of(s->s==Skill.HORIZONTAL?20:0,s->s!=Skill.ECLIPSE,s->s==Skill.SLANT,s->s==Skill.VERTICAL,Skill.HORIZONTAL);
        if(!state.ready(Skill.SLANT)||!state.connects(Skill.VERTICAL)||!state.queued(Skill.HORIZONTAL)
            ||state.learned(Skill.ECLIPSE)||state.ready(Skill.HORIZONTAL)||state.cooldown(Skill.HORIZONTAL)!=20)
            throw new AssertionError("Per-technique status mismatch");
        try{new SkillWheelStatus(state.cooldowns(),0,1,0,-1);throw new AssertionError("Invalid mask accepted");}
        catch(IllegalArgumentException expected){}
        System.out.println("SAO_SKILL_WHEEL_VISUALS_PASS 12 distinct trajectories and validated per-skill status");
    }
}
