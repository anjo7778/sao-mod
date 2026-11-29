package dev.anjo7778.sao.simulation;

/** Small bounded damped spring, independent of combat animation and frame rate.
 * Inputs are model-space motion targets; a tick may advance it at most once. */
public final class StudioMotion {
    public record Frame(float side,float back){}
    private final float stiffness,damping;
    public StudioMotion(){this(.24f,.68f);}
    public StudioMotion(float stiffness,float damping){
        if(!Float.isFinite(stiffness)||!Float.isFinite(damping)||stiffness<.05f||stiffness>.45f||damping<.40f||damping>.85f)throw new IllegalArgumentException("Invalid visual spring");
        this.stiffness=stiffness;this.damping=damping;
    }
    private int tick=Integer.MIN_VALUE;
    private float x,z,vx,vz,px,pz;
    private static float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
    public Frame update(int now,float side,float back,float partial){
        if(!Float.isFinite(side)||!Float.isFinite(back)||!Float.isFinite(partial)){reset();return new Frame(0,0);}
        if(tick!=Integer.MIN_VALUE&&(now<tick||now-tick>5))reset();
        if(now!=tick){
            tick=now;px=x;pz=z;
            vx=(vx+(clamp(side,-1,1)-x)*stiffness)*damping;
            vz=(vz+(clamp(back,0,1)-z)*stiffness)*damping;
            x=clamp(x+vx,-1,1);z=clamp(z+vz,0,1);
        }
        float a=clamp(partial,0,1);return new Frame(px+(x-px)*a,pz+(z-pz)*a);
    }
    public void reset(){tick=Integer.MIN_VALUE;x=z=vx=vz=px=pz=0;}
}
