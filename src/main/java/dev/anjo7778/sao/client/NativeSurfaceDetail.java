package dev.anjo7778.sao.client;

import dev.anjo7778.sao.simulation.LimbMesh.Vertex;
import dev.anjo7778.sao.simulation.StudioMaterial;
import org.joml.Vector3f;
import java.util.*;

/** UV-aware tangent-space vertex normals on the native skin rig. This is
 * not per-fragment PBR; never move a surface or alter the underlying UVs. */
final class NativeSurfaceDetail {
    record Context(StudioMaterial.Maps maps,StudioMaterial.Settings settings,boolean slim,boolean preserveFace){}
    private NativeSurfaceDetail(){}
    static List<Vertex> apply(List<Vertex> original,Context context){
        if(context==null||original.size()%4!=0)return original;
        var result=new ArrayList<Vertex>(original.size());
        for(int i=0;i<original.size();i+=4){
            Vertex a=original.get(i),b=original.get(i+1),c=original.get(i+2),d=original.get(i+3);
            var rect=StudioMaterial.faceAt(context.slim,(a.u()+b.u()+c.u()+d.u())*.25f,(a.v()+b.v()+c.v()+d.v())*.25f);
            float u1=b.u()-a.u(),v1=b.v()-a.v(),u2=d.u()-a.u(),v2=d.v()-a.v(),det=u1*v2-u2*v1;
            if(rect==null||context.preserveFace&&rect.face()||Math.abs(det)<1e-10f){
                result.add(a);result.add(b);result.add(c);result.add(d);continue;
            }
            Vector3f e1=new Vector3f(b.x()-a.x(),b.y()-a.y(),b.z()-a.z()),e2=new Vector3f(d.x()-a.x(),d.y()-a.y(),d.z()-a.z());
            Vector3f t=new Vector3f(e1).mul(v2).fma(-v1,e2).div(det),bt=new Vector3f(e2).mul(u1).fma(-u2,e1).div(det);
            if(!t.isFinite()||!bt.isFinite()||t.lengthSquared()<1e-10f||bt.lengthSquared()<1e-10f){
                result.add(a);result.add(b);result.add(c);result.add(d);continue;
            }
            for(Vertex v:List.of(a,b,c,d)){
                var map=context.maps.at(context.settings,rect,v.u(),v.v());
                if(map.flat()){result.add(v);continue;}
                Vector3f n=new Vector3f(v.nx(),v.ny(),v.nz());
                if(n.lengthSquared()<1e-10f){result.add(v);continue;}n.normalize();
                Vector3f tangent=new Vector3f(t).fma(-t.dot(n),n);
                if(tangent.lengthSquared()<1e-10f){result.add(v);continue;}tangent.normalize();
                Vector3f bitangent=new Vector3f(n).cross(tangent);if(bitangent.dot(bt)<0)bitangent.negate();
                Vector3f mapped=new Vector3f(n).mul(map.z()).fma(map.x(),tangent).fma(map.y(),bitangent);
                if(!mapped.isFinite()||mapped.lengthSquared()<1e-10f){result.add(v);continue;}mapped.normalize();
                result.add(new Vertex(v.x(),v.y(),v.z(),v.u(),v.v(),mapped.x,mapped.y,mapped.z));
            }
        }
        return List.copyOf(result);
    }
}
