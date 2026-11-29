package dev.anjo7778.sao.compat;

import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.simulation.SwordTrailPlan;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.client.animation.property.ClientAnimationProperties;
import yesman.epicfight.api.client.animation.property.TrailInfo;
import yesman.epicfight.registry.entries.EpicFightParticles;
import java.util.List;

/** Client-only dependency API. The trail is sampled from the real Tool_R
 * joint during the same contact interval as the collider. */
final class EpicSaoSwordVisuals{
    private EpicSaoSwordVisuals(){}
    static void install(EpicFightSaoAnimations.SkillStrike animation,Skill skill,float pre,float contact){
        var color=SwordTrailPlan.color(skill.move);
        var trail=TrailInfo.builder().joint("Tool_R")
            .startPos(new Vec3(0,0,-.10)).endPos(new Vec3(0,0,-1.03))
            .time(Math.max(0,pre-.045f),contact+.04f).fadeTime(.16f)
            .r(color.r()).g(color.g()).b(color.b())
            .type(EpicFightParticles.SWING_TRAIL.get()).texture(TrailInfo.GENERIC_TRAIL_TEXTURE)
            .interpolations(5).lifetime(5).updateInterval(1).blockLight(15).skyLight(15)
            .itemSkinHand(net.minecraft.world.InteractionHand.MAIN_HAND).create();
        if(!trail.playable())throw new IllegalStateException("Invalid SAO blade trail");
        animation.addProperty(ClientAnimationProperties.TRAIL_EFFECT,List.of(trail));
    }
}
