package dev.anjo7778.sao.simulation;
import java.util.*;
import dev.anjo7778.sao.simulation.SkinReliefMesh.*;
public final class SkinReliefChecks {
    static void require(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        for(int size:new int[]{64,128,256,512,1024})for(boolean slim:new boolean[]{false,true}){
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
        var p=new Patch(.25f,.25f,.75f,.75f,false,0,0);
        var out=SkinReliefMesh.bind(List.of(p),new Uv(0,0),new Uv(1,0),new Uv(0,1));
        require(!out.isEmpty(),"triangle clipping");
        for(var t:out)for(var v:List.of(t.a(),t.b(),t.c()))
            require(v.a()>=-1e-5f&&v.b()>=-1e-5f&&v.c()>=-1e-5f&&Math.abs(v.a()+v.b()+v.c()-1)<1e-5f,"bounded barycentric binding");
        var wall=new Patch(.2f,.1f,.2f,.9f,true,.2f,.2f);
        var walls=SkinReliefMesh.bind(List.of(wall),new Uv(0,0),new Uv(1,0),new Uv(0,1));
        require(walls.size()==2,"cut wall clipped and triangulated");
        System.out.println("PASS: HD skin relief alpha masks, opaque wall samples, UV clipping and classic/slim mesh bounds");
    }
}
