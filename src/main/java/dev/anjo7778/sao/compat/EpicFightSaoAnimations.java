package dev.anjo7778.sao.compat;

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
import java.util.EnumMap;

/** Separate SAO attack identities using installed Epic Fight skeletal clips.
 * Assets are referenced from the dependency at runtime, not copied or bundled.
 * Each alias owns its damage phase and cannot hit without a paid SAO session. */
public final class EpicFightSaoAnimations {
    private static final EnumMap<Skill,AnimationAccessor<SkillStrike>> SKILLS=new EnumMap<>(Skill.class);
    private EpicFightSaoAnimations(){}
    public static void register(AnimationManager.AnimationRegistryEvent event){
        event.newBuilder("sao",builder->{
            SKILLS.clear();
            SKILLS.put(Skill.HORIZONTAL,builder.nextAccessor("skills/horizontal",a->new SkillStrike(a,Skill.HORIZONTAL,"sword_auto1",0f,0f,.10f,.40f)));
            SKILLS.put(Skill.SLANT,builder.nextAccessor("skills/slant",a->new SkillStrike(a,Skill.SLANT,"sword_auto2",.05f,.05f,.15f,.40f)));
            SKILLS.put(Skill.VERTICAL,builder.nextAccessor("skills/vertical",a->new SkillStrike(a,Skill.VERTICAL,"sword_auto3",.05f,.05f,.15f,.60f)));
        });
    }
    public static AnimationAccessor<SkillStrike> get(Skill skill){return SKILLS.get(skill);}
    public static boolean owns(ResourceLocation id){return id!=null&&id.getNamespace().equals("sao")&&id.getPath().startsWith("skills/");}

    public static final class SkillStrike extends AttackAnimation {
        private final Skill skill;
        private final String hash;
        SkillStrike(AnimationAccessor<SkillStrike> id,Skill skill,String clip,float antic,float pre,float contact,float recovery){
            super(.10f,antic,pre,contact,recovery,InteractionHand.MAIN_HAND,null,Armatures.BIPED.get().toolR,
                "epicfight:biped/combat/"+clip,Armatures.BIPED);
            // The resource-path constructor allows a separately registered identity to
            // reference the installed clip. All timing stays matched to the source clip.
            this.accessor=id;
            this.skill=skill;
            this.hash=getFileHash(getLocation());
            addProperty(AttackPhaseProperty.DAMAGE_MODIFIER,ValueModifier.multiplier((float)skill.move.damage));
        }
        @Override public String getFileHash(){return hash;}
        @Override public float getPlaySpeed(LivingEntityPatch<?> actor,DynamicAnimation animation){return .90f;}
        @Override protected Vec3 getCoordVector(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){return Vec3.ZERO;}
        @Override protected int getMaxStrikes(LivingEntityPatch<?> actor,Phase phase){return 1;}
        @Override protected void attackTick(LivingEntityPatch<?> actor,AssetAccessor<? extends DynamicAnimation> animation){
            if(actor.getOriginal() instanceof ServerPlayer p&&EpicFightSkillBridge.canCollide(p,skill)){
                super.attackTick(actor,animation);
            }
        }
    }
}
