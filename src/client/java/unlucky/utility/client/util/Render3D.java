package unlucky.utility.client.util;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * World-space ESP drawing built on the vanilla gizmo system, plus
 * world-to-screen projection for 2D overlays.
 *
 * Gizmo calls only work while a collector is active — in practice that means
 * call them from module {@code onTick} (the client tick runs inside one).
 * Gizmos live for one tick and must be re-emitted every tick.
 *
 * <p>Everything can also be pointed at a {@link Canvas} instead of the world, with
 * {@link #drawInto}. That is how the ClickGUI block preview shows a module's real
 * styling — same colours, same edge culling, same calls — on a scene that is not
 * the level.
 */
public final class Render3D {
	private Render3D() {
	}

	/**
	 * Somewhere other than the world for these calls to land, plus the two things
	 * they otherwise read from the world: where the eye is and what is solid.
	 */
	public interface Canvas {
		Vec3 eye();

		boolean solid(BlockPos pos);

		void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, boolean throughWalls);

		void line(Vec3 a, Vec3 b, int argb, float width, boolean throughWalls);

		void label(String text, Vec3 at, int argb, float scale);
	}

	private static Canvas canvas;

	/** Runs {@code draw} with every call in this class going to {@code target} instead of gizmos. */
	public static void drawInto(Canvas target, Runnable draw) {
		Canvas previous = canvas;
		canvas = target;
		try {
			draw.run();
		} finally {
			canvas = previous;
		}
	}

	// While a batch is open, fills and lines are gathered into one gizmo (two when
	// both through-walls and depth-tested ones occur) instead of one gizmo each.
	private static boolean batching;
	private static GizmoBatch batchOnTop, batchNormal;
	private static int quadHint, lineHint, groupHint;

	/**
	 * From here to {@link #endBatch}, box fills, outlines and lines are handed to
	 * the game as one gizmo that skips whatever lies outside the view each frame.
	 * What ends up on screen is the same; it only costs far less per frame when
	 * there are thousands of boxes. Does nothing while drawing into a {@link Canvas}.
	 */
	public static void beginBatch() {
		batching = canvas == null;
	}

	public static void endBatch() {
		batching = false;
		int quads = 0, lines = 0, groups = 0;
		if (batchOnTop != null) {
			quads = batchOnTop.quadCount();
			lines = batchOnTop.lineCount();
			groups = batchOnTop.groupCount();
			if (!batchOnTop.isEmpty()) {
				Gizmos.addGizmo(batchOnTop).setAlwaysOnTop();
			}
			batchOnTop = null;
		}
		if (batchNormal != null) {
			quads = Math.max(quads, batchNormal.quadCount());
			lines = Math.max(lines, batchNormal.lineCount());
			groups = Math.max(groups, batchNormal.groupCount());
			if (!batchNormal.isEmpty()) {
				Gizmos.addGizmo(batchNormal);
			}
			batchNormal = null;
		}
		quadHint = quads;
		lineHint = lines;
		groupHint = groups;
	}

	private static GizmoBatch batch(boolean throughWalls) {
		if (throughWalls) {
			if (batchOnTop == null) {
				batchOnTop = new GizmoBatch(quadHint, lineHint, groupHint);
			}
			return batchOnTop;
		}
		if (batchNormal == null) {
			batchNormal = new GizmoBatch(quadHint, lineHint, groupHint);
		}
		return batchNormal;
	}

	private static Vec3 eye() {
		return canvas != null ? canvas.eye() : Minecraft.getInstance().gameRenderer.mainCamera().position();
	}

	/** A whole solid cuboid, for when the eye is inside the box. */
	private static void cuboid(AABB box, int fillArgb, boolean throughWalls) {
		if (canvas == null) {
			if (batching) {
				// the six faces of the game's own cuboid gizmo, in its order
				double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
				GizmoBatch batch = batch(throughWalls);
				batch.quad(new Vec3(x1, y0, z0), new Vec3(x1, y1, z0), new Vec3(x1, y1, z1), new Vec3(x1, y0, z1), fillArgb);
				batch.quad(new Vec3(x0, y0, z0), new Vec3(x0, y0, z1), new Vec3(x0, y1, z1), new Vec3(x0, y1, z0), fillArgb);
				batch.quad(new Vec3(x0, y0, z0), new Vec3(x0, y1, z0), new Vec3(x1, y1, z0), new Vec3(x1, y0, z0), fillArgb);
				batch.quad(new Vec3(x0, y0, z1), new Vec3(x1, y0, z1), new Vec3(x1, y1, z1), new Vec3(x0, y1, z1), fillArgb);
				batch.quad(new Vec3(x0, y1, z0), new Vec3(x0, y1, z1), new Vec3(x1, y1, z1), new Vec3(x1, y1, z0), fillArgb);
				batch.quad(new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1), new Vec3(x0, y0, z1), fillArgb);
				return;
			}
			GizmoProperties properties = Gizmos.cuboid(box, GizmoStyle.fill(fillArgb));
			if (throughWalls) {
				properties.setAlwaysOnTop();
			}
			return;
		}
		Vec3 above = box.getCenter().add(0, 1000, 0);
		fillGeometry(box, above, faceMask(box, above), java.util.List.of(), new Vec3[8], null, fillArgb, throughWalls);
	}

	/**
	 * Box with outline and/or fill; pass 0 for either color to skip it.
	 * Outlines only draw the edges facing the camera — no back lines.
	 */
	public static void box(AABB box, int outlineArgb, float lineWidth, int fillArgb, boolean throughWalls) {
		box(box, outlineArgb, lineWidth, fillArgb, throughWalls, java.util.List.of());
	}

	/**
	 * Box whose outline edges are additionally hidden when they sit behind one
	 * of the {@code occluders} (other ESP boxes) from the camera's view.
	 */
	public static void box(AABB box, int outlineArgb, float lineWidth, int fillArgb, boolean throughWalls,
			java.util.List<AABB> occluders) {
		if (fillArgb == 0 && outlineArgb == 0) {
			return;
		}
		Vec3 eye = eye();
		// facing and the ground rule are the same for the fill and the outline: work them out once
		int mask = faceMask(box, eye);
		Vec3[] corners = new Vec3[8];
		if (fillArgb != 0 && fillGeometry(box, eye, mask, occluders, corners, null, fillArgb, throughWalls)) {
			cuboid(box, fillArgb, throughWalls);
		}
		if (outlineArgb != 0) {
			edgeGeometry(box, eye, mask, occluders, corners, null, outlineArgb, lineWidth, throughWalls);
		}
	}

	/**
	 * Clipped, eye-relative shape of one ESP box, as computed by
	 * {@link #computeGeometry} — draw it (possibly many times, with a fresh
	 * color/alpha each time) via {@link #emitGeometry}.
	 */
	public static final class BoxGeom {
		private final java.util.List<Vec3[]> quads = new java.util.ArrayList<>();
		private final java.util.List<Vec3[]> lines = new java.util.ArrayList<>();
		private boolean cuboidFallback;

		/** Fill quads (4 corners each), in the order they'd be drawn. Read-only. */
		public java.util.List<Vec3[]> quads() {
			return quads;
		}

		/** Outline segments (2 endpoints each), in the order they'd be drawn. Read-only. */
		public java.util.List<Vec3[]> lines() {
			return lines;
		}

		/** True when the fill fell back to a single solid cuboid (camera inside the box). */
		public boolean cuboidFallback() {
			return cuboidFallback;
		}
	}

	/**
	 * Computes (but does not draw) the same clipped fill/outline shape {@link #box}
	 * would draw for the given eye position, appending into {@code out} (or a new
	 * {@link BoxGeom} if {@code out} is null) for cheap repeated drawing via
	 * {@link #emitGeometry}. Both the fill quads and the outline segments are
	 * always computed, regardless of which colors will actually be used at emit
	 * time — the shape only depends on {@code box}/{@code eye}/{@code occluders},
	 * so recomputation is only needed when one of those changes (e.g. the camera
	 * moves), not when a color/fill/outline toggle changes.
	 */
	public static BoxGeom computeGeometry(AABB box, Vec3 eye, java.util.List<AABB> occluders, BoxGeom out) {
		BoxGeom geom = out != null ? out : new BoxGeom();
		geom.quads.clear();
		geom.lines.clear();
		int mask = faceMask(box, eye);
		Vec3[] corners = new Vec3[8];
		geom.cuboidFallback = fillGeometry(box, eye, mask, occluders, corners, geom, 0, false);
		edgeGeometry(box, eye, mask, occluders, corners, geom, 0, 0.0f, false);
		return geom;
	}

	/** Draws geometry previously computed by {@link #computeGeometry}, with the given style. */
	public static void emitGeometry(BoxGeom geom, AABB box, int outlineArgb, float lineWidth, int fillArgb,
			boolean throughWalls) {
		if (batching && canvas == null) {
			// one box is one group: kept or skipped as a whole each frame
			GizmoBatch batch = batch(throughWalls);
			batch.openGroup();
			try {
				emitGeometryParts(geom, box, outlineArgb, lineWidth, fillArgb, throughWalls);
			} finally {
				batch.closeGroup();
			}
			return;
		}
		emitGeometryParts(geom, box, outlineArgb, lineWidth, fillArgb, throughWalls);
	}

	private static void emitGeometryParts(BoxGeom geom, AABB box, int outlineArgb, float lineWidth, int fillArgb,
			boolean throughWalls) {
		if (fillArgb != 0) {
			if (geom.cuboidFallback) {
				cuboid(box, fillArgb, throughWalls);
			} else {
				for (Vec3[] q : geom.quads) {
					face(q[0], q[1], q[2], q[3], fillArgb, throughWalls);
				}
			}
		}
		if (outlineArgb != 0) {
			for (Vec3[] l : geom.lines) {
				line(l[0], l[1], outlineArgb, lineWidth, throughWalls);
			}
		}
	}

	// The geometry below runs for every box on every tick, so it works on plain
	// doubles and static tables: the only objects it creates are the points it
	// actually hands on. The arithmetic is written out in the exact order the
	// Vec3 calls it replaced used (Vec3.lerp is Mth.lerp per axis), so the
	// results are the same doubles, bit for bit.

	// face order: 0 west, 1 east, 2 down, 3 up, 4 north, 5 south
	// corner index: bit 0 = maxX, bit 1 = maxY, bit 2 = maxZ
	private static final int[][] FACE_CORNERS = {
			{0, 4, 6, 2}, // west
			{1, 5, 7, 3}, // east
			{0, 1, 5, 4}, // down
			{2, 3, 7, 6}, // up
			{0, 2, 3, 1}, // north
			{4, 6, 7, 5}  // south
	};

	private static final int[][] EDGE_CORNERS = {
			{0, 1}, {4, 5}, {0, 4}, {1, 5}, // bottom ring
			{2, 3}, {6, 7}, {2, 6}, {3, 7}, // top ring
			{0, 2}, {1, 3}, {4, 6}, {5, 7}  // verticals
	};

	// the two faces each edge borders
	private static final int[][] EDGE_FACES = {
			{2, 4}, {2, 5}, {2, 0}, {2, 1},
			{3, 4}, {3, 5}, {3, 0}, {3, 1},
			{4, 0}, {4, 1}, {5, 0}, {5, 1}
	};

	// each face's outward normal, scaled to the 0.05 step used to probe just off the face
	private static final double[] OFF_X = {-0.05, 0.05, 0.0, 0.0, 0.0, 0.0};
	private static final double[] OFF_Y = {0.0, 0.0, -0.05, 0.05, 0.0, 0.0};
	private static final double[] OFF_Z = {0.0, 0.0, 0.0, 0.0, -0.05, 0.05};

	private static double cornerX(AABB b, int corner) {
		return (corner & 1) != 0 ? b.maxX : b.minX;
	}

	private static double cornerY(AABB b, int corner) {
		return (corner & 2) != 0 ? b.maxY : b.minY;
	}

	private static double cornerZ(AABB b, int corner) {
		return (corner & 4) != 0 ? b.maxZ : b.minZ;
	}

	/** Corner as a point, made on first use and shared between the fill and the outline of one box. */
	private static Vec3 corner(AABB b, Vec3[] cache, int corner) {
		Vec3 point = cache[corner];
		if (point == null) {
			point = new Vec3(cornerX(b, corner), cornerY(b, corner), cornerZ(b, corner));
			cache[corner] = point;
		}
		return point;
	}

	/** Which faces point at the camera, one bit per face (the down bit handles the ground rule). */
	private static int faceMask(AABB b, Vec3 eye) {
		int mask = 0;
		if (eye.x < b.minX) {
			mask |= 1;
		}
		if (eye.x > b.maxX) {
			mask |= 1 << 1;
		}
		// on solid ground the bottom face reads as hidden when peeking from
		// near its plane, but from well below (mining under it) show it fully
		if (eye.y < b.minY && (eye.y < b.minY - 0.75 || !onGround(b))) {
			mask |= 1 << 2;
		}
		if (eye.y > b.maxY) {
			mask |= 1 << 3;
		}
		if (eye.z < b.minZ) {
			mask |= 1 << 4;
		}
		if (eye.z > b.maxZ) {
			mask |= 1 << 5;
		}
		return mask;
	}

	/**
	 * True when a point just off a face sits inside another ESP box. Tight
	 * tolerance on purpose: welding (StorageESP) makes true neighbors touch
	 * exactly, so anything not welded — like the exposed step where an inset
	 * chest meets a full block — correctly keeps its edges.
	 */
	private static boolean covered(double x, double y, double z, AABB self, java.util.List<AABB> occluders) {
		for (int i = 0, n = occluders.size(); i < n; i++) {
			AABB box = occluders.get(i);
			if (box != self && containsExpanded(box, 0.02, x, y, z)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code box.inflate(expand).contains(x,y,z)} without allocating the inflated
	 * AABB. Upper bounds are exclusive to match vanilla AABB.contains(double,double,
	 * double) exactly (its bytecode rejects x >= maxX, not x > maxX).
	 */
	private static boolean containsExpanded(AABB box, double expand, double x, double y, double z) {
		return x >= box.minX - expand && x < box.maxX + expand
				&& y >= box.minY - expand && y < box.maxY + expand
				&& z >= box.minZ - expand && z < box.maxZ + expand;
	}

	/** A fill quad: recorded into {@code out}, or drawn straight away when there is none. */
	private static void emitQuad(BoxGeom out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int fillArgb, boolean throughWalls) {
		if (out != null) {
			out.quads.add(new Vec3[] {a, b, c, d});
		} else {
			face(a, b, c, d, fillArgb, throughWalls);
		}
	}

	/** An outline segment: recorded into {@code out}, or drawn straight away when there is none. */
	private static void emitLine(BoxGeom out, Vec3 a, Vec3 b, int argb, float width, boolean throughWalls) {
		if (out != null) {
			out.lines.add(new Vec3[] {a, b});
		} else {
			line(a, b, argb, width, throughWalls);
		}
	}

	/**
	 * Fill as individual faces: only faces pointing at the camera and not
	 * pressed against another ESP box (touching fills would double up). Each
	 * visible quad goes to {@code out}, or is drawn at once when {@code out} is
	 * null. Returns true when the camera is inside the box and no face produced
	 * anything — the caller then falls back to the plain cuboid. Shared by the
	 * immediate path ({@link #box}) and the cached one ({@link #computeGeometry}).
	 */
	private static boolean fillGeometry(AABB b, Vec3 eye, int mask, java.util.List<AABB> occluders,
			Vec3[] corners, BoxGeom out, int fillArgb, boolean throughWalls) {
		boolean alone = occluders.isEmpty();
		boolean any = false;
		for (int f = 0; f < 6; f++) {
			if ((mask & (1 << f)) == 0) {
				continue;
			}
			int[] fc = FACE_CORNERS[f];
			double cx = (cornerX(b, fc[0]) + cornerX(b, fc[2])) * 0.5;
			double cy = (cornerY(b, fc[0]) + cornerY(b, fc[2])) * 0.5;
			double cz = (cornerZ(b, fc[0]) + cornerZ(b, fc[2])) * 0.5;
			if (!alone && covered(cx + OFF_X[f], cy + OFF_Y[f], cz + OFF_Z[f], b, occluders)) {
				continue;
			}
			if (faceClipped(b, fc, cx, cy, cz, eye, occluders, corners, out, fillArgb, throughWalls)) {
				any = true;
			}
		}
		// camera inside the box: the caller falls back to the plain cuboid fill
		return !any && containsExpanded(b, 0.1, eye.x, eye.y, eye.z);
	}

	private static void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int fillArgb, boolean throughWalls) {
		if (canvas != null) {
			canvas.quad(a, b, c, d, fillArgb, throughWalls);
			return;
		}
		if (batching) {
			batch(throughWalls).quad(a, b, c, d, fillArgb);
			return;
		}
		GizmoProperties properties = Gizmos.rect(a, b, c, d, GizmoStyle.fill(fillArgb));
		if (throughWalls) {
			properties.setAlwaysOnTop();
		}
	}

	/**
	 * A box whose horizontal caps can be left off — outline always, fill per face.
	 *
	 * <p>For markers drawn as a thin slab on the floor, where the top and bottom faces are the
	 * difference between a solid tile and an open frame and the sides carry the shape either
	 * way. The ordinary {@link #box} draws all six, which is right for an entity and wrong for
	 * something the player is meant to see the ground through.
	 */
	public static void slab(AABB box, int outlineArgb, float lineWidth, int fillArgb,
			boolean throughWalls, boolean top, boolean bottom, boolean sides) {
		if (fillArgb != 0 && (top || bottom || sides)) {
			int style = fillArgb;
			if (top) {
				face(new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
						new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ),
						style, throughWalls);
			}
			if (bottom) {
				face(new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
						new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
						style, throughWalls);
			}
			if (sides) {
				face(new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
						new Vec3(box.maxX, box.maxY, box.minZ), new Vec3(box.minX, box.maxY, box.minZ),
						style, throughWalls);
				face(new Vec3(box.minX, box.minY, box.maxZ), new Vec3(box.maxX, box.minY, box.maxZ),
						new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ),
						style, throughWalls);
				face(new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.minX, box.minY, box.maxZ),
						new Vec3(box.minX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.minZ),
						style, throughWalls);
				face(new Vec3(box.maxX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.maxZ),
						new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.maxX, box.maxY, box.minZ),
						style, throughWalls);
			}
		}
		if (outlineArgb != 0) {
			Vec3 eye = eye();
			edgeGeometry(box, eye, faceMask(box, eye), java.util.List.of(), new Vec3[8], null,
					outlineArgb, lineWidth, throughWalls);
		}
	}

	/**
	 * A fill face clipped against the other ESP boxes: fully visible faces
	 * come out as one quad, fully hidden ones are skipped, and partially hidden
	 * ones are cut into a 4x4 grid with only the visible cells kept (row-merged).
	 * {@code fc} is the face's four corners in loop order, (cx,cy,cz) its center.
	 */
	private static boolean faceClipped(AABB self, int[] fc, double cx, double cy, double cz, Vec3 eye,
			java.util.List<AABB> occluders, Vec3[] corners, BoxGeom out, int fillArgb, boolean throughWalls) {
		if (occluders.isEmpty()) {
			emitQuad(out, corner(self, corners, fc[0]), corner(self, corners, fc[1]),
					corner(self, corners, fc[2]), corner(self, corners, fc[3]), fillArgb, throughWalls);
			return true;
		}
		// the center, and each corner pulled 15% of the way toward it
		int visibleProbes = pointBlocked(cx, cy, cz, eye, self, occluders) ? 0 : 1;
		for (int k = 0; k < 4; k++) {
			int c = fc[k];
			if (!pointBlocked(Mth.lerp(0.15, cornerX(self, c), cx), Mth.lerp(0.15, cornerY(self, c), cy),
					Mth.lerp(0.15, cornerZ(self, c), cz), eye, self, occluders)) {
				visibleProbes++;
			}
		}
		if (visibleProbes == 5) {
			emitQuad(out, corner(self, corners, fc[0]), corner(self, corners, fc[1]),
					corner(self, corners, fc[2]), corner(self, corners, fc[3]), fillArgb, throughWalls);
			return true;
		}
		if (visibleProbes == 0) {
			return false;
		}
		boolean drew = false;
		final int grid = 4;
		for (int row = 0; row < grid; row++) {
			int runStart = -1;
			for (int col = 0; col <= grid; col++) {
				boolean cellVisible = false;
				if (col < grid) {
					double u = (col + 0.5) / grid, v = (row + 0.5) / grid;
					cellVisible = !pointBlocked(quadX(self, fc, u, v), quadY(self, fc, u, v), quadZ(self, fc, u, v),
							eye, self, occluders);
				}
				if (cellVisible && runStart < 0) {
					runStart = col;
				} else if (!cellVisible && runStart >= 0) {
					emitQuad(out, quadPoint(self, fc, (double) runStart / grid, (double) row / grid),
							quadPoint(self, fc, (double) col / grid, (double) row / grid),
							quadPoint(self, fc, (double) col / grid, (double) (row + 1) / grid),
							quadPoint(self, fc, (double) runStart / grid, (double) (row + 1) / grid),
							fillArgb, throughWalls);
					drew = true;
					runStart = -1;
				}
			}
		}
		return drew;
	}

	/** Bilinear point on a face whose corners {@code fc} are in loop order. */
	private static Vec3 quadPoint(AABB b, int[] fc, double u, double v) {
		return new Vec3(quadX(b, fc, u, v), quadY(b, fc, u, v), quadZ(b, fc, u, v));
	}

	private static double quadX(AABB b, int[] fc, double u, double v) {
		return Mth.lerp(v, Mth.lerp(u, cornerX(b, fc[0]), cornerX(b, fc[1])),
				Mth.lerp(u, cornerX(b, fc[3]), cornerX(b, fc[2])));
	}

	private static double quadY(AABB b, int[] fc, double u, double v) {
		return Mth.lerp(v, Mth.lerp(u, cornerY(b, fc[0]), cornerY(b, fc[1])),
				Mth.lerp(u, cornerY(b, fc[3]), cornerY(b, fc[2])));
	}

	private static double quadZ(AABB b, int[] fc, double u, double v) {
		return Mth.lerp(v, Mth.lerp(u, cornerZ(b, fc[0]), cornerZ(b, fc[1])),
				Mth.lerp(u, cornerZ(b, fc[3]), cornerZ(b, fc[2])));
	}

	private static boolean pointBlocked(double x, double y, double z, Vec3 eye, AABB self,
			java.util.List<AABB> occluders) {
		for (int i = 0, n = occluders.size(); i < n; i++) {
			AABB box = occluders.get(i);
			if (box != self && blocked(box, eye, x, y, z)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The edges you could actually see of a solid box: an edge shows only
	 * when one of its faces points at the camera AND that face isn't pressed
	 * against a neighboring ESP box, and the edge isn't hidden behind one.
	 * Segments go to {@code out}, or are drawn at once when {@code out} is null.
	 * Shared by the immediate path ({@link #box}) and the cached one
	 * ({@link #computeGeometry}).
	 */
	private static void edgeGeometry(AABB b, Vec3 eye, int mask, java.util.List<AABB> occluders,
			Vec3[] corners, BoxGeom out, int outlineArgb, float lineWidth, boolean throughWalls) {
		// camera inside the box: nothing "faces" us, draw everything
		boolean all = containsExpanded(b, 0.1, eye.x, eye.y, eye.z);
		boolean alone = occluders.isEmpty();
		for (int i = 0; i < 12; i++) {
			int from = EDGE_CORNERS[i][0], to = EDGE_CORNERS[i][1];
			boolean show = all;
			if (!show) {
				int[] faces = EDGE_FACES[i];
				for (int k = 0; k < 2; k++) {
					int f = faces[k];
					if ((mask & (1 << f)) == 0) {
						continue;
					}
					if (alone || !covered((cornerX(b, from) + cornerX(b, to)) * 0.5 + OFF_X[f],
							(cornerY(b, from) + cornerY(b, to)) * 0.5 + OFF_Y[f],
							(cornerZ(b, from) + cornerZ(b, to)) * 0.5 + OFF_Z[f], b, occluders)) {
						show = true;
						break;
					}
				}
			}
			if (show) {
				edgeRuns(b, from, to, eye, occluders, corners, out, outlineArgb, lineWidth, throughWalls);
			}
		}
	}

	/**
	 * Only the visible stretches of an edge: the segment is split into
	 * steps and stretches hidden behind other ESP boxes are cut out, so a
	 * partially covered edge is clipped instead of vanishing entirely.
	 */
	private static void edgeRuns(AABB self, int from, int to, Vec3 eye, java.util.List<AABB> occluders,
			Vec3[] corners, BoxGeom out, int outlineArgb, float lineWidth, boolean throughWalls) {
		if (occluders.isEmpty()) {
			emitLine(out, corner(self, corners, from), corner(self, corners, to), outlineArgb, lineWidth, throughWalls);
			return;
		}
		final int steps = 8;
		double sx = cornerX(self, from), sy = cornerY(self, from), sz = cornerZ(self, from);
		double ex = cornerX(self, to), ey = cornerY(self, to), ez = cornerZ(self, to);
		double mx = Mth.lerp(0.5, self.minX, self.maxX);
		double my = Mth.lerp(0.5, self.minY, self.maxY);
		double mz = Mth.lerp(0.5, self.minZ, self.maxZ);
		int runStart = -1;
		for (int s = 0; s <= steps; s++) {
			boolean visible = false;
			if (s < steps) {
				// nudge the sample toward the body so grazing rays can't slip past
				double t = (s + 0.5) / steps;
				visible = !pointBlocked(Mth.lerp(0.08, Mth.lerp(t, sx, ex), mx), Mth.lerp(0.08, Mth.lerp(t, sy, ey), my),
						Mth.lerp(0.08, Mth.lerp(t, sz, ez), mz), eye, self, occluders);
			}
			if (visible && runStart < 0) {
				runStart = s;
			} else if (!visible && runStart >= 0) {
				double t0 = (double) runStart / steps, t1 = (double) s / steps;
				emitLine(out, new Vec3(Mth.lerp(t0, sx, ex), Mth.lerp(t0, sy, ey), Mth.lerp(t0, sz, ez)),
						new Vec3(Mth.lerp(t1, sx, ex), Mth.lerp(t1, sy, ey), Mth.lerp(t1, sz, ez)),
						outlineArgb, lineWidth, throughWalls);
				runStart = -1;
			}
		}
	}

	/**
	 * True when the box rests on a solid block. This is the only thing a clipped
	 * shape ({@link #computeGeometry}) takes from the world rather than from the
	 * boxes and the eye, so a cached shape stays good for as long as it holds.
	 */
	public static boolean onGround(AABB b) {
		BlockPos below = BlockPos.containing(Mth.lerp(0.5, b.minX, b.maxX), b.minY - 0.5,
				Mth.lerp(0.5, b.minZ, b.maxZ));
		if (canvas != null) {
			return canvas.solid(below);
		}
		var level = Minecraft.getInstance().level;
		if (level == null) {
			return false;
		}
		return level.getBlockState(below).isSolidRender();
	}

	/**
	 * The ray is blocked when it enters the box far from the sample: entering
	 * right next to the sample just means the sample sits on this box's own
	 * surface (or a shared face) and is directly visible.
	 *
	 * Equivalent to {@code box.clip(eye, sample)} but allocation-free — see
	 * {@link #slabEntry} for the derivation against vanilla's AABB.clip.
	 */
	private static boolean blocked(AABB box, Vec3 eye, double sx, double sy, double sz) {
		double dx = sx - eye.x, dy = sy - eye.y, dz = sz - eye.z;
		double t = slabEntry(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, 0.0,
				eye.x, eye.y, eye.z, dx, dy, dz);
		if (t < 0.0) {
			return false;
		}
		double hx = eye.x + t * dx - sx;
		double hy = eye.y + t * dy - sy;
		double hz = eye.z + t * dz - sz;
		return hx * hx + hy * hy + hz * hz > 0.09;
	}

	/** Whether the segment eye->sample enters {@code box} shrunk by {@code deflate}. */
	private static boolean entersDeflated(AABB box, double deflate, Vec3 eye, double sx, double sy, double sz) {
		double dx = sx - eye.x, dy = sy - eye.y, dz = sz - eye.z;
		return slabEntry(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, -deflate,
				eye.x, eye.y, eye.z, dx, dy, dz) >= 0.0;
	}

	/** Direction components at or below this magnitude are treated as "no movement" on that axis. */
	private static final double DIR_EPS = 1.0e-7;

	/**
	 * Standard AABB slab test: entry parameter t in (0,1] of the segment
	 * (fx,fy,fz) -> (fx+dx,fy+dy,fz+dz) against the box (grown by {@code expand}
	 * on every side; pass a negative value to shrink it), or -1 for a miss.
	 *
	 * Deliberately mirrors {@code net.minecraft.world.phys.AABB#clip}, which
	 * (per its decompiled bytecode) returns {@code Optional.empty()} both on a
	 * genuine miss AND when the segment starts inside the box — starting inside
	 * makes every per-axis entry candidate <= 0, which this implementation
	 * reproduces by clamping tmin to 0 and requiring a strictly positive result.
	 * Verified bit-for-bit against {@code AABB.clip} by the equivalence harness
	 * (see done.md Phase 1 / "Verification").
	 */
	private static double slabEntry(double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ, double expand,
			double fx, double fy, double fz, double dx, double dy, double dz) {
		minX -= expand;
		minY -= expand;
		minZ -= expand;
		maxX += expand;
		maxY += expand;
		maxZ += expand;

		double tmin = 0.0, tmax = 1.0;

		if (dx > DIR_EPS || dx < -DIR_EPS) {
			double t1 = (minX - fx) / dx, t2 = (maxX - fx) / dx;
			if (t1 > t2) {
				double tmp = t1;
				t1 = t2;
				t2 = tmp;
			}
			if (t1 > tmin) {
				tmin = t1;
			}
			if (t2 < tmax) {
				tmax = t2;
			}
		} else if (fx < minX || fx > maxX) {
			return -1.0;
		}

		if (dy > DIR_EPS || dy < -DIR_EPS) {
			double t1 = (minY - fy) / dy, t2 = (maxY - fy) / dy;
			if (t1 > t2) {
				double tmp = t1;
				t1 = t2;
				t2 = tmp;
			}
			if (t1 > tmin) {
				tmin = t1;
			}
			if (t2 < tmax) {
				tmax = t2;
			}
		} else if (fy < minY || fy > maxY) {
			return -1.0;
		}

		if (dz > DIR_EPS || dz < -DIR_EPS) {
			double t1 = (minZ - fz) / dz, t2 = (maxZ - fz) / dz;
			if (t1 > t2) {
				double tmp = t1;
				t1 = t2;
				t2 = tmp;
			}
			if (t1 > tmin) {
				tmin = t1;
			}
			if (t2 < tmax) {
				tmax = t2;
			}
		} else if (fz < minZ || fz > maxZ) {
			return -1.0;
		}

		if (tmin > tmax || tmin <= 0.0) {
			return -1.0;
		}
		return tmin;
	}

	public static void blockBox(BlockPos pos, int outlineArgb, float lineWidth, int fillArgb, boolean throughWalls) {
		box(new AABB(pos).deflate(0.02), outlineArgb, lineWidth, fillArgb, throughWalls);
	}

	/**
	 * True when the target box is fully hidden behind other ESP boxes
	 * (inter-ESP culling — terrain never blocks). Samples the center and all
	 * eight corners; the box is culled only when every sightline is blocked,
	 * so partially visible boxes stay on screen.
	 */
	public static boolean occluded(AABB target, Vec3 eye, java.util.List<AABB> occluders) {
		// the corners of target.deflate(inset), without building the box: shrinking past
		// the middle flips an axis, and AABB's constructor sorts it back — so do the same
		double grow = -Math.min(0.12, target.getXsize() * 0.25);
		double x0 = target.minX - grow, x1 = target.maxX + grow;
		double y0 = target.minY - grow, y1 = target.maxY + grow;
		double z0 = target.minZ - grow, z1 = target.maxZ + grow;
		double loX = Math.min(x0, x1), hiX = Math.max(x0, x1);
		double loY = Math.min(y0, y1), hiY = Math.max(y0, y1);
		double loZ = Math.min(z0, z1), hiZ = Math.max(z0, z1);
		int count = occluders.size();
		outer:
		for (int s = 0; s < 9; s++) {
			double sx, sy, sz;
			if (s == 0) {
				sx = Mth.lerp(0.5, target.minX, target.maxX);
				sy = Mth.lerp(0.5, target.minY, target.maxY);
				sz = Mth.lerp(0.5, target.minZ, target.maxZ);
			} else {
				int corner = s - 1;
				sx = (corner & 1) != 0 ? hiX : loX;
				sy = (corner & 2) != 0 ? hiY : loY;
				sz = (corner & 4) != 0 ? hiZ : loZ;
			}
			for (int i = 0; i < count; i++) {
				AABB box = occluders.get(i);
				if (box != target && entersDeflated(box, 0.05, eye, sx, sy, sz)) {
					continue outer; // this sightline is blocked, try the next
				}
			}
			return false; // at least one sightline is clear — visible
		}
		return true; // every sightline blocked
	}

	public static void line(Vec3 start, Vec3 end, int argb, float width, boolean throughWalls) {
		if (canvas != null) {
			canvas.line(start, end, argb, width, throughWalls);
			return;
		}
		if (batching) {
			batch(throughWalls).line(start, end, argb, width);
			return;
		}
		GizmoProperties properties = Gizmos.line(start, end, argb, width);
		if (throughWalls) {
			properties.setAlwaysOnTop();
		}
	}

	/** Floating billboard label over a block, always on top. */
	public static void blockLabel(String text, BlockPos pos, int argb, float scale) {
		if (canvas != null) {
			canvas.label(text, Vec3.atCenterOf(pos).add(0, 0.75, 0), argb, scale);
			return;
		}
		Gizmos.billboardTextOverBlock(text, pos, 0, argb, scale);
	}

	// Per-frame projection cache: rebuilding the view-projection matrix per call was
	// the dominant cost of worldToScreen (PlayerESP alone projects 8 box corners plus
	// 16 skeleton points per player per frame). Main thread only, like all of Render3D.
	private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
	private static final Vector4f PROJECT_SCRATCH = new Vector4f();
	private static final double[] VEC_SCRATCH = new double[3];
	private static boolean viewProjectionValid;

	/** Invalidates the cached view-projection matrix; called once per frame from renderHud. */
	public static void beginFrame() {
		viewProjectionValid = false;
	}

	/**
	 * Projects a world position to GUI-scaled screen coordinates.
	 * Returns null when the point is behind the camera.
	 * The returned z component is the view-space depth.
	 */
	public static Vec3 worldToScreen(Vec3 world, int guiWidth, int guiHeight) {
		return worldToScreen(world.x, world.y, world.z, guiWidth, guiHeight, VEC_SCRATCH)
				? new Vec3(VEC_SCRATCH[0], VEC_SCRATCH[1], VEC_SCRATCH[2])
				: null;
	}

	/**
	 * Allocation-free projection: writes {screenX, screenY, depth} into {@code out}
	 * and returns true, or returns false when the point is behind the camera.
	 */
	public static boolean worldToScreen(double x, double y, double z, int guiWidth, int guiHeight, double[] out) {
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		if (!viewProjectionValid) {
			camera.getViewRotationProjectionMatrix(VIEW_PROJECTION);
			viewProjectionValid = true;
		}
		Vec3 position = camera.position();
		PROJECT_SCRATCH.set((float) (x - position.x), (float) (y - position.y), (float) (z - position.z), 1.0f);
		VIEW_PROJECTION.transform(PROJECT_SCRATCH);
		float w = PROJECT_SCRATCH.w();
		if (w < 0.05f) {
			return false;
		}
		out[0] = (PROJECT_SCRATCH.x() / w + 1.0) / 2.0 * guiWidth;
		out[1] = (1.0 - PROJECT_SCRATCH.y() / w) / 2.0 * guiHeight;
		out[2] = w;
		return true;
	}
}
