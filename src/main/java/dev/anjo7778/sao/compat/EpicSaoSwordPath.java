package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.SaoSwordPath;
import dev.anjo7778.sao.simulation.SaoSwordStance;
import dev.anjo7778.sao.simulation.SaoSwordTurn;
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
 * Preserve blade contact and physical movement; add bounded stepping,
 * free-arm counterbalance and model-root turns outside contact. */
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
        if(SaoSwordTurn.participates(skill,strike)){
            if(strike==SaoSwordTurn.after(skill))times.add(SaoSwordTurn.begin(path));
            else times.add(SaoSwordTurn.end(path));
        }
        float baseDuration=source.getClipTime();
        int stanceSamples=0,counterSamples=0,turnSamples=0;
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
            // Bake the exact prior upper-body clip first. Stance adjustments
            // affect only separate skeleton branches, never Root/Torso/Tool_R.
            Pose baked=new Pose(new java.util.HashMap<>());
            for(var name:tracks.keySet())
                baked.putJointData(name,JointTransform.interpolate(base.orElseEmpty(name),authored.orElseEmpty(name),blend));
            var bladeBefore=new OpenMatrix4f(matrix(rig,baked,TOOL));
            var stance=SaoSwordStance.sample(skill,strike,time);
            if(stepLeg(rig,baked,stance))stanceSamples++;
            if(counterArm(rig,baked,stance))counterSamples++;
            sameMatrix(bladeBefore,matrix(rig,baked,TOOL),"stance altered weapon joint");
            if(SaoSwordTurn.turning(skill,strike,time)){
                if(time>=path.pre()&&time<=path.contact())throw new IllegalStateException("Turn overlaps weapon contact");
                turnRoot(rig,baked,SaoSwordTurn.degrees(skill,strike,time));
                turnSamples++;
            }else sameMatrix(bladeBefore,matrix(rig,baked,TOOL),"turn changed verified contact or neutral pose");
            for(var e:tracks.entrySet())
                e.getValue().add(new Keyframe(time,baked.orElseEmpty(e.getKey())));
        }
        if(counterSamples<2||skill!=dev.anjo7778.sao.simulation.SwordActions.Skill.SONIC_LEAP&&stanceSamples<2)
            throw new IllegalStateException("Insufficient authored stance samples "+skill+" strike "+strike);
        if(SaoSwordTurn.participates(skill,strike)&&turnSamples<3)
            throw new IllegalStateException("Missing full-body turn samples "+skill+" strike "+strike);
        com.mojang.logging.LogUtils.getLogger().debug("SAO_AUTHORED_STANCE {} strike={} stepFrames={} counterFrames={} turnFrames={}",skill,strike+1,stanceSamples,counterSamples,turnSamples);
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
    private static void sameMatrix(OpenMatrix4f a,OpenMatrix4f b,String label){
        if(vec(a.toTranslationVector()).distance(vec(b.toTranslationVector()))>.0001f)
            throw new IllegalStateException(label+" (translation)");
        for(var axis:java.util.List.of(new Vector3f(1,0,0),new Vector3f(0,1,0),new Vector3f(0,0,1)))
            if(direction(a,axis).distance(direction(b,axis))>.0001f)throw new IllegalStateException(label+" (rotation)");
    }
    /** Rotate the entire rig around its existing pelvis/root position.
     * The rotation is baked into the same animation used by the renderer
     * and real collider, not an independent render-only sword or hit.
     * The normal damage interval has no additional root rotation. */
    private static void turnRoot(Armature rig,Pose pose,float degrees){
        var before=new OpenMatrix4f(matrix(rig,pose,"Root"));
        var weapon=new OpenMatrix4f(matrix(rig,pose,TOOL));
        var pivot=vec(before.toTranslationVector());
        var worldTurn=new Quaternionf().rotationY((float)Math.toRadians(degrees));
        var basis=physicalRotation(before);
        var delta=new Quaternionf(basis).conjugate().mul(worldTurn).mul(basis);
        var old=pose.orElseEmpty("Root").copy();
        old.rotation().set(delta.conjugate().mul(old.rotation()).normalize());
        pose.putJointData("Root",old);
        var rootAfter=matrix(rig,pose,"Root");
        var weaponAfter=matrix(rig,pose,TOOL);
        if(vec(rootAfter.toTranslationVector()).distance(pivot)>.0001f)
            throw new IllegalStateException("Authored turn moved the root pivot");
        var expected=worldTurn.transform(vec(weapon.toTranslationVector()).sub(pivot)).add(pivot);
        if(expected.distance(vec(weaponAfter.toTranslationVector()))>.002f)
            throw new IllegalStateException("Authored turn detached the weapon");
        for(var axis:java.util.List.of(new Vector3f(1,0,0),new Vector3f(0,1,0),new Vector3f(0,0,1))){
            var rootDirection=worldTurn.transform(direction(before,axis));
            var bladeDirection=worldTurn.transform(direction(weapon,axis));
            if(rootDirection.distance(direction(rootAfter,axis))>.001f
                ||bladeDirection.distance(direction(weaponAfter,axis))>.001f)
                throw new IllegalStateException("Authored turn did not rotate the full rig");
        }
    }
    /** Preserve an existing animated bone's local translation and scale,
     * and rotate its actual world-space direction toward the desired aim. */
    private static void rotateToward(Armature rig,Pose pose,String joint,Vector3f current,Vector3f desired){
        var basis=physicalRotation(matrix(rig,pose,joint));
        var worldTurn=new Quaternionf().rotationTo(new Vector3f(current).normalize(),new Vector3f(desired).normalize());
        var delta=new Quaternionf(basis).conjugate().mul(worldTurn).mul(basis);
        var old=pose.orElseEmpty(joint).copy();
        old.rotation().set(delta.conjugate().mul(old.rotation()).normalize());
        pose.putJointData(joint,old);
    }
    private static Vector3f ankle(Armature rig,Pose pose,String leg,float length){
        var m=matrix(rig,pose,leg);
        // The installed biped has no separate ankle joint. Its lower leg
        // extends along local +Y for the same length as the upper leg.
        return vec(m.toTranslationVector()).add(m.m10*length,m.m11*length,m.m12*length);
    }
    private static boolean stepLeg(Armature rig,Pose pose,SaoSwordStance.Frame f){
        if(Math.abs(f.lateral())+f.lift()+Math.abs(f.forward())<.0001f)return false;
        String side=f.rightFoot()?"_R":"_L",support=f.rightFoot()?"_L":"_R";
        String thigh="Thigh"+side,leg="Leg"+side,kneeName="Knee"+side;
        var supportMatrix=new OpenMatrix4f(matrix(rig,pose,"Leg"+support));
        var supportKnee=new OpenMatrix4f(matrix(rig,pose,"Knee"+support));
        var hip=pos(rig,pose,thigh);var knee=pos(rig,pose,leg);
        float lowerLength=Math.abs(rig.searchJointByName(leg).getLocalTransform().toTranslationVector().y);
        if(lowerLength<.25f||lowerLength>.50f)throw new IllegalStateException("Unexpected lower-leg bind length");
        var foot=ankle(rig,pose,leg,lowerLength);
        float l1=hip.distance(knee),l2=knee.distance(foot),max=(l1+l2)*.997f,min=Math.abs(l1-l2)+.008f;
        if(l1<.15f||l2<.15f||l1+l2>1.1f)throw new IllegalStateException("Unexpected sword leg proportions");
        Vector3f offset=new Vector3f(f.lateral(),f.lift(),-f.forward());
        Vector3f target=null;
        // Keep the original foot height during contact. Reduce the requested
        // movement if the original pose is near full leg extension.
        for(float scale=1;scale>=.03125f;scale*=.5f){
            var candidate=new Vector3f(foot).fma(scale,offset);
            float distance=candidate.distance(hip);
            if(distance>=min&&distance<=max){target=candidate;break;}
        }
        if(target==null||target.distance(foot)<.004f)return false;
        var axis=new Vector3f(target).sub(hip);
        float distance=axis.length();axis.div(distance);
        var pole=new Vector3f(knee).sub(hip);
        pole.fma(-pole.dot(axis),axis);
        if(pole.lengthSquared()<.000001f){
            pole.set(0,0,-1).fma(axis.z,axis);
            if(pole.lengthSquared()<.000001f)pole.set(1,0,0).fma(-axis.x,axis);
        }
        pole.normalize();
        float along=(l1*l1-l2*l2+distance*distance)/(2*distance);
        float bend=(float)Math.sqrt(Math.max(0,l1*l1-along*along));
        var desiredKnee=new Vector3f(hip).fma(along,axis).fma(bend,pole);
        var oldLeg=pose.orElseEmpty(leg).rotation();
        rotateToward(rig,pose,thigh,new Vector3f(knee).sub(hip),new Vector3f(desiredKnee).sub(hip));
        var actualKnee=pos(rig,pose,leg);
        rotateToward(rig,pose,leg,ankle(rig,pose,leg,lowerLength).sub(actualKnee),
            new Vector3f(target).sub(actualKnee));
        // Knee helper is a sibling of the shin in this rig; carry half the
        // shin's local adjustment to keep its joint skin from lagging.
        var shinDelta=new Quaternionf(pose.orElseEmpty(leg).rotation()).mul(new Quaternionf(oldLeg).conjugate());
        var helper=pose.orElseEmpty(kneeName).copy();
        helper.rotation().set(new Quaternionf().slerp(shinDelta,.5f).mul(helper.rotation()).normalize());
        pose.putJointData(kneeName,helper);
        var actual=ankle(rig,pose,leg,lowerLength);
        if(actual.distance(target)>.035f||actual.y<foot.y-.035f)
            throw new IllegalStateException("Sword stepping foot missed its bounded target");
        sameMatrix(supportMatrix,matrix(rig,pose,"Leg"+support),"support leg changed");
        sameMatrix(supportKnee,matrix(rig,pose,"Knee"+support),"support knee changed");
        return actual.distance(foot)>.004f;
    }
    private static boolean counterArm(Armature rig,Pose pose,SaoSwordStance.Frame f){
        if(f.counterbalance()<.001f)return false;
        // Aim the free arm toward a relaxed counterweight, not a second
        // weapon strike. Blend against its existing natural joint direction.
        var arm=pos(rig,pose,"Arm_L");var elbow=pos(rig,pose,"Hand_L");
        var initial=new Vector3f(elbow).sub(arm).normalize();
        var goal=new Vector3f(-.48f,-.78f,.29f).normalize();
        var desired=new Vector3f(initial).lerp(goal,f.counterbalance()*.62f);
        if(desired.lengthSquared()<.01f)return false;
        rotateToward(rig,pose,"Arm_L",initial,desired);
        var forearm=pos(rig,pose,"Tool_L").sub(pos(rig,pose,"Hand_L")).normalize();
        var lower=new Vector3f(forearm).lerp(new Vector3f(-.16f,-.42f,-.89f).normalize(),f.counterbalance()*.45f);
        if(lower.lengthSquared()>.01f)rotateToward(rig,pose,"Hand_L",forearm,lower);
        return initial.dot(desired.normalize())<.9999f;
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
