package unlucky.utility.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import unlucky.utility.client.util.skinlayers.SkinPixels;

/**
 * 3D skin layers need a skin's pixels; 26.4 keeps none once the texture is up, so the
 * processed image (legacy 64x32 skins already widened) is copied here, before vanilla
 * uploads and closes it.
 */
@Mixin(SkinTextureDownloader.class)
public class SkinTextureDownloaderMixin {
	@Inject(method = "registerTextureInManager", at = @At("HEAD"))
	private void unlucky$keepPixels(ClientAsset.Texture texture, NativeImage image,
			CallbackInfoReturnable<?> cir) {
		SkinPixels.capture(texture.texturePath(), image);
	}
}
