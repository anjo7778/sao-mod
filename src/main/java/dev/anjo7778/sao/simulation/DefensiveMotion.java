package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.HumanoidMotion.Joint;
import dev.anjo7778.sao.simulation.HumanoidMotion.Pose;

/** Directional full-body visual actions; no hitbox, damage, or physics authority. */
public final class DefensiveMotion {
    public enum Direction { BACK, LEFT, RIGHT, FORWARD }
    public enum Reaction { FLINCH(8), STAGGER(12); public final int duration; Reaction(int duration){this.duration=duration;} }
    public record Hit(Reaction reaction,Direction direction,int age){}
    public record Frame(Pose pose,LimbBends.Frame bends){}
    private static final int MASK=0x0fffffff;
    private DefensiveMotion(){}
    public static Direction direction(int value){
        return value>=0&&value<Direction.values().length?Direction.values()[value]:null;
    }
    public static Direction fromSource(double forward,double left){
        if(!Double.isFinite(forward)||!Double.isFinite(left))return Direction.FORWARD;
        return Math.abs(left)>Math.abs(forward)?left>0?Direction.LEFT:Direction.RIGHT:forward<0?Direction.BACK:Direction.FORWARD;
    }
    public static Reaction classify(float damage,float maxHealth,boolean hostileMelee){
        if(!Float.isFinite(damage)||damage<=0)return null;
        return hostileMelee&&damage>=Math.max(4,Math.max(1,maxHealth)*.20f)?Reaction.STAGGER:Reaction.FLINCH;
    }
    public static int encode(Reaction r,Direction d,long tick){
        return r==null||d==null?0:(((int)tick&MASK)<<4)|(r.ordinal()*4+d.ordinal()+1);
    }
    public static Hit decode(int stamp,long now){
        int id=(stamp&15)-1;if(id<0||id>=8)return null;
        Reaction r=Reaction.values()[id/4];int age=((int)now-(stamp>>>4))&MASK;
        return age>=r.duration?null:new Hit(r,Direction.values()[id%4],age);
    }
    public static boolean dodge(SwordPose.Kind kind){
        return kind==SwordPose.Kind.DODGE||kind==SwordPose.Kind.DODGE_LEFT||kind==SwordPose.Kind.DODGE_RIGHT||kind==SwordPose.Kind.DODGE_FORWARD;
    }
    public static SwordPose.Kind dodgeKind(Direction direction){
        return switch(direction){
            case BACK->SwordPose.Kind.DODGE;
            case LEFT->SwordPose.Kind.DODGE_LEFT;
            case RIGHT->SwordPose.Kind.DODGE_RIGHT;
            case FORWARD->SwordPose.Kind.DODGE_FORWARD;
        };
    }
    public static Direction dodgeDirection(SwordPose.Kind kind){
        return switch(kind){
            case DODGE->Direction.BACK;
            case DODGE_LEFT->Direction.LEFT;
            case DODGE_RIGHT->Direction.RIGHT;
            case DODGE_FORWARD->Direction.FORWARD;
            default->null;
        };
    }
    private static float smooth(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    private static float weight(float age,int duration){
        if(!Float.isFinite(age)||age<0||age>=duration)return 0;
        return smooth(age/2f)*(1-smooth((age-3f)/(duration-3f)));
    }
    private static Joint j(float x,float y,float z){return new Joint(x,y,z);}
    public static Frame evade(Pose base,LimbBends.Frame bends,Direction direction,float age){
        float t=weight(age,18);
        if(t<=0)return new Frame(base,bends);
        float side=direction==Direction.LEFT?1:direction==Direction.RIGHT?-1:0;
        float forward=direction==Direction.FORWARD?1:direction==Direction.BACK?-1:0;
        Pose target=new Pose(j(.40f+.20f*forward,.10f*side,.44f*side),
            j(-.72f,.20f,.25f),j(-.72f,-.20f,-.25f),
            j(-.44f-.18f*forward,.10f,.19f+.28f*side),j(.12f-.16f*forward,-.10f,-.19f+.28f*side),2.7f,1.0f);
        return new Frame(base.blend(target,t),bends.blend(new LimbBends.Frame(-.85f,-.85f,.95f,.72f,0,0),t));
    }
    public static Frame react(Pose base,LimbBends.Frame bends,Hit hit,float partial){
        if(hit==null)return new Frame(base,bends);
        float t=weight(hit.age()+Math.max(0,Math.min(1,partial)),hit.reaction().duration);
        if(t<=0)return new Frame(base,bends);
        boolean heavy=hit.reaction()==Reaction.STAGGER;
        float power=heavy?1:.48f;
        float side=hit.direction()==Direction.LEFT?-1:hit.direction()==Direction.RIGHT?1:0;
        float forward=hit.direction()==Direction.BACK?1:hit.direction()==Direction.FORWARD?-1:0;
        Pose target=new Pose(j(base.body().x()+.38f*forward,base.body().y()+.12f*side,base.body().z()+.38f*side),
            j(-.65f,.25f,.35f),j(-.65f,-.25f,-.35f),j(-.20f,.10f,.12f),j(.32f,-.10f,-.12f),heavy?1.8f:.35f,.5f);
        return new Frame(base.blend(target,t*power),bends.blend(new LimbBends.Frame(-.70f,-.70f,.65f,.45f,0,0),t*power));
    }
}
