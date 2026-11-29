package dev.anjo7778.sao.simulation;

import static dev.anjo7778.sao.simulation.SwordActions.Skill.*;
import java.util.HashSet;

public final class EpicSkillPlanChecks {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var ids=new HashSet<String>();
        require(EpicSkillPlan.all().size()==SwordActions.Skill.values().length&&EpicSkillPlan.all().size()==12&&EpicSkillPlan.get(SONIC_LEAP).strikes().getFirst().clip()==EpicSkillPlan.Clip.ADVANCE,"All twelve plans, including the advancing clip");
        for(var plan:EpicSkillPlan.all()){
            var seq=new EpicStrikeSequence(plan.strikes().size());
            require(plan.strikes().size()==plan.skill().move.hits,"Actual hit count");
            require(!seq.confirm(0)&&!seq.advance(),"No strike without real attempt");
            for(int i=0;i<plan.strikes().size();i++){
                require(ids.add(plan.animationPath(i)),"Unique strike identity");
                require(Math.abs(plan.strikes().get(i).damage()-plan.skill().move.hitDamage(i))<.0001,"Per-strike damage");
                require(!seq.attempt(i+1)&&seq.attempt(i)&&!seq.attempt(i),"Exactly one current attempt");
                require(seq.confirm(i)&&!seq.confirm(i)&&!seq.advance(),"Actual confirmation before natural end");
                seq.end(i-1,true);
                require(!seq.advance(),"Stale end callback ignored");
                seq.end(i,true);
                if(i+1<plan.strikes().size())require(seq.readyNext()&&seq.advance(),"Confirmed natural end advances");
            }
            require(seq.complete()&&seq.landed()==plan.strikes().size()&&!seq.advance(),"Bounded complete sequence");
        }
        var distinctPaths=new HashSet<SaoSwordPath>();
        int authoredStrikes=0;
        for(var skill:SwordActions.Skill.values()){
            int estimatedTicks=0;
            for(int strike=0;strike<skill.move.hits;strike++){
                var path=SaoSwordPath.get(skill,strike);
                require(path!=null,"Every skill owns a blade trajectory");
                authoredStrikes++;distinctPaths.add(path);
                estimatedTicks+=(int)Math.ceil((path.duration()+.10)/.90*20)+2;
                var a=path.sample(path.pre());var b=path.sample(path.contact());
                var mid=path.sample((path.pre()+path.contact())/2);
                require(mid.z()<-.98f,"Every stroke passes forward through the target");
                for(int i=0;i<=20;i++){
                    var frame=path.sample(path.duration()*i/20);
                    require(Math.abs(frame.x()*frame.x()+frame.y()*frame.y()+frame.z()*frame.z()-1)<.0001,
                        "Bounded unit blade direction");
                }
                switch(path.plane()){
                    case HORIZONTAL->require(Math.abs(a.y())<.0001&&Math.abs(b.y())<.0001&&Math.abs(a.x()-b.x())>1.5,"True level slash");
                    case DIAGONAL->require(Math.abs(a.x()-a.y())<.0001&&Math.abs(b.x()-b.y())<.0001&&(a.y()-b.y())*path.direction()>1.1,"45 degree diagonal");
                    case REVERSE_DIAGONAL->require(Math.abs(a.x()+a.y())<.0001&&Math.abs(b.x()+b.y())<.0001&&(b.y()-a.y())*path.direction()>1.1,"Opposite 45 degree diagonal");
                    case VERTICAL->require(Math.abs(a.x())<.0001&&Math.abs(b.x())<.0001&&Math.abs(a.y()-b.y())>1.5,"True vertical cut");
                }
            }
            require(estimatedTicks<=EpicSkillPlan.get(skill).reserveTicks(),"All authored clips fit existing recovery: "+skill);
        }
        require(authoredStrikes==34&&distinctPaths.size()>=30,"Complete roster of distinct authored strike profiles");
        int links=0;
        for(var skill:SwordActions.Skill.values())for(int strike=0;strike<skill.move.hits;strike++){
            var path=SaoSwordPath.get(skill,strike);
            for(int i=0;i<=8;i++){
                float t=i==8?path.contact():path.pre()+(path.contact()-path.pre())*i/8;
                require(SaoSwordPath.sampleLinked(skill,strike,t).equals(path.sample(t)),"Exact verified contact pose unchanged "+skill+" "+strike);
            }
            for(int i=0;i<=60;i++){
                var f=SaoSwordPath.sampleLinked(skill,strike,path.duration()*i/60);
                require(Float.isFinite(f.yaw())&&f.levelWeight()>=0&&f.levelWeight()<=1,"Bounded linked pose");
                require(Math.abs(f.x()*f.x()+f.y()*f.y()+f.z()*f.z()-1)<.0002,"Unit linked blade");
                require(Math.abs(f.planeX()*f.planeX()+f.planeY()*f.planeY()-1)<.0002,"Unit linked roll");
            }
            if(strike+1<skill.move.hits){
                links++;
                var exit=SaoSwordPath.sampleLinked(skill,strike,path.duration());
                var entry=SaoSwordPath.sampleLinked(skill,strike+1,0);
                require(exit.equals(entry),"Consecutive strikes share exact authored preparation "+skill+" "+strike);
            }
        }
        require(links==22,"Every inter-strike transition is authored");
        int steps=0;
        for(var skill:SwordActions.Skill.values())for(int strike=0;strike<skill.move.hits;strike++){
            var path=SaoSwordPath.get(skill,strike);
            var start=SaoSwordStance.sample(skill,strike,0);
            var end=SaoSwordStance.sample(skill,strike,path.duration());
            require(start.lateral()==0&&start.lift()==0&&start.forward()==0&&start.counterbalance()==0
                &&end.lateral()==0&&end.lift()==0&&end.forward()==0&&end.counterbalance()==0,"No stance snap at clip boundaries");
            var contact=SaoSwordStance.sample(skill,strike,(path.pre()+path.contact())*.5f);
            require(contact.lift()==0&&contact.counterbalance()>0,"Plant foot at contact, counterbalance free arm");
            for(int i=0;i<=60;i++){
                var f=SaoSwordStance.sample(skill,strike,path.duration()*i/60);
                require(f.rightFoot()==contact.rightFoot()&&Math.abs(f.lateral())<=.106f&&Math.abs(f.forward())<=.106f
                    &&f.lift()>=0&&f.lift()<=.066f&&f.counterbalance()>=0&&f.counterbalance()<=.81f,"Bounded authored stance");
                if(skill==SONIC_LEAP)require(f.lateral()==0&&f.forward()==0&&f.lift()==0,"Retain verified rush footwork");
            }
            if(skill!=SONIC_LEAP){
                require(Math.abs(contact.lateral())>.05f&&Math.abs(contact.forward())>.05f,"Meaningful stepping direction");
                require(SaoSwordStance.sample(skill,strike,path.pre()*.5f).lift()>.06f,"Lift before planting");
                steps++;
            }
        }
        require(steps==33,"All non-rush strikes have stance accents");
        int turns=0;
        for(var skill:SwordActions.Skill.values()){
            int after=SaoSwordTurn.after(skill);
            if(after>=0){
                turns++;
                var first=SaoSwordPath.get(skill,after);var next=SaoSwordPath.get(skill,after+1);
                require(SaoSwordTurn.progress(skill,after,first.contact())==0,"Spin starts strictly after contact");
                require(SaoSwordTurn.progress(skill,after+1,next.pre())==1,"Spin finishes before next contact");
                float a=SaoSwordTurn.progress(skill,after,first.duration()),b=SaoSwordTurn.progress(skill,after+1,0);
                require(a==b&&a>0&&a<1,"Root turn remains continuous at link boundary");
                float previous=0;
                for(int strike=after;strike<=after+1;strike++){
                    var path=SaoSwordPath.get(skill,strike);
                    for(int i=0;i<=100;i++){
                        float t=path.duration()*i/100;
                        float p=SaoSwordTurn.progress(skill,strike,t);
                        require(p>=previous-.00001f&&p>=0&&p<=1,"Bounded continuous turn");
                        if(t>=path.pre()&&t<=path.contact())
                            require(!SaoSwordTurn.turning(skill,strike,t),"No turning during damage window");
                        previous=p;
                    }
                }
                require(previous==1&&Math.abs(SaoSwordTurn.degrees(skill,after+1,next.duration()))==360,"One full authored revolution");
            }
            for(int strike=0;strike<skill.move.hits;strike++)if(!SaoSwordTurn.participates(skill,strike))
                require(!SaoSwordTurn.turning(skill,strike,.2f),"Other strikes retain original root");
        }
        require(turns==3,"Three specific inter-strike turns");
        for(var skill:new SwordActions.Skill[]{HORIZONTAL,SLANT,VERTICAL,SONIC_LEAP}){
            var plan=EpicSkillPlan.get(skill);
            var path=SaoSwordPath.get(skill,0);
            require(plan.reserveTicks()==30,"Basic skill recovery retains verified 30-tick contract");
            require(Math.ceil((path.duration()+.10)/.90*20)+2<=plan.reserveTicks(),"Authored clip and link fit original recovery");
        }
        require(SaoSwordPath.get(HORIZONTAL_SQUARE,0).direction()==1&&SaoSwordPath.get(HORIZONTAL_SQUARE,1).direction()==-1
            &&SaoSwordPath.get(HORIZONTAL_SQUARE,2).direction()==-1&&SaoSwordPath.get(HORIZONTAL_SQUARE,3).direction()==1,
            "Horizontal square forehand/backhand/turn-backhand/forehand");
        require(SaoSwordPath.get(VERTICAL_SQUARE,0).direction()==1&&SaoSwordPath.get(VERTICAL_SQUARE,1).direction()==-1
            &&SaoSwordPath.get(VERTICAL_SQUARE,2).direction()==-1&&SaoSwordPath.get(VERTICAL_SQUARE,3).direction()==1,
            "Vertical square down/up/up/down");
        require(SaoSwordPath.get(TWIN_FANG,0).plane()==SaoSwordPath.Plane.DIAGONAL
            &&SaoSwordPath.get(TWIN_FANG,1).plane()==SaoSwordPath.Plane.REVERSE_DIAGONAL
            &&SaoSwordPath.get(TWIN_FANG,1).direction()==-1,"Twin Fang descends from opposite shoulders");
        require(SaoSwordPath.get(CROSS_SLASH,1).plane()==SaoSwordPath.Plane.REVERSE_DIAGONAL
            &&SaoSwordPath.get(CROSS_SLASH,1).direction()==1,"Cross Slash reverses into the ascending crossing plane");
        for(int i=0;i<RISING_ARC.move.hits;i++){
            var path=SaoSwordPath.get(RISING_ARC,i);
            require(path.sample(path.contact()).y()>path.sample(path.pre()).y(),"Every Rising Arc cut ascends");
        }
        for(int i=0;i<STARFALL.move.hits;i++){
            var path=SaoSwordPath.get(STARFALL,i);
            require(path.sample(path.contact()).y()<path.sample(path.pre()).y(),"Every Starfall cut descends");
        }
        require(SaoSwordPath.get(HORIZONTAL,-1)==null&&SaoSwordPath.get(ECLIPSE,6)==null,"Reject invalid strike indices");
        var miss=new EpicStrikeSequence(4);miss.end(0,true);
        require(miss.aborted()&&!miss.advance()&&!miss.attempt(0),"A missed clip cannot schedule follow-up");
        var block=new EpicStrikeSequence(4);block.attempt(0);block.end(0,true);
        require(block.aborted()&&block.landed()==0,"Blocked or zero-damage attack stops");
        var interrupted=new EpicStrikeSequence(4);interrupted.attempt(0);interrupted.confirm(0);interrupted.end(0,false);
        require(interrupted.aborted()&&!interrupted.advance(),"Interrupted animation never resumes");
        var invalid=new EpicStrikeSequence(4);invalid.attempt(0);invalid.confirm(0);invalid.end(0,true);invalid.abort();
        require(!invalid.readyNext()&&!invalid.advance(),"Equipment/target invalidation stops continuation");
        var ledger=new EpicSkillLedger(null,null,100);
        require(ledger.select(HORIZONTAL_SQUARE,9)&&ledger.begin(100,9,52),"One cost authorizes entire plan");
        var saved=ledger.save(102,48);
        require(saved.recovery()>=78&&saved.cooldowns().get(HORIZONTAL_SQUARE.ordinal())==218,"Conservative recovery persists");
        var restored=new EpicSkillLedger(saved,HORIZONTAL_SQUARE,105);
        require(!restored.begin(105,9,100),"Reload cannot replay sequence");
        require(!SonicLeapRules.validDisplacement(0,0,0,0,1,true),"Standing still cannot land a leap");
        require(SonicLeapRules.validDisplacement(0,0,0,0,1,false),"Windup may begin before motion");
        require(SonicLeapRules.validDisplacement(.1,0,1,0,1,true),"Real forward movement");
        require(!SonicLeapRules.validDisplacement(1,0,.1,0,1,true),"Sideways movement is not a leap");
        require(!SonicLeapRules.validDisplacement(0,0,-1,0,1,true),"Backward movement is not a leap");
        require(!SonicLeapRules.validDisplacement(0,0,2.21,0,1,true),"Reject over-budget movement");
        require(!SonicLeapRules.validDisplacement(0,.7,1,0,1,true),"Reject vertical bypass");
        require(!SonicLeapRules.validDisplacement(Double.NaN,0,1,0,1,true),"Invalid movement rejected");
        require(Math.abs(SonicLeapRules.approachDistance(3.05)-1.8)<.0001,"Plan toward real blade reach");
        require(SonicLeapRules.approachDistance(4.1)==SonicLeapRules.MAX_PLANNED_TRAVEL,"Cap maximum planned travel");
        require(SonicLeapRules.approachDistance(2.39)==0&&SonicLeapRules.approachDistance(4.11)==0,"Keep acquisition bounds");
        require(SonicLeapRules.approachSpeed(1.8,0,3.05)==SonicLeapRules.MAX_DRIVE_SPEED,"Bound initial velocity");
        require(SonicLeapRules.approachSpeed(1.8,1.5,1.55)>0,"Continue until actual approach is sufficient");
        require(2*SonicLeapRules.approachSpeed(1.8,1.5,1.55)+1.5<2.2,"Braking margin for delayed velocity samples");
        require(SonicLeapRules.approachSpeed(1.8,1.8,1.25)==0,"Stop at planned travel");
        require(SonicLeapRules.approachSpeed(1.8,.8,1.24)==0,"Stop for approaching target");
        require(SonicLeapRules.approachSpeed(1.8,2.2,3)==0,"Stop at hard displacement bound");
        require(SonicLeapRules.approachSpeed(Double.NaN,0,3)==0,"Reject invalid approach plan");
        require(SonicLeapRules.approachSpeed(1.8,-.5,3)==0,"Reject backward knockback");
        int motionProfiles=0;
        for(var skill:SwordActions.Skill.values())for(int strike=0;strike<skill.move.hits;strike++){
            var profile=SaoSwordMotion.profile(skill,strike);
            var step=SaoSwordMotion.plan(profile,1.25);
            require(Math.hypot(step.forward(),step.lateral())<=SaoSwordMotion.MAX_STEP,"Bounded movement profile");
            require(step.forward()<=.20001,"Do not advance through the target");
            if(skill==SONIC_LEAP)require(profile.ticks()==0&&step.forward()==0&&step.lateral()==0,"Sonic Leap has its own driver");
            else{require(profile.ticks()>0&&Math.hypot(step.forward(),step.lateral())>.05,"Distinct meaningful skill footwork");motionProfiles++;}
        }
        require(motionProfiles==33,"Every non-rush strike has a movement profile");
        require(SaoSwordMotion.horizontalProgress(0)==0&&SaoSwordMotion.horizontalProgress(.19)==1,"Horizontal motion coincides with preparation");
        double previous=0;
        for(int i=0;i<=100;i++){
            double progress=SaoSwordMotion.horizontalProgress(i*.19/100);
            require(progress>=previous&&progress<=1,"Smooth monotonic authored motion");
            previous=progress;
        }
        double budget=Math.hypot(.18,.16),advanced=0;
        for(int i=0;i<5;i++){
            double phase=i*.045;
            double speed=SaoSwordMotion.horizontalSpeed(budget,advanced,0,phase);
            require(speed>=0&&speed<=SaoSwordMotion.MAX_SPEED,"Bounded animation-linked speed");
            advanced+=speed;
        }
        require(Math.abs(advanced-budget)<.00001,"Nominal motion reaches planned position before contact");
        require(SaoSwordMotion.horizontalSpeed(budget,0,0,.19)==0,"Stop movement at contact");
        require(SaoSwordMotion.horizontalSpeed(budget,.05,.20,.1)==0,"Do not fight transverse knockback");
        require(SaoSwordMotion.horizontalSpeed(budget,0,0,Double.NaN)==0,"Reject invalid phase");
        require(!SaoSwordMotion.safeGap(1.1,.8)&&SaoSwordMotion.safeGap(1.25,1.07),"Minimum target stand-off");
        for(var skill:new SwordActions.Skill[]{HORIZONTAL,SLANT,VERTICAL}){
            require(SaoSwordMotion.hasNativeClip(skill),"Three independent native assets");
            double windup=SaoSwordMotion.nativeWindup(skill);
            require(Math.abs(windup-SaoSwordPath.get(skill,0).pre())<.00001,"Movement ends at actual windup");
            var step=SaoSwordMotion.plan(SaoSwordMotion.profile(skill,0),1.25);
            double planned=Math.hypot(step.forward(),step.lateral()),progress=0;
            for(int tick=0;tick*.045<windup;tick++){
                double v=SaoSwordMotion.nativeSpeed(skill,planned,progress,0,tick*.045);
                require(v>=0&&v<=SaoSwordMotion.MAX_SPEED,"Native motion speed bounded");
                progress+=v;
            }
            require(Math.abs(progress-planned)<.00001,"Nominal native displacement completes in windup "+skill);
            require(SaoSwordMotion.nativeSpeed(skill,planned,0,0,windup)==0,"No movement in contact phase");
        }
        require(SaoSwordMotion.hasNativeClip(SONIC_LEAP)&&!SaoSwordMotion.usesNativeStep(SONIC_LEAP)
            &&SaoSwordMotion.nativeWindup(SONIC_LEAP)==0,
            "Native Sonic Leap visual clip preserves separate physical rush");
        var nativeAssets=new HashSet<String>();
        for(var skill:SwordActions.Skill.values()){
            if(!SaoSwordMotion.hasNativeClip(skill))continue;
            for(int strike=0;strike<skill.move.hits;strike++){
                require(nativeAssets.add(SaoSwordMotion.nativeAssetPath(skill,strike)),
                    "Independent native asset for every authored strike");
                if(!SaoSwordMotion.usesNativeStep(skill))continue;
                var path=SaoSwordPath.get(skill,strike);
                double windup=SaoSwordMotion.nativeWindup(skill,strike);
                require(Math.abs(windup-path.pre())<.00001,"Native step uses actual strike marker");
                var step=SaoSwordMotion.plan(SaoSwordMotion.profile(skill,strike),1.25);
                double comboBudget=Math.hypot(step.forward(),step.lateral()),comboAdvanced=0;
                for(int tick=0;tick*.045<windup;tick++){
                    double speed=SaoSwordMotion.nativeSpeed(skill,strike,comboBudget,comboAdvanced,0,tick*.045);
                    require(speed>=0&&speed<=SaoSwordMotion.MAX_SPEED,"Native combo speed bounded");
                    comboAdvanced+=speed;
                }
                require(comboAdvanced>=comboBudget-.00001&&comboAdvanced<=comboBudget+.00001,"Nominal step completes before contact");
                require(SaoSwordMotion.nativeSpeed(skill,strike,comboBudget,0,0,windup)==0,"No post-windup driving");
            }
        }
        require(nativeAssets.size()==12,"Six techniques use twelve independent native strike clips");
        require(SaoSwordMotion.profile(SLANT,0).lateral()<0&&SaoSwordMotion.profile(VERTICAL,0).lateral()>0,
            "Basic attacks have distinct lateral movement");
        int frameStrikes=0;
        for(var skill:SwordActions.Skill.values()){
            int next=0;
            for(int strike=0;strike<skill.move.hits;strike++){
                var path=SaoSwordPath.get(skill,strike);
                var phase=SaoAnimationTimeline.strike(path);
                require(Math.abs(phase.anticipationSeconds()-path.pre()*.5f)<.000001f
                    &&Math.abs(phase.windupSeconds()-path.pre())<.000001f
                    &&Math.abs(phase.contactEndSeconds()-path.contact())<.000001f
                    &&Math.abs(phase.recoveryEndSeconds()-path.recovery())<.000001f
                    &&Math.abs(phase.durationSeconds()-path.duration())<.000001f,
                    "Frame conversion preserves each existing collider timing");
                require(SaoAnimationTimeline.masterOffset(skill,strike)==next,
                    "Contiguous master-action timeline without resetting the choreography clock");
                next+=phase.end();frameStrikes++;
            }
        }
        require(frameStrikes==34,"All existing strikes have frame markers");
        boolean invalidMarker=false;
        try{SaoAnimationTimeline.marker(Float.NaN);}catch(IllegalArgumentException expected){invalidMarker=true;}
        require(invalidMarker,"Reject nonfinite frame times");
        invalidMarker=false;
        try{new SaoAnimationTimeline(10,20,20,30,40);}catch(IllegalArgumentException expected){invalidMarker=true;}
        require(invalidMarker,"Reject zero-length hit window");
        invalidMarker=false;
        try{SaoAnimationTimeline.marker(.0123f);}catch(IllegalArgumentException expected){invalidMarker=true;}
        require(invalidMarker,"Do not silently round arbitrary phase times");
        System.out.println("SAO_EPIC_SKILL_PLAN_PASS");
    }
}
