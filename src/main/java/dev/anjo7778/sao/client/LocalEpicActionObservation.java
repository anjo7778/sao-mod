package dev.anjo7778.sao.client;
import dev.anjo7778.sao.simulation.SwordActions.Skill;
import dev.anjo7778.sao.compat.EpicFightSaoAnimations;
import net.minecraft.client.Minecraft;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
/** Optional API link, called only when Epic Fight is loaded. Animation-player
 * evidence is separate from proof of a rendered frame or confirmed damage. */
final class LocalEpicActionObservation{
    private LocalEpicActionObservation(){}
    static boolean playing(Minecraft c,Skill skill,int strike){
        var patch=EpicFightCapabilities.getLocalPlayerPatch(c.player);
        var animation=EpicFightSaoAnimations.get(skill,strike);
        return patch!=null&&animation!=null&&patch.getAnimator().getPlayer(animation).isPresent();
    }
}
