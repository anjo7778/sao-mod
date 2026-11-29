package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.SwordChoreography;
import org.joml.Quaternionf;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.TransformSheet;
import java.util.ArrayList;

/** Build a private immutable clip once at resource loading. Both Epic Fight
 * client animation and actual collider sample this same clip. No client-only
 * attack pose override, additional damage timer or redistributed dependency asset. */
final class EpicSwordChoreography {
    private EpicSwordChoreography(){}
    static AnimationClip extend(AnimationClip source,SwordChoreography profile,float pre,float contact){
        float duration=source.getClipTime(),lead=profile.lead(),tail=profile.tail();
        if(!Float.isFinite(duration)||duration<=0||pre<0||contact<pre||contact>duration)
            throw new IllegalStateException("Invalid base attack duration");
        var out=new AnimationClip();
        for(var entry:source.getJointTransforms().entrySet()){
            var name=entry.getKey();var sheet=entry.getValue();var keys=sheet.getKeyframes();
            if(keys.length<2)throw new IllegalStateException("Missing base attack track "+name);
            var frames=new ArrayList<Keyframe>();
            var first=sheet.getInterpolatedTransform(0);
            var last=sheet.getInterpolatedTransform(duration);
            if(lead>0){
                frames.add(new Keyframe(0,first.copy()));
                frames.add(new Keyframe(lead*.38f,accent(first,profile.windup().get(name),1)));
                frames.add(new Keyframe(lead*.72f,accent(first,profile.windup().get(name),.55f)));
            }
            // Keep every original keyframe and the complete collider trajectory.
            for(var k:keys)frames.add(new Keyframe(k.time()+lead,k.transform().copy()));
            float end=duration+lead;
            if(frames.getLast().time()<end)frames.add(new Keyframe(end,last.copy()));
            frames.add(new Keyframe(end+tail*.45f,accent(last,profile.followThrough().get(name),1)));
            frames.add(new Keyframe(end+tail,last.copy()));
            out.addJointTransform(name,new TransformSheet(frames));
        }
        out.setClipTime(duration+lead+tail);
        out.bakeKeyframes();
        // Assert actual loaded joint data (including tool transforms) is
        // unchanged throughout the original damage window, not just its IDs.
        for(int i=0;i<=8;i++){
            float time=pre+(contact-pre)*i/8f;
            var expected=source.getPoseInTime(time);var actual=out.getPoseInTime(time+lead);
            for(String name:expected.getJointTransformData().keySet()){
                var a=expected.get(name);var b=actual.get(name);
                if(b==null||Math.abs(a.rotation().dot(b.rotation()))<.9999f
                    ||distance(a,b)>.0001f)throw new IllegalStateException("Choreography changed contact joint "+name);
            }
        }
        return out;
    }
    private static double distance(JointTransform a,JointTransform b){
        var p=a.translation();var q=b.translation();
        return Math.sqrt(Math.pow(p.x-q.x,2)+Math.pow(p.y-q.y,2)+Math.pow(p.z-q.z,2));
    }
    private static JointTransform accent(JointTransform source,SwordChoreography.Rotation r,float weight){
        var t=source.copy();if(r==null)return t;
        float f=(float)Math.PI/180*weight;
        t.rotation().mul(new Quaternionf().rotationXYZ(r.x()*f,r.y()*f,r.z()*f)).normalize();
        return t;
    }
}
