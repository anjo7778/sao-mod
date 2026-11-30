package dev.anjo7778.sao.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

/** No hard link to optional mod classes. Ownership is exclusive even if a patch
 * is not yet attached; do not silently run two attack engines during initialization. */
public final class CombatBackend {
    private CombatBackend(){}
    public static boolean epicFightLoaded(){return ModList.get().isLoaded("epicfight");}
    public static boolean playerUsesEpicFight(Entity actor){return actor instanceof Player&&epicFightLoaded();}
    public static boolean npcUsesEpicFight(Entity actor){return actor instanceof dev.anjo7778.sao.entity.CityNpc&&epicFightLoaded();}
}
