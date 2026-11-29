package dev.anjo7778.sao.simulation;
import java.util.UUID;
/** Independent reproducible per-actor blink, not render-frame or world-RNG driven. */
public final class StudioBlinkClock {
    public enum Phase {OPEN,HALF,CLOSED}
    private StudioBlinkClock(){}
    public static int period(UUID actor){return 73+Math.floorMod(actor.hashCode(),47);}
    public static Phase phase(UUID actor,int tick){
        int period=period(actor);
        int at=Math.floorMod((long)tick+(actor.getLeastSignificantBits()&127L),period);
        return at==period-2?Phase.CLOSED:at==period-3||at==period-1?Phase.HALF:Phase.OPEN;
    }
}
