package dev.anjo7778.sao.client.mixin;

import dev.anjo7778.sao.client.AincradMenuControls;
import dev.anjo7778.sao.client.SkillWheelControls;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe only the skill action before vanilla/NeoForge screen key handling.
 * Does not cancel keyboard events or change other mods' controls. */
@Mixin(KeyboardHandler.class)
public abstract class EarlySkillKeyMixin {
    @Inject(method="keyPress(JIIII)V",at=@At("HEAD"),cancellable=true)
    private void sao$observeSkill(long window,int key,int scan,int action,int modifiers,CallbackInfo ci){
        if(SkillWheelControls.keyboard(window,key,scan,action)||dev.anjo7778.sao.client.NativeGuardControls.keyboard(window,key,scan,action)){ci.cancel();return;}
        AincradMenuControls.earlySkillKey(window,key,scan,action);
    }
}
