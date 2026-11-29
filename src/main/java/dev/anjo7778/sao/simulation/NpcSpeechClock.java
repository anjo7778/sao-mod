package dev.anjo7778.sao.simulation;

import java.util.UUID;

/** A short-lived presentation-only event clock. Real dialogue and validated
 * mutual conversations are the only sources; this does not generate dialogue,
 * change AI, reward the actor, play audio, or persist in a world save. */
public final class NpcSpeechClock {
    private static final int MASK=0x00ffffff;
    private static final int CONVERSATION=128;
    private NpcSpeechClock(){}
    public static int encode(long start,int duration,boolean conversation){
        if(duration<1||duration>100)throw new IllegalArgumentException("Invalid speech duration");
        return (((int)start&MASK)<<8)|duration|(conversation?CONVERSATION:0);
    }
    public static boolean conversation(int packed){return (packed&CONVERSATION)!=0;}
    public static int age(int packed,long now){
        int length=packed&127;
        if(length<1||length>100)return -1;
        int age=((int)now-(packed>>>8))&MASK;
        return age<length?age:-1;
    }
    public static int greeting(long now,int characters){return encode(now,Math.max(18,Math.min(80,characters/2)),false);}
    public static int conversationTurn(long start,UUID speaker,UUID listener){
        return encode(start+(speaker.compareTo(listener)<0?0:32),28,true);
    }
    /** Brief non-phonemic mouth openings, with pauses at both ends.
     * Independent of renderer FPS and natural blink timing. */
    public static boolean mouthOpen(int packed,long now,UUID actor){
        int age=age(packed,now),duration=packed&127;
        if(age<2||age>=duration-2)return false;
        int cycle=Math.floorMod(actor.hashCode(),3)+6,position=(age-2)%cycle;
        return position<3;
    }
}
