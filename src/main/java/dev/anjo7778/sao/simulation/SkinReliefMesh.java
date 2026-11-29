package dev.anjo7778.sao.simulation;

import java.util.*;

/** Bounded alpha mask -> UV relief -> clipped source-triangle geometry.
 * Full resolution texture coordinates are retained; the mask alone is sampled.
 * All clipping/binding happens once per asset/model, not per animation frame. */
public final class SkinReliefMesh {
    public enum Part {HAT,JACKET,RIGHT_SLEEVE,LEFT_SLEEVE,RIGHT_PANTS,LEFT_PANTS}
    @FunctionalInterface public interface Alpha {int at(int x,int y);}
    public record Uv(float u,float v){}
    public record Patch(float u0,float v0,float u1,float v1,boolean wall,float sampleU,float sampleV){}
    public record Vertex(float a,float b,float c,float height,float u,float v){}
    public record Triangle(Vertex a,Vertex b,Vertex c){}
    private record Rect(int x,int y,int w,int h){}
    private SkinReliefMesh(){}
    public static final int MAX_TRIANGLES=36000;
    /** Model-pixel displacement relative to the existing expanded outer-layer
     * surface. Closing its exposed skirt inward is deliberately independent
     * from the front relief depth; ordinary presets retain their old offsets.
     * Nominal vanilla hat and garment inflation are .5 and .25 pixels.
     * The small overlap prevents a coplanar seam on the original base. */
    public static float reliefOffset(Part part, boolean connected, float height, float depthPixels){
        if(!connected)return height*depthPixels;
        float anchor=part==Part.HAT?.52f:.27f;
        return height*depthPixels-(1-height)*anchor;
    }
    public static float reliefOffset(Part part,AvatarAppearance.Relief style,float height){
        if(style==AvatarAppearance.Relief.ARTWORK&&part==Part.HAT)return height*reliefDepth(part,style)-(1-height)*.22f;
        return reliefOffset(part,style.connected(),height,reliefDepth(part,style));
    }
    public static float reliefDepth(Part part,AvatarAppearance.Relief style){
        if(style!=AvatarAppearance.Relief.ARTWORK)return style.pixels;
        return switch(part){case HAT->.08f;case JACKET->.16f;default->.12f;};
    }
    public static List<Patch> torsoGrid(boolean jacket){
        List<Patch> out=new ArrayList<>();int top=jacket?36:20;
        for(int y=0;y<24;y++)for(int x=0;x<16;x++)
            out.add(new Patch((20+x*.5f)/64,(top+y*.5f)/64,(20+(x+1)*.5f)/64,(top+(y+1)*.5f)/64,false,0,0));
        return List.copyOf(out);
    }
    private static List<Rect> faces(Part part,boolean slim){
        int x,y,w,h,d;
        switch(part){
            case HAT->{x=32;y=0;w=8;h=8;d=8;}
            case JACKET->{x=16;y=32;w=8;h=12;d=4;}
            case RIGHT_SLEEVE->{x=40;y=32;w=slim?3:4;h=12;d=4;}
            case LEFT_SLEEVE->{x=48;y=48;w=slim?3:4;h=12;d=4;}
            case RIGHT_PANTS->{x=0;y=32;w=4;h=12;d=4;}
            case LEFT_PANTS->{x=0;y=48;w=4;h=12;d=4;}
            default->throw new IllegalArgumentException("Unknown overlay");
        }
        return List.of(new Rect(x+d,y,w,d),new Rect(x+d+w,y,w,d),
            new Rect(x,y+d,d,h),new Rect(x+d,y+d,w,h),
            new Rect(x+d+w,y+d,d,h),new Rect(x+2*d+w,y+d,w,h));
    }
    public static EnumMap<Part,List<Patch>> build(int size,boolean slim,int density,Alpha alpha){
        if(!SkinPngRules.validSize(size,SkinPngRules.MAX_SIZE)||(density!=1&&density!=2&&density!=4))throw new IllegalArgumentException("Invalid relief resolution");
        int scale=size/64;density=Math.min(density,scale);
        var result=new EnumMap<Part,List<Patch>>(Part.class);
        for(Part part:Part.values()){
            List<Patch> out=new ArrayList<>();
            for(Rect face:faces(part,slim)){
                int w=face.w*density,h=face.h*density;
                // Partition each vanilla UV pixel exactly, including odd scales.
                // Integer pixel boundaries avoid seams or sampling adjacent atlas faces.
                boolean[][] cells=new boolean[h][w],done=new boolean[h][w];
                float[][] sampleU=new float[h][w],sampleV=new float[h][w];
                for(int j=0;j<h;j++)for(int i=0;i<w;i++){
                    int px=face.x*scale+i*scale/density,py=face.y*scale+j*scale/density;
                    int sx=face.x*scale+(i+1)*scale/density-px,sy=face.y*scale+(j+1)*scale/density-py;
                    int coverage=0,best=Integer.MAX_VALUE;float centerX=(sx-1)*.5f,centerY=(sy-1)*.5f;
                    for(int v=0;v<sy;v++)for(int u=0;u<sx;u++)if(alpha.at(px+u,py+v)>=128){
                        coverage++;int distance=(int)(4*((u-centerX)*(u-centerX)+(v-centerY)*(v-centerY)));
                        if(distance<best){best=distance;sampleU[j][i]=(px+u+.5f)/size;sampleV[j][i]=(py+v+.5f)/size;}
                    }
                    // Tiny alpha flecks remain in the original full-resolution texture,
                    // but never create a disproportionately thick disconnected relief wall.
                    cells[j][i]=coverage>=Math.max(1,(sx*sy+3)/4);
                }
                float[] u=new float[w+1],v=new float[h+1];
                for(int i=0;i<=w;i++)u[i]=(face.x*scale+i*scale/density)/(float)size;
                for(int j=0;j<=h;j++)v[j]=(face.y*scale+j*scale/density)/(float)size;
                // Greedy rectangular fronts preserve all original image UVs.
                for(int j=0;j<h;j++)for(int i=0;i<w;i++)if(cells[j][i]&&!done[j][i]){
                    int end=i+1;while(end<w&&cells[j][end]&&!done[j][end])end++;
                    int bottom=j+1;
                    outer:while(bottom<h){
                        for(int k=i;k<end;k++)if(!cells[bottom][k]||done[bottom][k])break outer;
                        bottom++;
                    }
                    for(int yy=j;yy<bottom;yy++)Arrays.fill(done[yy],i,end,true);
                    out.add(new Patch(u[i],v[j],u[end],v[bottom],false,0,0));
                }
                // Only the silhouette and transparent cutout edges acquire side walls.
                for(int j=0;j<h;j++)for(int i=0;i<w;i++)if(cells[j][i]){
                    float a=u[i],b=v[j],c=u[i+1],d=v[j+1],cu=sampleU[j][i],cv=sampleV[j][i];
                    if(i==0||!cells[j][i-1])out.add(new Patch(a,b,a,d,true,cu,cv));
                    if(i==w-1||!cells[j][i+1])out.add(new Patch(c,d,c,b,true,cu,cv));
                    if(j==0||!cells[j-1][i])out.add(new Patch(c,b,a,b,true,cu,cv));
                    if(j==h-1||!cells[j+1][i])out.add(new Patch(a,d,c,d,true,cu,cv));
                }
            }
            result.put(part,List.copyOf(out));
        }
        return result;
    }
    private static float[] weights(Uv p,Uv a,Uv b,Uv c,float det){
        float x=((b.v-c.v)*(p.u-c.u)+(c.u-b.u)*(p.v-c.v))/det;
        float y=((c.v-a.v)*(p.u-c.u)+(a.u-c.u)*(p.v-c.v))/det;
        return new float[]{x,y,1-x-y};
    }
    // Atlas faces can touch in UV space while having completely unrelated
    // positions/normals in 3D. A wall belongs only to the opaque side of its
    // edge. Do not bind it to triangles that merely share the boundary from
    // the transparent/opposite side (e.g. pants details leaking onto soles).
    private static boolean ownsWall(Patch p,Uv a,Uv b,Uv c){
        float du=p.u1-p.u0,dv=p.v1-p.v0;
        float length=(float)Math.hypot(du,dv);
        if(length<1e-9f)return false;
        float nu=-dv/length,nv=du/length;
        float opaque=nu*(p.sampleU-p.u0)+nv*(p.sampleV-p.v0);
        if(Math.abs(opaque)<1e-8f)return false;
        float sign=Math.signum(opaque);
        float sa=sign*(nu*(a.u-p.u0)+nv*(a.v-p.v0));
        float sb=sign*(nu*(b.u-p.u0)+nv*(b.v-p.v0));
        float sc=sign*(nu*(c.u-p.u0)+nv*(c.v-p.v0));
        return Math.max(sa,Math.max(sb,sc))>1e-6f;
    }
    private static Uv mix(Uv a,Uv b,float t){return new Uv(a.u+(b.u-a.u)*t,a.v+(b.v-a.v)*t);}
    private static Vertex vertex(Uv p,Uv a,Uv b,Uv c,float det,float height,float u,float v){
        var w=weights(p,a,b,c,det);
        return new Vertex(w[0],w[1],w[2],height,u,v);
    }
    private static Vertex faceVertex(Uv p,Uv a,Uv b,Uv c,float det){return vertex(p,a,b,c,det,1,p.u,p.v);}
    public static List<Triangle> bind(List<Patch> patches,Uv a,Uv b,Uv c){
        float det=(b.v-c.v)*(a.u-c.u)+(c.u-b.u)*(a.v-c.v);
        if(Math.abs(det)<1e-10f||patches.isEmpty())return List.of();
        float minU=Math.min(a.u,Math.min(b.u,c.u)),maxU=Math.max(a.u,Math.max(b.u,c.u));
        float minV=Math.min(a.v,Math.min(b.v,c.v)),maxV=Math.max(a.v,Math.max(b.v,c.v));
        List<Triangle> out=new ArrayList<>();
        for(Patch p:patches){
            if(Math.max(p.u0,p.u1)<minU-1e-7f||Math.min(p.u0,p.u1)>maxU+1e-7f||
                Math.max(p.v0,p.v1)<minV-1e-7f||Math.min(p.v0,p.v1)>maxV+1e-7f)continue;
            if(p.wall){
                if(!ownsWall(p,a,b,c))continue;
                Uv s=new Uv(p.u0,p.v0),e=new Uv(p.u1,p.v1);
                float[] ws=weights(s,a,b,c,det),we=weights(e,a,b,c,det);
                float start=0,end=1;
                for(int k=0;k<3;k++){
                    float delta=we[k]-ws[k];
                    if(Math.abs(delta)<1e-7f){if(ws[k]<-1e-6f){start=1;end=0;break;}}
                    else if(delta>0)start=Math.max(start,-ws[k]/delta);
                    else end=Math.min(end,-ws[k]/delta);
                }
                if(end-start<=1e-5f)continue;
                Uv x=mix(s,e,start),y=mix(s,e,end);
                var v0=vertex(x,a,b,c,det,0,p.sampleU,p.sampleV);var v1=vertex(y,a,b,c,det,0,p.sampleU,p.sampleV);
                var v2=vertex(y,a,b,c,det,1,p.sampleU,p.sampleV);var v3=vertex(x,a,b,c,det,1,p.sampleU,p.sampleV);
                out.add(new Triangle(v0,v1,v2));out.add(new Triangle(v0,v2,v3));
            }else{
                // Edge-only contact cannot create a front. Reject it before
                // tolerant clipping so rounding does not produce UV slivers.
                if(Math.min(p.u1,maxU)-Math.max(p.u0,minU)<=1e-7f||
                    Math.min(p.v1,maxV)-Math.max(p.v0,minV)<=1e-7f)continue;
                List<Uv> poly=new ArrayList<>(List.of(new Uv(p.u0,p.v0),new Uv(p.u1,p.v0),new Uv(p.u1,p.v1),new Uv(p.u0,p.v1)));
                for(int k=0;k<3&&!poly.isEmpty();k++){
                    List<Uv> next=new ArrayList<>();
                    Uv prev=poly.getLast();float wp=weights(prev,a,b,c,det)[k];
                    for(Uv cur:poly){
                        float wc=weights(cur,a,b,c,det)[k];
                        if((wp>=-1e-6f)!=(wc>=-1e-6f))next.add(mix(prev,cur,Math.max(0,Math.min(1,wp/(wp-wc)))));
                        if(wc>=-1e-6f)next.add(cur);
                        prev=cur;wp=wc;
                    }
                    poly=next;
                }
                if(poly.size()<3)continue;
                Uv x=poly.getFirst();
                for(int k=1;k+1<poly.size();k++){
                    Uv y=poly.get(k),z=poly.get(k+1);
                    float area=(y.u-x.u)*(z.v-x.v)-(z.u-x.u)*(y.v-x.v);
                    if(Math.abs(area)>1e-10f)out.add(new Triangle(faceVertex(x,a,b,c,det),faceVertex(y,a,b,c,det),faceVertex(z,a,b,c,det)));
                }
            }
            if(out.size()>MAX_TRIANGLES)throw new IllegalArgumentException("Relief binding exceeds budget");
        }
        return List.copyOf(out);
    }
}