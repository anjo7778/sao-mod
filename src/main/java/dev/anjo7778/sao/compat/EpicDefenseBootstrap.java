package dev.anjo7778.sao.compat;

import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPAddLearnedSkill;
import yesman.epicfight.registry.entries.EpicFightSkills;
import yesman.epicfight.skill.SkillCategories;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import java.util.List;

/** Basic Aincrad defense: use Epic Fight's actual right-click guard and timed
 * parry. Never replace an equipped or previously learned guard choice. */
final class EpicDefenseBootstrap {
    private static final String KEY="sao_epic_defense_initialized_v1";
    private EpicDefenseBootstrap(){}
    static void initialize(ServerPlayer p,ServerPlayerPatch patch){
        if(p.getPersistentData().getBoolean(KEY))return;
        var slot=patch.getSkill(SkillSlots.GUARD);
        if(slot==null)return;
        var skills=patch.getPlayerSkills();
        if(!slot.isEmpty()||skills.hasCategory(SkillCategories.GUARD)){
            p.getPersistentData().putBoolean(KEY,true);return;
        }
        var guard=EpicFightSkills.GUARD.get();
        var parry=EpicFightSkills.PARRYING.get();
        if(!slot.setSkill(parry))return;
        skills.addLearnedSkill(guard);skills.addLearnedSkill(parry);
        p.getPersistentData().putBoolean(KEY,true);
        EpicFightNetworkManager.sendToPlayer(new SPAddLearnedSkill(List.of(guard.holder(),parry.holder())),p);
        EpicFightNetworkManager.sendToPlayer(slot.createSyncPacketToLocalPlayer(),p);
        EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(slot.createSyncPacketToRemotePlayer(),p);
    }
}
