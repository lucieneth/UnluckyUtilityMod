package unlucky.utility.client.util;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Picks, out of a set of ESP boxes, the ones that can matter when one of them
 * is clipped against the others ({@link Render3D#occluded},
 * {@link Render3D#computeGeometry}).
 *
 * <p>Every sightline those methods test runs from the eye to a point on (or a
 * hair off) the target box, so it stays inside the solid spanned by the eye
 * and the target: a thin wedge. A box can only block a sightline, or press
 * against a face of the target, if it reaches into that wedge. Everything else
 * is dropped here, which is what keeps clipping thousands of boxes affordable
 * — a far target would otherwise be tested against every box in the whole
 * cuboid between it and the eye.
 *
 * <p>The test is conservative: a box is dropped only when a plane separates it
 * from the wedge by more than {@link #MARGIN}, far more than any probe offset
 * the clipping uses. Dropped boxes could not have changed any result, so the
 * clipped shapes are the same ones the full list would give. The boxes are
 * kept in a bounding-volume tree, so one lookup touches the few branches the
 * wedge passes through instead of every box; a branch is skipped by the very
 * test its boxes would each have failed, so the tree changes nothing either.
 */
public final class SightFilter {
	/** How far outside the eye→target wedge a box must be to be provably irrelevant. */
	public static final double MARGIN = 0.25;

	private static final int LEAF_SIZE = 8;

	// the boxes in tree order (each leaf is a run), and their six bounds each
	private AABB[] sorted = new AABB[0];
	private double[] bounds = new double[0];
	private int count;

	// tree nodes in depth-first order: the left child of a branch is the next node
	private double[] nodeBounds = new double[0];
	private int[] nodeFirst = new int[0]; // leaf: first box; branch: right child
	private int[] nodeSize = new int[0];  // leaf: number of boxes; branch: 0
	private int nodes;
	private final int[] stack = new int[96];

	// build scratch
	private int[] order = new int[0];
	private double[] centers = new double[0];

	private final List<AABB> relevant = new ArrayList<>();

	// planes the wedge lies behind: unit normal, measured from the eye
	private static final int MAX_PLANES = 12;
	private final double[] normalX = new double[MAX_PLANES];
	private final double[] normalY = new double[MAX_PLANES];
	private final double[] normalZ = new double[MAX_PLANES];
	private int planes;

	/** Sets the boxes to pick from. The very same box objects are handed back by {@link #relevant}. */
	public void setBoxes(List<AABB> source) {
		int n = source.size();
		if (order.length < n) {
			order = new int[n];
			centers = new double[n * 3];
			sorted = new AABB[n];
			bounds = new double[n * 6];
			nodeBounds = new double[n * 2 * 6];
			nodeFirst = new int[n * 2];
			nodeSize = new int[n * 2];
		}
		java.util.Arrays.fill(sorted, 0, Math.max(count, n), null);
		count = n;
		nodes = 0;
		for (int i = 0; i < n; i++) {
			AABB box = source.get(i);
			order[i] = i;
			centers[i * 3] = (box.minX + box.maxX) * 0.5;
			centers[i * 3 + 1] = (box.minY + box.maxY) * 0.5;
			centers[i * 3 + 2] = (box.minZ + box.maxZ) * 0.5;
		}
		if (n > 0) {
			build(source, 0, n);
		}
		for (int i = 0; i < n; i++) {
			AABB box = source.get(order[i]);
			sorted[i] = box;
			int o = i * 6;
			bounds[o] = box.minX;
			bounds[o + 1] = box.minY;
			bounds[o + 2] = box.minZ;
			bounds[o + 3] = box.maxX;
			bounds[o + 4] = box.maxY;
			bounds[o + 5] = box.maxZ;
		}
	}

	/** Builds the node over {@code order[from, to)}, splitting at the median along its longest side. */
	private void build(List<AABB> source, int from, int to) {
		int node = nodes++;
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		double lowX = Double.POSITIVE_INFINITY, lowY = Double.POSITIVE_INFINITY, lowZ = Double.POSITIVE_INFINITY;
		double highX = Double.NEGATIVE_INFINITY, highY = Double.NEGATIVE_INFINITY, highZ = Double.NEGATIVE_INFINITY;
		for (int i = from; i < to; i++) {
			int index = order[i];
			AABB box = source.get(index);
			minX = Math.min(minX, box.minX);
			minY = Math.min(minY, box.minY);
			minZ = Math.min(minZ, box.minZ);
			maxX = Math.max(maxX, box.maxX);
			maxY = Math.max(maxY, box.maxY);
			maxZ = Math.max(maxZ, box.maxZ);
			double cx = centers[index * 3], cy = centers[index * 3 + 1], cz = centers[index * 3 + 2];
			lowX = Math.min(lowX, cx);
			lowY = Math.min(lowY, cy);
			lowZ = Math.min(lowZ, cz);
			highX = Math.max(highX, cx);
			highY = Math.max(highY, cy);
			highZ = Math.max(highZ, cz);
		}
		int o = node * 6;
		nodeBounds[o] = minX;
		nodeBounds[o + 1] = minY;
		nodeBounds[o + 2] = minZ;
		nodeBounds[o + 3] = maxX;
		nodeBounds[o + 4] = maxY;
		nodeBounds[o + 5] = maxZ;
		if (to - from <= LEAF_SIZE) {
			nodeFirst[node] = from;
			nodeSize[node] = to - from;
			return;
		}
		double spanX = highX - lowX, spanY = highY - lowY, spanZ = highZ - lowZ;
		int axis = spanX >= spanY && spanX >= spanZ ? 0 : spanY >= spanZ ? 1 : 2;
		int middle = (from + to) >>> 1;
		select(axis, from, to - 1, middle);
		nodeSize[node] = 0;
		build(source, from, middle);
		nodeFirst[node] = nodes;
		build(source, middle, to);
	}

	/** Reorders {@code order[low..high]} so position {@code k} holds the box that sorting by center would put there. */
	private void select(int axis, int low, int high, int k) {
		while (low < high) {
			double pivot = centers[order[k] * 3 + axis];
			int i = low, j = high;
			do {
				while (centers[order[i] * 3 + axis] < pivot) {
					i++;
				}
				while (pivot < centers[order[j] * 3 + axis]) {
					j--;
				}
				if (i <= j) {
					int swap = order[i];
					order[i] = order[j];
					order[j] = swap;
					i++;
					j--;
				}
			} while (i <= j);
			if (j < k) {
				low = i;
			}
			if (k < i) {
				high = j;
			}
		}
	}

	/**
	 * The boxes that could sit on a sightline from {@code eye} to {@code target}
	 * or touch the target, the target itself included, in no particular order.
	 * The list is reused by the next call.
	 */
	public List<AABB> relevant(AABB target, Vec3 eye) {
		double ex = eye.x, ey = eye.y, ez = eye.z;
		double minX = Math.min(ex, target.minX) - MARGIN, maxX = Math.max(ex, target.maxX) + MARGIN;
		double minY = Math.min(ey, target.minY) - MARGIN, maxY = Math.max(ey, target.maxY) + MARGIN;
		double minZ = Math.min(ez, target.minZ) - MARGIN, maxZ = Math.max(ez, target.maxZ) + MARGIN;
		planes = 0;
		tangents(2, ex, ey, target.minX, target.minY, target.maxX, target.maxY);
		tangents(1, ex, ez, target.minX, target.minZ, target.maxX, target.maxZ);
		tangents(0, ey, ez, target.minY, target.minZ, target.maxY, target.maxZ);
		relevant.clear();
		if (nodes == 0) {
			return relevant;
		}
		int depth = 0;
		stack[depth++] = 0;
		while (depth > 0) {
			int node = stack[--depth];
			if (outside(nodeBounds, node * 6, minX, minY, minZ, maxX, maxY, maxZ, ex, ey, ez)) {
				continue;
			}
			int size = nodeSize[node];
			if (size == 0) {
				stack[depth++] = nodeFirst[node];
				stack[depth++] = node + 1;
				continue;
			}
			for (int i = nodeFirst[node], end = i + size; i < end; i++) {
				if (!outside(bounds, i * 6, minX, minY, minZ, maxX, maxY, maxZ, ex, ey, ez)) {
					relevant.add(sorted[i]);
				}
			}
		}
		return relevant;
	}

	/**
	 * True when the box stored at {@code o} misses the eye→target span, or some
	 * plane has it more than {@link #MARGIN} on its far side. A box inside a box
	 * that is outside is outside too — that is what lets a whole branch go at once.
	 */
	private boolean outside(double[] b, int o, double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ, double ex, double ey, double ez) {
		if (b[o + 3] < minX || b[o] > maxX || b[o + 4] < minY || b[o + 1] > maxY
				|| b[o + 5] < minZ || b[o + 2] > maxZ) {
			return true;
		}
		for (int i = 0; i < planes; i++) {
			double nx = normalX[i], ny = normalY[i], nz = normalZ[i];
			// the corner of the box nearest to the wedge's side of the plane
			double nearest = nx * ((nx > 0.0 ? b[o] : b[o + 3]) - ex)
					+ ny * ((ny > 0.0 ? b[o + 1] : b[o + 4]) - ey)
					+ nz * ((nz > 0.0 ? b[o + 2] : b[o + 5]) - ez);
			if (nearest > MARGIN) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Looking straight down one axis, the wedge is the eye plus a rectangle: it
	 * lies between the two lines from the eye that graze the rectangle. Each of
	 * those lines is a plane (parallel to the dropped axis) with the wedge
	 * entirely behind it.
	 *
	 * @param dropped the axis looked along (0 x, 1 y, 2 z); (u, v) are the other
	 *                two in x, y, z order
	 */
	private void tangents(int dropped, double eu, double ev, double u0, double v0, double u1, double v1) {
		if (eu >= u0 && eu <= u1 && ev >= v0 && ev <= v1) {
			return; // the eye is over the rectangle: nothing grazes it
		}
		for (int k = 0; k < 4; k++) {
			double du = ((k & 1) != 0 ? u1 : u0) - eu;
			double dv = ((k & 2) != 0 ? v1 : v0) - ev;
			double length = Math.sqrt(du * du + dv * dv);
			if (length < 1.0e-9) {
				continue;
			}
			double pu = -dv / length, pv = du / length;
			// a grazing line has the other three corners all on one side
			boolean behind = true, ahead = true;
			for (int j = 0; j < 4; j++) {
				if (j == k) {
					continue;
				}
				double side = pu * (((j & 1) != 0 ? u1 : u0) - eu) + pv * (((j & 2) != 0 ? v1 : v0) - ev);
				if (side > 0.0) {
					behind = false;
				}
				if (side < 0.0) {
					ahead = false;
				}
			}
			if (behind == ahead) {
				continue; // cuts through the rectangle, or the rectangle is a single point
			}
			if (ahead) {
				pu = -pu;
				pv = -pv;
			}
			int i = planes++;
			normalX[i] = dropped == 0 ? 0.0 : pu;
			normalY[i] = dropped == 0 ? pu : dropped == 1 ? 0.0 : pv;
			normalZ[i] = dropped == 2 ? 0.0 : pv;
		}
	}
}
