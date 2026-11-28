package dev.anjo7778.sao.simulation;

/** Actual displacement gate for the Epic Fight advancing sword skill.
 * Never awards damage for input, a clip, or a teleport-length displacement. */
public final class SonicLeapRules {
    private SonicLeapRules(){}
    public static boolean validDisplacement(double x,double y,double z,double dx,double dz,boolean impact){
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
            ||!Double.isFinite(dx)||!Double.isFinite(dz))return false;
        double length=Math.hypot(x,z),direction=Math.hypot(dx,dz);
        if(direction<.99||direction>1.01||Math.abs(y)>.6||length>2.2)return false;
        if(length<.03)return !impact;
        return (!impact||length>=.30)&&(x*dx+z*dz)>=length*.5;
    }
}
