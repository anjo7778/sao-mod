package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import dev.anjo7778.sao.diagnostics.LocalActionTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid="sao",value=Dist.CLIENT)
public final class HdAvatarControls {
    private static final KeyMapping KEY=new KeyMapping("key.sao.avatar",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F8,"key.categories.sao");
    @EventBusSubscriber(modid="sao",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys{
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(KEY);}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var c=Minecraft.getInstance();
        HdAvatarSkins.sync(c);
        AvatarLooks.sync(c);
        while(KEY.consumeClick()){
            if(c.screen!=null||c.player==null)continue;
            long id=LocalTestCapture.action("avatar",KEY.getName());
            if(HdAvatarSkins.allowed(c)){
                c.setScreen(new HdAvatarScreen(null));
                LocalActionTrace.note(id,"client","avatar_opened");
            }else{
                LocalTestCapture.rejected(id,"avatar_world_required");
                c.player.displayClientMessage(Component.literal("Avatar customization requires an Aincrad singleplayer world."),true);
            }
        }
    }
}
