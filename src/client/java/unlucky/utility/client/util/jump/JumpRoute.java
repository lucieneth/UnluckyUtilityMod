package unlucky.utility.client.util.jump;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/**
 * The blocks to hop between on the way to a target, worked out roughly before the exact search.
 *
 * <p>A shortest path over the block tops in the snapshot that a player fits on, where two tops
 * are linked if you can walk from one to the other, or if a jump of that rise and length is
 * within what the player's jump can do. It knows nothing about ceilings or momentum, so it only
 * steers: {@link JumpSolver} faces each landing block in turn and still has to find real presses.
 *
 * <p>The result is the landing block of every jump on the route, ending with the target.
 */
final class JumpRoute {
	private static final int REACH = 5;
	/** Blocks a tick, horizontally, that a jump is assumed to manage in the air from a short run. */
	private static final double AIR_PACE = 0.28;
	private static final double WALK_PACE = 0.28;

	private final JumpWorld w;
	private final LongSet banned;
	private final Long2DoubleOpenHashMap tops = new Long2DoubleOpenHashMap();
	private final double maxRise;
	private final double paceScale;

	private JumpRoute(JumpWorld w, LongSet banned) {
		this.w = w;
		this.banned = banned;
		tops.defaultReturnValue(Double.NEGATIVE_INFINITY);
		double v = w.jumpStrength + w.jumpBoost;
		double h = 0.0;
		while (v > 0.0) {
			h += v;
			v = (v - w.gravity) * 0.98;
		}
		maxRise = h - 0.02;
		paceScale = Math.max(1.0, w.sprintSpeed / 0.13);
	}

	/**
	 * Landing blocks to head for in order, the last one {@code target}; just the target when no route
	 * is known. {@code banned} blocks are ones the exact search could not land on: never via those.
	 */
	static long[] find(JumpWorld w, JumpSim.State start, BlockPos target, LongSet banned) {
		return find(w, start, target, banned, new String[1]);
	}

	/** As {@link #find(JumpWorld, JumpSim.State, BlockPos, LongSet)}, with why there is no route in {@code why[0]}. */
	static long[] find(JumpWorld w, JumpSim.State start, BlockPos target, LongSet banned, String[] why) {
		long goal = target.asLong();
		why[0] = "";
		if (start.support == goal) {
			return new long[] { goal };
		}
		if (start.support == JumpWorld.NONE) {
			why[0] = "no route: not standing on a block";
			return new long[] { goal };
		}
		return new JumpRoute(w, banned).search(start.support, goal, why);
	}

	private long[] search(long from, long goal, String[] why) {
		if (Double.isNaN(top(from))) {
			why[0] = "no route: the block underfoot has no room above it";
			return new long[] { goal };
		}
		if (Double.isNaN(top(goal))) {
			why[0] = "no route: the target has no room to stand on";
			return new long[] { goal };
		}
		double goalTop = top(goal);
		long highest = from;
		long nearest = from;
		double nearestD = Double.MAX_VALUE;
		Long2DoubleOpenHashMap cost = new Long2DoubleOpenHashMap();
		cost.defaultReturnValue(Double.MAX_VALUE);
		Long2LongOpenHashMap parent = new Long2LongOpenHashMap();
		LongOpenHashSet jumpedInto = new LongOpenHashSet();
		LongOpenHashSet done = new LongOpenHashSet();
		PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
		cost.put(from, 0.0);
		open.add(new double[] { 0.0, Double.longBitsToDouble(from) });
		int fall = (int) Math.ceil(w.maxFall) + 1;
		int rise = (int) Math.ceil(maxRise) + 1;
		while (!open.isEmpty()) {
			double[] entry = open.poll();
			long at = Double.doubleToRawLongBits(entry[1]);
			if (!done.add(at)) {
				continue;
			}
			if (at == goal) {
				return unwind(from, goal, parent, jumpedInto);
			}
			if (done.size() > 20_000) {
				break;
			}
			int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
			double topA = top(at);
			if (topA > top(highest)) {
				highest = at;
			}
			double off = Math.hypot(x - BlockPos.getX(goal), z - BlockPos.getZ(goal));
			if (off < nearestD) {
				nearestD = off;
				nearest = at;
			}
			for (int dx = -REACH; dx <= REACH; dx++) {
				for (int dz = -REACH; dz <= REACH; dz++) {
					double d = Math.sqrt(dx * dx + dz * dz);
					if (d == 0.0 || d > REACH + 0.5) {
						continue;
					}
					for (int dy = -fall; dy <= rise; dy++) {
						long next = BlockPos.asLong(x + dx, y + dy, z + dz);
						if (done.contains(next)) {
							continue;
						}
						double topB = top(next);
						if (Double.isNaN(topB)) {
							continue;
						}
						double up = topB - topA;
						if (up > maxRise || -up > w.maxFall) {
							continue;
						}
						boolean walk = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && up <= w.stepHeight + 1.0E-6;
						double step;
						if (walk) {
							step = d / (WALK_PACE * paceScale);
						} else {
							int air = airTicks(up);
							if (d - 1.6 > air * AIR_PACE * paceScale) {
								continue;
							}
							step = Math.max(air, d / (0.36 * paceScale)) + 3.0;
						}
						double total = entry[0] + step;
						if (total < cost.get(next)) {
							cost.put(next, total);
							parent.put(next, at);
							if (walk) {
								jumpedInto.remove(next);
							} else {
								jumpedInto.add(next);
							}
							open.add(new double[] { total, Double.longBitsToDouble(next) });
						}
					}
				}
			}
		}
		why[0] = String.format(java.util.Locale.ROOT,
				"no route: %d tops reachable, highest feet y %.2f at %s, closest %.1f away at %s (feet y %.2f), target feet y %.2f, a jump rises at most %.2f",
				done.size(), top(highest), BlockPos.of(highest).toShortString(), nearestD,
				BlockPos.of(nearest).toShortString(), top(nearest), goalTop, maxRise);
		return new long[] { goal };
	}

	private static long[] unwind(long from, long goal, Long2LongOpenHashMap parent, LongOpenHashSet jumpedInto) {
		List<Long> landings = new ArrayList<>();
		landings.add(goal);
		for (long at = parent.get(goal); at != from; at = parent.get(at)) {
			if (jumpedInto.contains(at)) {
				landings.add(at);
			}
		}
		Collections.reverse(landings);
		long[] out = new long[landings.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = landings.get(i);
		}
		return out;
	}

	/** Ticks in the air for a jump that lands {@code up} blocks higher than it left. */
	private int airTicks(double up) {
		double v = w.jumpStrength + w.jumpBoost;
		double h = 0.0;
		for (int t = 1; t < 60; t++) {
			h += v;
			v = (v - w.gravity) * 0.98;
			if (v < 0.0 && h <= up) {
				return t;
			}
		}
		return 60;
	}

	/** Feet height standing on this block, or NaN when it is not somewhere a player fits. */
	private double top(long pos) {
		double cached = tops.get(pos);
		if (cached != Double.NEGATIVE_INFINITY) {
			return cached;
		}
		int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
		double top = Double.NaN;
		if (!banned.contains(pos) && x >= w.minX() && x <= w.maxX() && z >= w.minZ() && z <= w.maxZ() && y >= w.minY() && y <= w.maxY()) {
			double t = w.topOf(x, y, z);
			if (!Double.isNaN(t) && t > y + 0.25) {
				double hw = w.halfWidth;
				AABB box = new AABB(x + 0.5 - hw, t, z + 0.5 - hw, x + 0.5 + hw, t + w.height, z + 0.5 + hw)
						.deflate(1.0E-6);
				if (w.collect(box, null, x + 0.5, t, z + 0.5) == JumpWorld.NONE
						&& !w.touchesAvoid(box.minX, box.minY - 0.1, box.minZ, box.maxX, box.maxY, box.maxZ)) {
					top = t;
				}
			}
		}
		tops.put(pos, top);
		return top;
	}
}
