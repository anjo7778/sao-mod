package dev.anjo7778.sao.simulation;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Immutable skill definitions independent of Minecraft and animation APIs.
 * Each entry is a paid ability with a bounded series of real collider clips.
 * Persistent skill IDs remain the existing enum; no save schema change. */
public record EpicSkillPlan(Skill skill,List<Strike> strikes,int reserveTicks,int deadlineTicks) {
    public enum Clip {
        SWEEP_A("sword_auto1",0,0,.10f,.40f),
        SWEEP_B("sword_auto2",.05f,.05f,.15f,.40f),
        FINISH("sword_auto3",.05f,.05f,.15f,.60f),
        ADVANCE("sword_dash",.10f,.15f,.30f,.65f);
        public final String asset;
        public final float antic,pre,contact,recovery;
        Clip(String asset,float antic,float pre,float contact,float recovery){
            this.asset=asset;this.antic=antic;this.pre=pre;this.contact=contact;this.recovery=recovery;
        }
    }
    public record Strike(Clip clip,float damage){
        public Strike{
            if(clip==null||!Float.isFinite(damage)||damage<=0||damage>4)throw new IllegalArgumentException("Invalid skill strike");
        }
    }
    public EpicSkillPlan{
        strikes=List.copyOf(strikes);
        if(skill==null||strikes.size()!=skill.move.hits||strikes.isEmpty()||strikes.size()>6
            ||reserveTicks<skill.move.duration()||deadlineTicks<reserveTicks||deadlineTicks>SwordActions.MAX_SKILL_COOLDOWN)
            throw new IllegalArgumentException("Invalid skill plan");
    }
    private static EpicSkillPlan define(Skill skill,Clip... clips){
        var strikes=new java.util.ArrayList<Strike>();
        for(int i=0;i<clips.length;i++)strikes.add(new Strike(clips[i],(float)skill.move.hitDamage(i)));
        int reserve=Math.max(skill.move.duration(),clips.length>4?clips.length*26:clips.length>1?80:0);
        // Keep the verified 30-tick basic recovery contract. The authored
        // clips (<= .77s at .90 speed, plus link) finish well within it.
        // The four-strike plans retain the larger conservative sequence budget.
        if(SaoSwordPath.get(skill,0)!=null)reserve=Math.max(reserve,clips.length>1?clips.length*22:30);
        return new EpicSkillPlan(skill,strikes,reserve,Math.max(40,reserve+(clips.length>4?32:16)));
    }
    private static final Map<Skill,EpicSkillPlan> CATALOG=build();
    private static Map<Skill,EpicSkillPlan> build(){
        var map=new EnumMap<Skill,EpicSkillPlan>(Skill.class);
        for(var plan:List.of(
            define(Skill.HORIZONTAL,Clip.SWEEP_A),
            define(Skill.SLANT,Clip.SWEEP_B),
            define(Skill.VERTICAL,Clip.FINISH),
            define(Skill.SONIC_LEAP,Clip.ADVANCE),
            define(Skill.HORIZONTAL_SQUARE,Clip.SWEEP_A,Clip.SWEEP_B,Clip.SWEEP_A,Clip.SWEEP_B),
            define(Skill.VERTICAL_SQUARE,Clip.FINISH,Clip.SWEEP_B,Clip.FINISH,Clip.FINISH),
            define(Skill.TWIN_FANG,Clip.SWEEP_A,Clip.SWEEP_B),
            define(Skill.CROSS_SLASH,Clip.SWEEP_B,Clip.FINISH),
            define(Skill.TEMPEST,Clip.SWEEP_A,Clip.SWEEP_B,Clip.SWEEP_A),
            define(Skill.RISING_ARC,Clip.FINISH,Clip.SWEEP_B,Clip.SWEEP_A,Clip.FINISH),
            define(Skill.STARFALL,Clip.FINISH,Clip.SWEEP_A,Clip.FINISH,Clip.SWEEP_B,Clip.FINISH),
            define(Skill.ECLIPSE,Clip.SWEEP_A,Clip.SWEEP_B,Clip.SWEEP_A,Clip.SWEEP_B,Clip.SWEEP_A,Clip.FINISH))){
            if(map.put(plan.skill(),plan)!=null)throw new IllegalStateException("Duplicate skill");
        }
        return java.util.Collections.unmodifiableMap(map);
    }
    public static EpicSkillPlan get(Skill skill){return skill==null?null:CATALOG.get(skill);}
    public static List<EpicSkillPlan> all(){return List.copyOf(CATALOG.values());}
    public String animationPath(int index){
        if(index<0||index>=strikes.size())throw new IllegalArgumentException("Invalid strike index");
        return "skills/"+skill.name().toLowerCase(java.util.Locale.ROOT)+(index==0?"":"/strike_"+(index+1));
    }
}
