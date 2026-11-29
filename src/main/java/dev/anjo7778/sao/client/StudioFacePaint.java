package dev.anjo7778.sao.client;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.simulation.StudioEyeArt;
import dev.anjo7778.sao.simulation.StudioStyle.*;

/** Shared original-art calibration and pixel generation, without texture registration or a clock. */
final class StudioFacePaint {
    private StudioFacePaint(){}
    record Plan(Box[] boxes,int[] tones,EyeLayer layer){boolean blink(){return boxes!=null&&tones!=null;}}
    private static int[] face(NativeImage src,int size,int x,int n){
        int[] out=new int[n*n];int d=size/8;
        for(int y=0;y<n;y++)for(int i=0;i<n;i++)out[y*n+i]=src.getPixelRGBA(x*size/64+Math.min(d-1,(int)((i+.5)*d/n)),
            size/8+Math.min(d-1,(int)((y+.5)*d/n)));
        return out;
    }
    static Plan calibrate(NativeImage src,Eyes eyes){
        int size=src.getWidth(),n=64;Box[] boxes=null;EyeLayer layer=eyes.layer();int[] face=face(src,size,8,n),outer=face(src,size,40,n),visible=new int[n*n];
        for(int i=0;i<visible.length;i++)visible[i]=StudioEyeArt.composite(face[i],outer[i]);
        if(eyes.enabled()){
            if(eyes.calibrated())boxes=new Box[]{eyes.left(),eyes.right()};
            else{
                boxes=StudioEyeArt.detect(layer==EyeLayer.BASE?face:visible,n,size/8);
                if(boxes==null&&layer==EyeLayer.BASE){
                    Box[] other=StudioEyeArt.detect(visible,n,size/8);
                    if(other!=null&&outerCoverage(other[0],outer,n)>.4f&&outerCoverage(other[1],outer,n)>.4f){boxes=other;layer=EyeLayer.OUTER;}
                }
            }
        }
        int[] tones=null;
        if(boxes!=null){
            tones=new int[]{StudioEyeArt.eyelidTone(face,visible,n,boxes[0],eyes.leftTone()),StudioEyeArt.eyelidTone(face,visible,n,boxes[1],eyes.rightTone())};
            if(StudioEyeArt.a(tones[0])==0||StudioEyeArt.a(tones[1])==0)boxes=null;
        }
        return new Plan(boxes,tones,layer);
    }
    private static float outerCoverage(Box b,int[] outer,int n){
        int all=0,covered=0;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)if((x+.5f)/n>=b.x()&&(x+.5f)/n<=b.x()+b.w()&&(y+.5f)/n>=b.y()&&(y+.5f)/n<=b.y()+b.h()){
            all++;if(StudioEyeArt.a(outer[y*n+x])>180)covered++;
        }
        return covered/(float)Math.max(1,all);
    }
    static NativeImage paint(NativeImage src,Grade grade,Plan plan,float amount){
        return paint(src,grade,plan,amount,null);
    }
    static NativeImage paint(NativeImage src,Grade grade,Plan plan,float amount,StudioFaceOverrides.Prepared authored){
        int size=src.getWidth(),d=size/8;Box[] boxes=amount>0&&authored==null?plan.boxes():null;int[] tones=plan.tones();EyeLayer layer=plan.layer();
        NativeImage image=new NativeImage(size,size,false);
        try{
            for(int y=0;y<size;y++)for(int x=0;x<size;x++)image.setPixelRGBA(x,y,StudioEyeArt.grade(src.getPixelRGBA(x,y),grade));
            if(boxes!=null)for(int i=0;i<2;i++){
                if((i==0&&layer==EyeLayer.OUTER)||(i==1&&layer==EyeLayer.BASE))continue;
                int x0=(i==0?8:40)*size/64,y0=size/8;
                for(int y=0;y<d;y++)for(int x=0;x<d;x++){
                    float fx=(x+.5f)/d,fy=(y+.5f)/d;int original=src.getPixelRGBA(x0+x,y0+y),p=original;
                    for(int j=0;j<2;j++)p=StudioEyeArt.lid(p,tones[j],boxes[j],fx,fy,amount,d);
                    if(p!=original)image.setPixelRGBA(x0+x,y0+y,StudioEyeArt.grade(p,grade));
                }
            }
            if(amount>0&&authored!=null)authored.apply(src,image,grade,amount);
            return image;
        }catch(RuntimeException|Error ex){image.close();throw ex;}
    }
}
