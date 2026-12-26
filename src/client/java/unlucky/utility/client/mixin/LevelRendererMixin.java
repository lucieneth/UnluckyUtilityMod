package unlucky.utility.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.client.util.PlacementGhost;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.util.StorageEspRenderer;

/**
 * Storage ESP rides the block-entity submission pass: it is the point in the
 * frame where a {@link SubmitNodeCollector} and a camera-relative pose stack are
 * both in hand, which is all the outline mask needs.
 */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = {"render", "extractSectionDrawGroups"},
			at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;chunkSectionFadeInTime:D"))
	private double unlucky$fadeSeconds(double vanilla) {
		var fade = UnluckyClient.INSTANCE.modules.get(unlucky.utility.client.module.modules.render.ChunkFade.class);
		return fade.isEnabled() ? fade.duration.get() / 1000.0 : vanilla;
	}

	@WrapMethod(method = "submitBlockEntities")
	private void unlucky$submitBlockEntities(PoseStack poseStack, LevelRenderState renderState,
			SubmitNodeCollector collector, Operation<Void> original) {
		// During submission only, render the existing single chest as the other
		// half. Drawing both models on top of each other would leave two latches.
		long start = PerformanceMonitor.beginRender();
		var paired = PlacementGhost.submit(poseStack, collector, renderState);
		PerformanceMonitor.endRender("BlockOutline", start);
		try {
			original.call(poseStack, renderState, collector);
		} finally {
			if (paired != null) paired.type = ChestType.SINGLE;
		}
		StorageEspRenderer.submit(poseStack, collector);
	}

	/**
	 * The selected-block outline, and the only place it is decided.
	 *
	 * <p>Wrapping the submission rather than cancelling {@code submitBlockOutline} outright is
	 * what lets BlockOutline restyle the outline without taking over drawing it: shape, colour and
	 * width are all arguments here, so the ordinary case stays vanilla's own per-frame submission
	 * with different numbers in it. Only the cases vanilla cannot express — a fill, an outline
	 * through terrain, a face marker — answer {@code draw = false} and draw themselves elsewhere.
	 *
	 * <p>The replacement state is built with the seven-argument constructor so the three debug
	 * shapes survive: the four-argument one passes null for them, and the block-collision debug
	 * renderer reads all three.
	 */
	@WrapOperation(method = "submitBlockOutline", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;submitHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/state/level/BlockOutlineRenderState;IFZ)V"))
	private void unlucky$blockOutline(LevelRenderer self, PoseStack pose, SubmitNodeCollector collector,
			RenderType renderType, BlockOutlineRenderState state, int color, float width,
			boolean translucent, Operation<Void> original) {
		BlockOutline module = UnluckyClient.INSTANCE.modules.get(BlockOutline.class);
		long start = PerformanceMonitor.beginRender();
		BlockOutline.Decision decision = module.decide(state.pos(), state.shape(), color, width);
		PerformanceMonitor.endRender("BlockOutline", start);
		if (!decision.draw()) {
			return;
		}
		BlockOutlineRenderState submitted = decision.shape() == state.shape() ? state
				: new BlockOutlineRenderState(state.pos(), state.isTranslucent(), state.highContrast(),
						decision.shape(), state.collisionShape(), state.occlusionShape(),
						state.interactionShape());
		original.call(self, pose, collector, renderType, submitted, decision.color(),
				decision.width(), translucent);
	}
}
