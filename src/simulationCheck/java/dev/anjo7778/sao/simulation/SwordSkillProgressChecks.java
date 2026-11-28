package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.SwordActions.Skill.*;
public final class SwordSkillProgressChecks{
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var empty=SwordSkillProgress.EMPTY;
        for(var skill:SwordActions.Skill.values()){
            require(SwordSkillProgress.rank(empty,skill,skill.mastery-1)==0,"Locked mastery");
            require(SwordSkillProgress.rank(empty,skill,skill.mastery)==1,"Legacy base skill retained");
            require(SwordSkillProgress.rank(empty,skill,100)==1,"Mastery alone never creates proficiency");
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
        require(SwordSkillProgress.multiplier(0)==1&&SwordSkillProgress.multiplier(1)==1&&
            Math.abs(SwordSkillProgress.multiplier(100)-1.12)<.0001,"Bounded damage");
        for(var move:SwordActions.Move.values()){
            var skill=SwordSkillProgress.skillFor(move);
            require(skill==null||skill.move==move,"Only real skills earn credit");
        }
        System.out.println("PASS: sword proficiency rank, practice, branch mastery, replay and bounded damage");
    }
}
