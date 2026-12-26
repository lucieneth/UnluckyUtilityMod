package unlucky.utility.client.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import unlucky.utility.client.mixin.FlowingFluidInvoker;

/**
 * One bucket, advanced in waves. The renderer and flow checks see the same overlay.
 * Never call the server's fluid tick or a container's placeLiquid on the live world.
 */
final class FluidSimulation implements BlockAndTintGetter {
	// Bound both a waterfall into the void and a staircase that keeps renewing its reach.
	static final int MAX_CELLS = 512;
	static final int MAX_STEPS = 64;
	private final ClientLevel level;
	private final FlowingFluid fluid;
	private final FlowingFluidInvoker rules;
	private final int dropOff;
	private final int slopeDistance;
	private final Map<BlockPos, BlockState> terrain = new HashMap<>();
	private final Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
	private final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
	private int step;
	private BlockPos obstacle;

	/** Invalidate only the weaker downstream stream. Refill it from surviving sources,
	 * tributaries and waterfalls using the same slope search as a poured bucket. */
	static FluidSimulation obstruct(ClientLevel level, BlockPos pos, BlockState block) {
		var sim = new FluidSimulation(level, Fluids.WATER, pos, block, false);
		sim.obstacle = pos;
		var queue = new ArrayDeque<BlockPos>();
		var supply = new java.util.LinkedHashSet<BlockPos>();
		queue.add(pos);
		while (!queue.isEmpty() && sim.changes.size() < MAX_CELLS) {
			BlockPos here = queue.removeFirst();
			FluidState old = sim.terrain.get(here).getFluidState();
			for (Direction dir : Direction.values()) {
				BlockPos next = here.relative(dir);
				if (sim.changes.containsKey(next)) continue;
				BlockState state = sim.getBlockState(next);
				FluidState flow = state.getFluidState();
				if (!flow.is(Fluids.WATER)) continue;
				if (old.is(Fluids.WATER) && !flow.isSource() && state.is(Blocks.WATER)
						&& (dir == Direction.DOWN && flow.isFalling()
						|| dir.getAxis().isHorizontal() && flow.getAmount() < old.getAmount())) {
					sim.changes.put(next, Blocks.AIR.defaultBlockState());
					queue.addLast(next);
					if (sim.changes.size() >= MAX_CELLS) break;
				} else if (dir != Direction.DOWN) {
					supply.add(next);
				}
			}
		}
		supply.removeAll(sim.changes.keySet());
		sim.pending.addAll(supply);
		return sim;
	}

	boolean changed(BlockPos pos) {
		return !pos.equals(obstacle) && changes.get(pos) != terrain.get(pos);
	}

	boolean draining(BlockPos pos) {
		return changed(pos) && terrain.get(pos).getFluidState().is(Fluids.WATER)
				&& getFluidState(pos).getAmount() < terrain.get(pos).getFluidState().getAmount();
	}

	FluidSimulation(ClientLevel level, FlowingFluid fluid, BlockPos source, BlockState state, boolean spread) {
		this.level = level;
		this.fluid = fluid;
		rules = (FlowingFluidInvoker) fluid;
		dropOff = rules.unlucky$dropOff(level);
		slopeDistance = rules.unlucky$slopeDistance(level);
		getBlockState(source);
		if (spread) {
			place(source, state);
		} else {
			changes.put(source, state);
		}
	}

	Map<BlockPos, BlockState> changes() {
		return changes;
	}

	record Effects(int cells, int distance, List<BlockPos> displaced, int obsidian, int cobble, int stone,
			boolean limited) {}

	Effects effects(BlockPos source) {
		int cells = 0, distance = 0, obsidian = 0, cobble = 0, stone = 0;
		List<BlockPos> displaced = new ArrayList<>();
		for (var entry : changes.entrySet()) {
			BlockPos pos = entry.getKey();
			if (!changed(pos)) continue;
			BlockState state = entry.getValue();
			if (state.is(Blocks.OBSIDIAN)) obsidian++;
			else if (state.is(Blocks.COBBLESTONE)) cobble++;
			else if (state.is(Blocks.STONE)) stone++;
			else if (state.getFluidState().is(fluid)) {
				cells++;
				int horizontal = Math.abs(pos.getX() - source.getX()) + Math.abs(pos.getZ() - source.getZ());
				distance = Math.max(distance, horizontal);
				BlockState old = terrain.get(pos);
				if (old != null && !old.isAir() && !(old.getBlock() instanceof LiquidBlock)
						&& !old.is(state.getBlock())) displaced.add(pos);
			}
		}
		return new Effects(cells, distance, displaced, obsidian, cobble, stone, !pending.isEmpty());
	}

	private BlockState read(BlockPos pos) {
		return level.isLoaded(pos) && !level.isOutsideBuildHeight(pos)
				? level.getBlockState(pos) : Blocks.BARRIER.defaultBlockState();
	}

	boolean terrainChanged() {
		for (var entry : terrain.entrySet()) {
			if (read(entry.getKey()) != entry.getValue()) {
				return true;
			}
		}
		return false;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		BlockState state = changes.get(pos);
		if (state != null) {
			return state;
		}
		return terrain.computeIfAbsent(pos.immutable(), this::read);
	}

	@Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
	@Override public int getHeight() { return level.getHeight(); }
	@Override public int getMinY() { return level.getMinY(); }
	@Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
	@Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
	@Override public CardinalLighting cardinalLighting() { return level.cardinalLighting(); }
	@Override public int getBlockTint(BlockPos pos, ColorResolver resolver) { return level.getBlockTint(pos, resolver); }

	/** Only the frontier present at the start of this tick can spread. */
	boolean advance(int untilStep) {
		int before = step;
		while (!pending.isEmpty() && step < Math.min(untilStep, MAX_STEPS) && changes.size() < MAX_CELLS) {
			step++;
			for (int left = pending.size(); left > 0 && changes.size() < MAX_CELLS; left--) {
				BlockPos pos = pending.removeFirst();
				FluidState current = getFluidState(pos);
				if (current.is(fluid)) {
					spread(pos, current);
				}
			}
		}
		return step != before;
	}

	private void place(BlockPos pos, BlockState state) {
		if (changes.size() >= MAX_CELLS) {
			return;
		}
		changes.put(pos, state);
		// Water hardens lava beside or below it. Lava falling *into* water is handled separately.
		for (Direction direction : LiquidBlock.POSSIBLE_FLOW_DIRECTIONS) {
			BlockPos lava = fluid == Fluids.LAVA ? pos : pos.relative(direction);
			BlockPos water = fluid == Fluids.WATER ? pos : pos.relative(direction.getOpposite());
			if (getBlockState(lava).is(Blocks.LAVA) && getFluidState(water).is(Fluids.WATER)
					&& (changes.containsKey(lava) || changes.size() < MAX_CELLS)) {
				changes.put(lava, (getFluidState(lava).isSource() ? Blocks.OBSIDIAN : Blocks.COBBLESTONE)
						.defaultBlockState());
			}
		}
		if (getFluidState(pos).is(fluid)) {
			pending.addLast(pos);
		}
	}

	private boolean open(BlockPos from, Direction direction, BlockPos to) {
		if (to.equals(obstacle)) return false;
		BlockState target = getBlockState(to);
		return rules.unlucky$canPass(this, from, getBlockState(from), direction, to, target, target.getFluidState());
	}

	private boolean hole(BlockPos pos) {
		BlockPos below = pos.below();
		return rules.unlucky$isHole(this, pos, getBlockState(pos), below, getBlockState(below));
	}

	private void spread(BlockPos pos, FluidState current) {
		BlockPos below = pos.below();
		FluidState floor = getFluidState(below);
		FluidState falling = fluid.getFlowing(8);
		if (open(pos, Direction.DOWN, below) && floor.canBeReplacedWith(this, below, falling, Direction.DOWN)) {
			if (fluid == Fluids.LAVA && floor.is(Fluids.WATER)) {
				if (getBlockState(below).getBlock() instanceof LiquidBlock) {
					changes.put(below, Blocks.STONE.defaultBlockState());
				}
			} else {
				place(below, falling.createLegacyBlock());
			}
			return;
		}
		int amount = current.getAmount() - dropOff;
		if (amount <= 0 || !current.isSource() && hole(pos)) {
			return;
		}

		// A nearby drop wins over level ground. Split on ties, including a flat floor.
		int best = Integer.MAX_VALUE;
		List<Direction> exits = new ArrayList<>(4);
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos next = pos.relative(direction);
			if (!open(pos, direction, next)) {
				continue;
			}
			int distance = distanceToDrop(pos, next, Math.min(best, slopeDistance));
			if (distance < best) {
				best = distance;
				exits.clear();
			}
			if (distance == best) {
				exits.add(direction);
			}
		}
		for (Direction exit : exits) {
			BlockPos next = pos.relative(exit);
			FluidState existing = getFluidState(next);
			FluidState incoming = horizontalSupply(next, amount);
			if (existing.is(fluid) ? incoming.getAmount() > existing.getAmount()
					: existing.canBeReplacedWith(this, next, incoming, exit)) {
				place(next, incoming.createLegacyBlock());
			}
		}
	}

	/** Use the strongest connected neighbour and the default water source conversion rule.
	 * Servers can change the rule without telling the client. */
	private FluidState horizontalSupply(BlockPos pos, int amount) {
		int sources = 0;
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos neighbour = pos.relative(direction);
			FluidState supply = getFluidState(neighbour);
			if (supply.is(fluid) && open(neighbour, direction.getOpposite(), pos)) {
				amount = Math.max(amount, supply.getAmount() - dropOff);
				if (supply.isSource()) {
					sources++;
				}
			}
		}
		if (fluid == Fluids.WATER && sources >= 2) {
			BlockState floor = getBlockState(pos.below());
			if (floor.isSolid() || floor.getFluidState().isSourceOfType(fluid)) {
				return fluid.getSource();
			}
		}
		return fluid.getFlowing(amount);
	}

	/** Shortest open path from a candidate neighbour, without doubling back through the origin. */
	private int distanceToDrop(BlockPos origin, BlockPos start, int limit) {
		if (hole(start)) {
			return 0;
		}
		Set<BlockPos> seen = new HashSet<>();
		seen.add(origin);
		seen.add(start);
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start);
		for (int distance = 1; distance <= limit && !queue.isEmpty(); distance++) {
			for (int left = queue.size(); left > 0; left--) {
				BlockPos pos = queue.removeFirst();
				for (Direction dir : Direction.Plane.HORIZONTAL) {
					BlockPos next = pos.relative(dir);
					if (seen.contains(next) || !open(pos, dir, next)) {
						continue;
					}
					if (hole(next)) {
						return distance;
					}
					seen.add(next);
					queue.addLast(next);
				}
			}
		}
		return Integer.MAX_VALUE;
	}
}
