package dev.anjo7778.sao.simulation;
import java.util.*;
import dev.anjo7778.sao.simulation.SkinReliefMesh.*;
public final class SkinReliefChecks {
    static void require(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        for(int size:new int[]{64,128,192,256,320,448,512,768,960,1024,1088,2048})for(boolean slim:new boolean[]{false,true}){
            var empty=SkinReliefMesh.build(size,slim,2,(x,y)->0);
            require(empty.values().stream().allMatch(List::isEmpty),"transparent overlay is empty");
            var solid=SkinReliefMesh.build(size,slim,2,(x,y)->255);
            for(Part p:Part.values()){
                var patches=solid.get(p);
                require(patches.stream().filter(a->!a.wall()).count()==6,"one merged front per face "+p);
                require(patches.size()<1024,"bounded geometry "+p);
            }
            var cut=SkinReliefMesh.build(size,slim,2,(x,y)->((x/(size/64)+y/(size/64))%2==0?255:0));
            for(Part p:Part.values())require(cut.get(p).stream().anyMatch(Patch::wall),"alpha edges "+p);
            for(Part p:Part.values())for(Patch q:cut.get(p))if(q.wall())
                require(((int)(q.sampleU()*size)/(size/64)+(int)(q.sampleV()*size)/(size/64))%2==0,"edge samples opaque texels");
        }
        // Check exact non-power-of-two UV boundary coverage and full 8K relief input.
        for(int size:new int[]{192,320,448,1088,8128,8192}){
            int scale=size/64;
            var full=SkinReliefMesh.build(size,false,4,(x,y)->x>=40*scale&&x<48*scale&&y>=8*scale&&y<16*scale?255:0);
            var front=full.get(Part.HAT).stream().filter(q->!q.wall()).toList();
            require(front.size()==1,"One exact front for odd and 8K scales "+size);
            var f=front.getFirst();require(f.u0()==40/64f&&f.u1()==48/64f&&f.v0()==8/64f&&f.v1()==16/64f,"No UV shift "+size);
            for(var wall:full.get(Part.HAT))if(wall.wall())require(wall.sampleU()>=40/64f&&wall.sampleU()<48/64f&&wall.sampleV()>=8/64f&&wall.sampleV()<16/64f,"Wall source remains in correct face");
        }
        var fine=SkinReliefMesh.build(1024,false,4,(x,y)->x>=40*16&&x<40*16+4&&y>=8*16&&y<8*16+4?255:0);
        require(!fine.get(Part.HAT).isEmpty(),"Quarter-pixel HD detail");
        var speck=SkinReliefMesh.build(1024,false,4,(x,y)->x==40*16&&y==8*16?255:0);
        require(speck.get(Part.HAT).isEmpty(),"One-pixel alpha fleck must not create detached walls");
        for(Part part:Part.values()){
            float anchor=SkinReliefMesh.reliefOffset(part,true,0,.35f);
            require(anchor<-(part==Part.HAT?.5f:.25f),"Solid wall reaches nominal base "+part);
            require(Math.abs(SkinReliefMesh.reliefOffset(part,true,1,.35f)-.35f)<1e-6f,"Solid front remains raised");
            require(SkinReliefMesh.reliefOffset(part,false,0,.35f)==0,"Legacy relief unchanged");
            require(SkinReliefMesh.reliefOffset(part,true,.5f,.35f)>anchor,"Wall connects across its depth");
        }
        var p=new Patch(.25f,.25f,.75f,.75f,false,0,0);
        var out=SkinReliefMesh.bind(List.of(p),new Uv(0,0),new Uv(1,0),new Uv(0,1));
        require(!out.isEmpty(),"triangle clipping");
        for(var t:out)for(var v:List.of(t.a(),t.b(),t.c()))
            require(v.a()>=-1e-5f&&v.b()>=-1e-5f&&v.c()>=-1e-5f&&Math.abs(v.a()+v.b()+v.c()-1)<1e-5f,"bounded barycentric binding");
        var wall=new Patch(.2f,.1f,.2f,.9f,true,.21f,.2f);
        var walls=SkinReliefMesh.bind(List.of(wall),new Uv(0,0),new Uv(1,0),new Uv(0,1));
        require(walls.size()==2,"cut wall clipped and triangulated");
        // Adjacent atlas faces meet at v=.5, but represent distant surfaces.
        // Reproduce a tiny pants-side patch directly below the sole's UV.
        for(int baseY:new int[]{32,48}){
            int size=1024,px=8*16,py=(baseY+4)*16;
            var mask=SkinReliefMesh.build(size,true,2,(x,y)->x>=px&&x<px+8&&y>=py&&y<py+8?255:0);
            Part part=baseY==32?Part.RIGHT_PANTS:Part.LEFT_PANTS;
            var patches=mask.get(part);
            float u=8/64f,r=12/64f,v=(baseY+4)/64f,t=baseY/64f,b=(baseY+16)/64f;
            var sole1=SkinReliefMesh.bind(patches,new Uv(u,t),new Uv(r,t),new Uv(u,v));
            var sole2=SkinReliefMesh.bind(patches,new Uv(r,t),new Uv(r,v),new Uv(u,v));
            require(sole1.isEmpty()&&sole2.isEmpty(),"side detail must not render under the "+part+" sole");
            var side=SkinReliefMesh.bind(patches,new Uv(u,v),new Uv(r,v),new Uv(u,b));
            require(side.stream().anyMatch(q->q.a().height()==0),"owning side retains extruded edge");
            require(side.stream().anyMatch(q->q.a().height()==1&&q.b().height()==1&&q.c().height()==1),"owning side retains front");
        }
        // The same rule holds for arbitrary vertical edges, and winding changes.
        var seam=new Patch(.5f,.25f,.5f,.75f,true,.51f,.4f);
        require(SkinReliefMesh.bind(List.of(seam),new Uv(.5f,0),new Uv(.5f,1),new Uv(0,.5f)).isEmpty(),"reject opposite atlas face");
        require(!SkinReliefMesh.bind(List.of(seam),new Uv(.5f,1),new Uv(.5f,0),new Uv(1,.5f)).isEmpty(),"retain owning atlas face");
        System.out.println("PASS: HD skin relief alpha masks, UV clipping, classic/slim mesh bounds and atlas seam ownership");
    }
}
