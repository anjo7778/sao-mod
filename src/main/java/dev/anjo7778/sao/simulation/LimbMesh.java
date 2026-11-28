package dev.anjo7778.sao.simulation;

import java.util.ArrayList;
import java.util.List;

/** Split the original baked cuboid's quads into rings, preserving original UVs
 * and winding. The same piecewise flexion acts on every adjacent face vertex. */
public final class LimbMesh {
    public record Vertex(float x,float y,float z,float u,float v,float nx,float ny,float nz){
        Vertex between(Vertex b,float t){
            return new Vertex(mix(x,b.x,t),mix(y,b.y,t),mix(z,b.z,t),mix(u,b.u,t),mix(v,b.v,t),nx,ny,nz);
        }
    }
    private LimbMesh(){}
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    public static List<Vertex> split(List<Vertex> original,float... cuts){
        if(original.isEmpty()||original.size()%4!=0)throw new IllegalArgumentException("Expected quads");
        List<Vertex> output=new ArrayList<>();
        for(int i=0;i<original.size();i+=4){
            var face=original.subList(i,i+4);
            float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY;
            for(var p:face){min=Math.min(min,p.y);max=Math.max(max,p.y);}
            if(max-min<.00001f){output.addAll(face);continue;}
            List<Float> levels=new ArrayList<>();levels.add(min);
            for(float cut:cuts)if(cut>min+.00001f&&cut<max-.00001f)levels.add(cut);
            levels.add(max);levels.sort(Float::compare);
            for(int k=1;k<levels.size();k++){
                if(levels.get(k)-levels.get(k-1)<.00001f)continue;
                var band=clip(clip(face,levels.get(k-1),true),levels.get(k),false);
                if(band.size()!=4)throw new IllegalArgumentException("Nonrectangular limb face");
                output.addAll(band);
            }
        }
        return List.copyOf(output);
    }
    private static List<Vertex> clip(List<Vertex> face,float boundary,boolean above){
        List<Vertex> out=new ArrayList<>();
        if(face.isEmpty())return out;
        Vertex a=face.getLast();
        boolean aIn=above?a.y>=boundary:a.y<=boundary;
        for(Vertex b:face){
            boolean bIn=above?b.y>=boundary:b.y<=boundary;
            if(aIn!=bIn){
                float t=(boundary-a.y)/(b.y-a.y);
                Vertex p=a.between(b,t);
                out.add(new Vertex(p.x,boundary,p.z,p.u,p.v,p.nx,p.ny,p.nz));
            }
            if(bIn)out.add(b);
            a=b;aIn=bIn;
        }
        // Exact-plane endpoints may appear twice after clipping.
        List<Vertex> unique=new ArrayList<>();
        for(var v:out)if(unique.isEmpty()||!samePoint(unique.getLast(),v))unique.add(v);
        if(unique.size()>1&&samePoint(unique.getFirst(),unique.getLast()))unique.removeLast();
        return unique;
    }
    private static boolean samePoint(Vertex a,Vertex b){
        return Math.abs(a.x-b.x)<.00001f&&Math.abs(a.y-b.y)<.00001f&&Math.abs(a.z-b.z)<.00001f;
    }
    private static float smooth(float x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    /** Bend in the part's local X axis. Distal vertices have the exact rigid hand
     * transform; transition rings avoid detached cuboids at the elbow/knee. */
    public static Vertex bend(Vertex p,float joint,float bend,float wrist,float wristBend){
        float w=wristBend*smooth((p.y-wrist+.75f)/1.5f);
        float a=bend*smooth((p.y-joint+1)/2);
        float cw=(float)Math.cos(w),sw=(float)Math.sin(w),ca=(float)Math.cos(a),sa=(float)Math.sin(a);
        float y=wrist+(p.y-wrist)*cw-p.z*sw,z=(p.y-wrist)*sw+p.z*cw;
        float yy=joint+(y-joint)*ca-z*sa,zz=(y-joint)*sa+z*ca;
        float c=(float)Math.cos(w+a),s=(float)Math.sin(w+a);
        return new Vertex(p.x,yy,zz,p.u,p.v,p.nx,p.ny*c-p.nz*s,p.ny*s+p.nz*c);
    }
}
