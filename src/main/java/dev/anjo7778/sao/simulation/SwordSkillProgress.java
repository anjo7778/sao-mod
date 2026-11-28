package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Shared technique progression; base skill unlocks stay mastery-only.
 * Higher ranks require proven uses, mastery and branch prerequisites. */
public final class SwordSkillProgress {
    public static final int MAX_RANK=5,MAX_USES=70;
    private static final int[] USES={0,0,5,15,35,70};
    private static final int[] MASTERY_OFFSET={0,0,4,10,20,35};
    public static final State EMPTY=new State(Collections.nCopies(Skill.values().length,0),-1);
    private SwordSkillProgress(){}
    public record State(List<Integer> uses,long lastTick){
        public State{
            uses=List.copyOf(uses);
            if(uses.size()!=Skill.values().length||lastTick< -1)throw new IllegalArgumentException("Invalid sword proficiency state");
            for(int n:uses)if(n<0||n>MAX_USES)throw new IllegalArgumentException("Invalid sword proficiency count");
            if((lastTick<0)!=uses.stream().allMatch(n->n==0))throw new IllegalArgumentException("Invalid completion stamp");
        }
        public int uses(Skill skill){return uses.get(skill.ordinal());}
        public boolean empty(){return lastTick<0;}
    }
    public static Skill prerequisite(Skill skill){
        return switch(skill){
            case HORIZONTAL,SLANT,SONIC_LEAP->null;
            case HORIZONTAL_SQUARE->Skill.HORIZONTAL;
            case VERTICAL->Skill.SLANT;
            case VERTICAL_SQUARE->Skill.VERTICAL;
            case TWIN_FANG->Skill.HORIZONTAL_SQUARE;
            case CROSS_SLASH->Skill.VERTICAL_SQUARE;
            case TEMPEST->Skill.TWIN_FANG;
            case RISING_ARC->Skill.CROSS_SLASH;
            case STARFALL->Skill.RISING_ARC;
            case ECLIPSE->Skill.TEMPEST;
        };
    }
    /** The original six retain their mastery-only unlocks. New skills require
     * proven proficiency in the previous node before rank I can be learned. */
    public static int entryRank(Skill skill){
        return switch(skill){
            case TWIN_FANG,CROSS_SLASH,TEMPEST,RISING_ARC->2;
            case STARFALL,ECLIPSE->3;
            default->0;
        };
    }
    public static boolean learned(State state,Skill skill,long mastery){
        return skill!=null&&rank(state,skill,mastery)>0;
    }
    public static int usesRequired(int rank){
        if(rank<1||rank>MAX_RANK)throw new IllegalArgumentException("Invalid rank");
        return USES[rank];
    }
    public static int masteryRequired(Skill skill,int rank){
        if(rank<1||rank>MAX_RANK)throw new IllegalArgumentException("Invalid rank");
        return skill.mastery+MASTERY_OFFSET[rank];
    }
    public static int rank(State state,Skill skill,long mastery){return rank(state.uses(),skill,mastery);}
    public static int rank(List<Integer> uses,Skill skill,long mastery){
        if(!skill.unlocked(mastery))return 0;
        Skill parent=prerequisite(skill);
        int parentRank=parent==null?MAX_RANK:rank(uses,parent,mastery);
        if(parentRank<entryRank(skill))return 0;
        int rank=1;
        for(int next=2;next<=MAX_RANK;next++){
            if(uses.get(skill.ordinal())<USES[next]||mastery<masteryRequired(skill,next)||parentRank<next-1)break;
            rank=next;
        }
        return rank;
    }
    public static double multiplier(int rank){return 1+.03*Math.max(0,Math.min(MAX_RANK,rank)-1);}
    public static Skill skillFor(SwordActions.Move move){
        if(move==null)return null;
        for(var s:Skill.values())if(s.move==move)return s;
        return null;
    }
    /** Only called after the authoritative resolver confirms every strike.
     * A monotonic completion tick prevents duplicate credit, including reload. */
    public static State complete(State before,Skill skill,long mastery,long tick){
        if(!learned(before,skill,mastery)||tick<0||tick<=before.lastTick())return before;
        if(before.uses(skill)>=MAX_USES)return before;
        var counts=new ArrayList<>(before.uses());
        counts.set(skill.ordinal(),before.uses(skill)+1);
        return new State(counts,tick);
    }
}
