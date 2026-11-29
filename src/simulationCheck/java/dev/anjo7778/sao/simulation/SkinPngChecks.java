package dev.anjo7778.sao.simulation;

import java.nio.ByteBuffer;
public final class SkinPngChecks {
    private static byte[] header(int w,int h){
        return ByteBuffer.allocate(33).putLong(0x89504e470d0a1a0aL).putInt(13).putInt(0x49484452).putInt(w).putInt(h).array();
    }
    private static void reject(byte[] b){try{SkinPngRules.dimension(b);}catch(IllegalArgumentException ex){return;}throw new AssertionError("Invalid header accepted");}
    public static void main(String[] args){
        for(int n=64;n<=8192;n+=64)if(SkinPngRules.dimension(header(n,n))!=n)throw new AssertionError("Valid dimensions "+n);
        if(SkinPngRules.rgbaBytes(8192)!=268435456L)throw new AssertionError("Exact 8K decoded budget");
        for(int n=64;n<=1024;n+=64)if(SkinPngRules.npcDimension(header(n,n))!=n)throw new AssertionError("NPC dimensions");
        try{SkinPngRules.npcDimension(header(2048,2048));throw new AssertionError("NPC budget bypass");}catch(IllegalArgumentException expected){}
        for(int n:new int[]{-1,0,32,1254,8191,8256,16384,Integer.MAX_VALUE})reject(header(n,n));
        reject(header(256,128));reject(new byte[33]);try{SkinPngRules.validateLength((long)SkinPngRules.MAX_BYTES+1,SkinPngRules.MAX_BYTES);throw new AssertionError("Oversize length accepted");}catch(IllegalArgumentException expected){}
        System.out.println("PASS: bounded HD skin PNG preflight");
    }
}
