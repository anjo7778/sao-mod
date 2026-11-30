package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.MaterialRules.CraftQuality;
import dev.anjo7778.sao.simulation.NpcRoster.Ambition;

/** Personal purchase decisions; never grants equipment or spends currency itself. */
public final class NpcEquipmentChoice {
    private NpcEquipmentChoice(){}
    public static int reserve(Ambition ambition){
        return switch(ambition){
            case WEALTH,STABLE_LIFE->36;
            case MASTERY,DISCOVERY->12;
            default->24;
        };
    }
    public static boolean upgrade(CraftQuality current,CraftQuality candidate,int balance,int price,Ambition ambition){
        if(current==null||candidate==null||ambition==null||price<=0||balance<price)return false;
        int steps=candidate.ordinal()-current.ordinal();
        int minimum=ambition==Ambition.WEALTH||ambition==Ambition.STABLE_LIFE?2:1;
        return steps>=minimum&&balance-price>=reserve(ambition);
    }
}
