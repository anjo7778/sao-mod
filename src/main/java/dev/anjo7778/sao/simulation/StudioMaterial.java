package dev.anjo7778.sao.simulation;
import java.util.*;

/** Studio map channels: roughness, metalness, microdetail; normal RGB is
 * tangent-space XYZ. The CPU fallback changes vertex normals, not the BRDF. */
public final class StudioMaterial {
    public record Settings(boolean enabled,float strength,float detail,float roughBias,float metal){
        public static final Settings DEFAULT=new Settings(false,.65f,.35f,0,.75f);
        public Settings{bound(strength,0,2);bound(detail,0,1);bound(roughBias,-.35f,.35f);bound(metal,0,1);}
        public Settings toggle(){return new Settings(!enabled,strength,detail,roughBias,metal);}
        private static void bound(float x,float lo,float hi){if(!Float.isFinite(x)||x<lo||x>hi)throw new IllegalArgumentException("Invalid surface parameter");}
    }
    public record Normal(float x,float y,float z){public boolean flat(){return Math.abs(x)<1e-5f&&Math.abs(y)<1e-5f;}}
    public static final Normal FLAT=new Normal(0,0,1);
    public record Rect(float u0,float v0,float u1,float v1,boolean face){
        boolean contains(float u,float v){return u>=u0&&u<u1&&v>=v0&&v<v1;}
    }
    public static final class Atlas{
        private final int size;private final int[] pixels;private final int hairColor;
        public int hairColor(){return hairColor;}
        public Atlas(int size,int[] pixels){
            if(size<64||size>512||size%64!=0||pixels.length!=size*size)throw new IllegalArgumentException("Surface sample budget");
            this.size=size;this.pixels=pixels.clone();this.hairColor=sampleHair();
        }
        private int sampleHair(){
            // Sample only valid crown surfaces, preferring opaque outer head
            // art; base crown fallback works even without an outer layer.
            for(int origin:new int[]{32,0}){
                long r=0,g=0,b=0,k=0;int minX=(origin+8)*size/64,maxX=(origin+16)*size/64;
                for(int y=0;y<8*size/64;y++)for(int x=minX;x<maxX;x++){
                    int c=pixels[y*size+x];if(alpha(c)<150)continue;
                    r+=red(c);g+=green(c);b+=blue(c);k++;
                }
                if(k>=(maxX-minX)*(8L*size/64)/8&&k>0)return (int)(r/k)<<16|(int)(g/k)<<8|(int)(b/k);
            }
            return -1;
        }
        private int coord(float t,float lo,float hi){
            int first=Math.max(0,Math.round(lo*size)),last=Math.min(size-1,Math.round(hi*size)-1);
            return Math.max(first,Math.min(last,(int)(t*size)));
        }
        public int sample(Rect r,float u,float v){return pixels[coord(v,r.v0,r.v1)*size+coord(u,r.u0,r.u1)];}
    }
    public record Maps(Atlas source,Atlas normal,Atlas material){
        public Maps{Objects.requireNonNull(source);}
        public boolean authored(){return normal!=null||material!=null;}
        public Normal at(Settings s,Rect face,float u,float v){
            if(!s.enabled||s.strength==0||face==null)return FLAT;
            if(normal!=null){
                int c=normal.sample(face,u,v);if(alpha(c)<128)return FLAT;
                return unit(s.strength*signed(red(c)),s.strength*signed(green(c)),Math.max(.15f,signed(blue(c))));
            }
            if(s.detail==0)return FLAT;
            int center=source.sample(face,u,v);if(alpha(center)<128)return FLAT;
            float step=1f/source.size;
            int a=source.sample(face,u-step,v),b=source.sample(face,u+step,v),c=source.sample(face,u,v-step),d=source.sample(face,u,v+step);
            float mid=lum(center),dx=(alpha(b)>=128?lum(b):mid)-(alpha(a)>=128?lum(a):mid),dy=(alpha(d)>=128?lum(d):mid)-(alpha(c)>=128?lum(c):mid);
            float micro=material==null?.5f:blue(material.sample(face,u,v))/255f;
            float k=s.strength*s.detail*1.25f*(.25f+micro);
            return unit(-k*dx,-k*dy,1);
        }
    }
    /** LabPBR 1.3 normal/specular maps in NativeImage ABGR order. The
     * original studio's third normal channel is Z, not AO. We deliberately
     * provide neutral AO/height and emission when none was authored. */
    public static final class LabPbr {
        private final int size;private final int[] normals,specular;
        private LabPbr(int size,int[] normals,int[] specular){this.size=size;this.normals=normals;this.specular=specular;}
        public int size(){return size;}
        public int normal(int x,int y){return normals[y*size+x];}
        public int specular(int x,int y){return specular[y*size+x];}
        public long rgbaBytes(){return 8L*size*size;}
    }
    private static float clamp01(float n){return Math.max(0,Math.min(1,n));}
    private static int channel(float n){return Math.max(0,Math.min(255,Math.round(n)));}
    private static int abgr(int r,int g,int b,int a){return a<<24|b<<16|g<<8|r;}
    private static int signedChannel(float n){return channel(128+127*n);}
    /** Generate once per appearance change, not while rendering. Nearest
     * sampling and per-face clamping keep slim UV islands and cutouts safe. */
    public static LabPbr labPbr(Maps maps,Settings settings,boolean slim,boolean protectFace){
        Objects.requireNonNull(maps);Objects.requireNonNull(settings);
        int size=maps.source.size;int[] normal=new int[size*size],specular=new int[size*size];
        Arrays.fill(normal,0xffff8080);Arrays.fill(specular,0xff000a00);
        if(!settings.enabled)return new LabPbr(size,normal,specular);
        for(Rect face:slim?SLIM:WIDE){
            int x0=Math.round(face.u0*size),x1=Math.round(face.u1*size),y0=Math.round(face.v0*size),y1=Math.round(face.v1*size);
            for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
                float u=(x+.5f)/size,v=(y+.5f)/size;
                if(alpha(maps.source.sample(face,u,v))<128||protectFace&&face.face)continue;
                Normal n=maps.at(settings,face,u,v);
                normal[y*size+x]=abgr(signedChannel(n.x),signedChannel(n.y),255,255);
                int material=maps.material==null?0:maps.material.sample(face,u,v);
                float roughness=alpha(material)>=128?red(material)/255f:.84f;
                float metallic=alpha(material)>=128?green(material)/255f*settings.metal:0;
                roughness=clamp01(roughness+settings.roughBias);
                // LabPBR smoothness is perceptual. Use a binary conductor
                // choice (255 = albedo-tinted metal) rather than invalid
                // intermediate reserved metal IDs.
                int smooth=channel(255*(1-(float)Math.sqrt(roughness)));
                int reflectance=metallic>=.5f?255:10;
                specular[y*size+x]=abgr(smooth,reflectance,0,255);
            }
        }
        return new LabPbr(size,normal,specular);
    }
    private static final List<Rect> WIDE=atlas(false),SLIM=atlas(true);
    private StudioMaterial(){}
    private static int red(int c){return c&255;}private static int green(int c){return c>>>8&255;}
    private static int blue(int c){return c>>>16&255;}private static int alpha(int c){return c>>>24;}
    private static float lum(int c){return (.299f*red(c)+.587f*green(c)+.114f*blue(c))/255;}
    private static float signed(int c){return Math.max(-1,(c-128)/127f);}
    private static Normal unit(float x,float y,float z){float len=(float)Math.sqrt(x*x+y*y+z*z);return len<1e-6f?FLAT:new Normal(x/len,y/len,z/len);}
    public static Rect faceAt(boolean slim,float u,float v){for(Rect r:slim?SLIM:WIDE)if(r.contains(u,v))return r;return null;}
    private static void rect(List<Rect> out,int x,int y,int w,int h,boolean face){out.add(new Rect(x/64f,y/64f,(x+w)/64f,(y+h)/64f,face));}
    private static void cube(List<Rect> out,int x,int y,int w,int h,int d,boolean head){
        rect(out,x+d,y,w,d,false);rect(out,x+d+w,y,w,d,false);rect(out,x,y+d,d,h,false);
        rect(out,x+d,y+d,w,h,head);rect(out,x+d+w,y+d,d,h,false);rect(out,x+2*d+w,y+d,w,h,false);
    }
    private static List<Rect> atlas(boolean slim){
        List<Rect> out=new ArrayList<>(72);int w=slim?3:4;
        cube(out,0,0,8,8,8,true);cube(out,32,0,8,8,8,true);
        cube(out,16,16,8,12,4,false);cube(out,16,32,8,12,4,false);
        cube(out,40,16,w,12,4,false);cube(out,40,32,w,12,4,false);
        cube(out,32,48,w,12,4,false);cube(out,48,48,w,12,4,false);
        cube(out,0,16,4,12,4,false);cube(out,0,32,4,12,4,false);
        cube(out,16,48,4,12,4,false);cube(out,0,48,4,12,4,false);
        return List.copyOf(out);
    }
}
