package dev.anjo7778.sao.simulation;

/** Local joint flexion in radians. Positive knee flexion points the shin backwards;
 * negative elbow flexion brings the forearm forward. No change to entity physics. */
public final class LimbBends {
    public record Frame(float rightElbow,float leftElbow,float rightKnee,float leftKnee,float rightWrist,float leftWrist){
        public Frame{
            if(!valid(rightElbow,-1.5f,0)||!valid(leftElbow,-1.5f,0)||!valid(rightKnee,0,1.4f)||!valid(leftKnee,0,1.4f)
                ||!valid(rightWrist,-.35f,.35f)||!valid(leftWrist,-.35f,.35f))
                throw new IllegalArgumentException("Invalid limb flexion");
        }
        private static boolean valid(float v,float min,float max){return Float.isFinite(v)&&v>=min&&v<=max;}
        public Frame blend(Frame b,float t){
            t=Math.max(0,Math.min(1,t));
            return new Frame(mix(rightElbow,b.rightElbow,t),mix(leftElbow,b.leftElbow,t),
                mix(rightKnee,b.rightKnee,t),mix(leftKnee,b.leftKnee,t),mix(rightWrist,b.rightWrist,t),mix(leftWrist,b.leftWrist,t));
        }
    }
    public static final Frame STRAIGHT=new Frame(0,0,0,0,0,0);
    private LimbBends(){}
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static float clamp(float v,float min,float max){return Math.max(min,Math.min(max,v));}
    /** Flexion follows the already blended proximal pose, not a second independent gait clock. */
    public static Frame gait(HumanoidMotion.Mode mode,HumanoidMotion.Pose pose,boolean sword,boolean leftHand){
        if(mode==null||mode==HumanoidMotion.Mode.SLEEP||mode==HumanoidMotion.Mode.GLIDE)return STRAIGHT;
        float re=-.12f,le=-.12f,rk=.035f,lk=.035f,rw=0,lw=0;
        float right=pose.rightLeg().x(),left=pose.leftLeg().x();
        switch(mode){
            case WALK,BACKPEDAL,STRAFE->{
                rk=clamp(.07f+Math.max(0,right)*.80f,0,.72f);lk=clamp(.07f+Math.max(0,left)*.80f,0,.72f);
                re=-.18f-Math.max(0,-pose.rightArm().x())*.25f;le=-.18f-Math.max(0,-pose.leftArm().x())*.25f;
            }
            case RUN->{
                rk=clamp(.16f+Math.max(0,right)*1.05f,0,1.18f);lk=clamp(.16f+Math.max(0,left)*1.05f,0,1.18f);
                re=-.85f;le=-.85f;
            }
            case CROUCH,CROUCH_WALK->{rk=clamp(.65f+right*.35f,0,1);lk=clamp(.65f+left*.35f,0,1);re=-.42f;le=-.42f;}
            case JUMP->{rk=.86f;lk=.42f;re=-.50f;le=-.62f;}
            case FALL->{rk=.35f;lk=.40f;re=-.35f;le=-.35f;}
            case LAND->{rk=lk=.95f;re=le=-.48f;}
            case CLIMB->{rk=clamp(.35f+Math.max(0,-right),0,1);lk=clamp(.35f+Math.max(0,-left),0,1);re=le=-.58f;}
            case SWIM,CRAWL->{rk=.20f;lk=.20f;re=le=-.40f;}
            case SIT->{rk=lk=1.25f;re=le=-.25f;}
            default->{}
        }
        if(sword){
            if(leftHand){le=-.42f;lw=.08f;}else{re=-.42f;rw=.08f;}
        }
        return new Frame(clamp(re,-1.5f,0),clamp(le,-1.5f,0),rk,lk,rw,lw);
    }
    /** Smooth changes of flexion once per actor tick; repeated render passes never advance it. */
    public static final class Controller{
        private long tick=Long.MIN_VALUE;
        private Frame previous=STRAIGHT,current=STRAIGHT;
        public Frame update(long now,Frame target,float partial){
            if(now!=tick){
                boolean reset=tick==Long.MIN_VALUE||now<tick||now-tick>8;
                previous=reset?target:current;
                current=reset?target:current.blend(target,.48f);
                tick=now;
            }
            return previous.blend(current,partial);
        }
    }
    public static Frame combat(Frame base,SwordPose.Frame action,boolean leftHand,boolean grounded){
        if(action==null||action.weight()<=0)return base;
        float elbow=clamp(-.30f-Math.abs(action.y())*.44f,-1.2f,0);
        float wrist=clamp(action.z()*.30f,-.30f,.30f);
        Frame target=new Frame(leftHand?-.62f:elbow,leftHand?elbow:-.62f,
            grounded?.32f:base.rightKnee,grounded?.32f:base.leftKnee,leftHand?0:wrist,leftHand?wrist:0);
        return base.blend(target,action.weight());
    }
}
