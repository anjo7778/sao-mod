package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Original full-body turning accents across a pair of strikes. Angles are
 * additional model-root yaw, not a change to player position or facing.
 * A turn begins strictly after contact and finishes before the next
 * contact, preserving the existing attack window and sword collider. */
public final class SaoSwordTurn {
    private SaoSwordTurn(){}
    public static int after(Skill skill){
        if(skill==null)return -1;
        return switch(skill){case HORIZONTAL_SQUARE,TEMPEST->1;case ECLIPSE->3;default->-1;};
    }
    private static float sign(Skill skill){return skill==Skill.ECLIPSE?-1:1;}
    public static boolean participates(Skill skill,int strike){
        int after=after(skill);return after>=0&&(strike==after||strike==after+1);
    }
    public static float begin(SaoSwordPath path){return path.contact()+.025f;}
    public static float end(SaoSwordPath path){return path.pre()-.035f;}
    private static float ease(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    /** Progress in [0,1], continuous at the actual clip handoff.
     * 0 and 1 both represent the unmodified orientation. */
    public static float progress(Skill skill,int strike,float time){
        if(!Float.isFinite(time))throw new IllegalArgumentException("Invalid sword turn sample");
        if(!participates(skill,strike))return 0;
        int first=after(skill);
        var outgoing=SaoSwordPath.get(skill,first);
        var incoming=SaoSwordPath.get(skill,first+1);
        float start=begin(outgoing),finish=end(incoming),tail=outgoing.duration()-start;
        float total=tail+finish;
        if(strike==first){
            if(time<=start)return 0;
            return ease(Math.min(tail,time-start)/total);
        }
        if(time>=finish)return 1;
        return ease((tail+Math.max(0,time))/total);
    }
    public static float degrees(Skill skill,int strike,float time){
        return 360*sign(skill)*progress(skill,strike,time);
    }
    public static boolean turning(Skill skill,int strike,float time){
        float p=progress(skill,strike,time);return p>0&&p<1;
    }
}
