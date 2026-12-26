package unlucky.utility.client.module.modules.render;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.Render3D;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.Waypoint;
import unlucky.utility.client.util.waypoints.WaypointManager;

/**
 * Saved places, drawn as a beacon beam with a floating label — and a death
 * marker dropped automatically wherever you die.
 *
 * <p>Waypoints in the <i>other</i> half of an overworld/nether pair are projected
 * through the 8:1 ratio (see {@link WaypointManager#displayPos}) and marked with a
 * {@code ~}, so a nether-side waypoint tells you where to walk in the overworld.
 *
 * <p>Beam and label are projected onto the HUD every frame, so they keep a readable
 * size at any distance and are not cut off by the far plane or the render distance.
 * The tracked {@link NavigationPin} is drawn the same way, even with the module off.
 */
public class Waypoints extends Module {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	public final BooleanSetting beam = add(new BooleanSetting("Beam", "Beacon beam at the waypoint", true));
	public final NumberSetting beamHeight = add(new NumberSetting("Beam height", "How tall the beam is", 64, 8, 320, 8));
	public final NumberSetting beamWidth = add(new NumberSetting("Beam width", "Beam thickness", 0.3, 0.1, 1.0, 0.1));
	public final BooleanSetting label = add(new BooleanSetting("Label", "Name + distance above the waypoint", true));
	public final NumberSetting labelDistance = add(new NumberSetting("Label distance", "Hide names farther away than this, 0 always shows them", 150, 0, 2000, 10));
	public final NumberSetting labelScale = add(new NumberSetting("Label scale", "Label size on screen", 1.0, 0.5, 3.0, 0.1));
	public final NumberSetting fade = add(new NumberSetting("Fade distance", "Fade the beam out within this range", 12, 0, 64, 2));
	public final BooleanSetting deaths = add(new BooleanSetting("Death points", "Drop a marker where you die", true));
	public final NumberSetting maxDeaths = add(new NumberSetting("Max deaths", "Keep only the newest N death points", 3, 1, 20, 1));
	public final ColorSetting deathColor = add(new ColorSetting("Death color", "Color of death markers", 0xFFFF5555));
	public final ColorSetting color = add(new ColorSetting("Color", "Color of new waypoints", 0xFF4A9BFF));

	/** Latched so one death drops exactly one marker, not one per tick while dead. */
	private boolean deathRecorded;

	public Waypoints() {
		super("Waypoints", "Beacon beams for saved places, and a marker where you died", Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	/** Adds a waypoint made in a menu. Not seeing it afterwards is never what was meant. */
	public void addShown(Waypoint waypoint) {
		WaypointManager.add(waypoint);
		if (!isEnabled()) {
			setEnabled(true);
		}
	}

	/** Adds a waypoint at your feet — used by the console command and the GUI. */
	public Waypoint addHere(String name) {
		String dimension = WaypointManager.currentDimension();
		if (mc().player == null || dimension == null) {
			return null;
		}
		Waypoint waypoint = new Waypoint(name, mc().player.blockPosition(), dimension, color.get());
		WaypointManager.add(waypoint);
		return waypoint;
	}

	@Override
	public void onTick() {
		if (mc().player == null || mc().level == null) {
			return;
		}
		trackDeath();
		WaypointManager.settle();
		if (!isEnabled()) {
			return;
		}

		// You are standing on a fresh death marker until you respawn.
		if (mc().player.isDeadOrDying()) {
			return;
		}
		String dimension = WaypointManager.currentDimension();
		Vec3 eye = mc().player.getEyePosition();
		for (Waypoint waypoint : List.copyOf(WaypointManager.all())) {
			if (!waypoint.visible || waypoint.nearAction != Waypoint.NearAction.DELETE) {
				continue;
			}
			BlockPos pos = WaypointManager.displayPos(waypoint, dimension);
			if (pos != null && eye.distanceTo(Vec3.atCenterOf(pos)) <= waypoint.nearDistance) {
				WaypointManager.remove(waypoint);
			}
		}
	}

	/** One thing to draw this frame. */
	private record Target(String text, Vec3 pos, int color, double distance) {
	}

	private final double[] from = new double[3];
	private final double[] to = new double[3];

	public void renderOverlay(GuiGraphicsExtractor g) {
		if (mc().player == null || mc().gui.hud.isHidden()) {
			return;
		}
		String dimension = WaypointManager.currentDimension();
		Vec3 eye = mc().gameRenderer.mainCamera().position();
		Waypoint pin = NavigationPin.current();
		List<Target> targets = new ArrayList<>();
		if (isEnabled()) {
			for (Waypoint waypoint : WaypointManager.all()) {
				BlockPos pos = waypoint.visible ? WaypointManager.displayPos(waypoint, dimension) : null;
				if (pos == null) {
					continue; // hidden, or in a dimension that doesn't map onto this one
				}
				double distance = eye.distanceTo(Vec3.atCenterOf(pos));
				if (waypoint.maxVisible > 0 && distance > waypoint.maxVisible
						|| waypoint.nearAction == Waypoint.NearAction.HIDE && distance <= waypoint.nearDistance) {
					continue;
				}
				targets.add(target(waypoint, pos, dimension, distance));
				if (pin != null && NavigationPin.tracks(waypoint)) {
					pin = null; // tracking a saved place: one marker is enough
				}
			}
		}
		if (pin != null) {
			BlockPos pos = NavigationPin.displayPos(dimension);
			if (pos != null) {
				targets.add(target(pin, pos, dimension, eye.distanceTo(Vec3.atCenterOf(pos))));
			}
		}
		// nearest last, so its beam is the one on top
		targets.sort((a, b) -> Double.compare(b.distance, a.distance));
		for (Target target : targets) {
			if (beam.get()) {
				drawBeam(g, target);
			}
		}
		// nearest first here: it keeps its spot and the ones behind it move up
		List<float[]> placed = new ArrayList<>();
		for (int i = targets.size() - 1; i >= 0; i--) {
			drawLabel(g, targets.get(i), placed);
		}
	}

	private static Target target(Waypoint waypoint, BlockPos pos, String dimension, double distance) {
		String text = waypoint.name + (WaypointManager.isProjected(waypoint, dimension) ? " ~" : "")
				+ "  " + Math.round(distance) + "m";
		return new Target(text, Vec3.atBottomCenterOf(pos), waypoint.color | 0xFF000000, distance);
	}

	/** Drawn in short pieces so that one end being behind the camera only drops that piece. */
	private void drawBeam(GuiGraphicsExtractor g, Target target) {
		// close up, the beam is more in the way than useful — fade it out
		float alpha = fade.get() <= 0 ? 1.0f : (float) Math.clamp(target.distance / fade.get(), 0.0, 1.0);
		if (alpha <= 0.02f) {
			return;
		}
		int width = g.guiWidth(), height = g.guiHeight();
		int pieces = 16;
		double step = beamHeight.get() / pieces;
		for (int i = 0; i < pieces; i++) {
			double y = target.pos.y + i * step;
			if (!Render3D.worldToScreen(target.pos.x, y, target.pos.z, width, height, from)
					|| !Render3D.worldToScreen(target.pos.x, y + step, target.pos.z, width, height, to)
					|| from[2] < 0.5 || to[2] < 0.5
					|| Math.max(from[0], to[0]) < -20 || Math.min(from[0], to[0]) > width + 20
					|| Math.max(from[1], to[1]) < 0 || Math.min(from[1], to[1]) > height) {
				continue;
			}
			// pixels per block from this piece's own length, never thinner than is visible
			double length = Math.hypot(to[0] - from[0], to[1] - from[1]);
			float thick = (float) Math.clamp(length / step * beamWidth.get(), 1.5, 12.0);
			float piece = alpha * (1.0f - 0.6f * i / pieces); // thins out towards the sky
			line(g, thick + 1.5f, ColorUtil.withAlpha(target.color, (int) (80 * piece)));
			line(g, thick, ColorUtil.withAlpha(target.color, (int) (190 * piece)));
		}
	}

	private void line(GuiGraphicsExtractor g, float thickness, int argb) {
		Render2D.line(g, (float) from[0], (float) from[1], (float) to[0], (float) to[1], thickness, argb);
	}

	private void drawLabel(GuiGraphicsExtractor g, Target target, List<float[]> placed) {
		if (!Render3D.worldToScreen(target.pos.x, target.pos.y + 1.5, target.pos.z, g.guiWidth(), g.guiHeight(), from)) {
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate((float) from[0], (float) from[1]);
		g.pose().scale(labelScale.getFloat(), labelScale.getFloat());
		// a diamond on the spot itself, the label above it
		for (int i = -4; i <= 4; i++) {
			int w = 4 - Math.abs(i);
			g.fill(-w, i, w + 1, i + 1, 0xFF100F16);
			if (w > 0) {
				g.fill(1 - w, i, w, i + 1, target.color);
			}
		}
		if (label.get() && (labelDistance.get() <= 0 || target.distance <= labelDistance.get())) {
			int w = Render2D.width(target.text);
			int top = labelTop(placed, (float) from[0], (float) from[1], w + 8, labelScale.getFloat());
			Render2D.rect(g, -w / 2 - 4, top, w + 8, 13, 0xB0101010);
			Render2D.rect(g, -w / 2 - 4, top, 1, 13, target.color);
			Render2D.text(g, target.text, -w / 2, top + 3, 0xFFFFFFFF);
		}
		g.pose().popMatrix();
	}

	/** Label top relative to its marker, moved up a row at a time until it covers no placed label. */
	private static int labelTop(List<float[]> placed, float x, float y, int width, float scale) {
		int top = -19;
		float left = x - width / 2.0f * scale, right = x + width / 2.0f * scale;
		for (int row = 0; row < 8; row++, top -= 14) {
			float upper = y + top * scale, lower = upper + 13 * scale;
			if (placed.stream().noneMatch(b -> left < b[2] && right > b[0] && upper < b[3] && lower > b[1])) {
				placed.add(new float[] {left, upper, right, lower});
				break;
			}
		}
		return top;
	}

	/**
	 * Death markers. The client knows you died the moment your health hits zero, so
	 * latch on that edge and clear the latch once you're alive again — waiting for
	 * the death screen would miss the position after a respawn packet moves you.
	 */
	private void trackDeath() {
		boolean dead = mc().player.isDeadOrDying();
		if (!dead) {
			deathRecorded = false;
			return;
		}
		if (deathRecorded || !deaths.get()) {
			return;
		}
		deathRecorded = true;
		String dimension = WaypointManager.currentDimension();
		if (dimension == null) {
			return;
		}
		String name = "Death " + LocalTime.now().format(TIME);
		WaypointManager.addDeath(mc().player.blockPosition(), dimension,
				deathColor.get(), maxDeaths.getInt(), name);
	}

	/** Waypoints to mark on the compass bar: the ones visible in this dimension. */
	public List<Marker> markers() {
		List<Marker> markers = new ArrayList<>();
		if (!isEnabled() || mc().player == null) {
			return markers;
		}
		String dimension = WaypointManager.currentDimension();
		for (Iterator<Waypoint> it = WaypointManager.all().iterator(); it.hasNext();) {
			Waypoint waypoint = it.next();
			if (!waypoint.visible) {
				continue;
			}
			BlockPos pos = WaypointManager.displayPos(waypoint, dimension);
			if (pos != null) {
				markers.add(new Marker(waypoint.name, Vec3.atCenterOf(pos), waypoint.color, waypoint.death));
			}
		}
		return markers;
	}

	/** One compass-bar tick: where it is, what color, and whether it's a death point. */
	public record Marker(String name, Vec3 pos, int color, boolean death) {
	}
}
