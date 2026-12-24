package unlucky.utility.client.mixin;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes the state a block item would place, for {@code PlacementGhost}. It only computes: the
 * overrides (torches picking floor or wall, signs, heads) are reached through virtual dispatch,
 * and nothing here touches the world.
 */
@Mixin(BlockItem.class)
public interface BlockItemInvoker {
	@Invoker("getPlacementState")
	BlockState unlucky$getPlacementState(BlockPlaceContext context);
}
