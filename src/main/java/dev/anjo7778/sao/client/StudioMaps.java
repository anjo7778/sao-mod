package dev.anjo7778.sao.client;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.simulation.SkinPngRules;
import dev.anjo7778.sao.simulation.StudioMaterial;
import java.io.*;

/** Companion atlases belong to the same staged/persisted PNG asset. */
final class StudioMaps {
    static final int MAX_BYTES=8*1024*1024,MAX_SIZE=2048;
    record Asset(byte[] normal,byte[] material,StudioFaceOverrides.Asset eyes){
        Asset(byte[] normal,byte[] material){this(normal,material,StudioFaceOverrides.Asset.EMPTY);}
        static final Asset EMPTY=new Asset(null,null);
        Asset{validate(normal);validate(material);java.util.Objects.requireNonNull(eyes);}
        boolean present(){return normal!=null||material!=null||eyes.present();}
    }
    private StudioMaps(){}
    static void validate(byte[] bytes){
        if(bytes==null)return;
        SkinPngRules.validateLength(bytes.length,MAX_BYTES);
        if(SkinPngRules.dimension(bytes)>MAX_SIZE)throw new IllegalArgumentException("Surface maps limited to 2048 pixels");
    }
    static Asset read(DataInputStream in)throws IOException{return new Asset(readMap(in),readMap(in));}
    private static byte[] readMap(DataInputStream in)throws IOException{
        int len=in.readInt();if(len==0)return null;
        if(len<33||len>MAX_BYTES)throw new IOException("Invalid saved surface map length");
        byte[] data=new byte[len];in.readFully(data);return data;
    }
    static void write(DataOutputStream out,Asset asset)throws IOException{writeMap(out,asset.normal);writeMap(out,asset.material);}
    private static void writeMap(DataOutputStream out,byte[] data)throws IOException{out.writeInt(data==null?0:data.length);if(data!=null)out.write(data);}
    static StudioMaterial.Maps prepare(NativeImage source,Asset asset)throws IOException{return prepare(source,asset,512);}
    static StudioMaterial.Maps prepare(NativeImage source,Asset asset,int budget)throws IOException{return new StudioMaterial.Maps(sample(source,budget),decode(asset.normal,budget),decode(asset.material,budget));}
    private static StudioMaterial.Atlas decode(byte[] bytes,int budget)throws IOException{
        if(bytes==null)return null;validate(bytes);int size=SkinPngRules.dimension(bytes);
        try(var image=NativeImage.read(NativeImage.Format.RGBA,new ByteArrayInputStream(bytes))){
            if(image.getWidth()!=size||image.getHeight()!=size)throw new IOException("Surface map dimensions changed");
            return sample(image,budget);
        }
    }
    private static StudioMaterial.Atlas sample(NativeImage image,int budget){
        int original=image.getWidth(),n=Math.min(original,budget);int[] p=new int[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)p[y*n+x]=image.getPixelRGBA(Math.min(original-1,(int)((x+.5)*original/n)),Math.min(original-1,(int)((y+.5)*original/n)));
        return new StudioMaterial.Atlas(n,p);
    }
}
