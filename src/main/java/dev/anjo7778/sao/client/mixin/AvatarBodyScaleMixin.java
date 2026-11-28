package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.AvatarGeometry;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Scale the complete visual model and all its equipped layers together. */
@Mixin(PlayerRenderer.class)
public abstract class AvatarBodyScaleMixin {
    @Inject(method="scale(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",at=@At("TAIL"))
    private void sao$appearanceScale(AbstractClientPlayer player,PoseStack pose,float partial,CallbackInfo ci){
        AvatarGeometry.scale(player,pose);
    }
}
