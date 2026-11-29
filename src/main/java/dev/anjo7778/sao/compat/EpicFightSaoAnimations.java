package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.EpicSkillPlan;
import dev.anjo7778.sao.simulation.SaoSwordPath;
import dev.anjo7778.sao.simulation.SaoSwordMotion;
import dev.anjo7778.sao.simulation.SaoAnimationTimeline;
import yesman.epicfight.api.animation.Pose;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.world.EpicFightSkillBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.property.AnimationProperty.AttackPhaseProperty;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Registers unique strikes with authored upper-body blade paths for every
 * sword technique. The same baked clip drives the real collider. */
public final class EpicFightSaoAnimations {
    private static final EnumMap<Skill,List<AnimationAccessor<SkillStrike>>> SKILLS=new EnumMap<>(Skill.class);
    private EpicFightSaoAnimations(){}
    public static void register(AnimationManager.AnimationRegistryEvent event){
        event.newBuilder("sao",builder->{
            SKILLS.clear();
            for(var plan:EpicSkillPlan.all()){
                var clips=new ArrayList<AnimationAccessor<SkillStrike>>();
                for(int i=0;i<plan.strikes().size();i++){
                    final int strike=i;
                    clips.add(builder.nextAccessor(plan.animationPath(i),a->new SkillStrike(a,plan,strike)));
                }
                SKILLS.put(plan.skill(),List.copyOf(clips));
            }
            ImportedMotionLab.register(builder);
        });
    }
    public static AnimationAccessor<SkillStrike> get(Skill skill){return get(skill,0);}
    public static AnimationAccessor<SkillStrike> get(Skill skill,int strike){
        var clips=SKILLS.get(skill);return clips==null||strike<0||strike>=clips.size()?null:clips.get(strike);
    }
    public static boolean owns(ResourceLocation id){return id!=null&&id.getNamespace().equals("sao")&&id.getPath().startsWith("skills/");}

    public static final class SkillStrike extends AttackAnimation {
        private final Skill skill;
        private final int strike;
        private final String hash;
        private final EpicSkillPlan.Strike spec;
        private final SaoSwordPath path;
        private final SaoAnimationTimeline timeline;
        private float authoredDuration;
        private boolean nativeAuthored;
        SkillStrike(AnimationAccessor<SkillStrike> id,EpicSkillPlan plan,int strike){
            this(id,plan.skill(),strike,plan.strikes().get(strike),SaoSwordPath.get(plan.skill(),strike));
        }
        private SkillStrike(AnimationAccessor<SkillStrike> id,Skill skill,int strike,EpicSkillPlan.Strike spec,SaoSwordPath path){
            this(id,skill,strike,spec,path,path==null?null:SaoAnimationTimeline.strike(path));
        }
        private SkillStrike(AnimationAccessor<SkillStrike> id,Skill skill,int strike,EpicSkillPlan.Strike spec,
                            SaoSwordPath path,SaoAnimationTimeline timeline){
            super(.10f,timeline==null?spec.clip().antic:timeline.anticipationSeconds(),
                timeline==null?spec.clip().pre:timeline.windupSeconds(),
                timeline==null?spec.clip().contact:timeline.contactEndSeconds(),
                timeline==null?spec.clip().recovery:timeline.recoveryEndSeconds(),
                InteractionHand.MAIN_HAND,null,Armatures.BIPED.get().toolR,
                SaoSwordMotion.hasNativeClip(skill)?SaoSwordMotion.nativeAssetPath(skill,strike):"epicfight:biped/combat/"+spec.clip().asset,Armatures.BIPED);
            this.accessor=id;
            this.skill=skill;this.strike=strike;this.spec=spec;this.path=path;this.timeline=timeline;
            this.hash=getFileHash(getLocation());
            addProperty(AttackPhaseProperty.DAMAGE_MODIFIER,ValueModifier.multiplier(spec.damage()));
        }
        @Override public void loadAnimation(){
            super.loadAnimation();
            if(path!=null){
                if(SaoSwordMotion.hasNativeClip(skill)){
                    // Original native clips; not modified stock swings.
                    if(Math.abs(animationClip.getClipTime()-timeline.durationSeconds())>.001f)
                        throw new IllegalStateException(skill+" authored asset duration mismatch");
                    // The pinned loader deliberately prunes non-collider joints on
                    // a dedicated server. Require full coverage on the client and
                    // the complete weapon ancestry on both sides.
                    for(String joint:List.of("Root","Torso","Chest","Shoulder_R","Arm_R","Hand_R","Tool_R"))
                        if(!animationClip.hasJointTransform(joint))
                            throw new IllegalStateException(skill+" authored asset missing collider joint "+joint);
                    if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)
                        for(int i=0;i<Armatures.BIPED.get().getJointNumber();i++){
                            var joint=Armatures.BIPED.get().searchJointById(i);
                            if(joint!=null&&!animationClip.hasJointTransform(joint.getName()))
                                throw new IllegalStateException(skill+" authored asset missing "+joint.getName());
                        }
                    EpicSaoSwordPath.verify(Armatures.BIPED.get(),animationClip,path);
                    nativeAuthored=true;
                    com.mojang.logging.LogUtils.getLogger().info("SAO_NATIVE_AUTHORED_{}_OK strike={}",skill.name(),strike+1);
                }else animationClip=EpicSaoSwordPath.build(animationClip,Armatures.BIPED.get(),skill,strike);
                authoredDuration=animationClip.getClipTime();
            }
            if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)
                EpicSaoSwordVisuals.install(this,skill,timeline==null?spec.clip().pre:timeline.windupSeconds(),timeline==null?spec.clip().contact:timeline.contactEndSeconds());
        }
        public boolean authored(){return authoredDuration>0;}
        public boolean nativeAuthored(){return nativeAuthored;}
        @Override public String getFileHash(){return hash;}
        @Override public float getPlaySpeed(LivingEntityPatch<?> actor,DynamicAnimation animation){return .90f;}
        // In these native assets Root translation is a local pelvis weight
        // shift, NOT physical root travel. The server owns the separate step.
        // Default Epic Fight root correction erases X/Z and its link correction
        // adds the stock Z track back; both would desynchronize the feet.
        @Override public void correctRootJoint(DynamicAnimation animation,Pose pose,LivingEntityPatch<?> actor,float time,float partialTicks){
            if(!SaoSwordMotion.hasNativeClip(skill))super.correctRootJoint(animation,pose,actor,time,partialTicks);
        }
        @Override public void correctRawZCoord(LivingEntityPatch<?> actor,Pose pose,float time){
            if(!SaoSwordMotion.hasNativeClip(skill))super.correctRawZCoord(actor,pose,time);
        }
        @Override protected Vec3 getCoordVector(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){return Vec3.ZERO;}
        @Override protected int getMaxStrikes(LivingEntityPatch<?> actor,Phase phase){return 1;}
        @Override protected void attackTick(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){
            if(actor.getOriginal() instanceof ServerPlayer p&&EpicFightSkillBridge.canCollide(p,skill,strike)){
                super.attackTick(actor,animation);
                EpicFightSkillBridge.afterCollider(p,skill,strike);
            }
        }
        @Override public void end(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> next,boolean natural){
            // stopPlaying/terminate can also call end(true); only a fully elapsed clip counts.
            var player=actor.getAnimator().getPlayerFor(this.getAccessor());
            boolean finished=natural&&player!=null&&!player.getAnimation().get().isLinkAnimation()
                &&player.getElapsedTime()>=getTotalTime()-.0001f;
            super.end(actor,next,natural);
            if(actor.getOriginal() instanceof ServerPlayer p)EpicFightSkillBridge.animationEnded(p,skill,strike,finished);
        }
    }
}
