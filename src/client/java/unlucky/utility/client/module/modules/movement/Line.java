package unlucky.utility.client.module.modules.movement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import unlucky.utility.client.UnluckyClient;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.mixin.LivingEntityAccessor;
import unlucky.utility.client.mixin.LocalPlayerAccessor;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.module.modules.render.Freecam;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ChatUtil;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.InputActionCoordinator;
import unlucky.utility.client.util.InputActionCoordinator.Key;
import unlucky.utility.client.util.Keys;
import unlucky.utility.client.util.Render3D;
import unlucky.utility.client.util.RotationManager;
import unlucky.utility.client.util.jump.JumpSim;
import unlucky.utility.client.util.jump.JumpSim.State;
import unlucky.utility.client.util.jump.JumpSolver;
import unlucky.utility.client.util.jump.JumpSolver.Outcome;
import unlucky.utility.client.util.jump.JumpSolver.Plan;
import unlucky.utility.client.util.jump.JumpWorld;

/**
 * Point at a block, see the jump, hold a key to make it.
 *
 * <p>While you stand still, Line searches for the quickest run of key presses that ends with you
 * standing on the block under your crosshair, and draws the path that run would take. Holding the
 * run key plays it: the real movement keys, the real camera, one tick at a time.
 *
 * <p><b>Nothing here moves the player.</b> The module only presses keys and turns the view, so
 * every jump it makes is one the keyboard could have made, at the speed the game allows. What it
 * adds is knowing in advance, to the tick, which presses land.
 *
 * <p><b>It knows because it runs the game's own movement ahead of time.</b> {@link JumpSim} is a
 * line-by-line copy of the player's walking and jumping code. That copy is the whole risk — if it
 * drifts from the real thing by a hair per tick, the landing is off by a block — so "Sim check"
 * runs it beside every real tick and reports the difference.
 *
 * <p><b>It stops rather than argues.</b> Touch a movement key (outside Freecam, where they fly the camera), take damage, open a screen, or
 * have the server move you, and the module turns itself off mid-run. Releasing the run key just
 * ends the run. If the player ends up somewhere the plan did not expect, the plan is thrown away
 * and, while the key is held, a new one is found for the same block. During a run the mouse
 * cannot turn you sideways, and the target stays put whatever the crosshair crosses.
 *
 * <p><b>Works from Freecam.</b> In Freecam the crosshair of the free camera picks the block, and
 * the run walks your body while the camera stays where you put it.
 *
 * <p><b>Several jumps are fine.</b> A rough route over the block tops in between picks which
 * blocks to hop across, and the search faces each of them in turn.
 *
 * <p><b>Limits.</b> From a standing start, within range. No ladders, water, slime, honey,
 * or anything else {@link JumpSim} lists as unknown — a path may not touch them. The vanilla
 * auto-jump option is not modelled; turn it off.
 */
public class Line extends Module {
	/** Ticks between re-searches of an unchanged jump, so a block placed in the way is noticed. */
	private static final int REFRESH_TICKS = 40;
	/** How far off the planned path the player may be on the ground before the run is dropped. */
	private static final double MAX_DRIFT = 0.2;

	private static final int GREEN = ColorUtil.argb(255, 80, 230, 120);
	private static final int YELLOW = ColorUtil.argb(255, 240, 210, 70);
	private static final int RED = ColorUtil.argb(255, 235, 80, 80);
	private static final int GREY = ColorUtil.argb(255, 150, 150, 150);

	public final KeybindSetting runKey = add(new KeybindSetting("Run key",
			"Hold to make the jump that is drawn", Keys.NONE));
	public final NumberSetting range = add(new NumberSetting("Range",
			"How far away the landing block may be", 12, 4, 16, 1));
	public final NumberSetting maxFall = add(new NumberSetting("Max fall",
			"Tallest drop, in blocks, a path may include", 3, 0, 10, 0.5));
	public final BooleanSetting simCheck = add(new BooleanSetting("Sim check",
			"Debug: compare the movement prediction with what really happened, every tick", false));

	// ---- sim check, readable by the gametest ----
	public static double shadowMaxError;
	public static int shadowTicks;
	public static String shadowWorst = "";

	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "Unlucky-Line");
		thread.setDaemon(true);
		return thread;
	});

	private static final class Job {
		final BlockPos target;
		final double x, y, z;
		final AtomicBoolean cancel = new AtomicBoolean();
		volatile JumpSolver.Result result;

		Job(BlockPos target, double x, double y, double z) {
			this.target = target;
			this.x = x;
			this.y = y;
			this.z = z;
		}

		boolean matches(BlockPos target, LocalPlayer player) {
			return this.target.equals(target) && x == player.getX() && y == player.getY() && z == player.getZ();
		}
	}

	/** The search in flight or last finished. */
	private Job job;
	private int jobAge;
	/** The newest finished job; kept on screen while a refresh is searching. */
	private Job solved;
	/** The last target a failure was explained in chat for. */
	private BlockPos reportedTarget;

	private boolean running;
	/** The block the run key was pressed on; held until it is let go, whatever the crosshair does. */
	private BlockPos runTarget;
	private Plan runPlan;
	private int runTick;
	private float runHealth;
	private boolean needRelease;
	private boolean corrected;

	private State shadowState;
	private JumpWorld shadowWorld;
	private final JumpSim shadowSim = new JumpSim();
	private int shadowReportCooldown;

	// ---- gametest hooks ----
	private BlockPos debugTarget;
	private boolean debugRun;
	private int runsCompleted;
	private double runMaxDrift;
	private String status = "idle";

	public Line() {
		super("Line", "Finds the key presses for a jump you point at, draws it, and makes it while you hold a key",
				Category.MOVEMENT, ServerVisibility.CONDITIONAL);
	}

	/** Only while it is the one pressing the keys. Searching and drawing never leave the client. */
	@Override
	public boolean isServerObservableNow() {
		return running;
	}

	@Override
	protected void onEnable() {
		clear();
		if (mc().options != null && mc().options.autoJump().get()) {
			ChatUtil.info("§eLine: turn off Auto-Jump in Controls — predicted paths do not include it.");
		}
	}

	@Override
	protected void onDisable() {
		clear();
	}

	@Override
	protected void onPanic() {
		onDisable();
	}

	private void clear() {
		endRun();
		if (job != null) {
			job.cancel.set(true);
		}
		job = null;
		solved = null;
		runTarget = null;
		needRelease = false;
		corrected = false;
		shadowState = null;
		shadowWorld = null;
		status = "idle";
	}

	private void endRun() {
		if (running) {
			InputActionCoordinator.release(this);
		}
		running = false;
		runPlan = null;
	}

	/** While a run is pressing the keys, the mouse must not turn the body off the planned heading. */
	public boolean steersBody() {
		return running && isEnabled();
	}

	/** The server moved the player: whatever was planned or predicted no longer starts from here. */
	public void onCorrection() {
		shadowState = null;
		if (running) {
			corrected = true;
		}
	}

	@Override
	public void onTick() {
		LocalPlayer player = mc().player;
		ClientLevel level = mc().level;
		if (player == null || level == null) {
			clear();
			return;
		}
		if (simCheck.get()) {
			shadow(player, level);
		} else {
			shadowState = null;
		}

		boolean keyDown = debugRun || runKey.isBound() && mc().gui.screen() == null
				&& InputConstants.isKeyDown(runKey.get());
		if (!keyDown) {
			needRelease = false;
			runTarget = null;
		}

		if (running) {
			run(player, keyDown);
			if (!isEnabled()) {
				return;
			}
			if (running) {
				draw(runPlan, null, GREEN, null);
				return;
			}
		}

		// Mid-route (between a dropped plan and its replacement, say) the target stays the one the
		// run started for, not whatever the crosshair has wandered onto since.
		BlockPos target = runTarget != null ? runTarget : target(player, level);
		if (keyDown && !needRelease && runTarget == null && target != null) {
			// Pressing the run key commits to the block under the crosshair right then.
			runTarget = target;
		}
		boolean standing = standing(player);
		if (target == null || !standing) {
			if (job != null) {
				job.cancel.set(true);
				job = null;
			}
			solved = null;
			status = target == null ? "no target" : "moving";
			if (target != null) {
				draw(null, target, GREY, "stand still");
			}
			return;
		}
		if (tooFar(player, target)) {
			if (job != null) {
				job.cancel.set(true);
				job = null;
			}
			solved = null;
			status = "too far";
			draw(null, target, GREY, "too far");
			return;
		}

		if (solved != null && !solved.matches(target, player)) {
			solved = null;
		}
		if (job != null && !job.matches(target, player)) {
			job.cancel.set(true);
			job = null;
		}
		if (job != null && job.result != null && job.result.outcome != Outcome.CANCELLED) {
			solved = job;
			// Why, once per target, so a jump that looks easy but fails can be told apart from a bug.
			if (job.result.outcome == Outcome.NO_PATH && !target.equals(reportedTarget)) {
				reportedTarget = target;
				ChatUtil.info("§cLine: no jump found onto " + target.toShortString() + " — " + job.result.detail);
			}
		}
		// Age counts from when the answer came in: a slow search must still get shown before it is
		// redone. A failed one is redone less often, since failing takes the whole time budget.
		if (job != null && job.result != null) {
			jobAge++;
		}
		int refresh = job != null && job.result != null && job.result.outcome == Outcome.NO_PATH
				? REFRESH_TICKS * 5 : REFRESH_TICKS;
		if (job == null || job.result != null && jobAge >= refresh) {
			search(player, level, target);
		}

		// The last answer stays up while a refresh is searching.
		Outcome outcome = solved == null ? null : solved.result.outcome;
		if (outcome == Outcome.SOLVED) {
			Plan plan = solved.result.plan;
			status = "solved in " + plan.ticks + " ticks";
			draw(plan, target, GREEN, plan.ticks + " ticks");
			if (keyDown && !needRelease && !physicalMovement()) {
				running = true;
				runPlan = plan;
				runTick = 0;
				runMaxDrift = 0.0;
				runHealth = player.getHealth();
				corrected = false;
				run(player, true);
			}
		} else if (outcome == null) {
			status = "searching";
			draw(null, target, YELLOW, "searching");
		} else {
			status = outcome.name().toLowerCase(Locale.ROOT)
					+ (solved.result.detail.isEmpty() ? "" : " (" + solved.result.detail + ")");
			draw(null, target, outcome == Outcome.ALREADY_THERE ? GREY : RED, switch (outcome) {
				case NO_ROOM -> "no room to stand";
				case ALREADY_THERE -> "already here";
				default -> "no jump found";
			});
		}
	}

	/** Snapshots the world on this thread and hands the search to the worker. */
	private void search(LocalPlayer player, ClientLevel level, BlockPos target) {
		Job next = new Job(target, player.getX(), player.getY(), player.getZ());
		JumpWorld world = JumpWorld.capture(level, player, player.blockPosition(), target, 4,
				3 + (int) Math.ceil(maxFall.get()), 4, mc().options.sprintWindow().get(), maxFall.get());
		State start = capture(player);
		job = next;
		jobAge = 0;
		WORKER.execute(() -> {
			try {
				next.result = JumpSolver.solve(world, start, target, next.cancel);
			} catch (Throwable e) {
				// A bug in the search must still end it, or the label says "searching" forever.
				JumpSolver.Result failed = new JumpSolver.Result(Outcome.NO_PATH, null, 0);
				StackTraceElement[] at = e.getStackTrace();
				failed.detail = e + (at.length > 0 ? " at " + at[0] : "");
				next.result = failed;
			}
		});
	}

	/** One tick of a run, called at the end of a client tick; what it presses acts on the next one. */
	private void run(LocalPlayer player, boolean keyDown) {
		String stop = null;
		if (corrected) {
			stop = "the server moved you";
		} else if (player.getHealth() < runHealth) {
			stop = "you took damage";
		} else if (physicalMovement()) {
			stop = "you pressed a movement key";
		} else if (mc().gui.screen() != null) {
			stop = "a screen opened";
		}
		if (stop != null) {
			endRun();
			ChatUtil.info("§eLine stopped: " + stop + ".");
			setEnabled(false);
			return;
		}
		runHealth = player.getHealth();
		if (!keyDown) {
			endRun();
			return;
		}
		double dx = player.getX() - runPlan.path[3 * runTick];
		double dy = player.getY() - runPlan.path[3 * runTick + 1];
		double dz = player.getZ() - runPlan.path[3 * runTick + 2];
		double drift = Math.sqrt(dx * dx + dy * dy + dz * dz);
		runMaxDrift = Math.max(runMaxDrift, drift);
		if (drift > MAX_DRIFT && player.onGround()) {
			// Not where the plan says: its remaining presses are for somewhere else. Plan again from
			// here, still for the same block, and carry on once stopped if the key is still held.
			endRun();
			solved = null;
			if (job != null) {
				job.cancel.set(true);
			}
			job = null;
			return;
		}
		if (runTick >= runPlan.ticks) {
			endRun();
			needRelease = true;
			runsCompleted++;
			return;
		}
		int keys = runPlan.keys[runTick];
		List<Key> held = new ArrayList<>(4);
		if ((keys & JumpSim.FORWARD) != 0) {
			held.add(Key.FORWARD);
		}
		if ((keys & JumpSim.BACK) != 0) {
			held.add(Key.BACK);
		}
		if ((keys & JumpSim.LEFT) != 0) {
			held.add(Key.LEFT);
		}
		if ((keys & JumpSim.RIGHT) != 0) {
			held.add(Key.RIGHT);
		}
		if ((keys & JumpSim.JUMP) != 0) {
			held.add(Key.JUMP);
		}
		if ((keys & JumpSim.SPRINT) != 0) {
			held.add(Key.SPRINT);
		}
		if (!held.isEmpty() && !InputActionCoordinator.hold(this, InputActionCoordinator.PRIORITY_TRAVEL,
				held.toArray(new Key[0]))) {
			// Another module owns a key this tick needs; half a set of presses is a different jump.
			endRun();
			needRelease = true;
			return;
		}
		RotationManager.assistVisible(Mth.wrapDegrees(runPlan.yaws[runTick] - player.getYRot()), 0.0F);
		runTick++;
	}

	/** The human steering the body; in Freecam the keys fly the camera instead, so never. */
	private static boolean physicalMovement() {
		return InputActionCoordinator.bodyPhysicallyDown(Key.FORWARD) || InputActionCoordinator.bodyPhysicallyDown(Key.BACK)
				|| InputActionCoordinator.bodyPhysicallyDown(Key.LEFT) || InputActionCoordinator.bodyPhysicallyDown(Key.RIGHT)
				|| InputActionCoordinator.bodyPhysicallyDown(Key.JUMP) || InputActionCoordinator.bodyPhysicallyDown(Key.SNEAK);
	}

	/**
	 * The block to land on. Aiming at a top face means that block; aiming at a side means the top
	 * of that column, since a wall is not somewhere to stand. The ray only stops at blocks you can
	 * stand on, so grass, flowers and water never get in the way. In Freecam it is cast from the
	 * free camera.
	 */
	private BlockPos target(LocalPlayer player, ClientLevel level) {
		if (debugTarget != null) {
			return debugTarget;
		}
		Freecam freecam = UnluckyClient.INSTANCE.modules.get(Freecam.class);
		Vec3 eye;
		Vec3 look;
		double reach = range.get();
		if (freecam.isEnabled()) {
			eye = freecam.getPosition();
			look = Vec3.directionFromRotation(freecam.getPitch(), freecam.getYaw());
			reach = Math.min(128.0, reach + eye.distanceTo(player.getEyePosition()));
		} else {
			eye = player.getEyePosition();
			look = player.getViewVector(1.0F);
		}
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		BlockPos pos = hit.getBlockPos();
		if (hit.getDirection() != Direction.UP) {
			for (int i = 0; i < 16; i++) {
				BlockPos above = pos.above();
				if (level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
					break;
				}
				pos = above;
			}
		}
		return pos;
	}

	private boolean tooFar(LocalPlayer player, BlockPos target) {
		double dx = target.getX() + 0.5 - player.getX();
		double dz = target.getZ() + 0.5 - player.getZ();
		return dx * dx + dz * dz > range.get() * range.get();
	}

	/** At rest on the ground, doing nothing the simulator does not model. */
	private static boolean standing(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		return player.onGround() && v.x == 0.0 && v.z == 0.0 && simulable(player);
	}

	private static boolean simulable(LocalPlayer player) {
		return !player.isShiftKeyDown() && !player.getAbilities().flying && !player.isPassenger()
				&& !player.isSpectator() && !player.isInWater() && !player.isInLava() && !player.isFallFlying()
				&& !player.isUsingItem() && !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION);
	}

	private static State capture(LocalPlayer player) {
		State s = new State();
		Vec3 v = player.getDeltaMovement();
		s.x = player.getX();
		s.y = player.getY();
		s.z = player.getZ();
		s.vx = v.x;
		s.vy = v.y;
		s.vz = v.z;
		s.onGround = player.onGround();
		s.sprinting = player.isSprinting();
		s.horizontalCollision = player.horizontalCollision;
		s.minorHorizontalCollision = player.minorHorizontalCollision;
		s.noJumpDelay = ((LivingEntityAccessor) player).unlucky$noJumpDelay();
		s.sprintTrigger = ((LocalPlayerAccessor) player).unlucky$sprintTriggerTime();
		s.prevForward = player.input.hasForwardImpulse();
		s.prevShift = player.input.keyPresses.shift();
		s.support = player.mainSupportingBlockPos.map(BlockPos::asLong).orElse(JumpWorld.NONE);
		s.onGroundNoBlocks = s.onGround && s.support == JumpWorld.NONE;
		s.yaw = player.getYRot();
		s.peakY = s.y;
		return s;
	}

	private static void draw(Plan plan, BlockPos target, int color, String label) {
		if (target != null) {
			// Through walls: the landing block is often half hidden behind the thing in the way.
			Render3D.blockBox(target, color, 2.0F, ColorUtil.withAlpha(color, 40), true);
			if (label != null) {
				Render3D.blockLabel(label, target, color, 0.8F);
			}
		}
		if (plan == null) {
			return;
		}
		double[] p = plan.path;
		Vec3 from = new Vec3(p[0], p[1] + 0.05, p[2]);
		for (int i = 1; i <= plan.ticks; i++) {
			Vec3 to = new Vec3(p[3 * i], p[3 * i + 1] + 0.05, p[3 * i + 2]);
			Render3D.line(from, to, color, 2.0F, true);
			from = to;
		}
	}

	// ---- sim check ----

	/**
	 * Replays the tick that just happened in the simulator, from last tick's real state and this
	 * tick's real keys, and measures how far the two ended up apart.
	 */
	private void shadow(LocalPlayer player, ClientLevel level) {
		State before = shadowState;
		JumpWorld world = shadowWorld;
		boolean ok = simulable(player);
		if (before != null && ok) {
			Input pressed = player.input.keyPresses;
			int keys = (pressed.forward() ? JumpSim.FORWARD : 0) | (pressed.backward() ? JumpSim.BACK : 0)
					| (pressed.left() ? JumpSim.LEFT : 0) | (pressed.right() ? JumpSim.RIGHT : 0)
					| (pressed.jump() ? JumpSim.JUMP : 0) | (pressed.sprint() ? JumpSim.SPRINT : 0);
			State predicted = before.copy();
			shadowSim.step(world, predicted, keys, player.yRotO);
			if (!predicted.dead) {
				Vec3 v = player.getDeltaMovement();
				double error = Math.max(
						Math.max(Math.abs(predicted.x - player.getX()),
								Math.max(Math.abs(predicted.y - player.getY()), Math.abs(predicted.z - player.getZ()))),
						Math.max(Math.abs(predicted.vx - v.x),
								Math.max(Math.abs(predicted.vy - v.y), Math.abs(predicted.vz - v.z))));
				if (predicted.onGround != player.onGround() || predicted.sprinting != player.isSprinting()) {
					error = Math.max(error, 1.0);
				}
				shadowTicks++;
				if (error > shadowMaxError) {
					shadowMaxError = error;
					shadowWorst = String.format(Locale.ROOT,
							"keys=%d yaw=%.3f sim pos=(%.6f %.6f %.6f) vel=(%.6f %.6f %.6f) ground=%b sprint=%b | "
									+ "real pos=(%.6f %.6f %.6f) vel=(%.6f %.6f %.6f) ground=%b sprint=%b | "
									+ "before pos=(%.6f %.6f %.6f) vel=(%.6f %.6f %.6f) ground=%b sprint=%b",
							keys, player.yRotO, predicted.x, predicted.y, predicted.z, predicted.vx, predicted.vy,
							predicted.vz, predicted.onGround, predicted.sprinting,
							player.getX(), player.getY(), player.getZ(), v.x, v.y, v.z, player.onGround(),
							player.isSprinting(),
							before.x, before.y, before.z, before.vx, before.vy, before.vz, before.onGround,
							before.sprinting);
				}
				if (error > 1.0E-6 && shadowReportCooldown <= 0) {
					ChatUtil.info(String.format(Locale.ROOT, "§eLine sim check: off by %.6f this tick.", error));
					shadowReportCooldown = 40;
				}
			}
		}
		if (shadowReportCooldown > 0) {
			shadowReportCooldown--;
		}
		if (ok) {
			BlockPos at = player.blockPosition();
			shadowWorld = JumpWorld.capture(level, player, at, at, 3, 3, 4, mc().options.sprintWindow().get(), 1.0E9);
			shadowState = capture(player);
		} else {
			shadowState = null;
		}
	}

	// ---- gametest hooks ----

	/** Lands on this block instead of the one under the crosshair; null to go back to the crosshair. */
	public void debugTarget(BlockPos target) {
		debugTarget = target;
	}

	/** Stands in for the run key being held. */
	public void debugRun(boolean held) {
		debugRun = held;
	}

	public int runsCompleted() {
		return runsCompleted;
	}

	public double runMaxDrift() {
		return runMaxDrift;
	}

	public String status() {
		return running ? "running " + runTick + "/" + runPlan.ticks : status;
	}

	public static void resetShadow() {
		shadowMaxError = 0.0;
		shadowTicks = 0;
		shadowWorst = "";
	}
}
