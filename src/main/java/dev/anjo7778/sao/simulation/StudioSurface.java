package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.StudioShape.Kind;
import dev.anjo7778.sao.simulation.StudioStyle.Shape;
import java.util.ArrayList;
import java.util.List;

/** Common bind-space coordinate conversion and crack-free barycentric grids.
 * Epic Fight coordinates are in blocks, Y up, forward negative Z. The
 * original native model contour function operates in model pixels, Y down. */
public final class StudioSurface {
    private StudioSurface(){}
    public record Bary(float a,float b,float c){}
    public record Triangle(Bary a,Bary b,Bary c){}
    public record Frame(float centerX,float top,float centerZ,float yOrigin,Kind kind){
        public Frame {
            if(!Float.isFinite(centerX)||!Float.isFinite(top)||!Float.isFinite(centerZ)||!Float.isFinite(yOrigin)||kind==null)
                throw new IllegalArgumentException("Invalid bind frame");
        }
        public StudioShape.Point delta(Shape style,float x,float y,float z){
            float px=(x-centerX)*16,py=(top-y)*16+yOrigin,pz=(z-centerZ)*16;
            var p=StudioShape.point(style,kind,px,py,pz);
            // Preserve exact canonical zero at unchanged pivots, including Y.
            return new StudioShape.Point(canonical((p.x()-px)/16),canonical(-(p.y()-py)/16),canonical((p.z()-pz)/16));
        }
        public LimbMesh.Vertex normal(Shape style,float x,float y,float z,float nx,float ny,float nz){
            var v=new LimbMesh.Vertex((x-centerX)*16,(top-y)*16+yOrigin,(z-centerZ)*16,0,0,nx,-ny,nz);
            var result=StudioShape.deform(v,style,kind);
            return new LimbMesh.Vertex(x,y,z,0,0,result.nx(),-result.ny(),result.nz());
        }
    }
    private static float canonical(float value){return value==0f?0f:value;}
    private static Bary at(int i,int j,int n){return new Bary((n-i-j)/(float)n,i/(float)n,j/(float)n);}
    /** Every original edge uses identical uniform subdivisions in either
     * winding; the original animated triangle is the interpolation domain. */
    public static List<Triangle> grid(int n){
        if(n<1||n>8)throw new IllegalArgumentException("Invalid mesh subdivision");
        var out=new ArrayList<Triangle>(n*n);
        for(int i=0;i<n;i++)for(int j=0;j<n-i;j++){
            out.add(new Triangle(at(i,j,n),at(i+1,j,n),at(i,j+1,n)));
            if(i+j+1<n)out.add(new Triangle(at(i+1,j,n),at(i+1,j+1,n),at(i,j+1,n)));
        }
        return List.copyOf(out);
    }
}
