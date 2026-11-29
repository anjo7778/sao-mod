package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.anjo7778.sao.simulation.StudioEyeArt;
import dev.anjo7778.sao.simulation.StudioStyle;
import dev.anjo7778.sao.simulation.StudioStyle.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Optional local derived textures. Native and Epic Fight both consume the
 * same selected texture through PlayerSkin. Never modify saved PNG or upload
 * texture data each frame. Extra RGBA allocation capped at 48 MiB (three
 * 2048 atlases); higher resolution skins retain the original artwork. */
final class StudioTextures {
    private static final int MAX_SIZE=2048;
    private static ResourceLocation base,open,half,closed,selected;
    private static Eyes keyEyes;
    private static Grade keyGrade;
    private static long serial;
    private static int force;
    enum Preview { AUTO,OPEN,HALF,CLOSED }
    private static Preview preview;
    private static long previewOpenReads,previewClosedReads,previewHalfReads;
    static long previewReads(Preview mode){return switch(mode){case OPEN->previewOpenReads;case HALF->previewHalfReads;case CLOSED->previewClosedReads;default->0;};}
    private static String status="Original skin";
    private static final List<ResourceLocation> allocated=new ArrayList<>();
    private StudioTextures(){}
    static ResourceLocation visible(ResourceLocation original){
        if(original==null||!original.equals(base))return original;
        if(preview==Preview.OPEN){return open!=null?open:base;}
        if(preview==Preview.HALF){return half!=null?half:open!=null?open:base;}
        if(preview==Preview.CLOSED){return closed!=null?closed:open!=null?open:base;}
        return selected!=null?selected:original;
    }
    // Count actual PlayerSkin requests, not a UI button click or a texture
    // that was merely prepared but never read by a renderer.
    static void noteSkinRead(ResourceLocation texture){
        if(preview==Preview.OPEN&&texture.equals(open!=null?open:base))previewOpenReads++;
        if(preview==Preview.HALF&&half!=null&&texture.equals(half))previewHalfReads++;
        if(preview==Preview.CLOSED&&closed!=null&&texture.equals(closed))previewClosedReads++;
    }
    static boolean canPreviewBlink(){return closed!=null&&half!=null;}
    static void preview(Preview mode,Runnable render){
        Preview prior=preview;preview=mode;
        try{render.run();}finally{preview=prior;}
    }
    static String status(){return status;}
    static void testBlink(){force=12;}
    static void stopTestBlink(){force=0;}
    static void clear(Minecraft c){
        for(var id:allocated)c.getTextureManager().release(id);
        allocated.clear();base=open=half=closed=selected=null;keyEyes=null;keyGrade=null;force=0;status="Original skin";
    }
    static void sync(Minecraft c){
        var id=HdAvatarSkins.baseTexture();
        if(id==null||!HdAvatarSkins.allowed(c)){if(base!=null)clear(c);return;}
        StudioStyle style=c.screen instanceof HdAvatarScreen editor?editor.draft().studio():AvatarLooks.current().studio();
        Eyes eyes=style.eyes();Grade grade=style.grade();
        if(!id.equals(base)||!Objects.equals(eyes,keyEyes)||!Objects.equals(grade,keyGrade)){
            int requested=force;clear(c);force=requested;base=id;keyEyes=eyes;keyGrade=grade;
            if(!eyes.enabled()&&!grade.enabled())return;
            if(HdAvatarSkins.size()>MAX_SIZE){status="Blink/grade limited to 2048px";return;}
            try{
                var texture=c.getTextureManager().getTexture(id);
                if(!(texture instanceof DynamicTexture dynamic)||dynamic.getPixels()==null)return;
                build(c,dynamic.getPixels(),eyes,grade);
            }catch(Exception ex){
                LogUtils.getLogger().warn("Studio face/grade unavailable; retaining source PNG",ex);
                clear(c);base=id;keyEyes=eyes;keyGrade=grade;status="Studio texture effects unavailable";
            }
        }
        selected=open!=null?open:base;
        if(closed!=null&&c.player!=null){
            int phase=Math.floorMod(c.player.tickCount+(c.player.getUUID().hashCode()&63),97);
            if(force>0){selected=closed;force--;}
            else if(phase==95)selected=closed;
            else if(phase==94||phase==96)selected=half;
        }else if(force>0)force--;
    }
    private static int[] face(NativeImage src,int size,int x,int n){
        int[] out=new int[n*n];int d=size/8;
        for(int y=0;y<n;y++)for(int i=0;i<n;i++)out[y*n+i]=src.getPixelRGBA(x*size/64+Math.min(d-1,(int)((i+.5)*d/n)),
            size/8+Math.min(d-1,(int)((y+.5)*d/n)));
        return out;
    }
    private static void build(Minecraft c,NativeImage src,Eyes eyes,Grade grade){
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
        if(grade.enabled())open=make(c,src,grade,null,null,layer,0);
        if(boxes!=null){
            half=make(c,src,grade,boxes,tones,layer,.55f);closed=make(c,src,grade,boxes,tones,layer,1);
            status=eyes.calibrated()?"Calibrated PNG blink":"Detected eye pair; check blink";
        }else status=eyes.enabled()?"No reliable eye pair; blink off":grade.enabled()?"Color grade active":"Original skin";
    }
    private static float outerCoverage(Box b,int[] outer,int n){
        int all=0,covered=0;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)if((x+.5f)/n>=b.x()&&(x+.5f)/n<=b.x()+b.w()&&(y+.5f)/n>=b.y()&&(y+.5f)/n<=b.y()+b.h()){
            all++;if(StudioEyeArt.a(outer[y*n+x])>180)covered++;
        }
        return covered/(float)Math.max(1,all);
    }
    private static ResourceLocation make(Minecraft c,NativeImage src,Grade grade,Box[] boxes,int[] tones,EyeLayer layer,float amount){
        int size=src.getWidth(),d=size/8;
        NativeImage image=new NativeImage(size,size,false);DynamicTexture tex=null;ResourceLocation id=null;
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
            tex=new DynamicTexture(image);image=null;
            id=ResourceLocation.fromNamespaceAndPath("sao","avatar/studio/"+(++serial));
            c.getTextureManager().register(id,tex);allocated.add(id);tex=null;return id;
        }finally{if(image!=null)image.close();if(tex!=null)tex.close();}
    }
}
