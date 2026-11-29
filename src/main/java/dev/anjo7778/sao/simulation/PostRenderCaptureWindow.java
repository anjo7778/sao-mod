package dev.anjo7778.sao.simulation;

/** Pure per-clip game-tick budget for opt-in framebuffer capture.
 * Capture only once after a real rendered frame; never create catch-up
 * duplicates when the renderer skips ticks. No wall/desktop capture. */
public final class PostRenderCaptureWindow {
    public static final int MAX_FRAMES=40, STEP_TICKS=4, MAX_TICKS=MAX_FRAMES*STEP_TICKS;
    private int age,last=-STEP_TICKS,limit,until,frames;
    private boolean closed;
    public PostRenderCaptureWindow(int limit){
        if(limit<1||limit>MAX_FRAMES)throw new IllegalArgumentException("Invalid frame budget");
        this.limit=limit;until=limit*STEP_TICKS;
    }
    public int frames(){return frames;}
    public boolean active(){return !closed&&frames<limit&&age<=until;}
    public void tick(){if(active()){age++;if(age>until)closed=true;}}
    public boolean ready(){return active()&&age>=1&&age-last>=STEP_TICKS;}
    public void captured(){
        if(!ready())throw new IllegalStateException("Not a fresh scheduled render sample");
        frames++;last=age;if(frames>=limit||age>=until)closed=true;
    }
    /** Overlapping action may extend a short menu clip, never beyond 40
     * samples or the original 8 seconds of simulated game time. */
    public void extend(int requested){
        if(!active())return;
        if(requested<1||requested>MAX_FRAMES)throw new IllegalArgumentException("Invalid extension");
        limit=Math.min(MAX_FRAMES,Math.max(limit,frames+requested));
        until=Math.min(MAX_TICKS,Math.max(until,age+requested*STEP_TICKS));
    }
    public void close(){closed=true;}
}
