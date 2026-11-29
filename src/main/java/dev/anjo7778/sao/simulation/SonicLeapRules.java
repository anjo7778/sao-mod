package dev.anjo7778.sao.simulation;

/** Actual displacement gate for the Epic Fight advancing sword skill.
 * Never awards damage for input, a clip, or a teleport-length displacement. */
public final class SonicLeapRules {
    public static final double MAX_TRAVEL=2.2, MAX_PLANNED_TRAVEL=1.85, STOP_GAP=1.25;
    public static final double MAX_DRIVE_SPEED=.46;
    public static final int DRIVE_TICKS=9;
    private SonicLeapRules(){}
    /** Plan a real approach to the ordinary blade, not an extension of reach.
     * The server must validate the entire corridor before spending the skill. */
    public static double approachDistance(double initialGap){
        if(!Double.isFinite(initialGap)||initialGap<2.4||initialGap>4.1)return 0;
        return Math.min(MAX_PLANNED_TRAVEL,initialGap-STOP_GAP);
    }
    /** A bounded velocity update based on observed forward displacement.
     * Reserve margin below the hard 2.2-block gate for ordinary inertia.
     * No step is emitted after reaching either the original travel budget
     * or the current target's minimum stand-off distance. */
    public static double approachSpeed(double planned,double advanced,double remainingGap){
        if(!Double.isFinite(planned)||!Double.isFinite(advanced)||!Double.isFinite(remainingGap)
            ||planned<=0||planned>MAX_PLANNED_TRAVEL||advanced<-.05||advanced>=MAX_TRAVEL)return 0;
        double remaining=Math.min(planned-Math.max(0,advanced),remainingGap-STOP_GAP);
        if(remaining<=.075)return 0;
        // Two delayed movement samples can consume one command's velocity.
        // Keep a braking margin without changing the displacement or collider gates.
        return Math.min(MAX_DRIVE_SPEED,remaining*.56);
    }
    public static boolean validDisplacement(double x,double y,double z,double dx,double dz,boolean impact){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
            ||!Double.isFinite(dx)||!Double.isFinite(dz))return false;
        double length=Math.hypot(x,z),direction=Math.hypot(dx,dz);
        if(direction<.99||direction>1.01||Math.abs(y)>.6||length>MAX_TRAVEL)return false;
        if(length<.03)return !impact;
        return (!impact||length>=.30)&&(x*dx+z*dz)>=length*.5;
    }
}
