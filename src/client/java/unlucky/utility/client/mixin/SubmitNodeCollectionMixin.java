package unlucky.utility.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.utility.client.util.PlacementGhost;

/**
 * Moves the placement ghost behind translucent terrain in the draw order. Vanilla has a phase
 * for that, but only shape outlines and particles can ask for it.
 */
@Mixin(SubmitNodeCollection.class)
public class SubmitNodeCollectionMixin {
	@Shadow
	@Final
	public SimpleFeatureRenderPhase afterTerrain;

	@ModifyExpressionValue(method = "submitCustomGeometry", at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollection;translucentCustomGeometry:Lnet/minecraft/client/renderer/feature/phase/SimpleFeatureRenderPhase;"))
	private SimpleFeatureRenderPhase unlucky$ghostGeometry(SimpleFeatureRenderPhase vanilla) {
		return PlacementGhost.afterTerrain() ? afterTerrain : vanilla;
	}

	@ModifyExpressionValue(method = "submitModel", at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollection;translucentModels:Lnet/minecraft/client/renderer/feature/phase/FeatureRenderPhase;"))
	private FeatureRenderPhase<?> unlucky$ghostModel(FeatureRenderPhase<?> vanilla) {
		return PlacementGhost.afterTerrain() ? afterTerrain : vanilla;
	}

	// A closed container's depth pass has no colour, so vanilla files it as solid.
	@ModifyExpressionValue(method = "submitModel", at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollection;solid:Lnet/minecraft/client/renderer/feature/phase/SimpleFeatureRenderPhase;"))
	private SimpleFeatureRenderPhase unlucky$ghostDepth(SimpleFeatureRenderPhase vanilla) {
		return PlacementGhost.afterTerrain() ? afterTerrain : vanilla;
	}
}
