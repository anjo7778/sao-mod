package dev.anjo7778.sao.simulation;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import java.util.*;
public final class SkillWheelVisualChecks{
    public static void main(String[] args){
        var plans=new HashSet<List<SkillIconPlan.Segment>>();var names=new HashSet<String>();
        for(var s:Skill.values()){
            var icon=SkillIconPlan.of(s);
            if(!plans.add(icon.lines())||!names.add(icon.shortName()))throw new AssertionError("Each technique needs a distinct icon/name");
        }
        var state=SkillWheelStatus.of(s->s==Skill.HORIZONTAL?20:0,s->s!=Skill.ECLIPSE,s->s==Skill.SLANT,s->s==Skill.VERTICAL,Skill.HORIZONTAL);
        if(!state.ready(Skill.SLANT)||!state.connects(Skill.VERTICAL)||!state.queued(Skill.HORIZONTAL)
            ||state.learned(Skill.ECLIPSE)||state.ready(Skill.HORIZONTAL)||state.cooldown(Skill.HORIZONTAL)!=20)
            throw new AssertionError("Per-technique status mismatch");
        try{new SkillWheelStatus(state.cooldowns(),0,1,0,-1);throw new AssertionError("Invalid mask accepted");}
        catch(IllegalArgumentException expected){}
        for(int[] viewport:new int[][]{{320,180},{426,240},{640,360},{854,480},{1280,720},{180,120},{210,120},{2560,1440}}){
            var l=SkillWheelLayout.of(viewport[0],viewport[1]);
            if(l.cx()-l.radius()<0||l.cx()+l.radius()>viewport[0]||l.cy()-l.radius()<0
                ||l.cy()+l.radius()+5>l.panelY()||l.panelY()+(l.hints()?28:18)>viewport[1]
                ||l.panelWidth()>viewport[0])throw new AssertionError("Clipped radial overlay "+l);
            for(int i=0;i<8;i++){
                int x=SkillWheelLayout.offsetX(i,l.radius()),y=SkillWheelLayout.offsetY(i,l.radius());
                if(SkillWheelGesture.sector(x,y,1)!=i||SkillWheelLayout.hitNode(x,y,l.radius())!=i)
                    throw new AssertionError("Artwork, editor and gesture direction disagree");
                int nr=SkillWheelLayout.nodeRadius(l.radius());
                if(Math.hypot(x,y)+nr*1.1>l.radius()||Math.hypot(x,y)-nr*1.1<SkillWheelLayout.coreRadius(l.radius()))
                    throw new AssertionError("Overlapping node or core");
                int j=(i+1)%8;
                if(Math.hypot(x-SkillWheelLayout.offsetX(j,l.radius()),y-SkillWheelLayout.offsetY(j,l.radius()))<nr*2.2)
                    throw new AssertionError("Overlapping adjacent nodes");
                if(SkillWheelLayout.hitNode(0,0,l.radius())!=-1)throw new AssertionError("Core should not assign a slot");
            }
        }
        System.out.println("SAO_SKILL_WHEEL_VISUALS_PASS 12 distinct trajectories, status and eight responsive layouts");
    }
}
