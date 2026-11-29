package dev.anjo7778.sao.client;
import dev.anjo7778.sao.compat.EpicFightSaoAnimations;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
/** Visual-only brightness while the local player is really playing a SAO clip. */
final class EpicSkillGlow {
    private EpicSkillGlow(){}
    static boolean active(LivingEntity actor){
        var c=Minecraft.getInstance();if(actor!=c.player)return false;
        var patch=EpicFightCapabilities.getLocalPlayerPatch(c.player);
        if(patch==null)return false;
        var player=patch.getAnimator().getPlayerFor(null);
        return player!=null&&player.getRealAnimation()!=null
            &&EpicFightSaoAnimations.owns(player.getRealAnimation().registryName());
    }
}
