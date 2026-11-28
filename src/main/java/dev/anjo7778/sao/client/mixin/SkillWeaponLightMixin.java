package dev.anjo7778.sao.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anjo7778.sao.client.SwordPoseRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Full-bright skill weapon surface, not a world light source or enchantment mutation.
 * Both first- and third-person held items go through this rendering path. */
@Mixin(ItemInHandRenderer.class)
public abstract class SkillWeaponLightMixin {
    @ModifyVariable(method="renderItem",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private int sao$skillLight(int light,LivingEntity actor,ItemStack stack,ItemDisplayContext context,
            boolean leftHand,PoseStack pose,MultiBufferSource buffers,int packedLight){
        boolean held=switch(context){
            case FIRST_PERSON_RIGHT_HAND,FIRST_PERSON_LEFT_HAND,THIRD_PERSON_RIGHT_HAND,THIRD_PERSON_LEFT_HAND->true;
            default->false;
        };
        if(held&&actor!=null&&leftHand==(actor.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)
            &&!stack.isEmpty()&&ItemStack.matches(stack,actor.getMainHandItem())
            &&SwordPoseRenderer.skillGlowing(actor,0)){
            SwordPoseRenderer.markGlowing(actor);return LightTexture.FULL_BRIGHT;
        }
        return light;
    }
}
