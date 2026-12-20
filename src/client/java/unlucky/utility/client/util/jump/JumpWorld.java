package unlucky.utility.client.util.jump;

import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import unlucky.utility.client.util.MoveUtil;

/**
 * A frozen copy of the blocks around a jump, plus the handful of player numbers movement
 * depends on. Taken on the client thread; after that nothing in here touches the level, so
 * {@link JumpSolver} can search it from a worker.
 *
 * <p>Collision shapes are the game's own {@link VoxelShape}s, moved into world space, and are
 * resolved with the game's own {@code Shapes.collide}. Only the lookup of <em>which</em> shapes
 * are near a box is reimplemented, following {@code BlockCollisions}.
 *
 * <p>Cells the simulator does not model are flagged {@code avoid}: fluids, climbables, cobweb,
 * honey, anything bouncy, anything that hurts. A path may not touch them.
 */
public final class JumpWorld {
	/** "No supporting block" for the packed block positions used here. */
	public static final long NONE = Long.MIN_VALUE;

	private final int minX, minY, minZ, sizeX, sizeY, sizeZ;
	private final VoxelShape[] shapes;
	private final AABB[][] boxes;
	private final boolean[] full;
	private final boolean[] large;
	private final boolean[] wallLike;
	private final boolean[] avoid;
	private final float[] friction;
	private final float[] speedFactor;
	private final float[] jumpFactor;

	public final float walkSpeed;
	public final float sprintSpeed;
	public final float jumpStrength;
	public final float jumpBoost;
	public final float stepHeight;
	public final float frictionModifier;
	public final float airDragModifier;
	public final float movementEfficiency;
	public final double gravity;
	public final boolean slowFalling;
	public final int sprintWindow;
	public final boolean canSprint;
	public final boolean mayfly;
	public final double halfWidth;
	public final double height;
	/** Tallest drop, in blocks, a path may include. */
	public final double maxFall;

	private JumpWorld(ClientLevel level, LocalPlayer player, int minX, int minY, int minZ, int maxX, int maxY,
			int maxZ, int sprintWindow, double maxFall) {
		this.minX = minX;
		this.minY = minY;
		this.minZ = minZ;
		this.sizeX = maxX - minX + 1;
		this.sizeY = maxY - minY + 1;
		this.sizeZ = maxZ - minZ + 1;
		int cells = sizeX * sizeY * sizeZ;
		shapes = new VoxelShape[cells];
		boxes = new AABB[cells][];
		full = new boolean[cells];
		large = new boolean[cells];
		wallLike = new boolean[cells];
		avoid = new boolean[cells];
		friction = new float[cells];
		speedFactor = new float[cells];
		jumpFactor = new float[cells];

		CollisionContext context = CollisionContext.of(player);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					int i = index(x, y, z);
					pos.set(x, y, z);
					if (!level.isLoaded(pos)) {
						avoid[i] = true;
						friction[i] = 0.6F;
						speedFactor[i] = 1.0F;
						jumpFactor[i] = 1.0F;
						continue;
					}
					BlockState state = level.getBlockState(pos);
					Block block = state.getBlock();
					friction[i] = block.getFriction();
					speedFactor[i] = block.getSpeedFactor();
					jumpFactor[i] = block.getJumpFactor();
					if (state.isAir()) {
						continue;
					}
					wallLike[i] = state.is(BlockTags.WALLS) || block instanceof FenceGateBlock;
					avoid[i] = !state.getFluidState().isEmpty() || state.is(BlockTags.CLIMBABLE)
							|| state.is(Blocks.COBWEB) || state.is(Blocks.HONEY_BLOCK) || state.is(Blocks.SLIME_BLOCK)
							|| state.is(Blocks.MOVING_PISTON) || block.getBounceRestitution() > 0.0F
							|| MoveUtil.hazardous(pos);
					VoxelShape shape = state.getCollisionShape(level, pos, context);
					if (shape.isEmpty()) {
						continue;
					}
					large[i] = state.hasLargeCollisionShape();
					if (shape == Shapes.block()) {
						full[i] = true;
						shapes[i] = shape.move(x, y, z);
					} else {
						VoxelShape moved = shape.move(x, y, z);
						shapes[i] = moved;
						boxes[i] = moved.toAabbs().toArray(new AABB[0]);
					}
				}
			}
		}

		boolean sprinting = player.isSprinting();
		double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
		// The sprint modifier is +30% of the total, held as a float.
		double sprintFactor = 1.0 + (double) 0.3F;
		double walk = sprinting ? speed / sprintFactor : speed;
		this.walkSpeed = (float) walk;
		this.sprintSpeed = (float) (sprinting ? speed : walk * sprintFactor);
		this.jumpStrength = (float) player.getAttributeValue(Attributes.JUMP_STRENGTH);
		MobEffectInstance boost = player.getEffect(MobEffects.JUMP_BOOST);
		this.jumpBoost = boost == null ? 0.0F : 0.1F * (boost.getAmplifier() + 1.0F);
		this.stepHeight = player.maxUpStep();
		this.frictionModifier = (float) player.getAttributeValue(Attributes.FRICTION_MODIFIER);
		this.airDragModifier = (float) player.getAttributeValue(Attributes.AIR_DRAG_MODIFIER);
		this.movementEfficiency = (float) player.getAttributeValue(Attributes.MOVEMENT_EFFICIENCY);
		this.gravity = player.getGravity();
		this.slowFalling = player.hasEffect(MobEffects.SLOW_FALLING);
		this.sprintWindow = sprintWindow;
		this.mayfly = player.getAbilities().mayfly;
		this.canSprint = !player.hasEffect(MobEffects.BLINDNESS)
				&& (this.mayfly || player.getFoodData().hasEnoughFood());
		this.halfWidth = player.getBbWidth() / 2.0F;
		this.height = player.getBbHeight();
		this.maxFall = maxFall;
	}

	/**
	 * Copies the blocks spanning {@code a} and {@code b}, padded. Client thread only.
	 */
	public static JumpWorld capture(ClientLevel level, LocalPlayer player, BlockPos a, BlockPos b, int padHorizontal,
			int padDown, int padUp, int sprintWindow, double maxFall) {
		return new JumpWorld(level, player,
				Math.min(a.getX(), b.getX()) - padHorizontal,
				Math.max(level.getMinY(), Math.min(a.getY(), b.getY()) - padDown),
				Math.min(a.getZ(), b.getZ()) - padHorizontal,
				Math.max(a.getX(), b.getX()) + padHorizontal,
				Math.min(level.getMaxY(), Math.max(a.getY(), b.getY()) + padUp),
				Math.max(a.getZ(), b.getZ()) + padHorizontal,
				sprintWindow, maxFall);
	}

	int minX() { return minX; }
	int minY() { return minY; }
	int minZ() { return minZ; }
	int maxX() { return minX + sizeX - 1; }
	int maxY() { return minY + sizeY - 1; }
	int maxZ() { return minZ + sizeZ - 1; }

	private int index(int x, int y, int z) {
		return ((x - minX) * sizeY + (y - minY)) * sizeZ + (z - minZ);
	}

	private boolean inside(int x, int y, int z) {
		return x >= minX && y >= minY && z >= minZ && x < minX + sizeX && y < minY + sizeY && z < minZ + sizeZ;
	}

	public float friction(long pos) {
		int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
		return inside(x, y, z) ? friction[index(x, y, z)] : 0.6F;
	}

	public float speedFactor(int x, int y, int z) {
		return inside(x, y, z) ? speedFactor[index(x, y, z)] : 1.0F;
	}

	public float jumpFactor(int x, int y, int z) {
		return inside(x, y, z) ? jumpFactor[index(x, y, z)] : 1.0F;
	}

	public boolean wallLike(long pos) {
		int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
		return inside(x, y, z) && wallLike[index(x, y, z)];
	}

	/** Top of the collision shape in a cell, or NaN when there is nothing to stand on there. */
	public double topOf(int x, int y, int z) {
		if (!inside(x, y, z)) {
			return Double.NaN;
		}
		VoxelShape shape = shapes[index(x, y, z)];
		return shape == null ? Double.NaN : shape.max(net.minecraft.core.Direction.Axis.Y);
	}

	/**
	 * Whether the box overlaps a cell the simulator refuses to enter. Leaving the snapshot counts.
	 */
	public boolean touchesAvoid(double x0, double y0, double z0, double x1, double y1, double z1) {
		int ax = floor(x0), ay = floor(y0), az = floor(z0);
		int bx = floor(x1), by = floor(y1), bz = floor(z1);
		for (int x = ax; x <= bx; x++) {
			for (int y = ay; y <= by; y++) {
				for (int z = az; z <= bz; z++) {
					if (!inside(x, y, z) || avoid[index(x, y, z)]) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * The block collisions near {@code box}, by {@code BlockCollisions}' rules: the box's cells
	 * plus a one-cell border, where the faces of that border only count for tall shapes (a fence
	 * reaches into the cell above) and its edges and corners never do.
	 *
	 * @param out filled with the shapes, when not null
	 * @return the supporting block among them — nearest to the feet, by {@code findSupportingBlock}
	 */
	public long collect(AABB box, List<VoxelShape> out, double feetX, double feetY, double feetZ) {
		int x0 = floor(box.minX - 1.0E-7) - 1, x1 = floor(box.maxX + 1.0E-7) + 1;
		int y0 = floor(box.minY - 1.0E-7) - 1, y1 = floor(box.maxY + 1.0E-7) + 1;
		int z0 = floor(box.minZ - 1.0E-7) - 1, z1 = floor(box.maxZ + 1.0E-7) + 1;
		long best = NONE;
		double bestDistance = Double.MAX_VALUE;
		for (int x = x0; x <= x1; x++) {
			boolean edgeX = x == x0 || x == x1;
			for (int y = y0; y <= y1; y++) {
				boolean edgeY = y == y0 || y == y1;
				for (int z = z0; z <= z1; z++) {
					int type = (edgeX ? 1 : 0) + (edgeY ? 1 : 0) + (z == z0 || z == z1 ? 1 : 0);
					if (type >= 2 || !inside(x, y, z)) {
						continue;
					}
					int i = index(x, y, z);
					VoxelShape shape = shapes[i];
					if (shape == null || type == 1 && !large[i]) {
						continue;
					}
					if (full[i]) {
						if (!box.intersects(x, y, z, x + 1.0, y + 1.0, z + 1.0)) {
							continue;
						}
					} else {
						boolean hit = false;
						for (AABB part : boxes[i]) {
							if (part.intersects(box)) {
								hit = true;
								break;
							}
						}
						if (!hit) {
							continue;
						}
					}
					if (out != null) {
						out.add(shape);
					}
					double dx = x + 0.5 - feetX, dy = y + 0.5 - feetY, dz = z + 0.5 - feetZ;
					double distance = dx * dx + dy * dy + dz * dz;
					if (best == NONE || distance < bestDistance
							|| distance == bestDistance && compare(best, x, y, z) < 0) {
						best = BlockPos.asLong(x, y, z);
						bestDistance = distance;
					}
				}
			}
		}
		return best;
	}

	/** {@code Vec3i.compareTo}: by Y, then Z, then X. */
	private static int compare(long a, int x, int y, int z) {
		int ay = BlockPos.getY(a);
		if (ay != y) {
			return ay - y;
		}
		int az = BlockPos.getZ(a);
		return az != z ? az - z : BlockPos.getX(a) - x;
	}

	static int floor(double value) {
		int i = (int) value;
		return value < i ? i - 1 : i;
	}
}
