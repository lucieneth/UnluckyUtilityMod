package unlucky.utility.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.utility.client.gui.UiSnow;

/**
 * Winter snow over the client's menus ({@link UiSnow}).
 *
 * <p>Hooked in the one final method every screen draws through, right before the deferred
 * pass: the snow lands over the screen's whole content, including widgets a subclass draws
 * after {@code super}, yet tooltips (deferred) still draw on top of it and stay readable.
 */
@Mixin(Screen.class)
public class ScreenSnowMixin {
	@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements()V"))
	private void unlucky$snow(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (UiSnow.appliesTo((Screen) (Object) this) && UiSnow.active()) {
			UiSnow.extract(graphics);
		}
	}
}
