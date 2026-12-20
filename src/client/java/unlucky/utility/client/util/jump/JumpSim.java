package unlucky.utility.client.util.jump;

import unlucky.utility.client.util.MathUtil;
import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One tick of the local player's walking, running and jumping, without the player.
 *
 * <p>This is a transcription, not a model. Every step follows the game's own order —
 * {@code LocalPlayer.aiStep}, {@code LivingEntity.aiStep}, {@code travelInAir},
 * {@code Entity.move}, {@code Entity.collide} — and keeps its float and double mix, because a
 * jump is planned thirty ticks ahead and a rounding difference per tick is a missed landing by
 * the end. Line's "Sim check" setting runs it beside the real player and reports any drift.
 *
 * <p><b>What it does not know:</b> fluids, ladders, sneaking, item use, elytra, creative flight,
 * entities, bouncy and sticky blocks, the vanilla auto-jump option. {@link JumpWorld} flags the
 * blocks; a state that touches one is marked {@link State#dead} instead of being guessed at.
 *
 * <p>Not thread-safe: one instance per thread, since it keeps scratch lists.
 */
public final class JumpSim {
	public static final int FORWARD = 1;
	public static final int BACK = 2;
	public static final int LEFT = 4;
	public static final int RIGHT = 8;
	public static final int JUMP = 16;
	public static final int SPRINT = 32;

	/** The input vector the game derives from each combination of the four direction keys. */
	private static final float[] STRAFE = new float[16];
	private static final float[] AHEAD = new float[16];
	private static final boolean[] HAS_FORWARD = new boolean[16];

	static {
		for (int keys = 0; keys < 16; keys++) {
			float forward = impulse((keys & FORWARD) != 0, (keys & BACK) != 0);
			float left = impulse((keys & LEFT) != 0, (keys & RIGHT) != 0);
			// KeyboardInput.tick
			Vec2 move = new Vec2(left, forward).normalized();
			HAS_FORWARD[keys] = move.y > 1.0E-5F;
			// LocalPlayer.modifyInput, with no item in use and not sneaking
			Vec2 modified = move;
			if (move.lengthSquared() != 0.0F) {
				Vec2 scaled = move.scale(0.98F);
				float length = scaled.length();
				if (length > 0.0F) {
					Vec2 direction = scaled.scale(1.0F / length);
					float dx = Math.abs(direction.x);
					float dy = Math.abs(direction.y);
					float tan = dy > dx ? dx / dy : dy / dx;
					float toUnitSquare = Mth.sqrt(1.0F + Mth.square(tan));
					modified = direction.scale(Math.min(length * toUnitSquare, 1.0F));
				} else {
					modified = scaled;
				}
			}
			STRAFE[keys] = modified.x;
			AHEAD[keys] = modified.y;
		}
	}

	private static float impulse(boolean positive, boolean negative) {
		return positive == negative ? 0.0F : positive ? 1.0F : -1.0F;
	}

	/** Everything about the player that the next tick of movement reads. */
	public static final class State {
		public double x, y, z;
		public double vx, vy, vz;
		public boolean onGround;
		public boolean sprinting;
		public boolean horizontalCollision;
		public boolean minorHorizontalCollision;
		public int noJumpDelay;
		public int sprintTrigger;
		/** Last tick's input, which this tick's sprint logic reads. */
		public boolean prevForward;
		public boolean prevShift;
		public long support = JumpWorld.NONE;
		public boolean onGroundNoBlocks;

		// Bookkeeping for the planner; the game has no equivalent.
		public float yaw;
		public double peakY;
		public int sinceJump = 99;
		/** Left the snapshot, touched something unmodelled, or fell too far. */
		public boolean dead;

		public State copy() {
			State c = new State();
			c.set(this);
			return c;
		}

		public void set(State o) {
			x = o.x;
			y = o.y;
			z = o.z;
			vx = o.vx;
			vy = o.vy;
			vz = o.vz;
			onGround = o.onGround;
			sprinting = o.sprinting;
			horizontalCollision = o.horizontalCollision;
			minorHorizontalCollision = o.minorHorizontalCollision;
			noJumpDelay = o.noJumpDelay;
			sprintTrigger = o.sprintTrigger;
			prevForward = o.prevForward;
			prevShift = o.prevShift;
			support = o.support;
			onGroundNoBlocks = o.onGroundNoBlocks;
			yaw = o.yaw;
			peakY = o.peakY;
			sinceJump = o.sinceJump;
			dead = o.dead;
		}
	}

	private final List<VoxelShape> colliders = new ArrayList<>();
	private final List<VoxelShape> stepColliders = new ArrayList<>();
	private final double[] moved = new double[3];
	private final double[] stepped = new double[3];
	private float[] heights = new float[8];

	/** Advances {@code s} by one tick with these keys held and the body facing {@code yaw}. */
	public void step(JumpWorld w, State s, int keys, float yaw) {
		int direction = keys & 15;
		boolean hasForward = HAS_FORWARD[direction];
		boolean jumping = (keys & JUMP) != 0;

		// ---- LocalPlayer.aiStep: sprint state ----
		if (s.sprintTrigger > 0) {
			s.sprintTrigger--;
		}
		boolean hadForward = s.prevForward;
		if (s.prevShift || (keys & BACK) != 0) {
			s.sprintTrigger = 0;
		}
		if (!s.sprinting && hasForward && w.canSprint) {
			if (!hadForward) {
				if (s.sprintTrigger > 0) {
					s.sprinting = true;
				} else {
					s.sprintTrigger = w.sprintWindow;
				}
			}
			if ((keys & SPRINT) != 0) {
				s.sprinting = true;
			}
		}
		if (s.sprinting && (!w.canSprint || !hasForward || s.horizontalCollision && !s.minorHorizontalCollision)) {
			s.sprinting = false;
		}
		s.prevForward = hasForward;
		s.prevShift = false;

		// ---- LivingEntity.aiStep ----
		if (s.noJumpDelay > 0) {
			s.noJumpDelay--;
		}
		if (s.vx * s.vx + s.vz * s.vz < 9.0E-6) {
			s.vx = 0.0;
			s.vz = 0.0;
		}
		if (Math.abs(s.vy) < 0.003) {
			s.vy = 0.0;
		}
		float xxa = STRAFE[direction];
		float zza = AHEAD[direction];
		float radians = yaw * (float) (Math.PI / 180.0);
		float sin = Mth.sin(radians);
		float cos = Mth.cos(radians);

		if (jumping) {
			if (s.onGround && s.noJumpDelay == 0) {
				// jumpFromGround
				float here = w.jumpFactor(JumpWorld.floor(s.x), JumpWorld.floor(s.y), JumpWorld.floor(s.z));
				long below = affectingPos(w, s);
				float under = w.jumpFactor(BlockPos.getX(below), BlockPos.getY(below), BlockPos.getZ(below));
				float blockFactor = here == 1.0 ? under : here;
				float jumpPower = w.jumpStrength * 1.0F * blockFactor + w.jumpBoost;
				if (!(jumpPower <= 1.0E-5F)) {
					s.vy = Math.max(jumpPower, s.vy);
					if (s.sprinting) {
						s.vx += -sin * 0.2;
						s.vz += cos * 0.2;
					}
				}
				s.noJumpDelay = 10;
			}
		} else {
			s.noJumpDelay = 0;
		}

		// ---- travelInAir ----
		boolean wasOnGround = s.onGround;
		float blockFriction = wasOnGround
				? modifiedFriction(w.friction(affectingPos(w, s)), w.frictionModifier)
				: 1.0F;
		float speed;
		if (wasOnGround) {
			float ground = s.sprinting ? w.sprintSpeed : w.walkSpeed;
			speed = blockFriction > 0.6 ? ground * (0.21600002F / (blockFriction * blockFriction * blockFriction)) : ground;
		} else {
			speed = s.sprinting ? 0.025999999F : 0.02F;
		}
		// moveRelative / getInputVector
		double ix = xxa;
		double iz = zza;
		double lengthSqr = ix * ix + iz * iz;
		if (!(lengthSqr < 1.0E-7)) {
			if (lengthSqr > 1.0) {
				double length = Math.sqrt(lengthSqr);
				ix /= length;
				iz /= length;
			}
			ix *= speed;
			iz *= speed;
			s.vx += ix * cos - iz * sin;
			s.vz += iz * cos + ix * sin;
		}

		move(w, s, xxa, zza, sin, cos);

		double gravity = s.vy <= 0.0 && w.slowFalling ? Math.min(w.gravity, 0.01) : w.gravity;
		double movementY = s.vy - gravity;
		float airDrag = modifiedFriction(0.91F, w.airDragModifier);
		float friction = blockFriction * airDrag;
		float verticalFriction = modifiedFriction(0.98F, w.airDragModifier);
		s.vx = s.vx * friction;
		s.vy = movementY * verticalFriction;
		s.vz = s.vz * friction;

		// ---- planner bookkeeping ----
		s.yaw = yaw;
		s.sinceJump = jumping ? 0 : Math.min(s.sinceJump + 1, 99);
		if (s.onGround) {
			if (s.peakY - s.y > w.maxFall) {
				s.dead = true;
			}
			s.peakY = s.y;
		} else if (s.y > s.peakY) {
			s.peakY = s.y;
		}
		double hw = w.halfWidth;
		if (w.touchesAvoid(s.x - hw - 1.0E-3, s.y - 1.0E-3, s.z - hw - 1.0E-3,
				s.x + hw + 1.0E-3, s.y + w.height + 1.0E-3, s.z + hw + 1.0E-3)) {
			s.dead = true;
		}
	}

	/** {@code Entity.move(MoverType.SELF, deltaMovement)} for the local player. */
	private void move(JumpWorld w, State s, float xxa, float zza, float sin, float cos) {
		double dx = s.vx, dy = s.vy, dz = s.vz;
		collide(w, s, dx, dy, dz);
		double mx = moved[0], my = moved[1], mz = moved[2];
		double movedSqr = mx * mx + my * my + mz * mz;
		if (movedSqr > 1.0E-7 || dx * dx + dy * dy + dz * dz - movedSqr < 1.0E-7) {
			s.x += mx;
			s.y += my;
			s.z += mz;
		}
		boolean xCollision = !Mth.equal(dx, mx);
		boolean zCollision = !Mth.equal(dz, mz);
		s.horizontalCollision = xCollision || zCollision;
		boolean verticalCollision = dy != my;
		boolean below = verticalCollision && dy < 0.0;

		// setOnGroundWithMovement / checkSupportingBlock
		s.onGround = below;
		if (below) {
			AABB box = box(w, s);
			AABB test = new AABB(box.minX, box.minY - 1.0E-6, box.minZ, box.maxX, box.minY, box.maxZ);
			long support = w.collect(test, null, s.x, s.y, s.z);
			if (support != JumpWorld.NONE || s.onGroundNoBlocks) {
				s.support = support;
			} else {
				s.support = w.collect(test.move(-mx, 0.0, -mz), null, s.x, s.y, s.z);
			}
			s.onGroundNoBlocks = support == JumpWorld.NONE;
		} else {
			s.onGroundNoBlocks = false;
			s.support = JumpWorld.NONE;
		}

		// isHorizontalCollisionMinor
		s.minorHorizontalCollision = false;
		if (s.horizontalCollision) {
			double sinD = sin, cosD = cos;
			double globalX = xxa * cosD - zza * sinD;
			double globalZ = zza * cosD + xxa * sinD;
			double inputSqr = Mth.square(globalX) + Mth.square(globalZ);
			double moveSqr = Mth.square(mx) + Mth.square(mz);
			if (!(inputSqr < 1.0E-5F) && !(moveSqr < 1.0E-5F)) {
				double dot = globalX * mx + globalZ * mz;
				s.minorHorizontalCollision = Math.acos(dot / Math.sqrt(inputSqr * moveSqr)) < 0.13962634F;
			}
		}

		// restituteMovementAfterCollisions with nothing bouncy underfoot
		if (Math.abs(dy) > 0.0 && verticalCollision || s.horizontalCollision) {
			if (xCollision) {
				s.vx = 0.0;
			}
			if (zCollision) {
				s.vz = 0.0;
			}
			if (verticalCollision) {
				s.vy = 0.0;
			}
		}

		// getBlockSpeedFactor
		float here = w.speedFactor(JumpWorld.floor(s.x), JumpWorld.floor(s.y), JumpWorld.floor(s.z));
		float raw = here;
		if (here == 1.0) {
			long under = affectingPos(w, s);
			raw = w.speedFactor(BlockPos.getX(under), BlockPos.getY(under), BlockPos.getZ(under));
		}
		float speedFactor = Mth.lerp(w.movementEfficiency, raw, 1.0F);
		s.vx *= speedFactor;
		s.vz *= speedFactor;
	}

	/** {@code Entity.collide}: resolve against blocks, then try stepping up. Result in {@link #moved}. */
	private void collide(JumpWorld w, State s, double dx, double dy, double dz) {
		AABB box = box(w, s);
		if (dx * dx + dy * dy + dz * dz == 0.0) {
			moved[0] = dx;
			moved[1] = dy;
			moved[2] = dz;
		} else {
			colliders.clear();
			w.collect(box.expandTowards(dx, dy, dz), colliders, 0.0, 0.0, 0.0);
			collideWithShapes(dx, dy, dz, box, colliders, moved);
		}
		boolean xCollision = dx != moved[0];
		boolean yCollision = dy != moved[1];
		boolean zCollision = dz != moved[2];
		boolean groundAfter = yCollision && dy < 0.0;
		if (!(w.stepHeight > 0.0F) || !(groundAfter || s.onGround) || !(xCollision || zCollision)) {
			return;
		}
		AABB grounded = groundAfter ? box.move(0.0, moved[1], 0.0) : box;
		AABB stepBox = grounded.expandTowards(dx, w.stepHeight, dz);
		if (!groundAfter) {
			stepBox = stepBox.expandTowards(0.0, -1.0E-5F, 0.0);
		}
		stepColliders.clear();
		w.collect(stepBox, stepColliders, 0.0, 0.0, 0.0);
		float skip = (float) moved[1];

		// collectCandidateStepUpHeights
		int count = 0;
		for (VoxelShape collider : stepColliders) {
			DoubleList coords = collider.getCoords(Direction.Axis.Y);
			for (int i = 0; i < coords.size(); i++) {
				float relative = (float) (coords.getDouble(i) - grounded.minY);
				if (!(relative < 0.0F) && relative != skip) {
					if (relative > w.stepHeight) {
						break;
					}
					boolean seen = false;
					for (int k = 0; k < count; k++) {
						if (heights[k] == relative) {
							seen = true;
							break;
						}
					}
					if (!seen) {
						if (count == heights.length) {
							heights = java.util.Arrays.copyOf(heights, count * 2);
						}
						heights[count++] = relative;
					}
				}
			}
		}
		java.util.Arrays.sort(heights, 0, count);

		double baseSqr = moved[0] * moved[0] + moved[2] * moved[2];
		for (int k = 0; k < count; k++) {
			collideWithShapes(dx, heights[k], dz, grounded, stepColliders, stepped);
			if (stepped[0] * stepped[0] + stepped[2] * stepped[2] > baseSqr) {
				moved[0] = stepped[0];
				moved[1] = stepped[1] - (box.minY - grounded.minY);
				moved[2] = stepped[2];
				return;
			}
		}
	}

	private static void collideWithShapes(double dx, double dy, double dz, AABB box, List<VoxelShape> shapes,
			double[] out) {
		out[0] = dx;
		out[1] = dy;
		out[2] = dz;
		if (shapes.isEmpty()) {
			return;
		}
		double rx = 0.0, ry = 0.0, rz = 0.0;
		for (Direction.Axis axis : Direction.axisStepOrder(new Vec3(dx, dy, dz))) {
			double amount = axis == Direction.Axis.X ? dx : axis == Direction.Axis.Y ? dy : dz;
			if (amount != 0.0) {
				double resolved = Shapes.collide(axis, box.move(rx, ry, rz), shapes, amount);
				if (axis == Direction.Axis.X) {
					rx = resolved;
				} else if (axis == Direction.Axis.Y) {
					ry = resolved;
				} else {
					rz = resolved;
				}
			}
		}
		out[0] = rx;
		out[1] = ry;
		out[2] = rz;
	}

	/** {@code getBlockPosBelowThatAffectsMyMovement()}, i.e. {@code getOnPos(0.500001F)}. */
	private static long affectingPos(JumpWorld w, State s) {
		int y = Mth.floor(s.y - 0.500001F);
		if (s.support != JumpWorld.NONE) {
			if (w.wallLike(s.support)) {
				return s.support;
			}
			return BlockPos.asLong(BlockPos.getX(s.support), y, BlockPos.getZ(s.support));
		}
		return BlockPos.asLong(Mth.floor(s.x), y, Mth.floor(s.z));
	}

	public static AABB box(JumpWorld w, State s) {
		double hw = w.halfWidth;
		return new AABB(s.x - hw, s.y, s.z - hw, s.x + hw, s.y + w.height, s.z + hw);
	}

	private static float modifiedFriction(float friction, float modifier) {
		return MathUtil.clamp(1.0F - (1.0F - friction) * modifier, 0.0F, 1.0F);
	}
}
