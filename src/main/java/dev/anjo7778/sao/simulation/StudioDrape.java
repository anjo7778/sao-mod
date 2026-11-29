package dev.anjo7778.sao.simulation;

import dev.anjo7778.sao.simulation.StudioShape.Point;
import dev.anjo7778.sao.simulation.StudioShape.Kind;
import dev.anjo7778.sao.simulation.StudioStyle.Shape;

/** Bounded continuous accessory deformation, in model pixels. A torso-local
 * conservative clearance volume follows the same contour as the skin.
 * These are visual contact constraints, not cloth-body or world physics. */
public final class StudioDrape {
    private StudioDrape(){}
    private static float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}
    private static float smooth(float t){t=clamp(t,0,1);return t*t*(3-2*t);}
    public static Point hair(Point rest,float length,float volume,StudioMotion.Frame frame){
        float d=Math.max(0,rest.y()+7.6f),w=smooth(d/13);
        float y=rest.y()<=-7.6f?rest.y():-7.6f+d*length;
        float x=rest.x()+Math.copySign(Math.max(0,Math.abs(rest.x())-3)*(volume-1),rest.x());
        return new Point(x+frame.side()*w*1.45f,y,rest.z()+(rest.z()>0?frame.back()*w*1.9f:0));
    }
    public static Point cloth(Point rest,Point fitted,StudioMotion.Frame frame){
        float w=smooth((rest.y()-1)/13);
        float front=rest.z()<0?.20f:1;
        return new Point(fitted.x()+frame.side()*w*.95f*front,fitted.y(),
            fitted.z()+frame.back()*w*1.8f*front);
    }
    /** Keep flowing ends outside the torso and a conservative shoulder proxy.
     * The reference point selects front/back/side so a strand doesn't suddenly
     * jump through the body when the head rotates. Anchors are handled by the
     * caller. This does not model an individual moving elbow or leg. */
    public static Point clearTorso(Point point,Point rest,Shape shape,float margin,boolean shoulders){
        float y=point.y();
        if(y<-.20f||y>12.25f)return point;
        float cy=clamp(y,0,12),edge=smooth((y+.20f)/.45f)*smooth((12.25f-y)/.45f);
        float pad=clamp(margin,.05f,1.0f);
        float side=Math.abs(StudioShape.point(shape,Kind.TORSO,4,cy,0).x())+pad;
        if(shoulders)side+=2.25f*(1-smooth((cy-1.25f)/3.75f));
        float front=StudioShape.point(shape,Kind.TORSO,clamp(point.x(),-4,4),cy,-2).z()-pad;
        float back=StudioShape.point(shape,Kind.TORSO,clamp(point.x(),-4,4),cy,2).z()+pad;
        if(Math.abs(point.x())>=side||point.z()<=front||point.z()>=back)return point;
        float sideDistance=side-Math.abs(point.x()),frontDistance=point.z()-front,backDistance=back-point.z();
        boolean lateral=Math.abs(rest.x())>side*.70f&&rest.z()>front*.80f&&rest.z()<back*.80f;
        float x=point.x(),z=point.z();
        if(lateral||Math.abs(rest.z())<.50f&&sideDistance<Math.min(frontDistance,backDistance)){
            float sign=rest.x()!=0?Math.signum(rest.x()):point.x()<0?-1:1;
            x+=clamp(sign*side-x,-6,6)*edge;
        }else{
            float target=rest.z()>0?back:rest.z()<0?front:backDistance<=frontDistance?back:front;
            z+=clamp(target-z,-6,6)*edge;
        }
        return new Point(x,y,z);
    }
}
