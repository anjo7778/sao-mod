package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.SaoSwordPath;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Matrix3f;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.TransformSheet;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Two-bone arm solve against the installed biped skeleton. The authored
 * weapon trajectory is baked into the actual animation used by rendering
 * AND Epic Fight's weapon collider. No detached visual blade or fake damage.
 * The base dependency supplies a grounded lower-body stance only. */
final class EpicSaoSwordPath {
    private EpicSaoSwordPath(){}
    private static final String ARM="Arm_R",HAND="Hand_R",TOOL="Tool_R";
    static synchronized AnimationClip build(AnimationClip source,Armature rig,dev.anjo7778.sao.simulation.SwordActions.Skill skill,int strike){
        verifyRotationConvention();
        var path=SaoSwordPath.get(skill,strike);
        if(path==null)throw new IllegalArgumentException("Missing authored sword path");
        var tracks=new LinkedHashMap<String,ArrayList<Keyframe>>();
        for(int i=0;i<rig.getJointNumber();i++){
            var joint=rig.searchJointById(i);
            if(joint!=null)tracks.put(joint.getName(),new ArrayList<>());
        }
        var times=new java.util.TreeSet<Float>();
        int count=(int)Math.ceil(path.duration()*60);
        for(int i=0;i<=count;i++)times.add(path.duration()*i/count);
        times.add(path.pre());times.add(path.contact());times.add((path.pre()+path.contact())*.5f);
        float baseDuration=source.getClipTime();
        for(float time:times){
            // Keep the lower-body movement from the verified stance/dash;
            // replace the upper-body attack rather than overlaying its old swing.
            Pose base=source.getPoseInTime(Math.min(baseDuration,time/path.duration()*baseDuration));
            Pose authored=new Pose(new java.util.HashMap<>(base.getJointTransformData()));
            frame(rig,authored,SaoSwordPath.sampleLinked(skill,strike,time));
            // Only the beginning and end of the entire technique blend
            // back to the installed stance. Intermediate clips keep their
            // authored preparation and recovery through the real link.
            float entry=strike==0?time/.095f:1f;
            float exit=strike==skill.move.hits-1?(path.duration()-time)/.095f:1f;
            float blend=smooth(Math.min(entry,exit));
            // Exact authored contact pose, smoothly linked to original stance outside it.
            if(time>=path.pre()&&time<=path.contact())blend=1;
            for(var e:tracks.entrySet()){
                String name=e.getKey();
                var key=JointTransform.interpolate(base.orElseEmpty(name),authored.orElseEmpty(name),blend);
                e.getValue().add(new Keyframe(time,key));
            }
        }
        var out=new AnimationClip();
        for(var e:tracks.entrySet())out.addJointTransform(e.getKey(),new TransformSheet(e.getValue()));
        out.setClipTime(path.duration());out.bakeKeyframes();
        verify(rig,out,path);
        return out;
    }
    private static float smooth(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    private static Vector3f vec(Vec3f v){return new Vector3f(v.x,v.y,v.z);}
    private static Vector3f pos(Armature rig,Pose pose,String joint){
        return vec(matrix(rig,pose,joint).toTranslationVector());
    }
    private static OpenMatrix4f matrix(Armature rig,Pose pose,String joint){
        var j=rig.searchJointByName(joint);
        if(j==null)throw new IllegalStateException("SAO sword rig lacks "+joint);
        return rig.getBoundTransformFor(pose,j);
    }
    /** OpenMatrix4f uses column-major multiplication but its quaternion
     * conversion represents the inverse of a JOML active rotation. Read
     * the actual matrix axes, not the dependency's stored quaternion.
     * No dependency-global vector/quaternion scratch storage here. */
    private static Vector3f direction(OpenMatrix4f m,Vector3f local){
        return new Vector3f(
            m.m00*local.x+m.m10*local.y+m.m20*local.z,
            m.m01*local.x+m.m11*local.y+m.m21*local.z,
            m.m02*local.x+m.m12*local.y+m.m22*local.z).normalize();
    }
    private static Quaternionf physicalRotation(OpenMatrix4f m){
        var x=new Vector3f(m.m00,m.m01,m.m02).normalize();
        var y=new Vector3f(m.m10,m.m11,m.m12);
        y.fma(-y.dot(x),x).normalize();
        var z=new Vector3f(x).cross(y).normalize();
        if(z.dot(m.m20,m.m21,m.m22)<=0)throw new IllegalStateException("Unexpected reflected sword arm basis");
        return new Quaternionf().setFromNormalized(new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z)).normalize();
    }
    private static JointTransform stored(Quaternionf active){
        return JointTransform.rotation(new Quaternionf(active).conjugate().normalize());
    }
    private static void verifyRotationConvention(){
        var rotation=new Quaternionf().rotationXYZ(.29f,-.73f,.41f);
        var matrix=stored(rotation).toMatrix();
        for(var axis:java.util.List.of(new Vector3f(1,0,0),new Vector3f(0,1,0),new Vector3f(0,0,-1))){
            var expected=rotation.transform(new Vector3f(axis));
            if(direction(matrix,axis).dot(expected)<.99999f)
                throw new IllegalStateException("Epic Fight quaternion storage convention changed");
        }
        if(Math.abs(physicalRotation(matrix).dot(rotation))<.99999f)
            throw new IllegalStateException("Epic Fight matrix basis round trip failed");
    }
    private static Quaternionf basis(Armature rig,Pose pose,String name){
        pose.putJointData(name,JointTransform.empty());
        return physicalRotation(matrix(rig,pose,name));
    }
    private static void aimBone(Armature rig,Pose pose,String joint,String child,Vector3f desired){
        var q=basis(rig,pose,joint);
        var current=pos(rig,pose,child).sub(pos(rig,pose,joint)).normalize();
        var worldTurn=new Quaternionf().rotationTo(current,desired);
        var local=new Quaternionf(q).conjugate().mul(worldTurn).mul(q).normalize();
        pose.putJointData(joint,stored(local));
        var actual=pos(rig,pose,child).sub(pos(rig,pose,joint)).normalize();
        if(actual.dot(desired)<.999f)throw new IllegalStateException("Sword arm aim mismatch "+joint+" expected="+desired+" actual="+actual);
    }
    private static void aimTool(Armature rig,Pose pose,Vector3f blade,Vector3f normal){
        // Weapon geometry and the installed sword collider both extend along -Z.
        var q=basis(rig,pose,TOOL);
        var z=new Vector3f(blade).negate().normalize();
        var x=new Vector3f(normal).cross(z).normalize();
        var y=new Vector3f(z).cross(x).normalize();
        var desired=new Quaternionf().setFromNormalized(new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z)).normalize();
        pose.putJointData(TOOL,stored(new Quaternionf(q).conjugate().mul(desired).normalize()));
    }
    private static void frame(Armature rig,Pose pose,SaoSwordPath.Frame f){
        var blade=new Vector3f(f.x(),f.y(),f.z()).normalize();
        pose.putJointData("Torso",stored(new Quaternionf().rotationY(f.yaw()*.28f)));
        pose.putJointData("Chest",stored(new Quaternionf().rotationY(f.yaw()*.72f)));
        pose.putJointData("Head",stored(new Quaternionf().rotationY(-f.yaw()*.9f)));
        pose.putJointData("Shoulder_R",JointTransform.empty());
        pose.putJointData(ARM,JointTransform.empty());
        pose.putJointData(HAND,JointTransform.empty());
        pose.putJointData(TOOL,JointTransform.empty());
        pose.putJointData("Elbow_R",JointTransform.empty());
        Vector3f shoulder=pos(rig,pose,ARM),elbowRest=pos(rig,pose,HAND),wristRest=pos(rig,pose,TOOL);
        float l1=shoulder.distance(elbowRest),l2=elbowRest.distance(wristRest);
        if(l1<.1f||l2<.1f||l1+l2>.9f)throw new IllegalStateException("Unexpected biped arm lengths");
        Vector3f wrist=new Vector3f(shoulder).add(-.13f,-.12f,-.045f).fma(.43f,blade);
        float levelWeight=f.levelWeight();
        if(levelWeight>=1)wrist.y=1.30f;
        else if(levelWeight>0)wrist.y+=(1.30f-wrist.y)*levelWeight;
        Vector3f offset=new Vector3f(wrist).sub(shoulder);
        float max=(l1+l2)*.97f,min=Math.abs(l1-l2)+.025f;
        // For a horizontal cut preserve the exact hand height when limiting reach.
        if(levelWeight>0&&Math.abs(offset.y)<max){
            float radial=(float)Math.sqrt(max*max-offset.y*offset.y),xz=(float)Math.hypot(offset.x,offset.z);
            if(xz>radial){
                float factor=levelWeight>=1?radial/xz:1+(radial/xz-1)*levelWeight;
                offset.x*=factor;offset.z*=factor;
            }
        }
        float d=Math.max(min,Math.min(max,offset.length()));
        Vector3f axis=new Vector3f(offset).normalize();
        Vector3f pole=new Vector3f(.7f,-.65f,.35f);
        pole.fma(-pole.dot(axis),axis);
        if(pole.lengthSquared()<.001f)pole.set(1,0,0).fma(-axis.x,axis);
        pole.normalize();
        float a=(l1*l1-l2*l2+d*d)/(2*d),h=(float)Math.sqrt(Math.max(0,l1*l1-a*a));
        Vector3f elbow=new Vector3f(shoulder).fma(a,axis).fma(h,pole);
        Vector3f end=new Vector3f(shoulder).fma(d,axis);
        aimBone(rig,pose,ARM,HAND,new Vector3f(elbow).sub(shoulder).normalize());
        aimBone(rig,pose,HAND,TOOL,new Vector3f(end).sub(elbow).normalize());
        aimTool(rig,pose,blade,new Vector3f(f.planeX(),f.planeY(),0));
        var actualWrist=pos(rig,pose,TOOL);
        if(actualWrist.distance(end)>.035f)throw new IllegalStateException("Authored wrist escaped arm solve: levelWeight="+levelWeight
            +" expected="+end+" actual="+actualWrist+" distance="+actualWrist.distance(end));
    }
    private static void verify(Armature rig,AnimationClip clip,SaoSwordPath path){
        Vector3f start=null,end=null;
        float minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE;
        for(int i=0;i<=8;i++){
            float t=path.pre()+(path.contact()-path.pre())*i/8;
            var pose=clip.getPoseInTime(t);var m=matrix(rig,pose,TOOL);
            var blade=direction(m,new Vector3f(0,0,-1));
            var expected=path.sample(t);
            if(blade.dot(expected.x(),expected.y(),expected.z())<.96f)
                throw new IllegalStateException("Blade direction differs from authored "+path.plane()+" at "+t);
            var tip=vec(m.toTranslationVector()).fma(.94f,blade);
            if(i==0)start=new Vector3f(tip);
            if(i==8)end=new Vector3f(tip);
            minY=Math.min(minY,tip.y);maxY=Math.max(maxY,tip.y);
            if(i==4&&tip.z>-.85f)throw new IllegalStateException("Blade fails to reach forward at contact");
        }
        if(path.plane()==SaoSwordPath.Plane.HORIZONTAL&&(maxY-minY>.20f||Math.abs(end.x-start.x)<1.25f))
            throw new IllegalStateException("Horizontal tip does not trace a level sweep");
        if(path.plane()!=SaoSwordPath.Plane.HORIZONTAL&&Math.abs(end.y-start.y)<1.05f)
            throw new IllegalStateException("Vertical/diagonal tip has no meaningful rise/fall");
        if(path.plane().diagonal()&&Math.abs(end.x-start.x)<.70f)
            throw new IllegalStateException("Diagonal tip is not diagonal");
    }
}
