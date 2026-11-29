package dev.anjo7778.sao.simulation;

import java.util.Map;
import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Original joint-local anticipation and recovery accents, in degrees.
 * The actual contact interval is never edited by these profiles.
 * The installed animation supplies the proven original strike and foot plant. */
public record SwordChoreography(float lead,float tail,Map<String,Rotation> windup,Map<String,Rotation> followThrough) {
    public record Rotation(float x,float y,float z) {
        public Rotation {
            if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)
                ||Math.abs(x)>65||Math.abs(y)>65||Math.abs(z)>65)throw new IllegalArgumentException("Invalid joint rotation");
        }
    }
    public SwordChoreography {
        if(!Float.isFinite(lead)||!Float.isFinite(tail)||lead<0||lead>.25f||tail<=0||tail>.22f)
            throw new IllegalArgumentException("Unbounded animation accent");
        windup=Map.copyOf(windup);followThrough=Map.copyOf(followThrough);
        if((lead==0)!=windup.isEmpty()||followThrough.isEmpty()||windup.containsKey("Root")||followThrough.containsKey("Root"))
            throw new IllegalArgumentException("No root translation or rotation overrides");
    }
    private static Rotation r(float x,float y,float z){return new Rotation(x,y,z);}
    private static final Map<Skill,SwordChoreography> PROFILES=Map.of(
        Skill.HORIZONTAL,new SwordChoreography(.18f,.14f,
            Map.of("Chest",r(0,-24,0),"Head",r(0,14,0),"Shoulder_R",r(-12,-16,10),"Arm_R",r(-22,8,-16),"Hand_R",r(-18,0,12),"Shoulder_L",r(9,12,-8)),
            Map.of("Chest",r(0,16,0),"Head",r(0,-9,0),"Arm_R",r(10,-12,12),"Hand_R",r(15,0,-10))),
        Skill.SLANT,new SwordChoreography(.16f,.16f,
            Map.of("Chest",r(-8,-10,-13),"Head",r(5,8,6),"Shoulder_R",r(14,-8,15),"Arm_R",r(32,-14,13),"Hand_R",r(12,8,18),"Arm_L",r(-10,7,-8)),
            Map.of("Chest",r(6,10,9),"Arm_R",r(-16,10,-12),"Hand_R",r(9,-12,-5))),
        Skill.VERTICAL,new SwordChoreography(.24f,.18f,
            Map.of("Chest",r(-13,0,0),"Head",r(10,0,0),"Shoulder_R",r(-16,8,-7),"Arm_R",r(52,0,8),"Hand_R",r(-25,0,0),"Arm_L",r(15,0,-12)),
            Map.of("Chest",r(13,0,0),"Head",r(-8,0,0),"Arm_R",r(-24,0,5),"Hand_R",r(18,0,0))),
        // The advancing thrust keeps its original contact time and real movement.
        Skill.SONIC_LEAP,new SwordChoreography(0,.18f,Map.of(),
            Map.of("Chest",r(12,0,-6),"Head",r(-8,0,4),"Arm_R",r(-20,0,6),"Hand_R",r(-12,0,0),"Arm_L",r(14,0,-12)))
    );
    public static SwordChoreography get(Skill skill){return PROFILES.get(skill);}
    public static float lead(Skill skill){var p=get(skill);return p==null?0:p.lead;}
}
