package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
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
    static List<ResourceLocation> textureIds(){return List.copyOf(allocated);}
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
    private static void build(Minecraft c,NativeImage src,Eyes eyes,Grade grade){
        var plan=StudioFacePaint.calibrate(src,eyes);
        if(grade.enabled())open=make(c,src,grade,plan,0);
        var authored=eyes.enabled()?HdAvatarSkins.faceOverrides():null;
        if(plan.blink()||authored!=null){
            half=make(c,src,grade,plan,.55f);closed=make(c,src,grade,plan,1);
            status=authored!=null?"Authored eyelid artwork":eyes.calibrated()?"Calibrated PNG blink":"Detected eye pair; check blink";
        }else status=eyes.enabled()?"No reliable eye pair; blink off":grade.enabled()?"Color grade active":"Original skin";
    }
    private static ResourceLocation make(Minecraft c,NativeImage src,Grade grade,StudioFacePaint.Plan plan,float amount){
        NativeImage image=StudioFacePaint.paint(src,grade,plan,amount,amount>0?HdAvatarSkins.faceOverrides():null);DynamicTexture tex=null;
        try{
            tex=new StudioPbrSkinTexture(image);image=null;
            var id=ResourceLocation.fromNamespaceAndPath("sao","avatar/studio/"+(++serial));
            c.getTextureManager().register(id,tex);allocated.add(id);tex=null;return id;
        }finally{if(image!=null)image.close();if(tex!=null)tex.close();}
    }
}
