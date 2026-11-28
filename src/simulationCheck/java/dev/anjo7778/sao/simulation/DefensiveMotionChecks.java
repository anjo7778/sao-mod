package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.DefensiveMotion.*;
import static dev.anjo7778.sao.simulation.DefensiveMotion.Direction.*;
import static dev.anjo7778.sao.simulation.DefensiveMotion.Reaction.*;

public final class DefensiveMotionChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var input=new HumanoidMotion.Input(0,0,0,true,false,false,false,false,false,false,false,false,true,false);
        var base=HumanoidMotion.sample(HumanoidMotion.Mode.IDLE,input,0,30);
        var bends=LimbBends.gait(HumanoidMotion.Mode.IDLE,base,true,false);
        check(SwordPose.Kind.values().length<=15,"Packed action code remains representable");
        for(var direction:Direction.values()){
            var clock=new SwordActions();
            check(clock.dodge(10,direction.ordinal())&&clock.stamina()==76,"Same real stamina cost in every direction");
            int stamp=clock.visualCode(12,12);
            check(dodgeDirection(SwordPose.kind(stamp))==direction&&SwordPose.age(stamp,12)==2,"Directional pose identity");
            check(evade(base,bends,direction,0).pose().equals(base)&&evade(base,bends,direction,18).pose().equals(base),"Dodge blends at both ends");
            var f=evade(base,bends,direction,3);
            check(f.pose().bob()>2&&f.bends().rightKnee()>.8f,"Full-body lowered dodge stance");
            check(clock.defend(12,true,false)==SwordActions.Defense.NONE,"No displacement means no evasion");
            check(clock.defend(13,true,true)==SwordActions.Defense.EVADE,"Real moving evade");
            check(clock.defend(13,true,true)==SwordActions.Defense.NONE,"Only one defensive response");
        }
        check(evade(base,bends,LEFT,3).pose().body().z()>0&&evade(base,bends,RIGHT,3).pose().body().z()<0,"Opposite lateral leans");
        check(evade(base,bends,FORWARD,3).pose().body().x()>evade(base,bends,BACK,3).pose().body().x(),"Forward and backward stance differ");
        var invalid=new SwordActions();check(!invalid.dodge(0,4)&&invalid.stamina()==100,"Reject unknown direction");
        check(classify(0,20,true)==null&&classify(Float.NaN,20,true)==null,"No reaction without real positive damage");
        check(classify(2,20,true)==FLINCH&&classify(4,20,true)==STAGGER&&classify(4,40,true)==FLINCH,"Provisional proportional heavy-hit threshold");
        check(classify(10,20,false)==FLINCH,"Non-melee health loss never causes combat stun");
        check(fromSource(1,0)==FORWARD&&fromSource(-1,0)==BACK&&fromSource(0,1)==LEFT&&fromSource(0,-1)==RIGHT,"Hit direction classification");
        for(var reaction:Reaction.values())for(var direction:Direction.values()){
            long start=0x0ffffffeL;
            int stamp=encode(reaction,direction,start);
            var hit=decode(stamp,start+3);
            check(hit!=null&&hit.reaction()==reaction&&hit.direction()==direction&&hit.age()==3,"Reaction timestamp wraps safely");
            check(decode(stamp,start+reaction.duration)==null,"Reaction expires");
            check(decode(stamp,start-1)==null,"Future reaction does not render");
            check(!react(base,bends,hit,0).pose().body().equals(base.body()),"Actual directional reaction torso pose");
        }
        check(decode(0,10)==null,"Zero stamp has no reaction");
        var light=react(base,bends,new Hit(FLINCH,FORWARD,3),0);
        var heavy=react(base,bends,new Hit(STAGGER,FORWARD,3),0);
        check(Math.abs(heavy.pose().body().x())>Math.abs(light.pose().body().x()),"Heavy hit has stronger visual recoil");
        var combat=new SwordActions();
        var skill=SwordActions.Skill.HORIZONTAL_SQUARE;
        check(combat.skill(100,9,skill)&&combat.claimHit(108)&&combat.confirmHit(108,true),"First real strike before interruption");
        combat.stagger(110);
        check(combat.phase()==SwordActions.Phase.RECOVERY&&combat.visualCode(110,110)==0&&combat.combo()==0,"Stagger cancels action and pose");
        check(!combat.claimHit(122)&&!combat.attack(122)&&combat.skillCooldown(skill,122)==198&&combat.stamina()==48,"No replay, attack or resource refund");
        var reload=SwordActions.restore(combat.save(123),123);
        check(reload.phase()==SwordActions.Phase.RECOVERY&&!reload.claimHit(136)&&reload.stamina()==48,"Stagger recovery persists safely");
        var idle=new SwordActions();idle.stagger(0);
        check(!idle.attack(11)&&idle.attack(12),"Bounded twelve-tick stagger on idle actor");
        System.out.println("PASS: directional dodge, genuine damage classification, synchronized recoil stamps and non-refundable stagger interruption");
    }
}
