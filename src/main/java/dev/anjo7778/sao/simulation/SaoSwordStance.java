package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Original bounded stance accents over the installed lower-body movement.
 * Coordinates are model-relative (+x right, -z forward). Only the stepping
 * leg and non-weapon arm change; no root motion, hitbox, or player velocity.
 * Sonic Leap retains the verified moving stance. */
public final class SaoSwordStance {
    private SaoSwordStance(){}
    public record Frame(boolean rightFoot,float lateral,float lift,float forward,float counterbalance){}
    private static float ease(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    public static Frame sample(Skill skill,int strike,float time){
        var path=SaoSwordPath.get(skill,strike);
        if(path==null||!Float.isFinite(time))throw new IllegalArgumentException("Invalid stance sample");
        time=Math.max(0,Math.min(path.duration(),time));
        var blade=SaoSwordPath.sampleLinked(skill,strike,time);
        boolean right=path.direction()>0;
        if(path.plane()==SaoSwordPath.Plane.REVERSE_DIAGONAL)right=!right;
        float hold=time<path.pre()?ease(time/path.pre()):
            time<=path.contact()?1:ease((path.duration()-time)/(path.duration()-path.contact()));
        if(time==0||time==path.duration())hold=0;
        float lift=0;
        if(time>0&&time<path.pre()){
            float v=(float)Math.sin(Math.PI*time/path.pre());lift=.065f*v*v;
        }else if(time>path.contact()&&time<path.duration()){
            float v=(float)Math.sin(Math.PI*(time-path.contact())/(path.duration()-path.contact()));lift=.065f*v*v;
        }
        float counter=hold*(.45f+.35f*Math.min(1,Math.abs(blade.yaw())+.4f));
        if(skill==Skill.SONIC_LEAP)return new Frame(right,0,0,0,counter);
        float side=right?1:-1;
        float width=path.plane()==SaoSwordPath.Plane.HORIZONTAL?.105f:path.plane()==SaoSwordPath.Plane.VERTICAL?.06f:.09f;
        float forward=path.plane()==SaoSwordPath.Plane.VERTICAL?.105f:.075f;
        // A rising cut braces farther back; a downward cut steps forward.
        if(path.plane()==SaoSwordPath.Plane.VERTICAL&&path.direction()<0)forward=-forward;
        return new Frame(right,side*width*hold,lift,forward*hold,counter);
    }
}
