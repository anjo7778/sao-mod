package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.EpicSkillPlan;
import dev.anjo7778.sao.simulation.SaoSwordPath;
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
        private float authoredDuration;
        private boolean nativeAuthored;
        SkillStrike(AnimationAccessor<SkillStrike> id,EpicSkillPlan plan,int strike){
            this(id,plan.skill(),strike,plan.strikes().get(strike),SaoSwordPath.get(plan.skill(),strike));
        }
        private SkillStrike(AnimationAccessor<SkillStrike> id,Skill skill,int strike,EpicSkillPlan.Strike spec,SaoSwordPath path){
            super(.10f,path==null?spec.clip().antic:path.pre()*.5f,path==null?spec.clip().pre:path.pre(),
                path==null?spec.clip().contact:path.contact(),path==null?spec.clip().recovery:path.recovery(),
                InteractionHand.MAIN_HAND,null,Armatures.BIPED.get().toolR,
                skill==Skill.HORIZONTAL?"sao:biped/combat/horizontal_authored":"epicfight:biped/combat/"+spec.clip().asset,Armatures.BIPED);
            this.accessor=id;
            this.skill=skill;this.strike=strike;this.spec=spec;this.path=path;
            this.hash=getFileHash(getLocation());
            addProperty(AttackPhaseProperty.DAMAGE_MODIFIER,ValueModifier.multiplier(spec.damage()));
        }
        @Override public void loadAnimation(){
            super.loadAnimation();
            if(path!=null){
                if(skill==Skill.HORIZONTAL){
                    // Original authored, native 20-joint clip; never reconstruct
                    // this pilot from an unrelated Epic Fight stock attack.
                    if(Math.abs(animationClip.getClipTime()-path.duration())>.001f)
                        throw new IllegalStateException("Horizontal authored asset duration mismatch");
                    for(int i=0;i<Armatures.BIPED.get().getJointNumber();i++){
                        var joint=Armatures.BIPED.get().searchJointById(i);
                        if(joint!=null&&!animationClip.hasJointTransform(joint.getName()))
                            throw new IllegalStateException("Horizontal authored asset missing "+joint.getName());
                    }
                    EpicSaoSwordPath.verify(Armatures.BIPED.get(),animationClip,path);
                    nativeAuthored=true;
                    com.mojang.logging.LogUtils.getLogger().info("SAO_NATIVE_AUTHORED_HORIZONTAL_OK");
                }else animationClip=EpicSaoSwordPath.build(animationClip,Armatures.BIPED.get(),skill,strike);
                authoredDuration=animationClip.getClipTime();
            }
            if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)
                EpicSaoSwordVisuals.install(this,skill,path==null?spec.clip().pre:path.pre(),path==null?spec.clip().contact:path.contact());
        }
        public boolean authored(){return authoredDuration>0;}
        public boolean nativeAuthored(){return nativeAuthored;}
        @Override public String getFileHash(){return hash;}
        @Override public float getPlaySpeed(LivingEntityPatch<?> actor,DynamicAnimation animation){return .90f;}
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
