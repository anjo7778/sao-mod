package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.EpicSkillPlan;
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

/** Registers one unique animation identity per planned strike. All visual clips
 * are referenced from the installed Epic Fight dependency, not redistributed. */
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
        SkillStrike(AnimationAccessor<SkillStrike> id,EpicSkillPlan plan,int strike){
            this(id,plan.skill(),strike,plan.strikes().get(strike));
        }
        private SkillStrike(AnimationAccessor<SkillStrike> id,Skill skill,int strike,EpicSkillPlan.Strike spec){
            super(.10f,spec.clip().antic,spec.clip().pre,spec.clip().contact,spec.clip().recovery,
                InteractionHand.MAIN_HAND,null,Armatures.BIPED.get().toolR,
                "epicfight:biped/combat/"+spec.clip().asset,Armatures.BIPED);
            this.accessor=id;
            this.skill=skill;this.strike=strike;
            this.hash=getFileHash(getLocation());
            addProperty(AttackPhaseProperty.DAMAGE_MODIFIER,ValueModifier.multiplier(spec.damage()));
        }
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
