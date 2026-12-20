package unlucky.utility.client.util.jump;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import unlucky.utility.client.util.jump.JumpSim.State;

/**
 * Finds the keys to hold, tick by tick, to get from a standing start onto one block.
 *
 * <p>A best-first search over {@link JumpSim}: each step holds one combination of keys for one,
 * two or four ticks, the cost is ticks, and states that are nearly the same place at nearly the
 * same speed are tried once. The camera is not searched — it always faces the landing block, and
 * the strafe keys supply the sideways choices — which is what keeps the search small and the
 * result something a hand could do.
 *
 * <p>A landing only counts once the player has let go of everything and come to rest still on
 * the block. Arriving is easy; arriving slowly enough to stay is the jump.
 *
 * <p>Touches nothing but the snapshot, so it runs off the client thread.
 */
public final class JumpSolver {
	private static final int MAX_EXPANSIONS = 150_000;
	private static final long MAX_NANOS = 1_500_000_000L;
	/** Routes to try when a hop on one turns out impossible. */
	private static final int MAX_ROUTES = 4;
	/** For a whole route of hops. */
	private static final long MAX_TOTAL_NANOS = 6_000_000_000L;
	private static final double WEIGHT = 1.5;
	private static final int[] DURATIONS_MASK = { 0, 1, 1, 0, 1 }; // emit after 1, 2 and 4 ticks
	private static final int MAX_DURATION = 4;
	private static final int MAX_COAST = 16;
	/** In a node's keys, not a key: faces the block after this one instead of this one. */
	private static final int AIM_NEXT = 1 << 10;

	private static final int[] MOVES = {
			JumpSim.FORWARD | JumpSim.SPRINT,
			JumpSim.FORWARD | JumpSim.SPRINT | JumpSim.LEFT,
			JumpSim.FORWARD | JumpSim.SPRINT | JumpSim.RIGHT,
			0,
			JumpSim.BACK,
			JumpSim.FORWARD,
	};

	/** A solved jump: what to hold on each tick, and where that should put the player. */
	public static final class Plan {
		/** Keys for tick {@code i}, as {@link JumpSim} bits. */
		public final int[] keys;
		/** Body yaw for tick {@code i}. */
		public final float[] yaws;
		/** Position before tick {@code i} at {@code 3 * i}; one entry more than there are ticks. */
		public final double[] path;
		public final int ticks;
		/** Where the plan leaves the player: at rest, or just landed for a hop on the way. */
		final State end;

		Plan(int[] keys, float[] yaws, double[] path, State end) {
			this.keys = keys;
			this.yaws = yaws;
			this.path = path;
			this.ticks = keys.length;
			this.end = end;
		}

		/** This plan, then {@code next} from where this one stops. */
		Plan then(Plan next) {
			int[] k = java.util.Arrays.copyOf(keys, ticks + next.ticks);
			System.arraycopy(next.keys, 0, k, ticks, next.ticks);
			float[] y = java.util.Arrays.copyOf(yaws, ticks + next.ticks);
			System.arraycopy(next.yaws, 0, y, ticks, next.ticks);
			double[] p = java.util.Arrays.copyOf(path, 3 * (ticks + next.ticks + 1));
			System.arraycopy(next.path, 0, p, 3 * ticks, next.path.length);
			return new Plan(k, y, p, next.end);
		}
	}

	public enum Outcome { SOLVED, NO_ROOM, ALREADY_THERE, NO_PATH, CANCELLED }

	public static final class Result {
		public final Outcome outcome;
		public final Plan plan;
		public final int expansions;
		/** Why a search came up empty, for the log. */
		public String detail = "";

		public Result(Outcome outcome, Plan plan, int expansions) {
			this.outcome = outcome;
			this.plan = plan;
			this.expansions = expansions;
		}
	}

	private static final class Node {
		final State state;
		final Node parent;
		final int keys;
		final boolean jump;
		final int ticks;
		final int g;
		final double f;

		Node(State state, Node parent, int keys, boolean jump, int ticks, int g, double f) {
			this.state = state;
			this.parent = parent;
			this.keys = keys;
			this.jump = jump;
			this.ticks = ticks;
			this.g = g;
			this.f = f;
		}
	}

	private JumpSolver() {
	}

	/** Where the body faces on the next tick: at the target, or unchanged once nearly on top of it. */
	public static float yawFor(State s, double tx, double tz) {
		double dx = tx - s.x;
		double dz = tz - s.z;
		if (dx * dx + dz * dz < 0.16) {
			return s.yaw;
		}
		return (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
	}

	/**
	 * @param target the block to end up standing on
	 * @param cancel set from another thread to abandon the search
	 */
	public static Result solve(JumpWorld w, State start, BlockPos target, AtomicBoolean cancel) {
		double top = w.topOf(target.getX(), target.getY(), target.getZ());
		if (Double.isNaN(top)) {
			return new Result(Outcome.NO_ROOM, null, 0);
		}
		double tx = target.getX() + 0.5;
		double tz = target.getZ() + 0.5;
		long targetPos = target.asLong();
		double hw = w.halfWidth;
		AABB standing = new AABB(tx - hw, top, tz - hw, tx + hw, top + w.height, tz + hw).deflate(1.0E-6);
		if (w.collect(standing, null, tx, top, tz) != JumpWorld.NONE
				|| w.touchesAvoid(standing.minX, standing.minY, standing.minZ, standing.maxX, standing.maxY,
						standing.maxZ)) {
			return new Result(Outcome.NO_ROOM, null, 0);
		}
		if (start.onGround && start.support == targetPos) {
			return new Result(Outcome.ALREADY_THERE, null, 0);
		}

		// Further than one jump: hop from block to block along a rough route, each jump going on from
		// where the last landed. Straight at the target if that fails.
		long deadline = System.nanoTime() + MAX_TOTAL_NANOS;
		// A block the rough route picked but no real jump lands on is ruled out, and it routes again.
		LongOpenHashSet banned = new LongOpenHashSet();
		String via = "";
		String[] why = new String[1];
		for (int attempt = 0; attempt < MAX_ROUTES; attempt++) {
			long[] route = JumpRoute.find(w, start, target, banned, why);
			if (route.length <= 1) {
				if (attempt == 0 && !why[0].isEmpty()) {
					via = why[0] + "; straight: ";
				}
				break;
			}
			int[] failedAt = new int[1];
			Result hops = hops(w, start, route, 0, deadline, cancel, failedAt);
			if (hops.outcome != Outcome.NO_PATH) {
				return hops;
			}
			via = "via " + (route.length - 1) + " blocks: " + hops.detail + "; straight: ";
			int i = failedAt[0];
			if (i < route.length - 1) {
				banned.add(route[i]); // could not land there
			} else if (i > 0) {
				banned.add(route[i - 1]); // could not jump on to the target from there
			} else {
				break;
			}
		}
		Result direct = search(w, start, target, deadline, cancel, true, null);
		if (direct.outcome == Outcome.NO_PATH) {
			direct.detail = via + direct.detail;
		}
		return direct;
	}

	/**
	 * Each landing block of the route in turn, from {@code i} on. A block on the way only has to be
	 * landed on, and the next jump goes straight off it with whatever speed the landing left; only
	 * if the rest of the route cannot be done from there does it stop on that block first. The last
	 * block is always landed on to stay.
	 */
	private static Result hops(JumpWorld w, State at, long[] route, int i, long deadline, AtomicBoolean cancel,
			int[] failedAt) {
		BlockPos block = BlockPos.of(route[i]);
		boolean last = i == route.length - 1;
		Result failed = null;
		int expansions = 0;
		BlockPos next = last ? null : BlockPos.of(route[i + 1]);
		for (int stop = last ? 1 : 0; stop <= 1; stop++) {
			Result hop = search(w, at, block, deadline, cancel, stop == 1, next);
			expansions += hop.expansions;
			if (hop.outcome == Outcome.CANCELLED) {
				return hop;
			}
			if (hop.outcome != Outcome.SOLVED) {
				if (failed == null) {
					failedAt[0] = i;
					failed = new Result(hop.outcome, null, 0);
					failed.detail = "hop " + (i + 1) + " of " + route.length + " onto " + block.toShortString() + ": "
							+ hop.detail;
				}
				continue;
			}
			if (last) {
				return new Result(Outcome.SOLVED, hop.plan, expansions);
			}
			Result rest = hops(w, hop.plan.end, route, i + 1, deadline, cancel, failedAt);
			expansions += rest.expansions;
			if (rest.outcome == Outcome.SOLVED) {
				return new Result(Outcome.SOLVED, hop.plan.then(rest.plan), expansions);
			}
			if (rest.outcome == Outcome.CANCELLED) {
				return rest;
			}
			failed = rest;
		}
		Result out = new Result(Outcome.NO_PATH, null, expansions);
		out.detail = failed == null ? "" : failed.detail;
		return out;
	}

	/**
	 * One jump onto {@code target}. With {@code stop} it ends at rest on it; without, the first tick
	 * standing on it will do. When there is a {@code next} block to go on to, the body may turn to
	 * face it near the landing, and a landing already moving towards it is preferred over one that
	 * would have to turn round first.
	 */
	private static Result search(JumpWorld w, State start, BlockPos target, long totalDeadline, AtomicBoolean cancel,
			boolean stop, BlockPos next) {
		double tx = target.getX() + 0.5;
		double tz = target.getZ() + 0.5;
		long targetPos = target.asLong();
		boolean onward = next != null && !stop;
		double nx = onward ? next.getX() + 0.5 : tx;
		double nz = onward ? next.getZ() + 0.5 : tz;
		Node fallback = null;
		if (start.onGround && start.support == targetPos) {
			return new Result(Outcome.SOLVED, new Plan(new int[0], new float[0],
					new double[] { start.x, start.y, start.z }, start.copy()), 0);
		}
		JumpSim sim = new JumpSim();
		// A sprint-jump averages about 0.36 blocks a tick at the default speed.
		double pace = 0.36 * Math.max(1.0, w.sprintSpeed / 0.13);
		State first = start.copy();
		first.peakY = first.y;
		PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
		Long2IntOpenHashMap seen = new Long2IntOpenHashMap();
		seen.defaultReturnValue(Integer.MAX_VALUE);
		open.add(new Node(first, null, 0, false, 0, 0, estimate(first, tx, tz, pace)));
		seen.put(key(first, start), 0);

		State coast = new State();
		long deadline = Math.min(System.nanoTime() + MAX_NANOS, totalDeadline);
		int expansions = 0;
		int deaths = 0;
		int landings = 0;
		double nearest = Double.MAX_VALUE;
		String nearestAt = "";
		while (!open.isEmpty()) {
			if (cancel.get()) {
				return new Result(Outcome.CANCELLED, null, expansions);
			}
			if (expansions >= MAX_EXPANSIONS || System.nanoTime() > deadline) {
				break;
			}
			Node node = open.poll();
			State from = node.state;
			if (seen.get(key(from, start)) < node.g) {
				continue;
			}
			expansions++;
			double away = Math.hypot(tx - from.x, tz - from.z);
			if (away < nearest) {
				nearest = away;
				nearestAt = String.format(java.util.Locale.ROOT, "(%.2f, %.2f, %.2f) ground=%s t=%d", from.x, from.y,
						from.z, from.onGround, node.g);
			}
			if (from.onGround && from.support == targetPos) {
				landings++;
			}

			if (from.onGround && from.support == targetPos && node.parent != null
					&& (!stop || rests(sim, w, from, coast, targetPos, tx, tz))) {
				// On the way: a landing that is carrying the body away from the next block means a
				// turn on the spot, so keep looking for one that is not, and settle for it otherwise.
				boolean heading = !onward || from.vx * (nx - from.x) + from.vz * (nz - from.z) >= 0.0;
				if (heading) {
					return new Result(Outcome.SOLVED, rebuild(sim, w, start, node, tx, tz, nx, nz, stop), expansions);
				}
				if (fallback == null) {
					fallback = node;
				}
			}

			boolean mayJump = from.onGround && (!w.mayfly || from.sinceJump >= 8);
			// Turning towards the next block only makes sense close to this one.
			boolean mayAim = onward && away < 3.0;
			for (int aim = 0; aim <= (mayAim ? AIM_NEXT : 0); aim += AIM_NEXT) {
			for (int move : MOVES) {
				for (int jump = 0; jump <= (mayJump ? 1 : 0); jump++) {
					State s = from.copy();
					boolean grounded = s.onGround;
					for (int t = 1; t <= MAX_DURATION; t++) {
						int keys = t == 1 && jump == 1 ? move | JumpSim.JUMP : move;
						sim.step(w, s, keys, aim != 0 ? yawFor(s, nx, nz) : yawFor(s, tx, tz));
						// Already fallen further than allowed: wherever this lands is too far down.
						if (s.dead || s.peakY - s.y > w.maxFall) {
							deaths++;
							break;
						}
						boolean changed = s.onGround != grounded;
						if (changed || DURATIONS_MASK[t] == 1) {
							int g = node.g + t;
							long k = key(s, start);
							if (g < seen.get(k)) {
								seen.put(k, g);
								open.add(new Node(s.copy(), node, move | aim, jump == 1, t, g,
										g + WEIGHT * estimate(s, tx, tz, pace)));
							}
						}
						if (changed) {
							break;
						}
					}
				}
			}
			}
		}
		if (fallback != null) {
			return new Result(Outcome.SOLVED, rebuild(sim, w, start, fallback, tx, tz, nx, nz, stop), expansions);
		}
		Result none = new Result(Outcome.NO_PATH, null, expansions);
		none.detail = String.format(java.util.Locale.ROOT, "%d expanded, %d left open, %d dead ends, %d landings that "
				+ "did not stop, nearest %.2f at %s", expansions, open.size(), deaths, landings, nearest, nearestAt);
		return none;
	}

	private static double estimate(State s, double tx, double tz, double pace) {
		return Math.max(0.0, Math.hypot(tx - s.x, tz - s.z) - 0.3) / pace;
	}

	/** Lets go of the keys and checks the player stops while still standing on the target. */
	private static boolean rests(JumpSim sim, JumpWorld w, State from, State scratch, long targetPos, double tx,
			double tz) {
		scratch.set(from);
		for (int i = 0; i < MAX_COAST; i++) {
			if (scratch.vx == 0.0 && scratch.vz == 0.0 && i > 0) {
				return true;
			}
			sim.step(w, scratch, 0, yawFor(scratch, tx, tz));
			if (scratch.dead || !scratch.onGround || scratch.support != targetPos) {
				return false;
			}
		}
		return false;
	}

	private static Plan rebuild(JumpSim sim, JumpWorld w, State start, Node goal, double tx, double tz, double nx,
			double nz, boolean stop) {
		List<Node> chain = new ArrayList<>();
		for (Node n = goal; n.parent != null; n = n.parent) {
			chain.add(n);
		}
		int total = goal.g + MAX_COAST;
		int[] keys = new int[total];
		float[] yaws = new float[total];
		double[] path = new double[3 * (total + 1)];
		State s = start.copy();
		s.peakY = s.y;
		int tick = 0;
		for (int i = chain.size() - 1; i >= 0; i--) {
			Node n = chain.get(i);
			boolean aim = (n.keys & AIM_NEXT) != 0;
			int held = n.keys & ~AIM_NEXT;
			for (int t = 1; t <= n.ticks; t++) {
				tick = record(sim, w, s, t == 1 && n.jump ? held | JumpSim.JUMP : held, aim ? nx : tx, aim ? nz : tz,
						keys, yaws, path, tick);
			}
		}
		// Hands off until stopped, so the run ends at rest rather than sliding off the far side.
		for (int i = 0; stop && i < MAX_COAST; i++) {
			if (s.vx == 0.0 && s.vz == 0.0 && i > 0) {
				break;
			}
			tick = record(sim, w, s, 0, tx, tz, keys, yaws, path, tick);
		}
		path[3 * tick] = s.x;
		path[3 * tick + 1] = s.y;
		path[3 * tick + 2] = s.z;
		return new Plan(java.util.Arrays.copyOf(keys, tick), java.util.Arrays.copyOf(yaws, tick),
				java.util.Arrays.copyOf(path, 3 * (tick + 1)), s);
	}

	private static int record(JumpSim sim, JumpWorld w, State s, int k, double tx, double tz, int[] keys,
			float[] yaws, double[] path, int tick) {
		float yaw = yawFor(s, tx, tz);
		keys[tick] = k;
		yaws[tick] = yaw;
		path[3 * tick] = s.x;
		path[3 * tick + 1] = s.y;
		path[3 * tick + 2] = s.z;
		sim.step(w, s, k, yaw);
		return tick + 1;
	}

	/**
	 * Buckets a state for "been here already": position to an eighth of a block, speed to a few
	 * hundredths, plus the two flags that change what the next tick does.
	 */
	private static long key(State s, State origin) {
		long x = (long) Math.floor((s.x - origin.x) * 8.0) + 1024 & 2047;
		long y = (long) Math.floor((s.y - origin.y) * 8.0) + 1024 & 2047;
		long z = (long) Math.floor((s.z - origin.z) * 8.0) + 1024 & 2047;
		long vx = (long) Math.floor(s.vx * 12.5) + 64 & 127;
		long vy = (long) Math.floor(s.vy * 8.0) + 64 & 127;
		long vz = (long) Math.floor(s.vz * 12.5) + 64 & 127;
		long flags = (s.onGround ? 1 : 0) | (s.sprinting ? 2 : 0);
		return x | y << 11 | z << 22 | vx << 33 | vy << 40 | vz << 47 | flags << 54;
	}
}
