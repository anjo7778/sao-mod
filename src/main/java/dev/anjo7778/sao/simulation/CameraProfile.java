package dev.anjo7778.sao.simulation;

/** Camera preferences are presentation only. No reach, movement or target authority. */
public record CameraProfile(Mode mode,int zoom,int elevation) {
    public enum Mode {
        VANILLA("Vanilla"), CENTER("Centered RPG"), RIGHT("Right shoulder"),
        LEFT("Left shoulder"), AIM_ONLY("Shoulder while aiming");
        public final String label;
        Mode(String label){this.label=label;}
    }
    public static final CameraProfile DEFAULT=new CameraProfile(Mode.VANILLA,8,0);
    public CameraProfile {
        if(mode==null||zoom<6||zoom>10||elevation< -1||elevation>2)
            throw new IllegalArgumentException("Invalid camera profile");
    }
    public double distance(){return zoom*.5;}
    public int shoulder(){return mode==Mode.RIGHT||mode==Mode.AIM_ONLY?-5:mode==Mode.LEFT?5:0;}
    public CameraProfile withMode(Mode m){return new CameraProfile(m,zoom,elevation);}
    public CameraProfile withZoom(int z){return new CameraProfile(mode,Math.max(6,Math.min(10,z)),elevation);}
    public CameraProfile withElevation(int e){return new CameraProfile(mode,zoom,Math.max(-1,Math.min(2,e)));}
    /** Immediately retract at obstruction; recover outward smoothly, never beyond the current collision limit. */
    public static float recover(float previous,float collisionLimit,double seconds){
        if(!Float.isFinite(collisionLimit)||collisionLimit<0)return 0;
        if(!Float.isFinite(previous)||previous<0)return collisionLimit;
        if(collisionLimit<=previous)return collisionLimit;
        double dt=Double.isFinite(seconds)?Math.max(0,Math.min(.1,seconds)):0;
        return (float)Math.min(collisionLimit,previous+(collisionLimit-previous)*(1-Math.exp(-12*dt)));
    }
}
