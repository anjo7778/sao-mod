package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioEyeArt;
import dev.anjo7778.sao.simulation.StudioStyle.Grade;
import java.io.*;

/** Optional artist-authored lower-face mouth replacement in the identical
 * Minecraft UV atlas. Only changed, opaque mouth pixels are retained. The
 * source skin, eye region, hair, transparent cutouts and all clothing remain
 * authoritative. No mouth is inferred for skins without a supplied variant. */
final class NpcMouthArt {
    private final int size;
    private final int[] positions,colors;
    private NpcMouthArt(int size,int[] positions,int[] colors){this.size=size;this.positions=positions;this.colors=colors;}
    static NpcMouthArt read(NativeImage source,InputStream in)throws IOException{
        byte[] bytes=in.readNBytes(SkinPngRules.NPC_MAX_BYTES+1);
        int size=SkinPngRules.npcDimension(bytes);
        if(size!=source.getWidth()||size!=source.getHeight())throw new IOException("Speech atlas must match source dimensions");
        try(var variant=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
            if(variant.getWidth()!=size||variant.getHeight()!=size)throw new IOException("Speech atlas dimensions changed");
            int face=size/8,top=size/8,x0=size/8;
            // Only the center of the lower FRONT base face. The optional
            // outer face may mask it intentionally (e.g. a cloth mask).
            int left=x0+face/4,right=x0+face*3/4,bottom=top+face,upper=top+face*3/4;
            int[] pos=new int[(right-left)*(bottom-upper)],rgb=new int[pos.length];int count=0;
            for(int y=upper;y<bottom;y++)for(int x=left;x<right;x++){
                int a=source.getPixelRGBA(x,y),b=variant.getPixelRGBA(x,y);
                if((a>>>24)!=(b>>>24))throw new IOException("Speech mouth must preserve base alpha");
                if(a==b||a>>>24<128)continue;
                pos[count]=y*size+x;rgb[count++]=b;
            }
            if(count==0)throw new IOException("Speech atlas contains no visible mouth changes");
            return new NpcMouthArt(size,java.util.Arrays.copyOf(pos,count),java.util.Arrays.copyOf(rgb,count));
        }
    }
    void paint(NativeImage target,Grade grade){
        if(target.getWidth()!=size||target.getHeight()!=size)throw new IllegalArgumentException("Mouth/source mismatch");
        for(int i=0;i<positions.length;i++){
            int p=positions[i];target.setPixelRGBA(p%size,p/size,StudioEyeArt.grade(colors[i],grade));
        }
    }
}
