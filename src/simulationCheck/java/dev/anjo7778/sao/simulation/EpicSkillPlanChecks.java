package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.SwordActions.Skill.*;
import java.util.HashSet;

public final class EpicSkillPlanChecks {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var ids=new HashSet<String>();
        require(EpicSkillPlan.all().size()==SwordActions.Skill.values().length&&EpicSkillPlan.all().size()==12&&EpicSkillPlan.get(SONIC_LEAP).strikes().getFirst().clip()==EpicSkillPlan.Clip.ADVANCE,"All twelve plans, including the advancing clip");
        for(var plan:EpicSkillPlan.all()){
            var seq=new EpicStrikeSequence(plan.strikes().size());
            require(plan.strikes().size()==plan.skill().move.hits,"Actual hit count");
            require(!seq.confirm(0)&&!seq.advance(),"No strike without real attempt");
            for(int i=0;i<plan.strikes().size();i++){
                require(ids.add(plan.animationPath(i)),"Unique strike identity");
                require(Math.abs(plan.strikes().get(i).damage()-plan.skill().move.hitDamage(i))<.0001,"Per-strike damage");
                require(!seq.attempt(i+1)&&seq.attempt(i)&&!seq.attempt(i),"Exactly one current attempt");
                require(seq.confirm(i)&&!seq.confirm(i)&&!seq.advance(),"Actual confirmation before natural end");
                seq.end(i-1,true);
                require(!seq.advance(),"Stale end callback ignored");
                seq.end(i,true);
                if(i+1<plan.strikes().size())require(seq.readyNext()&&seq.advance(),"Confirmed natural end advances");
            }
            require(seq.complete()&&seq.landed()==plan.strikes().size()&&!seq.advance(),"Bounded complete sequence");
        }
        var profiles=new HashSet<dev.anjo7778.sao.simulation.SwordChoreography>();
        for(var skill:new SwordActions.Skill[]{HORIZONTAL,SLANT,VERTICAL,SONIC_LEAP}){
            var profile=SwordChoreography.get(skill);
            require(profile!=null&&profiles.add(profile),"Distinct authored basic choreography");
            require(EpicSkillPlan.get(skill).reserveTicks()>=30,"Recovery accommodates accents");
        }
        require(SwordChoreography.lead(SONIC_LEAP)==0,"Leap keeps verified contact timing");
        require(SwordChoreography.get(HORIZONTAL_SQUARE)==null,"Existing multi-hit cadence unchanged");
        var miss=new EpicStrikeSequence(4);miss.end(0,true);
        require(miss.aborted()&&!miss.advance()&&!miss.attempt(0),"A missed clip cannot schedule follow-up");
        var block=new EpicStrikeSequence(4);block.attempt(0);block.end(0,true);
        require(block.aborted()&&block.landed()==0,"Blocked or zero-damage attack stops");
        var interrupted=new EpicStrikeSequence(4);interrupted.attempt(0);interrupted.confirm(0);interrupted.end(0,false);
        require(interrupted.aborted()&&!interrupted.advance(),"Interrupted animation never resumes");
        var invalid=new EpicStrikeSequence(4);invalid.attempt(0);invalid.confirm(0);invalid.end(0,true);invalid.abort();
        require(!invalid.readyNext()&&!invalid.advance(),"Equipment/target invalidation stops continuation");
        var ledger=new EpicSkillLedger(null,null,100);
        require(ledger.select(HORIZONTAL_SQUARE,9)&&ledger.begin(100,9,52),"One cost authorizes entire plan");
        var saved=ledger.save(102,48);
        require(saved.recovery()>=78&&saved.cooldowns().get(HORIZONTAL_SQUARE.ordinal())==218,"Conservative recovery persists");
        var restored=new EpicSkillLedger(saved,HORIZONTAL_SQUARE,105);
        require(!restored.begin(105,9,100),"Reload cannot replay sequence");
        require(!SonicLeapRules.validDisplacement(0,0,0,0,1,true),"Standing still cannot land a leap");
        require(SonicLeapRules.validDisplacement(0,0,0,0,1,false),"Windup may begin before motion");
        require(SonicLeapRules.validDisplacement(.1,0,1,0,1,true),"Real forward movement");
        require(!SonicLeapRules.validDisplacement(1,0,.1,0,1,true),"Sideways movement is not a leap");
        require(!SonicLeapRules.validDisplacement(0,0,-1,0,1,true),"Backward movement is not a leap");
        require(!SonicLeapRules.validDisplacement(0,0,2.21,0,1,true),"Reject over-budget movement");
        require(!SonicLeapRules.validDisplacement(0,.7,1,0,1,true),"Reject vertical bypass");
        require(!SonicLeapRules.validDisplacement(Double.NaN,0,1,0,1,true),"Invalid movement rejected");
        System.out.println("SAO_EPIC_SKILL_PLAN_PASS");
    }
}
