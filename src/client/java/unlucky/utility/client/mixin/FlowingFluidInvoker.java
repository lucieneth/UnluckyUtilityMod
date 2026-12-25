package unlucky.utility.client.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Read-only parts of vanilla flow that can run against the preview's block view. */
@Mixin(FlowingFluid.class)
public interface FlowingFluidInvoker {
	@Invoker("canPassThrough")
	boolean unlucky$canPass(BlockGetter view, BlockPos from, BlockState start, Direction direction,
			BlockPos to, BlockState end, FluidState existing);

	@Invoker("isWaterHole")
	boolean unlucky$isHole(BlockGetter view, BlockPos pos, BlockState state, BlockPos below, BlockState floor);

	@Invoker("getSlopeFindDistance")
	int unlucky$slopeDistance(LevelReader level);

	@Invoker("getDropOff")
	int unlucky$dropOff(LevelReader level);
}
