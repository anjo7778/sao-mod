package dev.anjo7778.sao.client;

import dev.anjo7778.sao.compat.CombatBackend;
import dev.anjo7778.sao.network.ProfileNetwork;
import dev.anjo7778.sao.simulation.CameraProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Native centered distance fallback. When Epic Fight is present its controller
 * owns all transforms; the settings screen delegates to that controller. */
@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class RpgCameraControls {
    private RpgCameraControls(){}
    public static boolean nativeActive(Entity actor){
        var c=Minecraft.getInstance();var p=c.player;var s=ProfileNetwork.clientSnapshot();
        return !CombatBackend.epicFightLoaded()&&p!=null&&actor==p&&p.isAlive()&&!p.isSleeping()&&!p.isSpectator()
            &&c.getCameraEntity()==p&&c.options.getCameraType()==CameraType.THIRD_PERSON_BACK
            &&s!=null&&s.available()&&s.owner().equals(p.getUUID())&&RpgCameraPreferences.current().mode()==CameraProfile.Mode.CENTER;
    }
    public static float distance(){return (float)RpgCameraPreferences.current().distance();}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){RpgCameraPreferences.load();}
}
