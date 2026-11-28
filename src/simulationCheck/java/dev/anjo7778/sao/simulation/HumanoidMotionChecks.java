package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.HumanoidMotion.*;
import static dev.anjo7778.sao.simulation.HumanoidMotion.Mode.*;

public final class HumanoidMotionChecks {
    private static Input input(double f,double s,double y,boolean ground,boolean sprint,boolean crouch,boolean sword,boolean left){
        return new Input(f,s,y,ground,sprint,crouch,false,false,false,false,false,false,sword,left);
    }
    private static Input special(int mode){
        return new Input(.15,0,.10,true,false,false,mode==0,mode==1,mode==2,mode==3,mode==4,mode==5,false,false);
    }
    private static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static void bounded(Pose p){
        for(var j:new Joint[]{p.body(),p.rightArm(),p.leftArm(),p.rightLeg(),p.leftLeg()}){
            check(Float.isFinite(j.x())&&Float.isFinite(j.y())&&Float.isFinite(j.z()),"Finite rotations");
            check(Math.abs(j.x())<=3.2&&Math.abs(j.y())<=1.8&&Math.abs(j.z())<=1.8,"Bounded original joint rotation");
        }
        check(Float.isFinite(p.bob())&&Math.abs(p.bob())<=3&&Math.abs(p.hipBack())<=3,"Bounded root");
    }
    public static void main(String[] args){
        Input idle=input(0,0,0,true,false,false,false,false);
        Input walk=input(.19,0,0,true,false,false,false,false);
        Input run=input(.34,0,0,true,true,false,false,false);
        Input strafe=input(0,.19,0,true,false,false,false,false);
        Input back=input(-.19,0,0,true,false,false,false,false);
        Input crouch=input(0,0,0,true,false,true,false,false);
        Input crouchWalk=input(.1,0,0,true,false,true,false,false);
        Input jump=input(.19,0,.3,false,false,false,false,false);
        Input fall=input(.19,0,-.3,false,false,false,false,false);
        check(choose(idle)==IDLE&&choose(walk)==WALK&&choose(run)==RUN,"Ground locomotion states");
        check(choose(strafe)==STRAFE&&choose(back)==BACKPEDAL,"Directional gait states");
        check(choose(crouch)==CROUCH&&choose(crouchWalk)==CROUCH_WALK,"Crouch transitions");
        check(choose(jump)==JUMP&&choose(fall)==FALL,"Airborne classification");
        Mode[] special={SWIM,CLIMB,CRAWL,SIT,SLEEP,GLIDE};
        for(int i=0;i<special.length;i++)check(choose(special(i))==special[i],"Special locomotion state "+special[i]);
        Pose a=sample(WALK,walk,Math.PI/2,20),b=sample(WALK,walk,Math.PI*1.5,20);
        check(a.rightLeg().x()>0&&a.leftLeg().x()<0&&b.rightLeg().x()<0&&b.leftLeg().x()>0,"Alternating foot stride");
        check(a.rightArm().x()<a.leftArm().x()&&b.rightArm().x()>b.leftArm().x(),"Natural counter-swing");
        check(sample(BACKPEDAL,back,Math.PI/2,20).rightLeg().x()<0,"Backward stride reverses");
        check(sample(RUN,run,0,20).body().x()>sample(WALK,walk,0,20).body().x(),"Run leans forward");
        var rightSword=sample(IDLE,input(0,0,0,true,false,false,true,false),0,20);
        var leftSword=sample(IDLE,input(0,0,0,true,false,false,true,true),0,20);
        check(rightSword.rightArm().x()==leftSword.leftArm().x()&&rightSword.rightArm().z()==-leftSword.leftArm().z(),"Mirrored sword carry");
        var controller=new Controller();
        controller.update(1,idle,1);check(controller.mode()==IDLE,"Starts at idle");
        controller.update(2,walk,1);double phase=controller.phase();
        for(int i=0;i<120;i++)controller.update(2,walk,i/120f);
        check(phase==controller.phase(),"Render FPS cannot speed up locomotion");
        controller.update(3,walk,1);check(controller.phase()!=phase,"Actual displacement advances gait");
        var prior=controller.update(4,walk,1);
        var start=controller.update(5,run,0);var end=controller.update(5,run,1);
        check(start.equals(prior)&&!end.equals(start)&&controller.mode()==RUN,"Smooth walk-run transition");
        controller.update(6,jump,1);controller.update(7,fall,1);controller.update(8,idle,1);
        check(controller.mode()==LAND,"Landing follows a real airborne state");
        controller.update(9,idle,1);controller.update(10,idle,1);controller.update(11,idle,1);
        controller.update(12,idle,1);check(controller.mode()==LAND,"Bounded landing hold");
        controller.update(13,idle,1);check(controller.mode()==IDLE,"Landing exits");
        controller.update(100,idle,1);check(controller.mode()==IDLE&&controller.phase()==0,"Long observation gap resets");
        controller.update(2,idle,1);check(controller.phase()==0,"Clock rollback resets only visual state");
        var invalid=input(Double.NaN,Double.POSITIVE_INFINITY,Double.NaN,true,false,false,false,false);
        check(choose(invalid)==IDLE,"Nonfinite movement sanitized");
        for(var mode:Mode.values())for(int i=0;i<64;i++){
            bounded(sample(mode,walk,i*Math.PI/32,123));
            bounded(sample(mode,run,i*Math.PI/32,123));
            bounded(sample(mode,strafe,i*Math.PI/32,123));
        }
        System.out.println("PASS: native humanoid motion states, directional strides, mirrored carry, tick ownership, transition blending, landing and bounded poses");
    }
}
