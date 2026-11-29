package dev.anjo7778.sao.simulation;

/**
 * Original SAO frame-marker contract, inspired by Avalon's documented
 * frame-indexed authoring workflow. This is not Avalon's frame rate or code.
 * 200 authoring markers/second preserve all existing centisecond strike
 * times and half-windup anticipation markers without rounding changes.
 * Runtime playback still uses Epic Fight seconds and its existing hit ledger.
 */
public record SaoAnimationTimeline(int anticipation, int windup, int contactEnd,
                                   int recoveryEnd, int end) {
    public static final int AUTHORING_RATE=200;
    public SaoAnimationTimeline {
        if(anticipation<0||windup<=anticipation||contactEnd<=windup
            ||recoveryEnd<contactEnd||end<recoveryEnd||end>AUTHORING_RATE*10)
            throw new IllegalArgumentException("Invalid animation phase markers");
    }
    public static int marker(float seconds){
        if(!Float.isFinite(seconds)||seconds<0||seconds>10)
            throw new IllegalArgumentException("Invalid animation time");
        int f=Math.round(seconds*AUTHORING_RATE);
        if(Math.abs(f/(float)AUTHORING_RATE-seconds)>0.00001f)
            throw new IllegalArgumentException("Timing not representable on authoring grid");
        return f;
    }
    public static float seconds(int frame){
        if(frame<0)throw new IllegalArgumentException("Negative frame");
        return frame/(float)AUTHORING_RATE;
    }
    public static SaoAnimationTimeline strike(SaoSwordPath path){
        if(path==null)throw new IllegalArgumentException("Missing authored path");
        return new SaoAnimationTimeline(marker(path.pre()*.5f),marker(path.pre()),
            marker(path.contact()),marker(path.recovery()),marker(path.duration()));
    }
    public float anticipationSeconds(){return seconds(anticipation);}
    public float windupSeconds(){return seconds(windup);}
    public float contactEndSeconds(){return seconds(contactEnd);}
    public float recoveryEndSeconds(){return seconds(recoveryEnd);}
    public float durationSeconds(){return seconds(end);}

    /** Master-action marker offsets are asset/choreography time only.
     * Live dispatch retains link/recovery and confirmed-hit rules. */
    public static int masterOffset(SwordActions.Skill skill,int strike){
        if(skill==null||strike<0||strike>=skill.move.hits)throw new IllegalArgumentException("Invalid strike");
        int offset=0;
        for(int i=0;i<strike;i++)offset=Math.addExact(offset,strike(SaoSwordPath.get(skill,i)).end());
        return offset;
    }
}
