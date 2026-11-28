package dev.anjo7778.sao.client.mixin;

import dev.anjo7778.sao.client.HdAvatarSkins;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class LocalAvatarSkinMixin {
    @Inject(method="getSkin",at=@At("RETURN"),cancellable=true)
    private void sao$localAvatar(CallbackInfoReturnable<PlayerSkin> ci){
        ci.setReturnValue(HdAvatarSkins.override((AbstractClientPlayer)(Object)this,ci.getReturnValue()));
    }
}
