package dev.anjo7778.sao.simulation;

import java.nio.ByteBuffer;
public final class SkinPngChecks {
    private static byte[] header(int w,int h){
        return ByteBuffer.allocate(33).putLong(0x89504e470d0a1a0aL).putInt(13).putInt(0x49484452).putInt(w).putInt(h).array();
    }
    private static void reject(byte[] b){try{SkinPngRules.dimension(b);}catch(IllegalArgumentException ex){return;}throw new AssertionError("Invalid header accepted");}
    public static void main(String[] args){
        for(int n:new int[]{64,128,256,512,1024})if(SkinPngRules.dimension(header(n,n))!=n)throw new AssertionError("Valid dimensions");
        for(int n:new int[]{-1,0,32,1254,2048,Integer.MAX_VALUE})reject(header(n,n));
        reject(header(256,128));reject(new byte[33]);reject(new byte[SkinPngRules.MAX_BYTES+1]);
        System.out.println("PASS: bounded HD skin PNG preflight");
    }
}
