package unlucky.utility.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.utility.client.module.modules.render.Slice;

/**
 * Slice: the mesher's copy of the world reports air where the cut is.
 *
 * <p>{@code RenderSectionRegion} is the snapshot a section is compiled from, and it is the
 * only thing the compiler asks: which block is here, whether a face has a neighbour, whether
 * a cell is opaque for the visibility graph, where the water is. Answering air here makes
 * every one of those agree, which a hook per question could not guarantee.
 *
 * <p>Both methods are needed. {@code getFluidState} reads the section itself rather than
 * going through {@code getBlockState}, and the fluid renderer uses it for the neighbours of
 * the fluid it is drawing — without it, water beside the cut would still think it had water
 * next to it and leave that side open.
 *
 * <p>The real level is never touched; see {@link Slice}.
 */
@Mixin(RenderSectionRegion.class)
public class RenderSectionRegionMixin {
	@ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
	private BlockState unlucky$sliceBlock(BlockState state, BlockPos pos) {
		return Slice.hidden(pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	@ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
	private FluidState unlucky$sliceFluid(FluidState state, BlockPos pos) {
		return Slice.hidden(pos) ? Fluids.EMPTY.defaultFluidState() : state;
	}
}
