package unlucky.utility.client.util;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import unlucky.utility.client.module.modules.render.BlockOutline;

/** Read-only view for one placement. Shape rules can look back at the proposed block
 * (stair corners and wire slopes) and request water ticks, which must stay local. */
final class PlacementView implements LevelReader, ScheduledTickAccess {
	private final ClientLevel level;
	private final BlockPos pos;
	private final BlockState state;
	private final RandomSource random = RandomSource.create(0);
	private final Map<BlockPos, BlockState> changed = new LinkedHashMap<>();

	PlacementView(ClientLevel level, BlockPos pos, BlockState state) {
		this.level = level;
		this.pos = pos;
		this.state = state;
	}

	static BlockPos landing(ClientLevel level, BlockPos start) {
		BlockPos at = start;
		while (at.getY() > level.getMinY()) {
			BlockPos below = at.below();
			if (!level.isLoaded(below)) return null;
			if (!FallingBlock.isFree(level.getBlockState(below))) return at;
			at = below;
		}
		return null; // no support before the void
	}

	Map<BlockPos, BlockState> neighbors(BlockOutline options) {
		for (Direction side : Direction.values()) {
			BlockPos near = pos.relative(side);
			if (!level.isLoaded(near)) continue;
			BlockState original = level.getBlockState(near);
			Block block = original.getBlock();
			boolean chest = options.doubleChestPreview.get() && block instanceof ChestBlock
					&& state.is(block) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
					&& side == ChestBlock.getConnectedDirection(state);
			if (chest || options.neighborUpdates.get() && (block instanceof FenceBlock
					|| block instanceof IronBarsBlock || block instanceof WallBlock || block instanceof StairBlock)) {
				update(near, original, side.getOpposite());
			}
			if (options.redstonePreview.get()) {
				if (original.is(Blocks.REDSTONE_WIRE)) update(near, original, Direction.UP);
				if (side.getAxis().isHorizontal()) {
					wire(near.above());
					wire(near.below());
				}
			}
		}
		return changed;
	}

	private void wire(BlockPos near) {
		if (!level.isLoaded(near)) return;
		BlockState original = level.getBlockState(near);
		// UP asks vanilla to recompute all four sides including steps up/down.
		if (original.is(Blocks.REDSTONE_WIRE)) update(near, original, Direction.UP);
	}

	private void update(BlockPos near, BlockState original, Direction side) {
		BlockPos other = near.relative(side);
		BlockState result = original.updateShape(this, this, near, side, other, getBlockState(other), random);
		if (result != original && !result.isAir()) changed.put(near, result);
	}

	@Override public BlockState getBlockState(BlockPos at) { return at.equals(pos) ? state : level.getBlockState(at); }
	@Override public FluidState getFluidState(BlockPos at) { return getBlockState(at).getFluidState(); }
	@Override public BlockEntity getBlockEntity(BlockPos at) { return at.equals(pos) ? null : level.getBlockEntity(at); }
	@Override public int getHeight() { return level.getHeight(); }
	@Override public int getMinY() { return level.getMinY(); }
	@Override public int getHeight(Heightmap.Types type, int x, int z) { return level.getHeight(type, x, z); }
	@Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
	@Override public int getSkyDarken() { return level.getSkyDarken(); }
	@Override public int getSeaLevel() { return level.getSeaLevel(); }
	@Override public boolean isClientSide() { return true; }
	@Override public WorldBorder getWorldBorder() { return level.getWorldBorder(); }
	@Override public DimensionType dimensionType() { return level.dimensionType(); }
	@Override public RegistryAccess registryAccess() { return level.registryAccess(); }
	@Override public FeatureFlagSet enabledFeatures() { return level.enabledFeatures(); }
	@Override public EnvironmentAttributeReader environmentAttributes() { return level.environmentAttributes(); }
	@Override public Holder<Biome> getBiome(int x, int y, int z) { return level.getBiome(x, y, z); }
	@Override public Holder<Biome> getUncachedBiome(int x, int y, int z) { return level.getUncachedBiome(x, y, z); }
	@Override public boolean hasChunk(int x, int z) { return level.hasChunk(x, z); }
	@Override public BlockGetter getChunkForCollisions(int x, int z) { return level.getChunkForCollisions(x, z); }
	@Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
		return level.getChunk(x, z, status, false);
	}
	@Override public List<VoxelShape> getEntityCollisions(Entity entity, AABB area) {
		return level.getEntityCollisions(entity, area);
	}

	@Override public LevelTickAccess<Fluid> getFluidTicks() { return BlackholeTickAccess.emptyLevelList(); }
	@Override public LevelTickAccess<Block> getBlockTicks() { return BlackholeTickAccess.emptyLevelList(); }
	@Override public <T> ScheduledTick<T> createTick(BlockPos at, T type, int delay, TickPriority priority) {
		return new ScheduledTick<>(type, at, delay, priority, 0);
	}
	@Override public <T> ScheduledTick<T> createTick(BlockPos at, T type, int delay) {
		return new ScheduledTick<>(type, at, delay, 0);
	}
}
