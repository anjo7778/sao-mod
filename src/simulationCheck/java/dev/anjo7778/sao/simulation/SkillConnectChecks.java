package dev.anjo7778.sao.simulation;
public final class SkillConnectChecks{
    private static void require(boolean b){if(!b)throw new AssertionError("Skill Connect policy");}
    public static void main(String[] args){
        require(SkillConnectRules.canQueue(true,false,12,5));
        require(!SkillConnectRules.canQueue(false,false,1,1));
        require(!SkillConnectRules.canQueue(true,true,1,1));
        require(!SkillConnectRules.canQueue(true,false,13,0));
        require(!SkillConnectRules.canQueue(true,false,0,13));
        require(SkillConnectRules.live(40,52)&&!SkillConnectRules.live(40,53)&&!SkillConnectRules.live(40,39));
        System.out.println("SAO_SKILL_CONNECT_RULES_PASS");
    }
}
