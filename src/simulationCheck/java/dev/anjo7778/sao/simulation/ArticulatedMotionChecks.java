package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.LimbMesh.Vertex;
import java.util.List;

public final class ArticulatedMotionChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static boolean near(double a,double b){return Math.abs(a-b)<.0001;}
    private static Vertex vertex(float x,float y,float z,float u,float v){
        return new Vertex(x,y,z,u,v,0,0,-1);
    }
    public static void main(String[] args){
        var original=List.of(vertex(-2,-2,-2,0,0),vertex(2,-2,-2,1,0),vertex(2,10,-2,1,1),vertex(-2,10,-2,0,1));
        var rings=LimbMesh.split(original,3,4,5,7.25f,8,8.75f);
        check(rings.size()==28,"Seven connected bands on one original side");
        for(var p:rings){
            check(near(p.u(),(p.x()+2)/4)&&near(p.v(),(p.y()+2)/12),"Retain exact original texture coordinates");
            var straight=LimbMesh.bend(p,4,0,8,0);
            check(near(straight.x(),p.x())&&near(straight.y(),p.y())&&near(straight.z(),p.z()),"Zero flexion preserves original geometry");
            var bent=LimbMesh.bend(p,4,-.8f,8,.15f);
            check(near(bent.u(),p.u())&&near(bent.v(),p.v()),"Flexion never modifies UV");
            check(near(Math.sqrt(bent.nx()*bent.nx()+bent.ny()*bent.ny()+bent.nz()*bent.nz()),1),"Unit transformed normal");
        }
        // Adjacent bands share deformed endpoints exactly, avoiding disconnected limb pieces.
        for(int band=1;band<7;band++){
            var a=rings.subList((band-1)*4,band*4);var b=rings.subList(band*4,(band+1)*4);
            long shared=a.stream().filter(p->b.stream().anyMatch(q->near(p.x(),q.x())&&near(p.y(),q.y())&&near(p.z(),q.z())
                &&near(LimbMesh.bend(p,4,-1,8,.1f).y(),LimbMesh.bend(q,4,-1,8,.1f).y())
                &&near(LimbMesh.bend(p,4,-1,8,.1f).z(),LimbMesh.bend(q,4,-1,8,.1f).z()))).count();
            check(shared==2,"Adjacent rings remain connected");
        }
        var distal=LimbMesh.bend(vertex(0,10,0,0,1),4,-.8f,8,.15f);
        double wy=8+2*Math.cos(.15),wz=2*Math.sin(.15);
        check(near(distal.y(),4+(wy-4)*Math.cos(-.8)-wz*Math.sin(-.8))
            &&near(distal.z(),(wy-4)*Math.sin(-.8)+wz*Math.cos(-.8)),"Distal mesh agrees with rigid held-item transform");
        for(var mode:HumanoidMotion.Mode.values()){
            var input=new HumanoidMotion.Input(.25,.1,0,true,false,false,false,false,false,false,false,false,true,false);
            for(int i=0;i<32;i++){
                var pose=HumanoidMotion.sample(mode,input,i*Math.PI/16,50);
                var frame=LimbBends.gait(mode,pose,true,false);
                for(var kind:SwordPose.Kind.values())LimbBends.combat(frame,SwordPose.sample(kind,kind.impact),false,true);
            }
        }
        var moving=new LimbBends.Frame(-.8f,-.8f,.8f,.8f,0,0);
        var graph=new LimbBends.Controller();graph.update(10,LimbBends.STRAIGHT,1);
        check(graph.update(11,moving,0).equals(LimbBends.STRAIGHT),"Transition starts from prior joint pose");
        var end=graph.update(11,moving,1);
        check(end.rightKnee()>0&&end.rightKnee()<moving.rightKnee(),"Smooth flexion transition");
        for(int i=0;i<100;i++)check(graph.update(11,moving,1).equals(end),"Multiple render passes cannot advance bend graph");
        for(var skill:SwordActions.Skill.values()){
            for(int strike=0;strike<skill.move.hits;strike++){
                var points=SwordTrailPlan.points(skill.move,strike,2.8);
                check(points.size()==SwordTrailPlan.SAMPLES,"Bounded skill particle count");
                for(var p:points)check(Math.abs(p.forward())<=2.25&&Math.abs(p.right())<=2.25&&Math.abs(p.up())<=1,"Bounded world-relative arc");
            }
            check(SwordTrailPlan.points(skill.move,skill.move.hits,2).isEmpty(),"Reject nonexistent strike");
        }
        check(SwordTrailPlan.points(SwordActions.Move.BASIC,0,2).isEmpty(),"Ordinary attack is not a sword skill");
        var h=SwordTrailPlan.points(SwordActions.Move.HORIZONTAL_SQUARE,0,2);
        var reverse=SwordTrailPlan.points(SwordActions.Move.HORIZONTAL_SQUARE,1,2);
        check(near(h.getFirst().right(),-reverse.getFirst().right()),"Alternate square swing directions");
        System.out.println("PASS: continuous articulated rings, retained UVs, exact hand transform, bounded joint blending and skill slash arcs");
    }
}
