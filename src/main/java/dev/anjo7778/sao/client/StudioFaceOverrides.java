package dev.anjo7778.sao.client;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioEyeArt;
import dev.anjo7778.sao.simulation.StudioStyle.Grade;
import java.io.*;

/** Optional locally authored, face-sized RGBA eyelid patches. Paint only the
 * front BASE face, retaining its alpha. No remote resource or double blink. */
final class StudioFaceOverrides {
    static final int MAX_BYTES=512*1024;
    record Asset(byte[] half,byte[] closed){
        static final Asset EMPTY=new Asset(null,null);
        Asset{if((half==null)!=(closed==null))throw new IllegalArgumentException("Both eyelid patches required");validate(half);validate(closed);}
        boolean present(){return half!=null;}
    }
    record Prepared(int size,int[] half,int[] closed){
        void apply(NativeImage source,NativeImage target,Grade grade,float amount){
            if(source.getWidth()/8!=size||target.getWidth()!=source.getWidth())throw new IllegalArgumentException("Eye patch size mismatch");
            int[] patch=amount>=.9f?closed:half;
            for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                int top=patch[y*size+x];if((top>>>24)==0)continue;
                int original=source.getPixelRGBA(size+x,size+y);
                if((original>>>24)==0)continue;
                target.setPixelRGBA(size+x,size+y,StudioEyeArt.grade(blend(original,top),grade));
            }
        }
    }
    private StudioFaceOverrides(){}
    static void validate(byte[] bytes){
        if(bytes==null)return;
        SkinPngRules.validateLength(bytes.length,MAX_BYTES);
        if(SkinPngRules.dimension(bytes)>256)throw new IllegalArgumentException("Eye patch exceeds 256 pixels");
    }
    static Prepared prepare(NativeImage src,Asset asset)throws IOException{
        if(!asset.present())return null;
        int size=src.getWidth()/8;
        if(size<64||size>256||SkinPngRules.dimension(asset.half)!=size||SkinPngRules.dimension(asset.closed)!=size)
            throw new IOException("Eye patches must match one front face (skin width / 8)");
        return new Prepared(size,decode(asset.half,size),decode(asset.closed,size));
    }
    private static int[] decode(byte[] bytes,int size)throws IOException{
        int[] data=new int[size*size];int count=0;
        try(var img=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
            if(img.getWidth()!=size||img.getHeight()!=size)throw new IOException("Decoded eye patch dimensions");
            for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                int p=img.getPixelRGBA(x,y);
                if((p>>>24)>0&&y>=size*.25f&&y<size*.90f){data[y*size+x]=p;count++;}
            }
        }
        if(count==0)throw new IOException("Authored eyelid patch is empty");
        return data;
    }
    private static int blend(int base,int top){
        int a=top>>>24,inv=255-a;
        int r=((base&255)*inv+(top&255)*a+127)/255,g=((base>>>8&255)*inv+(top>>>8&255)*a+127)/255,b=((base>>>16&255)*inv+(top>>>16&255)*a+127)/255;
        return (base&0xff000000)|(b<<16)|(g<<8)|r;
    }
    static Asset read(DataInputStream in)throws IOException{return new Asset(readPatch(in),readPatch(in));}
    private static byte[] readPatch(DataInputStream in)throws IOException{
        int n=in.readInt();if(n<33||n>MAX_BYTES)throw new IOException("Invalid eye patch length");
        byte[] b=new byte[n];in.readFully(b);return b;
    }
    static void write(DataOutputStream out,Asset asset)throws IOException{
        for(byte[] bytes:new byte[][]{asset.half,asset.closed}){out.writeInt(bytes.length);out.write(bytes);}
    }
}
