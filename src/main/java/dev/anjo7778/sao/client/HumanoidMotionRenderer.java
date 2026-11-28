package dev.anjo7778.sao.client;

import dev.anjo7778.sao.entity.CityNpc;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.HumanoidMotion;
import dev.anjo7778.sao.simulation.DefensiveMotion;
import dev.anjo7778.sao.simulation.SwordPose;
import dev.anjo7778.sao.simulation.HumanoidMotion.Joint;
import dev.anjo7778.sao.simulation.HumanoidMotion.Pose;
import dev.anjo7778.sao.simulation.WeaponRules;
import dev.anjo7778.sao.world.WeaponItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.UseAnim;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/** Native character animation graph. Locomotion owns the body, authored
 * combat owns its active layer, and menu gestures can own the free hand.
 * These are visual transforms only: entity collision and movement remain server-owned. */
public final class HumanoidMotionRenderer {
    private static final Map<LivingEntity,HumanoidMotion.Controller> ACTORS=new WeakHashMap<>();
    private static final Map<LivingEntity,dev.anjo7778.sao.simulation.LimbBends.Controller> FLEXION=new WeakHashMap<>();
    private HumanoidMotionRenderer(){}

    public static boolean enabled(LivingEntity actor){
        if(dev.anjo7778.sao.compat.CombatBackend.playerUsesEpicFight(actor))return false;
        if(actor instanceof CityNpc)return actor.isAlive();
        var c=Minecraft.getInstance();var s=ProfileNetwork.clientSnapshot();
        return actor==c.player&&actor.isAlive()&&!actor.isSpectator()&&s!=null&&s.available()&&s.owner().equals(actor.getUUID());
    }
    public static HumanoidMotion.Mode mode(LivingEntity actor){
        var c=ACTORS.get(actor);return c==null?null:c.mode();
    }
    /** Returns whether a sword action owns the pose this frame. */
    public static boolean apply(PlayerModel<?> model,LivingEntity actor,float partial,float headYaw,float headPitch){
        if(!enabled(actor))return false;
        Pose base=sample(actor,partial);
        Pose combat=SwordPoseRenderer.overlay(base,actor,partial);
        Pose pose=combat!=null?combat:interactions(base,actor,partial,headYaw,headPitch);
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        boolean sword=WeaponItems.classify(actor.getMainHandItem())==WeaponRules.Family.SWORD;
        var bends=dev.anjo7778.sao.simulation.LimbBends.gait(mode(actor),base,sword,left);
        bends=FLEXION.computeIfAbsent(actor,a->new dev.anjo7778.sao.simulation.LimbBends.Controller()).update(actor.tickCount,bends,partial);
        if(combat!=null)bends=dev.anjo7778.sao.simulation.LimbBends.combat(bends,SwordPoseRenderer.frame(actor,partial),left,actor.onGround());
        var dodge=SwordPoseRenderer.dodgeDirection(actor);
        if(dodge!=null&&combat!=null){
            int age=SwordPose.age(SwordPoseRenderer.stamp(actor),actor.level().getGameTime());
            var frame=DefensiveMotion.evade(base,bends,dodge,age+partial);
            pose=frame.pose();bends=frame.bends();
        }
        var reaction=SwordPoseRenderer.reaction(actor);
        if(reaction!=null){
            var frame=DefensiveMotion.react(pose,bends,reaction,partial);
            pose=frame.pose();bends=frame.bends();
        }
        write(model,pose,headYaw,headPitch);
        ArticulatedRig.bind(model,actor,bends);
        return combat!=null||reaction!=null;
    }
    /** Shared by third-person models, first-person sword transforms and camera sway. */
    public static Pose sample(LivingEntity actor,float partial){
        double dx=actor.getX()-actor.xo,dz=actor.getZ()-actor.zo,dy=actor.getY()-actor.yo;
        // Ignore teleport/interpolation spikes instead of playing a sudden sprint.
        if(dx*dx+dz*dz>1.44){dx=0;dz=0;}
        if(Math.abs(dy)>1.2)dy=0;
        double yaw=Math.toRadians(actor instanceof CityNpc?actor.yBodyRot:actor.getYRot());
        boolean sword=WeaponItems.classify(actor.getMainHandItem())==WeaponRules.Family.SWORD;
        boolean left=actor.getMainArm()==HumanoidArm.LEFT;
        var input=new HumanoidMotion.Input(-Math.sin(yaw)*dx+Math.cos(yaw)*dz,
            Math.cos(yaw)*dx+Math.sin(yaw)*dz,dy,actor.onGround(),actor.isSprinting(),actor.isCrouching(),
            actor.isSwimming(),actor.onClimbable(),actor.getPose()==net.minecraft.world.entity.Pose.SWIMMING&&!actor.isSwimming(),
            actor.isPassenger(),actor.isSleeping(),actor.isFallFlying(),sword,left);
        var graph=ACTORS.computeIfAbsent(actor,a->new HumanoidMotion.Controller());
        return graph.update(actor.tickCount,input,partial);
    }
    public static double phase(LivingEntity actor){var c=ACTORS.get(actor);return c==null?0:c.phase();}
    private static Pose interactions(Pose base,LivingEntity actor,float partial,float yaw,float pitch){
        Joint right=base.rightArm(),left=base.leftArm(),body=base.body();
        if(actor.isUsingItem()){
            boolean main=actor.getUsedItemHand()==InteractionHand.MAIN_HAND;
            boolean r=(actor.getMainArm()==HumanoidArm.RIGHT)==main;
            UseAnim use=actor.getUseItem().getUseAnimation();
            Joint hand;
            float y=(float)Math.toRadians(yaw),x=(float)Math.toRadians(pitch);
            if(use==UseAnim.BOW||use==UseAnim.CROSSBOW){
                right=new Joint(-1.47f+x,-.2f+y,.12f);
                left=new Joint(-1.47f+x,.2f+y,-.12f);
                body=body.blend(new Joint(.05f,r?-.21f:.21f,0),.7f);
                return new Pose(body,right,left,base.rightLeg(),base.leftLeg(),base.bob(),base.hipBack());
            }else if(use==UseAnim.BLOCK)hand=new Joint(-1.02f+x*.25f,r?-.40f:.40f,r?.20f:-.20f);
            else if(use==UseAnim.EAT||use==UseAnim.DRINK){
                float rhythm=(float)Math.sin((actor.tickCount+partial)*.72)*.10f;
                hand=new Joint(-1.28f+x*.3f+rhythm,r?-.34f:.34f,r?.16f:-.16f);
            }else if(use==UseAnim.SPEAR)hand=new Joint(-2.35f+x*.45f,0,r?.14f:-.14f);
            else hand=new Joint(-1.0f+x*.35f,r?-.14f:.14f,r?.11f:-.11f);
            if(r)right=hand;else left=hand;
        }else if(actor.swinging){
            // Tool use/work has a dedicated shoulder-driven stroke; sword
            // combat takes precedence and never uses the vanilla arm swing.
            float t=Math.max(0,Math.min(1,actor.getAttackAnim(partial)));
            float stroke=(float)Math.sin(t*Math.PI);
            boolean r=actor.getMainArm()==HumanoidArm.RIGHT;
            Joint hand=new Joint(-.45f-1.65f*stroke,r?-.17f:.17f,r?.15f:-.15f);
            if(r)right=right.blend(hand,stroke);else left=left.blend(hand,stroke);
            body=body.blend(new Joint(.18f,r?-.18f:.18f,0),stroke*.45f);
        }
        return new Pose(body,right,left,base.rightLeg(),base.leftLeg(),base.bob(),base.hipBack());
    }
    private static void set(ModelPart part,Joint joint){
        part.xRot=joint.x();part.yRot=joint.y();part.zRot=joint.z();
    }
    private static Vector3f rotate(float x,float y,float z,Joint r){
        return new Vector3f(x,y,z).rotateX(r.x()).rotateY(r.y()).rotateZ(r.z());
    }
    private static void attach(ModelPart part,ModelPart body,Joint rotation){
        Vector3f offset=rotate(part.x,part.y,part.z,rotation);
        part.x=body.x+offset.x;part.y=body.y+offset.y;part.z=body.z+offset.z;
    }
    private static void write(PlayerModel<?> m,Pose pose,float yaw,float pitch){
        // Always reset the shared baked model before applying this actor's frame.
        m.body.resetPose();m.head.resetPose();m.hat.resetPose();
        m.rightArm.resetPose();m.leftArm.resetPose();m.rightLeg.resetPose();m.leftLeg.resetPose();
        Joint body=pose.body();
        Vector3f hip=rotate(0,12,0,body);
        m.body.y=12+pose.bob()-hip.y;
        m.body.z=pose.hipBack()-hip.z;
        m.body.x=-hip.x;set(m.body,body);
        attach(m.head,m.body,body);
        m.head.yRot=(float)Math.toRadians(Math.max(-85,Math.min(85,yaw)));
        m.head.xRot=(float)Math.toRadians(Math.max(-85,Math.min(85,pitch)));
        m.hat.copyFrom(m.head);
        attach(m.rightArm,m.body,body);attach(m.leftArm,m.body,body);
        set(m.rightArm,pose.rightArm());set(m.leftArm,pose.leftArm());
        m.rightLeg.y+=pose.bob();m.leftLeg.y+=pose.bob();
        m.rightLeg.z+=pose.hipBack();m.leftLeg.z+=pose.hipBack();
        set(m.rightLeg,pose.rightLeg());set(m.leftLeg,pose.leftLeg());
        // PlayerModel copies jacket, sleeves, and trouser layers after super.setupAnim.
    }
}
