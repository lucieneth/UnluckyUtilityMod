package unlucky.utility.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unlucky.utility.client.module.modules.render.Slice;

/**
 * Slice under Sodium: the same answer as {@link RenderSectionRegionMixin}, given to Sodium's
 * own copy of the world.
 *
 * <p>One method is enough here. In {@code LevelSlice} the {@code BlockPos} overload and
 * {@code getFluidState} both funnel into {@code getBlockState(int, int, int)}, and that is
 * also what the meshing task, the fluid renderer and the light cache call, so the block,
 * its fluid, its neighbours' faces and its cell in the occlusion graph all come from this
 * one return value.
 *
 * <p>String target + require 0: self-skips without Sodium, logs (not crashes) on a rename.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice")
public abstract class SodiumLevelSliceMixin {
	@ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;",
			at = @At("RETURN"), remap = false, require = 0)
	private BlockState unlucky$sliceBlock(BlockState state, int x, int y, int z) {
		return Slice.hidden(x, y, z) ? Blocks.AIR.defaultBlockState() : state;
	}
}
