package unlucky.utility.client.module.modules.render;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Keys;
import unlucky.utility.client.util.Render3D;

/**
 * A section plane through the terrain: everything on one side of it is not drawn.
 *
 * <p><b>It works by lying to the mesher, in exactly one place.</b> A chunk section is built
 * from a private copy of the world ({@code RenderSectionRegion}, or Sodium's
 * {@code LevelSlice}), and every decision the mesher makes — is there a block here, does this
 * face have a neighbour, is this cell opaque for occlusion, is there water — is a
 * {@code getBlockState} on that copy. Answering "air" for the cut-away positions therefore
 * gets all of it right at once: the block is skipped, the faces of what is left behind it are
 * drawn, fluids and block entities go with it, and the section's visibility graph sees an
 * open cell so nothing behind the cut is culled. There is no per-feature hook to keep in step
 * and nothing XRay-shaped to share — a sliced-away block is simply air to whatever else is
 * looking, so the two compose without knowing about each other.
 *
 * <p><b>Nothing here touches the world.</b> The lie is told to the mesher's copy only. The
 * real level, collision, raycasts and everything sent to the server are unchanged — which
 * also means the crosshair still lands on blocks you can no longer see. That is honest, if
 * odd, and changing it would mean lying to the game rather than to the renderer.
 *
 * <p><b>The cut faces need light of their own.</b> A face exposed by the cut looks into what
 * is really solid rock, where both light channels are zero, so it would mesh black. The light
 * hooks raise the block-light channel of cut-away positions to {@link #cutLight}; sky light
 * is left real, so a cut through the surface still darkens at night like the rest of the
 * world.
 *
 * <p><b>The plane is anchored where you enable it</b> and stays there; the square of chunks
 * it applies to follows you. Moving the plane rebuilds only the sections it swept through,
 * and walking rebuilds only the columns that entered or left the square — a full
 * {@code allChanged()} on every scroll step would make the wheel unusable.
 *
 * <p>Read on mesh worker threads through one volatile snapshot, null when off, so the cost
 * with the module disabled is a single field read per block lookup.
 */
public class Slice extends Module {
	private static final int AXIS_X = 0;
	private static final int AXIS_Y = 1;
	private static final int AXIS_Z = 2;

	public final ModeSetting axis = add(new ModeSetting("Axis",
			"Which way the plane faces. Y is a horizontal cut, X and Z are vertical ones.",
			"Y", "Y", "X", "Z"));
	public final BooleanSetting flip = add(new BooleanSetting("Flip",
			"Hide the other side. Off hides above the plane (Y), or east / south of it (X / Z).",
			false));
	public final NumberSetting offset = add(new NumberSetting("Offset",
			"Blocks the plane is moved from where it was anchored", 0, -256, 256, 1));
	public final NumberSetting radius = add(new NumberSetting("Radius",
			"Chunks around you the cut applies to", 6, 1, 16, 1));
	public final NumberSetting cutLight = add(new NumberSetting("Cut brightness",
			"Light level given to the faces the cut exposes", 15, 0, 15, 1));
	public final KeybindSetting adjustKey = add(new KeybindSetting("Adjust key",
			"Hold and scroll to move the plane", Keys.NONE));
	public final BooleanSetting outline = add(new BooleanSetting("Outline",
			"Draw the edge of the plane", true));
	public final ColorSetting outlineColor = add(new ColorSetting("Outline color",
			"Colour of the plane's edge", ColorUtil.argb(200, 90, 200, 255)), outline::get);

	/**
	 * What is cut away, in block coordinates. Immutable, so the mesh threads can never see
	 * the plane and the box from two different ticks.
	 */
	private record Volume(int axis, int plane, boolean flip, int minX, int maxX, int minZ, int maxZ,
			int light) {
		boolean hides(int x, int y, int z) {
			if (x < minX || x > maxX || z < minZ || z > maxZ) {
				return false;
			}
			int along = axis == AXIS_X ? x : axis == AXIS_Y ? y : z;
			return flip ? along < plane : along >= plane;
		}

		boolean coversChunk(int chunkX, int chunkZ) {
			return chunkX >= minX >> 4 && chunkX <= maxX >> 4 && chunkZ >= minZ >> 4 && chunkZ <= maxZ >> 4;
		}

		/** First block along the axis whose mesh the cut changes: one past the hidden side. */
		int affectedFrom() {
			return flip ? Integer.MIN_VALUE : plane - 1;
		}

		int affectedTo() {
			return flip ? plane : Integer.MAX_VALUE;
		}

		boolean samePlaneAs(Volume other) {
			return axis == other.axis && plane == other.plane && flip == other.flip && light == other.light;
		}

		boolean sameBoxAs(Volume other) {
			return minX == other.minX && maxX == other.maxX && minZ == other.minZ && maxZ == other.maxZ;
		}
	}

	private static volatile Volume volume;

	/** Whether the mesher should see air here. Safe from any thread. */
	public static boolean hidden(int x, int y, int z) {
		Volume current = volume;
		return current != null && current.hides(x, y, z);
	}

	public static boolean hidden(BlockPos pos) {
		return hidden(pos.getX(), pos.getY(), pos.getZ());
	}

	/** The block light a cut-away position should report, or -1 where nothing is cut. */
	public static int cutLightAt(int x, int y, int z) {
		Volume current = volume;
		return current != null && current.hides(x, y, z) ? current.light : -1;
	}

	/** Where the plane sat when the module was enabled, along each axis. */
	private int anchorX, anchorY, anchorZ;
	private ClientLevel anchorLevel;

	public Slice() {
		super("Slice", "Cuts the terrain away along a plane so you can see inside it", Category.RENDER,
				ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onEnable() {
		anchorLevel = null;
		sync();
	}

	@Override
	protected void onDisable() {
		publish(null);
		anchorLevel = null;
	}

	@Override
	public void onTick() {
		sync();
		if (outline.get()) {
			drawOutline(volume);
		}
	}

	/**
	 * Mouse wheel while the adjust key is held: one block per notch, wheel up moving the plane
	 * toward positive coordinates. Returns true when the scroll was used, so the hotbar stays put.
	 */
	public boolean onScroll(double amount) {
		if (amount == 0.0 || !isEnabled() || !adjustKey.isBound() || mc().gui.screen() != null
				|| !InputConstants.isKeyDown(adjustKey.get())) {
			return false;
		}
		offset.set(offset.get() + Math.signum(amount));
		return true;
	}

	/** Brings the published volume in line with the settings and where the player is. */
	private void sync() {
		Minecraft mc = mc();
		if (mc.player == null || mc.level == null) {
			// No world to cut, and nothing to rebuild either: dropped without dirtying.
			volume = null;
			anchorLevel = null;
			return;
		}
		if (anchorLevel != mc.level) {
			// A different level's sections are not ours to dirty, so the old volume is dropped
			// rather than published away.
			if (anchorLevel != null) {
				volume = null;
			}
			BlockPos feet = mc.player.blockPosition();
			// One past the player on each axis: for Y that is the block above their head, so
			// the default cut takes the ceiling off and leaves the room they are standing in.
			anchorX = feet.getX() + 1;
			anchorY = feet.getY() + 2;
			anchorZ = feet.getZ() + 1;
			anchorLevel = mc.level;
		}

		int which = axis.is("X") ? AXIS_X : axis.is("Z") ? AXIS_Z : AXIS_Y;
		int plane = (which == AXIS_X ? anchorX : which == AXIS_Y ? anchorY : anchorZ) + offset.getInt();
		int chunkX = mc.player.blockPosition().getX() >> 4;
		int chunkZ = mc.player.blockPosition().getZ() >> 4;
		int reach = radius.getInt();
		publish(new Volume(which, plane, flip.get(),
				(chunkX - reach) << 4, ((chunkX + reach) << 4) + 15,
				(chunkZ - reach) << 4, ((chunkZ + reach) << 4) + 15,
				cutLight.getInt()));
	}

	/**
	 * Swaps the snapshot, then asks for the sections whose mesh it changed.
	 *
	 * <p>In that order on purpose: a section already compiling may have read some positions
	 * from the old volume and some from the new, and dirtying it after the swap is what
	 * guarantees it is built once more from a single consistent one.
	 */
	private void publish(Volume next) {
		Volume previous = volume;
		if (java.util.Objects.equals(previous, next)) {
			return;
		}
		volume = next;
		if (mc().level == null) {
			return;
		}
		if (previous == null || next == null) {
			dirtyWhole(previous == null ? next : previous);
		} else if (previous.sameBoxAs(next) && previous.axis() == next.axis()
				&& previous.flip() == next.flip() && previous.light() == next.light()) {
			// Only the plane moved: the blocks between the two positions changed, and so did
			// the faces of the one layer either side of them.
			dirty(next.axis(), Math.min(previous.plane(), next.plane()) - 1,
					Math.max(previous.plane(), next.plane()),
					next.minX() >> 4, next.maxX() >> 4, next.minZ() >> 4, next.maxZ() >> 4);
		} else if (previous.samePlaneAs(next)) {
			dirtyMovedBox(previous, next);
		} else {
			dirtyWhole(previous);
			dirtyWhole(next);
		}
	}

	private void dirtyWhole(Volume cut) {
		dirty(cut.axis(), cut.affectedFrom(), cut.affectedTo(),
				cut.minX() >> 4, cut.maxX() >> 4, cut.minZ() >> 4, cut.maxZ() >> 4);
	}

	/** The square of chunks followed the player: only columns that entered or left it changed. */
	private void dirtyMovedBox(Volume previous, Volume next) {
		int fromX = Math.min(previous.minX(), next.minX()) >> 4;
		int toX = Math.max(previous.maxX(), next.maxX()) >> 4;
		int fromZ = Math.min(previous.minZ(), next.minZ()) >> 4;
		int toZ = Math.max(previous.maxZ(), next.maxZ()) >> 4;
		for (int chunkX = fromX; chunkX <= toX; chunkX++) {
			for (int chunkZ = fromZ; chunkZ <= toZ; chunkZ++) {
				if (previous.coversChunk(chunkX, chunkZ) != next.coversChunk(chunkX, chunkZ)) {
					dirty(next.axis(), next.affectedFrom(), next.affectedTo(), chunkX, chunkX, chunkZ, chunkZ);
				}
			}
		}
	}

	/**
	 * Marks sections for rebuild: the given chunk rectangle, limited along {@code axis} to the
	 * block range {@code from..to}.
	 *
	 * <p>The rectangle is widened by one chunk each way because a block just outside the cut
	 * has a face against it, and that face lives in the neighbouring section's mesh.
	 */
	private void dirty(int axis, int from, int to, int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {
		Minecraft mc = mc();
		int minX = minChunkX - 1;
		int maxX = maxChunkX + 1;
		int minY = mc.level.getMinSectionY();
		int maxY = mc.level.getMaxSectionY();
		int minZ = minChunkZ - 1;
		int maxZ = maxChunkZ + 1;
		int low = from >> 4;
		int high = to >> 4;
		switch (axis) {
			case AXIS_X -> {
				minX = Math.max(minX, low);
				maxX = Math.min(maxX, high);
			}
			case AXIS_Y -> {
				minY = Math.max(minY, low);
				maxY = Math.min(maxY, high);
			}
			default -> {
				minZ = Math.max(minZ, low);
				maxZ = Math.min(maxZ, high);
			}
		}
		if (minX > maxX || minY > maxY || minZ > maxZ) {
			return;
		}
		mc.levelExtractor.setSectionRangeDirty(minX, minY, minZ, maxX, maxY, maxZ);
	}

	/** The rectangle where the plane meets the edge of the volume it applies to. */
	private void drawOutline(Volume cut) {
		if (cut == null || mc().level == null) {
			return;
		}
		double minX = cut.minX();
		double maxX = cut.maxX() + 1.0;
		double minY = mc().level.getMinY();
		double maxY = mc().level.getMaxY() + 1.0;
		double minZ = cut.minZ();
		double maxZ = cut.maxZ() + 1.0;
		double at = cut.plane();
		Vec3 a;
		Vec3 b;
		Vec3 c;
		Vec3 d;
		switch (cut.axis()) {
			case AXIS_X -> {
				if (at < minX || at > maxX) {
					return;
				}
				a = new Vec3(at, minY, minZ);
				b = new Vec3(at, maxY, minZ);
				c = new Vec3(at, maxY, maxZ);
				d = new Vec3(at, minY, maxZ);
			}
			case AXIS_Y -> {
				a = new Vec3(minX, at, minZ);
				b = new Vec3(maxX, at, minZ);
				c = new Vec3(maxX, at, maxZ);
				d = new Vec3(minX, at, maxZ);
			}
			default -> {
				if (at < minZ || at > maxZ) {
					return;
				}
				a = new Vec3(minX, minY, at);
				b = new Vec3(minX, maxY, at);
				c = new Vec3(maxX, maxY, at);
				d = new Vec3(maxX, minY, at);
			}
		}
		int color = outlineColor.get();
		Render3D.line(a, b, color, 2.0f, false);
		Render3D.line(b, c, color, 2.0f, false);
		Render3D.line(c, d, color, 2.0f, false);
		Render3D.line(d, a, color, 2.0f, false);
	}
}
