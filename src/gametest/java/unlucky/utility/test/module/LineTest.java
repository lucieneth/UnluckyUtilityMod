package unlucky.utility.test.module;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.movement.Line;
import unlucky.utility.client.module.modules.render.Freecam;

import static unlucky.utility.test.module.ModuleTestSupport.LOGGER;

/**
 * Line plans a sprint-jump across a two-block gap onto a single block, makes it with real key
 * presses, and its movement prediction matches the game tick for tick while it does. Then the same
 * jump again from Freecam: the body must make it while the free camera stays where it was. Then two
 * that take several jumps: a four-block climb, and pillar to pillar by way of one off to the side.
 */
public final class LineTest implements ModuleTest {
	@Override
	public List<Class<? extends Module>> covers() {
		return List.of(Line.class, Freecam.class);
	}

	@Override
	public void run(ClientGameTestContext context, TestServerContext server) {
		Line line = context.computeOnClient(mc -> UnluckyClient.INSTANCE.modules.get(Line.class));
		Freecam freecam = context.computeOnClient(mc -> UnluckyClient.INSTANCE.modules.get(Freecam.class));
		boolean wasEnabled = line.isEnabled();
		boolean wasSimCheck = line.simCheck.get();
		boolean wasFreecam = freecam.isEnabled();
		Vec3 home = context.computeOnClient(mc -> mc.player.position());
		List<String> problems = new ArrayList<>();

		// A runway in the air, a two-block gap, and one block to land on.
		int bx = (int) Math.floor(home.x) + 40;
		int by = (int) Math.floor(home.y) + 6;
		int bz = (int) Math.floor(home.z);
		BlockPos target = new BlockPos(bx + 8, by, bz);

		server.runCommand("gamemode survival @p");
		server.runCommand("effect clear @p");
		server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
				bx - 2, by, bz - 3, bx + 11, by + 4, bz + 3));
		server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone",
				bx, by, bz - 1, bx + 5, by, bz + 1));
		server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 8, by, bz));
		try {
			context.runOnClient(mc -> {
				Line.resetShadow();
				line.simCheck.set(true);
			});
			attempt(context, server, line, freecam, target, bx, by, bz, false, problems);

			int shadowTicks = context.computeOnClient(mc -> Line.shadowTicks);
			double shadowError = context.computeOnClient(mc -> Line.shadowMaxError);
			LOGGER.info("[line] sim check: {} ticks compared, worst error {} ({})", shadowTicks, shadowError,
					context.computeOnClient(mc -> Line.shadowWorst));
			if (shadowTicks < 10) {
				problems.add("the sim check compared only " + shadowTicks + " ticks");
			}
			if (shadowError > 1.0e-7) {
				problems.add("the movement prediction was off by " + shadowError + " in one tick: "
						+ context.computeOnClient(mc -> Line.shadowWorst));
			}

			context.runOnClient(mc -> line.simCheck.set(false));
			attempt(context, server, line, freecam, target, bx, by, bz, true, problems);

			// Four blocks up, one jump per block, with a turn halfway: a climb, not a single jump.
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
					bx - 2, by, bz - 3, bx + 11, by + 6, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone",
					bx, by, bz - 1, bx + 5, by, bz + 1));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 6, by + 1, bz));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 7, by + 2, bz));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 7, by + 3, bz + 1));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 7, by + 4, bz + 2));
			BlockPos top = new BlockPos(bx + 7, by + 4, bz + 2);
			attempt(context, server, line, freecam, top, bx, by, bz, false, problems);

			// Pillar to pillar: too far for one jump, so by way of a pillar off to the side.
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
					bx - 2, by, bz - 3, bx + 11, by + 6, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 2, by, bz));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 5, by, bz + 2));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:stone", bx + 8, by, bz));
			attempt(context, server, line, freecam, new BlockPos(bx + 8, by, bz), bx, by, bz, false, problems);

			// On open ground: a block stacked on an L of blocks, one step up then another.
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
					bx - 2, by, bz - 3, bx + 11, by + 6, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:obsidian",
					bx - 2, by, bz - 3, bx + 11, by, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:moss_block", bx + 7, by + 1, bz));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:moss_block", bx + 8, by + 1, bz));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:moss_block", bx + 8, by + 1, bz - 1));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:moss_block", bx + 8, by + 2, bz));
			attempt(context, server, line, freecam, new BlockPos(bx + 8, by + 2, bz), bx, by, bz, false, problems);

			// A two-high pillar off the floor: up a shulker box, up a two-high pile, then across.
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
					bx - 2, by + 1, bz - 3, bx + 11, by + 6, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "setblock %d %d %d minecraft:purple_shulker_box", bx + 5,
					by + 1, bz));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:moss_block", bx + 6, by + 1,
					bz + 1, bx + 6, by + 2, bz + 1));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:moss_block", bx + 9, by + 1,
					bz + 1, bx + 9, by + 2, bz + 1));
			attempt(context, server, line, freecam, new BlockPos(bx + 9, by + 2, bz + 1), bx, by, bz, false, problems);

			if (!context.computeOnClient(mc -> mc.getConnection() != null && mc.level != null)) {
				problems.add("Line got the player disconnected");
			}
		} finally {
			context.runOnClient(mc -> {
				line.debugRun(false);
				line.debugTarget(null);
				line.simCheck.set(wasSimCheck);
				line.setEnabledSilently(wasEnabled);
				freecam.setEnabledSilently(wasFreecam);
			});
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air",
					bx - 2, by, bz - 3, bx + 11, by + 6, bz + 3));
			server.runCommand(String.format(Locale.ROOT, "tp @p %.3f %.3f %.3f", home.x, home.y, home.z));
			server.runCommand("gamemode creative @p");
			context.waitTicks(25);
		}

		if (!problems.isEmpty()) {
			throw new AssertionError("Line contracts failed: " + String.join("; ", problems));
		}
		LOGGER.info("[line] planned, jumped and landed, from first person, from Freecam and over several jumps");
	}

	/** Stands the player on the runway, plans the jump onto {@code target} and plays it. */
	private static void attempt(ClientGameTestContext context, TestServerContext server, Line line, Freecam freecam,
			BlockPos target, int bx, int by, int bz, boolean inFreecam, List<String> problems) {
		String tag = (inFreecam ? "from Freecam: " : "") + "to " + target.toShortString() + ": ";
		context.runOnClient(mc -> {
			line.debugTarget(null);
			line.setEnabledSilently(false);
			freecam.setEnabledSilently(false);
		});
		server.runCommand(String.format(Locale.ROOT, "tp @p %.3f %.3f %.3f -90 20", bx + 2.5, by + 1.0, bz + 0.5));
		context.waitTicks(20);
		context.runOnClient(mc -> mc.player.setDeltaMovement(Vec3.ZERO)); // a teleport keeps the velocity
		context.waitTicks(10);
		Vec3 camera = context.computeOnClient(mc -> {
			if (inFreecam) {
				freecam.setEnabledSilently(true);
			}
			line.debugTarget(target);
			line.setEnabledSilently(true);
			return inFreecam ? freecam.getPosition() : null;
		});

		boolean solved = false;
		boolean settled = false;
		String last = "";
		for (int tick = 0; tick < 300 && !settled; tick++) {
			context.waitTicks(1);
			String now = context.computeOnClient(mc -> line.status());
			if (!now.equals(last)) {
				LOGGER.info("[line] {}tick {}: {}", tag, tick, now);
				last = now;
			}
			solved = now.startsWith("solved");
			settled = solved || now.startsWith("no_") || now.startsWith("already");
		}
		String planned = context.computeOnClient(mc -> line.status());
		if (!solved) {
			problems.add(tag + "Line never found a way onto " + target.toShortString() + " (status: " + planned + ")");
			return;
		}
		int before = context.computeOnClient(mc -> line.runsCompleted());
		context.runOnClient(mc -> line.debugRun(true));
		boolean finished = false;
		// Ticks spent standing still on a block other than the target: a route should flow, not stop.
		int stops = 0;
		for (int tick = 0; tick < 200 && !finished; tick++) {
			context.waitTicks(1);
			finished = context.computeOnClient(mc -> line.runsCompleted() > before || !line.isEnabled());
			boolean still = context.computeOnClient(mc -> mc.player.onGround()
					&& mc.player.getDeltaMovement().horizontalDistanceSqr() < 1.0e-6
					&& !mc.player.blockPosition().below().equals(target));
			if (!finished && tick > 2 && still) {
				stops++;
			}
		}
		context.runOnClient(mc -> line.debugRun(false));
		context.waitTicks(5);
		Vec3 end = context.computeOnClient(mc -> mc.player.position());
		boolean onGround = context.computeOnClient(mc -> mc.player.onGround());
		double drift = context.computeOnClient(mc -> line.runMaxDrift());
		LOGGER.info("[line] {}{}; run ended at ({}, {}, {}) onGround={} drift={} stops={} status={}", tag, planned,
				end.x, end.y, end.z, onGround, drift, stops, context.computeOnClient(mc -> line.status()));
		if (stops > 0) {
			problems.add(tag + "the run stood still for " + stops + " ticks on the way instead of jumping straight on");
		}
		if (!finished) {
			problems.add(tag + "the run never finished (status: " + context.computeOnClient(mc -> line.status()) + ")");
		}
		if (!context.computeOnClient(mc -> line.isEnabled())) {
			problems.add(tag + "Line turned itself off during a run nobody interfered with");
		}
		if (!onGround || Math.abs(end.y - (target.getY() + 1.0)) > 1.0e-6 || Math.floor(end.x) != target.getX()
				|| Math.floor(end.z) != target.getZ()) {
			problems.add(String.format(Locale.ROOT, "%sthe run did not end standing on the target: at (%.3f, %.3f, %.3f), "
					+ "target block (%d, %d, %d)", tag, end.x, end.y, end.z, target.getX(), target.getY(), target.getZ()));
		}
		if (drift > 1.0e-6) {
			problems.add(tag + "the player left the planned path by " + drift + " blocks");
		}
		if (camera != null) {
			Vec3 after = context.computeOnClient(mc -> freecam.getPosition());
			if (after.distanceTo(camera) > 1.0e-6) {
				problems.add(String.format(Locale.ROOT, "the run moved the free camera from (%.3f, %.3f, %.3f) to "
						+ "(%.3f, %.3f, %.3f) instead of only the body", camera.x, camera.y, camera.z, after.x, after.y,
						after.z));
			}
		}
	}
}
