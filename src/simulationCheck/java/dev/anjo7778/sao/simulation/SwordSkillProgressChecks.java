package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.SwordActions.Skill.*;
public final class SwordSkillProgressChecks{
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var empty=SwordSkillProgress.EMPTY;
        for(var skill:SwordActions.Skill.values()){
            require(SwordSkillProgress.rank(empty,skill,skill.mastery-1)==0,"Locked mastery");
            int initial=SwordSkillProgress.entryRank(skill)==0?1:0;
            require(SwordSkillProgress.rank(empty,skill,skill.mastery)==initial,"Legacy base skills retained; extended skills require practice");
            require(SwordSkillProgress.rank(empty,skill,100)==initial,"Mastery alone never creates proficiency");
            if(initial==0)require(SwordSkillProgress.complete(empty,skill,100,0)==empty,"Missing parent cannot gain uses");
            require(SwordSkillProgress.complete(empty,skill,skill.mastery-1,0)==empty,"No locked credit");
        }
        var s=empty;long tick=1;
        for(int i=0;i<70;i++)s=SwordSkillProgress.complete(s,HORIZONTAL_SQUARE,100,tick++);
        require(SwordSkillProgress.rank(s,HORIZONTAL_SQUARE,100)==2,"Parent rank limits branch");
        require(SwordSkillProgress.complete(s,HORIZONTAL_SQUARE,100,tick)==s,"Capped practice count");
        for(int i=0;i<70;i++)s=SwordSkillProgress.complete(s,HORIZONTAL,100,tick++);
        require(SwordSkillProgress.rank(s,HORIZONTAL_SQUARE,100)==5,"Parent supports advanced technique");
        require(SwordSkillProgress.rank(s,HORIZONTAL_SQUARE,19)==3,"Next mastery gate");
        require(SwordSkillProgress.complete(s,SLANT,100,tick-1)==s,"Duplicate completion");
        require(SwordSkillProgress.complete(s,SLANT,100,tick-2)==s,"Stale completion");
        var branch=SwordSkillProgress.EMPTY;long stamp=1;
        // Existing first-tier nodes unlock naturally. Each branch then requires actual
        // parent practice: Square R2 -> intermediate R2 -> advanced R3 -> master.
        for(var parent:new SwordActions.Skill[]{HORIZONTAL_SQUARE,VERTICAL_SQUARE,TWIN_FANG,CROSS_SLASH,TEMPEST,RISING_ARC}){
            int target=parent==TEMPEST||parent==RISING_ARC?15:5;
            for(int i=0;i<target;i++)branch=SwordSkillProgress.complete(branch,parent,100,stamp++);
            require(SwordSkillProgress.rank(branch,parent,100)>=(target==15?3:2),"Sequential proficiency for "+parent);
        }
        for(var skill:SwordActions.Skill.values()){
            var parent=SwordSkillProgress.prerequisite(skill);
            int gate=SwordSkillProgress.entryRank(skill);
            if(gate>0)require(skill.mastery>=SwordSkillProgress.masteryRequired(parent,gate),"Entry mastery must be reachable at its advertised threshold: "+skill);
        }
        require(SwordSkillProgress.learned(branch,STARFALL,38)&&SwordSkillProgress.learned(branch,ECLIPSE,45),"Master techniques require advanced rank III");
        require(!SwordSkillProgress.learned(branch,STARFALL,37)&&!SwordSkillProgress.learned(branch,ECLIPSE,44),"Mastery still gates master techniques");
        require(SwordSkillProgress.rank(branch,ECLIPSE,100)==1,"New master technique has no invented practice");
        require(SwordSkillProgress.multiplier(0)==1&&SwordSkillProgress.multiplier(1)==1&&
            Math.abs(SwordSkillProgress.multiplier(100)-1.12)<.0001,"Bounded damage");
        for(var move:SwordActions.Move.values()){
            var skill=SwordSkillProgress.skillFor(move);
            require(skill==null||skill.move==move,"Only real skills earn credit");
        }
        System.out.println("PASS: sword proficiency rank, practice, branch mastery, replay and bounded damage");
    }
}
