package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.SwordActions.Skill;

/** Fair allocation of the existing opt-in session cap. Preserve Studio's
 * PNG format, 12 clip/40 frame maximum and 64 MiB total. No extra data
 * collection or upload authorization. */
public final class LocalCaptureBudget {
    public static final int MAX_CLIPS=12;
    public static final long MAX_BYTES=64L*1024*1024;
    private LocalCaptureBudget(){}
    public static int frames(String kind,Skill skill){
        return switch(kind){
            case "menu"->10;
            case "guard","dodge"->10;
            case "skill"->skill==null?16:Math.min(PostRenderCaptureWindow.MAX_FRAMES,
                Math.max(10,(EpicSkillPlan.get(skill).reserveTicks()+12+PostRenderCaptureWindow.STEP_TICKS-1)
                    /PostRenderCaptureWindow.STEP_TICKS));
            case "manual"->PostRenderCaptureWindow.MAX_FRAMES;
            default->throw new IllegalArgumentException("Unknown capture action");
        };
    }
    /** Unused bytes are redistributed over the remaining slots; a single
     * dense clip cannot consume the later clips' allocation. */
    public static long share(long used,int completed){
        if(used<0||used>MAX_BYTES||completed<0||completed>MAX_CLIPS)
            throw new IllegalArgumentException("Invalid capture allocation");
        return completed==MAX_CLIPS?0:(MAX_BYTES-used)/(MAX_CLIPS-completed);
    }
    public static long firstFrameTarget(long share,int frames){
        if(share<0||frames<1||frames>PostRenderCaptureWindow.MAX_FRAMES)throw new IllegalArgumentException("Invalid frame allocation");
        return share*85/100/frames;
    }
    /** Choose a fixed resolution at first frame. Avoid variable-size PNG
     * sequences and retain the highest feasible width up to 960 pixels. */
    public static int smaller(int width){
        if(width<1||width>960)throw new IllegalArgumentException("Invalid frame width");
        return width<=320?width:Math.max(320,width*4/5);
    }
}
