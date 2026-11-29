package dev.anjo7778.sao.simulation;

import java.util.*;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Original high-contrast silhouettes, based on the skill trajectory and
 * strike pattern, with stable labels rather than color-only identification. */
public record SkillIconPlan(String shortName,List<Segment> lines) {
    public record Segment(int x1,int y1,int x2,int y2){
        public Segment{
            if(Math.min(Math.min(x1,x2),Math.min(y1,y2))<0||Math.max(Math.max(x1,x2),Math.max(y1,y2))>63
                ||x1==x2&&y1==y2)throw new IllegalArgumentException("Invalid icon line");
        }
    }
    public SkillIconPlan{lines=List.copyOf(lines);if(shortName.isBlank()||lines.isEmpty())throw new IllegalArgumentException("Empty skill icon");}
    private static SkillIconPlan plan(String label,int[]... paths){
        var lines=new ArrayList<Segment>();
        for(var path:paths){
            if(path.length<4||path.length%2!=0)throw new IllegalArgumentException("Invalid path");
            for(int i=2;i<path.length;i+=2)lines.add(new Segment(path[i-2],path[i-1],path[i],path[i+1]));
        }
        return new SkillIconPlan(label,lines);
    }
    private static final EnumMap<Skill,SkillIconPlan> ICONS=new EnumMap<>(Skill.class);
    static {
        ICONS.put(Skill.HORIZONTAL,plan("Horizontal",new int[]{7,35,17,27,31,23,45,27,57,35}));
        ICONS.put(Skill.SLANT,plan("Slant",new int[]{10,53,22,40,35,29,53,10}));
        ICONS.put(Skill.VERTICAL,plan("Vertical",new int[]{29,6,36,17,38,31,36,45,29,58}));
        ICONS.put(Skill.SONIC_LEAP,plan("Sonic Leap",new int[]{8,32,57,32,44,18},new int[]{57,32,44,46},new int[]{8,20,30,20},new int[]{8,44,30,44}));
        ICONS.put(Skill.HORIZONTAL_SQUARE,plan("H. Square",new int[]{8,22,49,14,57,42,16,50,8,22},new int[]{37,16,49,14,46,25}));
        ICONS.put(Skill.VERTICAL_SQUARE,plan("V. Square",new int[]{20,7,46,12,43,56,17,51,20,7},new int[]{46,24,46,12,36,17}));
        ICONS.put(Skill.TWIN_FANG,plan("Twin Fang",new int[]{8,43,17,27,27,15,23,35,17,47},new int[]{37,43,46,27,56,15,52,35,46,47}));
        ICONS.put(Skill.CROSS_SLASH,plan("Cross Slash",new int[]{10,12,53,53},new int[]{53,12,10,53}));
        ICONS.put(Skill.TEMPEST,plan("Tempest",new int[]{8,34,15,19,30,12,46,15,55,26,53,40,40,52,24,53,14,46},new int[]{24,43,17,32,25,23,38,24,45,32,38,39}));
        ICONS.put(Skill.RISING_ARC,plan("Rising Arc",new int[]{9,51,23,48,37,39,45,27,48,9,36,21},new int[]{48,9,58,24},new int[]{12,56,29,56}));
        ICONS.put(Skill.STARFALL,plan("Starfall",new int[]{13,8,21,31,17,25},new int[]{21,31,24,19},new int[]{33,5,35,54,27,44},new int[]{35,54,44,44},new int[]{54,11,47,35,45,23}));
        ICONS.put(Skill.ECLIPSE,plan("Eclipse",new int[]{47,8,31,6,16,15,8,30,12,46,26,56,43,55,55,43,39,44,26,36,23,23,31,13,47,8},new int[]{48,16,48,32},new int[]{40,24,56,24}));
        if(ICONS.size()!=Skill.values().length)throw new IllegalStateException("Every skill needs its own icon");
    }
    public static SkillIconPlan of(Skill skill){return ICONS.get(skill);}
}
