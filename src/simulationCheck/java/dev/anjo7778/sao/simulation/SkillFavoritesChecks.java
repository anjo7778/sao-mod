package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

public final class SkillFavoritesChecks {
    private static void require(boolean b){if(!b)throw new AssertionError("Favorites check");}
    public static void main(String[] args){
        var initial=SkillFavorites.DEFAULT;require(initial.skill(0)==Skill.HORIZONTAL&&initial.skill(1)==null);
        for(int i=0;i<8;i++)for(var skill:Skill.values()){
            var draft=initial.with(i,skill);require(draft.skill(i)==skill&&initial.skill(1)==null);
            require(SkillFavorites.decode(draft.encode()).equals(draft));
            require(draft.with(i,null).skill(i)==null);
        }
        var future=new SkillFavorites(List.of("mod:future","","","","","","",""));
        require(future.skill(0)==null&&SkillFavorites.decode(future.encode()).equals(future));
        for(var bad:List.of("2;;;;;;;","1;../bad;;;;;;;","x".repeat(801))){
            boolean rejected=false;try{SkillFavorites.decode(bad);}catch(IllegalArgumentException expected){rejected=true;}require(rejected);
        }
        System.out.println("SAO_SKILL_FAVORITES_PASS 96 slot/skill round trips");
    }
}
