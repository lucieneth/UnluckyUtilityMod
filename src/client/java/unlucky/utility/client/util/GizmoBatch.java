package unlucky.utility.client.util;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmo;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Many filled quads and lines handed to the game as a single gizmo.
 *
 * <p>The game asks every gizmo for its primitives again on every frame and
 * then turns each primitive into vertices, whether or not it can be seen. With
 * thousands of boxes that is most of a frame. This gizmo answers with exactly
 * the primitives the separate rect / line gizmos would have given, in the same
 * order and with the same colours — minus the groups that lie wholly outside
 * the view, which could not have put a pixel on screen anyway.
 *
 * <p>"Outside the view" is tested against a cone around the look direction
 * that is wider than the screen's corners by {@link #SLACK_DEGREES}. A cone
 * does not care about roll, and the slack covers view bobbing and the hurt
 * tilt, so nothing pops at the screen edge.
 */
final class GizmoBatch implements Gizmo {
	private static final double SLACK_DEGREES = 12.0;
	/** Added to every group's radius: covers the bobbing offset of the eye. */
	private static final double RADIUS_MARGIN = 0.75;

	private Vec3[] quadPoints;
	private int[] quadColors;
	private int quads;

	private Vec3[] linePoints;
	private int[] lineColors;
	private float[] lineWidths;
	private int lines;

	// per group: where its quads and lines end, and a sphere around all its points
	private int[] groupQuadEnd;
	private int[] groupLineEnd;
	private double[] groupSphere; // x, y, z, radius (infinite: always drawn)
	private int groups;

	private boolean open;
	private double minX, minY, minZ, maxX, maxY, maxZ;

	GizmoBatch(int quadHint, int lineHint, int groupHint) {
		quadPoints = new Vec3[Math.max(16, quadHint) * 4];
		quadColors = new int[Math.max(16, quadHint)];
		linePoints = new Vec3[Math.max(16, lineHint) * 2];
		lineColors = new int[Math.max(16, lineHint)];
		lineWidths = new float[Math.max(16, lineHint)];
		groupQuadEnd = new int[Math.max(16, groupHint)];
		groupLineEnd = new int[Math.max(16, groupHint)];
		groupSphere = new double[Math.max(16, groupHint) * 4];
	}

	boolean isEmpty() {
		return quads == 0 && lines == 0;
	}

	int quadCount() {
		return quads;
	}

	int lineCount() {
		return lines;
	}

	int groupCount() {
		return groups;
	}

	/** Starts a group: everything added until {@link #closeGroup} is kept or dropped together. */
	void openGroup() {
		open = true;
		minX = minY = minZ = Double.POSITIVE_INFINITY;
		maxX = maxY = maxZ = Double.NEGATIVE_INFINITY;
	}

	void closeGroup() {
		open = false;
		int start = groups == 0 ? 0 : groupQuadEnd[groups - 1];
		int lineStart = groups == 0 ? 0 : groupLineEnd[groups - 1];
		if (quads == start && lines == lineStart) {
			return;
		}
		double cx = (minX + maxX) * 0.5, cy = (minY + maxY) * 0.5, cz = (minZ + maxZ) * 0.5;
		double dx = maxX - cx, dy = maxY - cy, dz = maxZ - cz;
		endGroup(cx, cy, cz, Math.sqrt(dx * dx + dy * dy + dz * dz) + RADIUS_MARGIN);
	}

	private void endGroup(double x, double y, double z, double radius) {
		if (groups == groupQuadEnd.length) {
			groupQuadEnd = java.util.Arrays.copyOf(groupQuadEnd, groups * 2);
			groupLineEnd = java.util.Arrays.copyOf(groupLineEnd, groups * 2);
			groupSphere = java.util.Arrays.copyOf(groupSphere, groups * 8);
		}
		groupQuadEnd[groups] = quads;
		groupLineEnd[groups] = lines;
		int o = groups * 4;
		groupSphere[o] = x;
		groupSphere[o + 1] = y;
		groupSphere[o + 2] = z;
		groupSphere[o + 3] = radius;
		groups++;
	}

	private void grow(Vec3 p) {
		minX = Math.min(minX, p.x);
		minY = Math.min(minY, p.y);
		minZ = Math.min(minZ, p.z);
		maxX = Math.max(maxX, p.x);
		maxY = Math.max(maxY, p.y);
		maxZ = Math.max(maxZ, p.z);
	}

	/** A filled quad; outside a group it is always drawn. */
	void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
		if (quads == quadColors.length) {
			quadColors = java.util.Arrays.copyOf(quadColors, quads * 2);
			quadPoints = java.util.Arrays.copyOf(quadPoints, quads * 8);
		}
		int o = quads * 4;
		quadPoints[o] = a;
		quadPoints[o + 1] = b;
		quadPoints[o + 2] = c;
		quadPoints[o + 3] = d;
		quadColors[quads++] = argb;
		if (open) {
			grow(a);
			grow(b);
			grow(c);
			grow(d);
		} else {
			endGroup(0, 0, 0, Double.POSITIVE_INFINITY);
		}
	}

	/** A line; outside a group it is always drawn. */
	void line(Vec3 start, Vec3 end, int argb, float width) {
		if (lines == lineColors.length) {
			lineColors = java.util.Arrays.copyOf(lineColors, lines * 2);
			lineWidths = java.util.Arrays.copyOf(lineWidths, lines * 2);
			linePoints = java.util.Arrays.copyOf(linePoints, lines * 4);
		}
		int o = lines * 2;
		linePoints[o] = start;
		linePoints[o + 1] = end;
		lineWidths[lines] = width;
		lineColors[lines++] = argb;
		if (open) {
			grow(start);
			grow(end);
		} else {
			endGroup(0, 0, 0, Double.POSITIVE_INFINITY);
		}
	}

	@Override
	public void emit(GizmoPrimitives primitives, float alphaMultiplier) {
		double camX = 0, camY = 0, camZ = 0, fx = 0, fy = 0, fz = 0, sin = 0, cos = 0;
		boolean cull = false;
		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		if (camera.isInitialized() && !camera.isPanoramicMode()) {
			int width = mc.getWindow().getWidth(), height = mc.getWindow().getHeight();
			// the widest the game itself assumes when it culls chunks and entities
			double fov = Math.max(camera.getFov(), mc.options.fov().get().intValue());
			if (width > 0 && height > 0 && fov > 0.0 && fov < 170.0) {
				double tanY = Math.tan(Math.toRadians(fov) * 0.5);
				double tanX = tanY * width / height;
				double angle = Math.atan(Math.sqrt(tanX * tanX + tanY * tanY)) + Math.toRadians(SLACK_DEGREES);
				Vec3 position = camera.position();
				Vector3fc forward = camera.forwardVector();
				camX = position.x;
				camY = position.y;
				camZ = position.z;
				fx = forward.x();
				fy = forward.y();
				fz = forward.z();
				double length = Math.sqrt(fx * fx + fy * fy + fz * fz);
				sin = Math.sin(angle);
				cos = Math.cos(angle);
				cull = angle < Math.toRadians(89.0) && Math.abs(length - 1.0) < 1.0e-3
						&& Double.isFinite(camX + camY + camZ);
			}
		}
		int quad = 0, line = 0;
		for (int g = 0; g < groups; g++) {
			int quadEnd = groupQuadEnd[g], lineEnd = groupLineEnd[g];
			if (cull) {
				int o = g * 4;
				double radius = groupSphere[o + 3];
				if (radius != Double.POSITIVE_INFINITY) {
					double vx = groupSphere[o] - camX, vy = groupSphere[o + 1] - camY, vz = groupSphere[o + 2] - camZ;
					double along = vx * fx + vy * fy + vz * fz;
					double across = Math.sqrt(Math.max(0.0, vx * vx + vy * vy + vz * vz - along * along));
					// distance from the sphere's centre to the cone (never more than the true one)
					if (across * cos - along * sin > radius) {
						quad = quadEnd;
						line = lineEnd;
						continue;
					}
				}
			}
			for (; quad < quadEnd; quad++) {
				int o = quad * 4;
				primitives.addQuad(quadPoints[o], quadPoints[o + 1], quadPoints[o + 2], quadPoints[o + 3],
						ARGB.multiplyAlpha(quadColors[quad], alphaMultiplier));
			}
			for (; line < lineEnd; line++) {
				int o = line * 2;
				primitives.addLine(linePoints[o], linePoints[o + 1],
						ARGB.multiplyAlpha(lineColors[line], alphaMultiplier), lineWidths[line]);
			}
		}
	}
}
