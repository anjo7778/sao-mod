package dev.anjo7778.sao.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anjo7778.sao.simulation.StudioMaterial;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** Separate texture class for this mod's player atlases ONLY. Registering
 * an Iris loader for DynamicTexture globally would hijack other mods. */
final class StudioPbrSkinTexture extends DynamicTexture {
    StudioMaterial.LabPbr surface,loaded;
    StudioPbrSkinTexture(NativeImage image){super(image);}
}
