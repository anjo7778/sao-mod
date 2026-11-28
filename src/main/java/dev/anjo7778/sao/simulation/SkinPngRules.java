package dev.anjo7778.sao.simulation;

import java.nio.ByteBuffer;

/** Bounded preflight before any native decoder allocates an image. Only standard
 * 64x64 UV layouts at integer power-of-two scales; arbitrary atlases need remapping. */
public final class SkinPngRules {
    public static final int MAX_BYTES=8*1024*1024;
    public static final int MAX_SIZE=1024;
    private SkinPngRules(){}
    public static int dimension(byte[] bytes){
        if(bytes==null||bytes.length<33||bytes.length>MAX_BYTES)throw new IllegalArgumentException("Invalid PNG size (maximum 8 MiB)");
        var b=ByteBuffer.wrap(bytes);
        if(b.getLong()!=0x89504e470d0a1a0aL||b.getInt()!=13||b.getInt()!=0x49484452)
            throw new IllegalArgumentException("Expected PNG image");
        int w=b.getInt(),h=b.getInt();
        if(w!=h||w<64||w>MAX_SIZE||Integer.bitCount(w)!=1)
            throw new IllegalArgumentException("Expected square Minecraft UV skin: 64, 128, 256, 512 or 1024 pixels");
        return w;
    }
}
