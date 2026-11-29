package dev.anjo7778.sao.simulation;

import java.nio.ByteBuffer;

/** Bounded preflight before a native decoder allocates an image.
 * Square standard 64x64 UV layouts at any positive integer scale.
 * NPCs use separate, more conservative texture limits. */
public final class SkinPngRules {
    public static final int MAX_SIZE=8192;
    // Full RGBA PNG may exceed 256 MiB slightly after deflate framing.
    public static final int MAX_BYTES=272*1024*1024;
    public static final int NPC_MAX_SIZE=1024,NPC_MAX_BYTES=8*1024*1024;
    private SkinPngRules(){}
    public static void validateLength(long bytes,int max){
        if(bytes<33||bytes>max)throw new IllegalArgumentException("Invalid PNG file size (maximum "+(max/(1024*1024))+" MiB)");
    }
    public static boolean validSize(int n,int max){return n>=64&&n<=max&&n%64==0;}
    public static int dimension(byte[] bytes){return dimension(bytes,MAX_SIZE,MAX_BYTES);}
    public static int npcDimension(byte[] bytes){return dimension(bytes,NPC_MAX_SIZE,NPC_MAX_BYTES);}
    private static int dimension(byte[] bytes,int maxSize,int maxBytes){
        validateLength(bytes==null?0:bytes.length,maxBytes);
        var b=ByteBuffer.wrap(bytes);
        if(b.getLong()!=0x89504e470d0a1a0aL||b.getInt()!=13||b.getInt()!=0x49484452)
            throw new IllegalArgumentException("Expected PNG image");
        int w=b.getInt(),h=b.getInt();
        if(w!=h||!validSize(w,maxSize))
            throw new IllegalArgumentException("Expected square Minecraft UV PNG, multiple of 64, from 64 to "+maxSize+" pixels");
        return w;
    }
    public static long rgbaBytes(int n){
        if(!validSize(n,MAX_SIZE))throw new IllegalArgumentException("Invalid skin dimensions");
        return 4L*n*n;
    }
}
