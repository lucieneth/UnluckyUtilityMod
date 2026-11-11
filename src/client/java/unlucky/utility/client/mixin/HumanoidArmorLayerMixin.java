package unlucky.utility.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.HideArmor;
import unlucky.utility.client.util.ArmorFadeRenderState;

/**
 * HideArmor, per piece: skip a hidden piece outright, and bracket a fading one with the
 * current alpha so {@link EquipmentLayerRendererMixin} draws it translucent.
 */
@Mixin(HumanoidArmorLayer.class)
public class HumanoidArmorLayerMixin {
	@Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
	private void unlucky$hideArmorBegin(PoseStack poseStack, SubmitNodeCollector collector, ItemStack stack,
			EquipmentSlot slot, int light, HumanoidRenderState state, CallbackInfo ci) {
		ArmorFadeRenderState.Current.set(1.0f);
		if (!(state instanceof AvatarRenderState)) {
			return;
		}
		float visibility = ((ArmorFadeRenderState) state).unlucky$getArmorVisibility();
		if (visibility >= 1.0f || !UnluckyClient.INSTANCE.modules.get(HideArmor.class).hidesSlot(slot)) {
			return;
		}
		if (visibility <= 0.0f) {
			ci.cancel();
			return;
		}
		ArmorFadeRenderState.Current.set(visibility);
	}

	@Inject(method = "renderArmorPiece", at = @At("RETURN"))
	private void unlucky$hideArmorEnd(PoseStack poseStack, SubmitNodeCollector collector, ItemStack stack,
			EquipmentSlot slot, int light, HumanoidRenderState state, CallbackInfo ci) {
		ArmorFadeRenderState.Current.set(1.0f);
	}
}
