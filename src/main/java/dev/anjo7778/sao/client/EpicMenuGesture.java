package dev.anjo7778.sao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;

import java.util.HashMap;

/** Local visual overlay of the original SAO summon gesture on Epic Fight's
 * actual armature. The animator's pose is never mutated; armor, hand and skin
 * layers consume the same transformed skeleton. No attack/movement authority. */
public final class EpicMenuGesture {
    private EpicMenuGesture(){}
    private static final class Evidence {
        int frames;Vec3f first;double motion;
        void clear(){frames=0;first=null;motion=0;}
        void sample(Vec3f p){
            frames++;
            if(first==null)first=new Vec3f(p.x,p.y,p.z);
            else motion=Math.max(motion,Math.sqrt(Math.pow(p.x-first.x,2)+Math.pow(p.y-first.y,2)+Math.pow(p.z-first.z,2)));
        }
    }
    private static final Evidence THIRD=new Evidence(),FIRST=new Evidence();
    public static void resetEvidence(){THIRD.clear();FIRST.clear();}
    public static int frames(boolean first){return (first?FIRST:THIRD).frames;}
    public static double motion(boolean first){return (first?FIRST:THIRD).motion;}
    private static String suffix(LivingEntity actor){
        var arm=MenuGesture.freeArm(actor);
        return arm==null?null:arm==HumanoidArm.RIGHT?"_R":"_L";
    }
    private static float smooth(float x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    public static Pose apply(LivingEntity actor,Armature armature,Pose original,float partial){
        if(actor==null||actor!=Minecraft.getInstance().player||actor.isUsingItem())return original;
        float t=MenuGesture.progress(partial);
        String side=suffix(actor);
        if(t<0||side==null||armature.searchJointByName("Arm"+side)==null||armature.searchJointByName("Hand"+side)==null)return original;
        // Raise, sweep down, return. Blend only the actual free arm; the
        // equipped sword remains on its original hand and on Epic Fight's rig.
        float weight=smooth(t/.14f)*smooth((1-t)/.18f);
        float lift=-MenuGesture.armPitch(t);
        float handed=side.equals("_R")?1:-1;
        var pose=new Pose(new HashMap<>(original.getJointTransformData()));
        blend(pose,armature,"Shoulder"+side,new Quaternionf(),weight);
        blend(pose,armature,"Arm"+side,new Quaternionf().rotationXYZ(lift,handed*.08f,handed*.12f),weight);
        blend(pose,armature,"Hand"+side,new Quaternionf().rotationXYZ(.30f*smooth(lift/.8f),handed*.08f,0),weight);
        return pose;
    }
    private static void blend(Pose pose,Armature armature,String name,Quaternionf rotation,float weight){
        if(armature.searchJointByName(name)==null)return;
        var old=pose.orElseEmpty(name);
        var desired=old.copy();
        desired.rotation().set(rotation);
        pose.putJointData(name,JointTransform.interpolate(old,desired,weight));
    }
    public static void record(LivingEntity actor,Armature armature,OpenMatrix4f[] matrices,boolean first){
        LocalTestCapture.gestureRendered();
        // Only collect joint motion metrics while running the graphical probe.
        if(!Boolean.getBoolean("sao.epicFightProbe"))return;
        String side=suffix(actor);if(side==null||matrices==null)return;
        var joint=armature.searchJointByName("Hand"+side);
        if(joint==null||joint.getId()>=matrices.length||matrices[joint.getId()]==null)return;
        (first?FIRST:THIRD).sample(matrices[joint.getId()].toTranslationVector());
    }
}
