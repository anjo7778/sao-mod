package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.StudioStyle.*;
import java.util.*;

/** Texture-aware eye calibration and eyelid painting. Inputs use NativeImage's
 * ABGR representation; no original pixel is mutated by this class. */
public final class StudioEyeArt {
    private StudioEyeArt(){}
    public static int r(int c){return c&255;}
    public static int g(int c){return c>>>8&255;}
    public static int b(int c){return c>>>16&255;}
    public static int a(int c){return c>>>24;}
    private static int rgb(int r,int g,int b,int alpha){return alpha<<24|b<<16|g<<8|r;}
    private static int clamp(float x){return Math.max(0,Math.min(255,Math.round(x)));}
    private static float lim(float x){return Math.max(0,Math.min(1,x));}
    private static float smooth(float x){x=lim(x);return x*x*(3-2*x);}
    private static float lum(int c){return .299f*r(c)+.587f*g(c)+.114f*b(c);}
    private static float dist(int x,int y){
        int dr=r(x)-r(y),dg=g(x)-g(y),db=b(x)-b(y);return (float)Math.sqrt(dr*dr+dg*dg+db*db);
    }
    private static int average(List<Integer> list){
        if(list.isEmpty())return 0;
        long r=0,g=0,b=0;for(int c:list){r+=r(c);g+=g(c);b+=b(c);}
        return rgb((int)(r/list.size()),(int)(g/list.size()),(int)(b/list.size()),255);
    }
    private static int dominant(List<Integer> list){
        if(list.isEmpty())return 0;
        Map<Integer,List<Integer>> bins=new HashMap<>();
        for(int c:list)bins.computeIfAbsent((r(c)/20)*256+(g(c)/20)*16+b(c)/20,k->new ArrayList<>()).add(c);
        var top=bins.values().stream().sorted(Comparator.comparingInt((List<Integer> l)->l.size()).reversed()).limit(8).toList();
        int best=0,count=-1;
        for(var bucket:top){int center=average(bucket),n=0;for(int c:list)if(dist(c,center)<42)n++;if(n>count){count=n;best=center;}}
        List<Integer> match=new ArrayList<>();for(int c:list)if(dist(c,best)<42)match.add(c);
        return average(match);
    }
    private static int palette(int[] pixels,int n){
        List<Integer> sample=new ArrayList<>();
        for(int y=(int)(n*.34f);y<n*.90f;y++)for(int x=(int)(n*.08f);x<n*.92f;x++){
            float f=(x+.5f)/n,h=(y+.5f)/n;
            if(!((f>.44f&&f<.56f&&h<.85f)||(h>.76f&&(f<.39f||f>.61f))))continue;
            int c=pixels[y*n+x];if(a(c)>190)sample.add(c);
        }
        return sample.size()<n?0:dominant(sample);
    }
    private record Candidate(Box box,float score,float cx,float cy,float w,float h,boolean evidence){}
    private record Region(int x0,int x1,int y0,int y1){}
    /** Returns null unless both sides contain credible eye features. Hair,
     * plain faces, and single-eye artwork are intentionally not forced. */
    public static Box[] detect(int[] pixels,int n,int nativeSize){
        if(n<32||n>128||pixels.length!=n*n)throw new IllegalArgumentException("Invalid face sample");
        int ref=palette(pixels,n);if(a(ref)==0)return null;
        int[] rows=new int[n];
        for(int y=0;y<n;y++){
            List<Integer> samples=new ArrayList<>();
            for(int yy=Math.max(0,y-2);yy<=Math.min(n-1,y+2);yy++)for(int x=(int)(.44*n);x<.56*n;x++){
                int c=pixels[yy*n+x];if(a(c)>190&&dist(c,ref)<55)samples.add(c);
            }
            rows[y]=samples.isEmpty()?ref:average(samples);
        }
        boolean[] mask=new boolean[n*n],dark=new boolean[n*n],light=new boolean[n*n],chroma=new boolean[n*n];
        for(int y=(int)(.25*n);y<.91*n;y++)for(int x=0;x<n;x++){
            int k=y*n+x,c=pixels[k],q=rows[y];if(a(c)<150)continue;
            float dl=lum(c)-lum(q),hue=(float)Math.hypot((r(c)-g(c))-(r(q)-g(q)),(b(c)-g(c))-(b(q)-g(q)));
            if((dist(c,q)>34&&(Math.abs(dl)>17||hue>24))||Math.abs(dl)>28){mask[k]=true;dark[k]=dl< -23;light[k]=dl>24;chroma[k]=hue>27;}
        }
        var left=candidates(n,nativeSize,0,mask,dark,light,chroma);var right=candidates(n,nativeSize,1,mask,dark,light,chroma);
        Candidate bestL=null,bestR=null;float best=10.2f;
        for(var l:left)for(var r:right){
            float dy=Math.abs(l.cy-r.cy),dw=Math.abs(l.w-r.w),dh=Math.abs(l.h-r.h),gap=r.cx-l.cx;
            if(dy>.14f||dw>.22f||dh>.18f||gap<.23f||gap>.8f||!l.evidence||!r.evidence)continue;
            float score=l.score+r.score+2*(1-dy/.14f)+.8f*(1-dw/.22f)+.5f*(1-dh/.18f);
            if(score>best){best=score;bestL=l;bestR=r;}
        }
        return bestL==null?null:new Box[]{bestL.box,bestR.box};
    }
    private static List<Candidate> candidates(int n,int nativeSize,int side,boolean[] mask,boolean[] dark,boolean[] light,boolean[] chroma){
        int left=(int)((side==0?.035f:.515f)*n),right=(int)Math.ceil((side==0?.485f:.965f)*n),top=(int)(.25*n),bottom=(int)Math.ceil(.91*n);
        boolean[] seen=new boolean[n*n];List<Region> components=new ArrayList<>();int[] queue=new int[n*n];
        for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
            int k=y*n+x;if(!mask[k]||seen[k])continue;
            int len=1,x0=x,x1=x,y0=y,y1=y;queue[0]=k;seen[k]=true;
            for(int i=0;i<len;i++){
                int xx=queue[i]%n,yy=queue[i]/n;x0=Math.min(x0,xx);x1=Math.max(x1,xx);y0=Math.min(y0,yy);y1=Math.max(y1,yy);
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    int X=xx+dx,Y=yy+dy;if(X<left||X>=right||Y<top||Y>=bottom)continue;
                    int next=Y*n+X;if(mask[next]&&!seen[next]){seen[next]=true;queue[len++]=next;}
                }
            }
            if(len>=Math.max(2,n*n*.0003))components.add(new Region(x0,x1,y0,y1));
        }
        // Merge adjacent iris/sclera fragments only if they vertically overlap.
        List<Region> regions=new ArrayList<>(components);
        if(components.size()<128)for(int i=0;i<components.size();i++)for(int j=i+1;j<components.size();j++){
            var A=components.get(i);var B=components.get(j);
            int gx=Math.max(0,Math.max(A.x0,B.x0)-Math.min(A.x1,B.x1)-1);
            int overlap=Math.min(A.y1,B.y1)-Math.max(A.y0,B.y0)+1;
            if(gx<=n*.045&&overlap>Math.min(A.y1-A.y0+1,B.y1-B.y0+1)*.28)
                regions.add(new Region(Math.min(A.x0,B.x0),Math.max(A.x1,B.x1),Math.min(A.y0,B.y0),Math.max(A.y1,B.y1)));
        }
        List<Candidate> out=new ArrayList<>();
        for(var B:regions){
            float w=(B.x1-B.x0+1f)/n,h=(B.y1-B.y0+1f)/n,cx=(B.x0+B.x1+1f)/(2*n),cy=(B.y0+B.y1+1f)/(2*n);
            if(w<.065f||w>.445f||h<.04f||h>.34f||h/w>1.6f||h/w<.13f||cy<.35f||cy>.86f||B.y0<=top+1)continue;
            int count=0,nd=0,nl=0,nc=0;
            for(int y=B.y0;y<=B.y1;y++)for(int x=B.x0;x<=B.x1;x++){int k=y*n+x;if(mask[k])count++;if(dark[k])nd++;if(light[k])nl++;if(chroma[k])nc++;}
            float fill=count/(float)((B.x1-B.x0+1)*(B.y1-B.y0+1));if(fill<.28f||count==0)continue;
            boolean diverse=nd/(float)count>.07f&&(nl/(float)count>.065f||nc/(float)count>.15f);
            boolean mono=nativeSize<=16&&nd/(float)count>.65f&&h>=.08f;
            float score=1.1f*Math.min(1,w/.18f)+1.1f*Math.min(1,h/.1f)+.55f*fill+(diverse?2.8f:mono?1.8f:.1f)
                +.75f*(1-Math.min(1,Math.abs(cy-.6f)/.3f))+.45f*(1-Math.min(1,Math.abs(cx-(side==0?.25f:.75f))/.24f));
            if(B.x0==left||B.x1==right-1)score-=.55f;if(h>.26f)score-=.5f;
            float pad=1f/n,x0=Math.max(0,B.x0/(float)n-pad),y0=Math.max(0,B.y0/(float)n-pad);
            float x1=Math.min(1,(B.x1+1f)/n+pad),y1=Math.min(1,(B.y1+1f)/n+pad);
            if(score>=3.4f)out.add(new Candidate(new Box(x0,y0,x1-x0,y1-y0),score,cx,cy,w,h,diverse||mono));
        }
        return out.stream().sorted(Comparator.comparingDouble(Candidate::score).reversed()).limit(20).toList();
    }
    public static int composite(int base,int top){
        float p=a(top)/255f;return rgb(clamp(r(base)*(1-p)+r(top)*p),clamp(g(base)*(1-p)+g(top)*p),
            clamp(b(base)*(1-p)+b(top)*p),clamp(a(top)+a(base)*(1-p)));
    }
    private static int sample(int[] p,int n,float x,float y,float radius){
        List<Integer> q=new ArrayList<>();int loX=Math.max(0,(int)((x-radius)*n)),hiX=Math.min(n-1,(int)((x+radius)*n));
        int loY=Math.max(0,(int)((y-radius)*n)),hiY=Math.min(n-1,(int)((y+radius)*n));
        for(int yy=loY;yy<=hiY;yy++)for(int xx=loX;xx<=hiX;xx++){int c=p[yy*n+xx];if(a(c)>190)q.add(c);}
        return q.isEmpty()?0:dominant(q);
    }
    /** Sample cheek tones below the eye, never the potentially dark bangs above. */
    public static int eyelidTone(int[] base,int[] visible,int n,Box eye,Sample manual){
        if(manual!=null){int c=sample(visible,n,manual.x(),manual.y(),.016f);if(a(c)>0)return c;}
        int ref=palette(base,n);List<Integer> samples=new ArrayList<>();
        for(float x:new float[]{eye.cx(),eye.x()+eye.w()*.25f,eye.x()+eye.w()*.75f})
            for(float y:new float[]{eye.y()+eye.h()+.055f,eye.y()+eye.h()+.095f}){
                if(y>.94f)continue;int c=sample(base,n,x,y,.025f);
                if(a(c)>0&&(a(ref)==0||dist(c,ref)<75))samples.add(c);
            }
        return samples.isEmpty()?ref:dominant(samples);
    }
    public static int grade(int c,Grade grade){
        if(!grade.enabled()||a(c)==0)return c;
        float y=lum(c),s=grade.saturation(),k=grade.contrast(),w=grade.warmth()*65;
        return rgb(clamp((y+(r(c)-y)*s-127.5f)*k+127.5f+w),
            clamp((y+(g(c)-y)*s-127.5f)*k+127.5f),
            clamp((y+(b(c)-y)*s-127.5f)*k+127.5f-w),a(c));
    }
    /** Feathered lid coverage + a short curved lash at full closure.
     * The original alpha remains untouched, including transparent hat texels. */
    public static int lid(int original,int tone,Box eye,float x,float y,float closed,int n){
        if(closed<=0||a(original)==0||a(tone)==0)return original;
        float feather=Math.max(1f/n,.012f),pad=Math.max(.013f,feather),hx=eye.w()/2+pad,hy=eye.h()/2+pad;
        float dx=Math.abs(x-eye.cx())-hx,dy=Math.abs(y-eye.cy())-hy;
        float mask=1-smooth((Math.max(dx,dy)+feather*.25f)/(feather*1.25f));if(mask<=0)return original;
        float u=lim(Math.abs(x-eye.cx())/(eye.w()/2)),meet=eye.y()+eye.h()*.80f-eye.h()*.13f*u*u;
        float upper=eye.y()-pad+(meet-eye.y()+pad)*closed,lower=eye.y()+eye.h()+pad+(meet-eye.y()-eye.h()-pad)*closed;
        float cover=closed>=.999f?1:Math.max(1-smooth((y-upper+feather*.4f)/(feather*.8f)),smooth((y-lower+feather*.4f)/(feather*.8f)));
        float lash=closed>.9f&&u<1? (1-smooth(Math.abs(y-meet)/Math.max(1f/n,eye.h()*.065f)))*.7f:0;
        float p=mask*cover;int tc=rgb(clamp(r(tone)*(1-lash)),clamp(g(tone)*(1-lash)),clamp(b(tone)*(1-lash)),255);
        return rgb(clamp(r(original)*(1-p)+r(tc)*p),clamp(g(original)*(1-p)+g(tc)*p),clamp(b(original)*(1-p)+b(tc)*p),a(original));
    }
}
