package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.LimbMesh.Vertex;
import dev.anjo7778.sao.simulation.StudioStyle.Shape;
import java.util.ArrayList;
import java.util.List;

/** Local model-pixel coordinates (Y downward, front -Z).
 * One continuous function shapes base and overlay, keeping UVs and pivots. */
public final class StudioShape {
    public enum Kind {TORSO,ARM,LEG,CROWN,CROWN_HAT}
    public record Point(float x,float y,float z){}
    private StudioShape(){}
    private static float sm(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    private static float bump(float t){float q=Math.max(0,1-t*t);return q*q;}
    private static float chest(Shape s,float x,float y){
        float lobes=bump((x-1.58f)/(2.25f*s.width()))+bump((x+1.58f)/(2.25f*s.width()));
        float edge=1-sm((Math.abs(x)-3.2f)/.8f);
        return s.chest()*bump((12-y-s.height())/3)*edge*Math.min(1.12f,lobes);
    }
    public static Point point(Shape s,Kind kind,float x,float y,float z){
        if(!s.enabled())return new Point(x,y,z);
        if(kind==Kind.CROWN_HAT){
            // Vanilla hat inflation is .5 model pixels; pull the original
            // outer mesh toward the crown to a .20 pixel gap, about its
            // bind-space center. Use the same crown mapping for both layers.
            float s0=4.20f/4.50f;
            return point(s,Kind.CROWN,x*s0,(y+4)*s0-4,z*s0);
        }
        if(kind==Kind.CROWN){
            // Head bind space: y=-8 at the crown, y=0 at chin. Retain
            // the flat painted front face and reduce square top/back edges.
            // Both base and outer hair use this identical continuous mapping.
            float top=1-sm((y+8)/3.0f);
            float side=sm((Math.abs(x)-2.65f)/1.75f);
            float rear=sm((z+.8f)/3.9f);
            float front=1-sm((z+4)/1.65f);
            float protect=1-front*(1-sm((Math.abs(x)-3.2f)/.8f));
            float round=top*protect*Math.max(side,rear);
            return new Point(x*(1-.052f*round),y+.34f*round,z*(1-.045f*round));
        }
        if(kind==Kind.TORSO){
            // Shape the shoulders and hips away from the pivots; preserve the
            // top/bottom seams and use the same deformation for all six faces.
            float width=1+(s.shoulders()-1)*.55f*bump((y-2.5f)/2.5f)
                +(s.hips()-1)*.65f*bump((y-9.7f)/2.3f)-s.waist()*bump((y-7.65f)/2.5f);
            float forward=sm((-z+.3f)/2.25f);
            return new Point(x*width,y,z-chest(s,x,y)*forward);
        }
        float mid=kind==Kind.ARM?4:6;
        float taper=s.taper()*bump((y-mid)/5.5f);
        return new Point(x*(1-.32f*taper),y,z*(1-.15f*taper));
    }
    /** Surface normals use the cofactor (inverse-transpose up to scale) of
     * the same continuous position function, not texture-painted highlights. */
    public static Vertex deform(Vertex v,Shape s,Kind kind){
        if(!s.enabled())return v;
        Point p=point(s,kind,v.x(),v.y(),v.z());float e=.005f;
        Point x=sub(point(s,kind,v.x()+e,v.y(),v.z()),point(s,kind,v.x()-e,v.y(),v.z()));
        Point y=sub(point(s,kind,v.x(),v.y()+e,v.z()),point(s,kind,v.x(),v.y()-e,v.z()));
        Point z=sub(point(s,kind,v.x(),v.y(),v.z()+e),point(s,kind,v.x(),v.y(),v.z()-e));
        Point a=cross(y,z),b=cross(z,x),c=cross(x,y);
        float nx=a.x*v.nx()+b.x*v.ny()+c.x*v.nz(),ny=a.y*v.nx()+b.y*v.ny()+c.y*v.nz(),nz=a.z*v.nx()+b.z*v.ny()+c.z*v.nz();
        float len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
        if(len<1e-10f)return new Vertex(p.x,p.y,p.z,v.u(),v.v(),v.nx(),v.ny(),v.nz());
        return new Vertex(p.x,p.y,p.z,v.u(),v.v(),nx/len,ny/len,nz/len);
    }
    private static Point sub(Point a,Point b){return new Point(a.x-b.x,a.y-b.y,a.z-b.z);}
    private static Point cross(Point a,Point b){return new Point(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x);}
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static Vertex mix(Vertex a,Vertex b,float t){
        return new Vertex(mix(a.x(),b.x(),t),mix(a.y(),b.y(),t),mix(a.z(),b.z(),t),mix(a.u(),b.u(),t),mix(a.v(),b.v(),t),a.nx(),a.ny(),a.nz());
    }
    private static float dist(Vertex a,Vertex b){return (float)Math.sqrt(Math.pow(a.x()-b.x(),2)+Math.pow(a.y()-b.y(),2)+Math.pow(a.z()-b.z(),2));}
    private static Vertex at(Vertex a,Vertex b,Vertex c,Vertex d,float u,float v){return mix(mix(a,b,u),mix(d,c,u),v);}
    /** Dense original cuboid UV grid. Both faces sharing an edge have
     * identical edge positions; no bevel cutouts or disconnected floating faces. */
    public static List<Vertex> tessellate(List<Vertex> input,float step){
        if(input.isEmpty()||input.size()%4!=0||!Float.isFinite(step)||step<.25f)throw new IllegalArgumentException("Invalid contour source");
        List<Vertex> out=new ArrayList<>();
        for(int k=0;k<input.size();k+=4){
            Vertex a=input.get(k),b=input.get(k+1),c=input.get(k+2),d=input.get(k+3);
            int w=Math.max(1,(int)Math.ceil(dist(a,b)/step)),h=Math.max(1,(int)Math.ceil(dist(a,d)/step));
            if(w>64||h>64||out.size()+w*h*4>50000)throw new IllegalArgumentException("Contour mesh budget");
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                float x0=x/(float)w,x1=(x+1f)/w,y0=y/(float)h,y1=(y+1f)/h;
                out.add(at(a,b,c,d,x0,y0));out.add(at(a,b,c,d,x1,y0));out.add(at(a,b,c,d,x1,y1));out.add(at(a,b,c,d,x0,y1));
            }
        }
        return List.copyOf(out);
    }
    /** Epic Fight's weighted mesh is not the vanilla cuboid. This bounded,
     * outward-only candidate follows its real front triangles via their UVs.
     * Inward waist/hip changes require native mesh replacement, not overlays. */
    public static float epicChest(Shape shape,boolean jacket,float u,float v){
        if(!shape.enabled())return 0;
        float x=u*64-24,y=v*64-(jacket?36:20);
        if(Math.abs(x)>4.0001f||y<-.0001f||y>12.0001f)return 0;
        return chest(shape,x,y);
    }
}
