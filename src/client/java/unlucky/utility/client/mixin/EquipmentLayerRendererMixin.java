package unlucky.utility.client.mixin;

import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import unlucky.utility.client.util.ArmorFadeRenderState;

/**
 * HideArmor's fade. Only active while {@link ArmorFadeRenderState.Current} is below 1, which the
 * armour layer sets around a fading piece; every other equipment draw is left to vanilla.
 *
 * <p>The armour render types are cutout, which ignores alpha, so a fading piece is drawn as
 * plain entity-translucent with its tint's alpha scaled. The glint is baked into the glint
 * variant and trims have no translucent type, so both are left out for the length of a fade.
 */
@Mixin(EquipmentLayerRenderer.class)
public class EquipmentLayerRendererMixin {
	private static final String RENDER_LAYERS = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I"; // returns int since 26.4.1
	private static final String SUBMIT_MODEL = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V";

	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target =
			"Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private RenderType unlucky$fadeArmorType(Identifier texture) {
		return ArmorFadeRenderState.Current.fading()
				? RenderTypes.entityTranslucent(texture)
				: RenderTypes.armorCutoutNoCull(texture);
	}

	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target =
			"Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCullGlint(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private RenderType unlucky$fadeArmorGlintType(Identifier texture) {
		return ArmorFadeRenderState.Current.fading()
				? RenderTypes.entityTranslucent(texture)
				: RenderTypes.armorCutoutNoCullGlint(texture);
	}

	/** The armour layer itself: scale the tint's alpha while fading. */
	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 0))
	private void unlucky$fadeArmorSubmit(OrderedSubmitNodeCollector collector, Model<Object> model, Object state,
			PoseStack poseStack, RenderType renderType, int light, int overlay, int color, UvMapping uv,
			int outline) {
		if (ArmorFadeRenderState.Current.fading()) {
			color = ARGB.multiplyAlpha(color, ArmorFadeRenderState.Current.get());
		}
		collector.submitModel(model, state, poseStack, renderType, light, overlay, color, uv, outline);
	}

	/** The trim. */
	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 1))
	private void unlucky$fadeTrimSubmit(OrderedSubmitNodeCollector collector, Model<Object> model, Object state,
			PoseStack poseStack, RenderType renderType, int light, int overlay, int color, UvMapping uv,
			int outline) {
		if (!ArmorFadeRenderState.Current.fading()) {
			collector.submitModel(model, state, poseStack, renderType, light, overlay, color, uv, outline);
		}
	}

	/** The trim's glint. */
	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 2))
	private void unlucky$fadeTrimGlintSubmit(OrderedSubmitNodeCollector collector, Model<Object> model,
			Object state, PoseStack poseStack, RenderType renderType, int light, int overlay, int color,
			UvMapping uv, int outline) {
		if (!ArmorFadeRenderState.Current.fading()) {
			collector.submitModel(model, state, poseStack, renderType, light, overlay, color, uv, outline);
		}
	}
}
