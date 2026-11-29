package dev.anjo7778.sao.simulation;

import java.util.ArrayList;
import java.util.List;

/** Bounded original impact arcs in an actor-relative frame:
 * forward points toward the confirmed quarry, right is perpendicular. */
public final class SwordTrailPlan {
    public record Point(double forward,double right,double up){}
    public static final int SAMPLES=9;
    public record Color(float r,float g,float b){}
    private SwordTrailPlan(){}
    /** Distinct skill accents, cosmetic only. */
    public static Color color(SwordActions.Move move){
        return switch(move){
            case HORIZONTAL,HORIZONTAL_SQUARE->new Color(.25f,.85f,1f);
            case SLANT,CROSS_SLASH->new Color(.45f,1f,.42f);
            case VERTICAL,VERTICAL_SQUARE,RISING_ARC->new Color(1f,.66f,.22f);
            case SONIC_LEAP,TWIN_FANG->new Color(.35f,.62f,1f);
            case TEMPEST->new Color(.35f,1f,.85f);
            case STARFALL->new Color(1f,.86f,.34f);
            case ECLIPSE->new Color(.75f,.37f,1f);
            default->new Color(.35f,.82f,1f);
        };
    }
    public static boolean skill(SwordActions.Move move){
        return switch(move){
            case HORIZONTAL,SLANT,VERTICAL,SONIC_LEAP,HORIZONTAL_SQUARE,VERTICAL_SQUARE,TWIN_FANG,CROSS_SLASH,TEMPEST,RISING_ARC,STARFALL,ECLIPSE->true;
            default->false;
        };
    }
    public static List<Point> points(SwordActions.Move move,int strike,double reach){
        if(move==null||!skill(move)||strike<0||strike>=move.hits||!Double.isFinite(reach)||reach<=0)return List.of();
        double radius=Math.max(.7,Math.min(2.25,reach*.84));
        boolean horizontal=move==SwordActions.Move.HORIZONTAL||move==SwordActions.Move.HORIZONTAL_SQUARE;
        boolean vertical=move==SwordActions.Move.VERTICAL||move==SwordActions.Move.VERTICAL_SQUARE;
        if(move.extended()){
            var pose=move.nativePose(strike);
            horizontal=pose==SwordPose.Kind.HORIZONTAL;
            vertical=pose==SwordPose.Kind.VERTICAL;
        }
        boolean leap=move==SwordActions.Move.SONIC_LEAP;
        double sign=(strike%2==0)?1:-1;
        var out=new ArrayList<Point>(SAMPLES);
        for(int i=0;i<SAMPLES;i++){
            double t=i/(double)(SAMPLES-1);
            double theta=sign*(-.92+t*1.84);
            double f=radius*Math.cos(theta),right=0,up=0;
            if(horizontal){right=radius*Math.sin(theta);up=.10*Math.sin(theta);}
            else if(vertical){right=move.hits>1?.25*Math.sin(theta):0;up=.84*Math.sin(theta);}
            else if(leap){f=radius*(.40+.60*t);right=.07*Math.sin(t*Math.PI);up=.12*(t-.5);}
            else{right=radius*.64*Math.sin(theta);up=-.62*Math.sin(theta);}
            out.add(new Point(f,right,up));
        }
        return List.copyOf(out);
    }
}
