package unlucky.utility.client.gui.hud.widgets;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.render.Atlas;
import unlucky.utility.client.gui.hud.HudManager;
import unlucky.utility.client.gui.hud.HudWidget;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.HeadRenderer;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.WaypointManager;

/**
 * Top-down radar of nearby entities. Positions are the horizontal offset from
 * the player, scaled to the canvas and optionally rotated so the camera faces up.
 *
 * <p>Radar and Atlas use the same world-anchored tiles. Only the client tick samples
 * blocks. All widget copies share the same textures, including while the map is open.
 */
public class RadarWidget extends HudWidget {
	public final BooleanSetting enabled = add(new BooleanSetting("Radar", "Top-down radar of nearby entities", false));
	public final BooleanSetting bg = add(new BooleanSetting("Radar bg", "Backing behind the radar", true));
	public final NumberSetting reach = add(new NumberSetting("Radar range", "Blocks shown from center to edge", 48, 8, 128, 4));
	public final NumberSetting canvasSize = add(new NumberSetting("Radar size", "Canvas size in pixels", 90, 60, 160, 10));
	public final BooleanSetting rotateWithCamera = add(new BooleanSetting("Radar rotate", "Rotate with the camera (off = north up)", true));
	public final BooleanSetting terrain = add(new BooleanSetting("Radar terrain", "Draw the ground from above, like a map", true));
	public final NumberSetting terrainOpacity = add(new NumberSetting("Radar terrain opacity", "Opacity of the terrain map", 85, 10, 100, 5));
	public final BooleanSetting waypoints = add(new BooleanSetting("Radar waypoints", "Show saved waypoints and the tracked destination, with arrows beyond the map", true));
	public final BooleanSetting heads = add(new BooleanSetting("Radar heads", "Draw players as their heads instead of dots", true));
	public final NumberSetting headSize = add(new NumberSetting("Radar head size", "Size of player heads", 8, 4, 16, 1));
	public final BooleanSetting players = add(new BooleanSetting("Radar players", "Show players", true));
	public final BooleanSetting hostiles = add(new BooleanSetting("Radar hostiles", "Show hostile mobs", true));
	public final BooleanSetting passives = add(new BooleanSetting("Radar passives", "Show passive mobs", false));
	public final ColorSetting playerColor = add(new ColorSetting("Radar player color", "Color used for players", Theme.hudAccent1));
	public final ColorSetting hostileColor = add(new ColorSetting("Radar hostile color", "Color used for hostile mobs", 0xFFE04545));
	public final ColorSetting passiveColor = add(new ColorSetting("Radar passive color", "Color used for passive mobs", 0xFF3FD46A));
	public final NumberSetting dotSize = add(new NumberSetting("Radar dot size", "Size of entity markers", 3, 1, 6, 1));
	public final NumberSetting markerOpacity = add(new NumberSetting("Radar marker opacity", "Opacity of entity markers", 100, 10, 100, 5));
	public final BooleanSetting proximityFade = add(new BooleanSetting("Radar proximity fade", "Fade markers as they approach the edge", true));

	public RadarWidget() {
		super("Radar");
	}

	@Override
	public boolean isVisible() {
		return enabled.get();
	}

	@Override
	protected void applyDefaultPosition() {
		setFractions(1.0, 0.35);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, boolean editing) {
		int size = canvasSize.getInt();
		setSize(size, size);
		Render2D.hudPanel(g, getX(), getY(), size, size, bg.get());
		if (!Theme.hudPanelBorder && !hasExplicitPanelOverride()) {
			g.outline(getX(), getY(), size, size, ColorUtil.withAlpha(accentAt(1, 2), 120));
		}
		if (mc().player == null || mc().level == null) {
			return;
		}

		int cx = getX() + size / 2;
		int cy = getY() + size / 2;
		float range = reach.getFloat();
		float scale = (size / 2.0f - 2) / range;
		double px = mc().player.getX();
		double pz = mc().player.getZ();

		double angle = rotateWithCamera.get() ? Math.PI - Math.toRadians(mc().player.getYRot()) : 0;
		double cos = Math.cos(angle) * scale, sin = Math.sin(angle) * scale;

		g.enableScissor(getX() + 1, getY() + 1, getX() + size - 1, getY() + size - 1);
		if (terrain.get()) {
			int alpha = Math.round(255 * terrainOpacity.getFloat() / 100.0f);
			UnluckyClient.INSTANCE.modules.get(Atlas.class).terrain.drawRadar(g, cx, cy, size, scale,
					(float) angle, alpha);
		}

		boolean drewEntity = false;
		int head = headSize.getInt();
		for (Entity entity : mc().level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity) || entity == mc().player) {
				continue;
			}
			int color = colorFor(entity);
			if (color == 0) {
				continue;
			}
			double dx = entity.getX() - px;
			double dz = entity.getZ() - pz;
			if (Math.hypot(dx, dz) > range) {
				continue;
			}
			int dotX = cx + (int) Math.round(dx * cos - dz * sin);
			int dotY = cy + (int) Math.round(dx * sin + dz * cos);
			float distanceFade = proximityFade.get() ? 1.0f - 0.65f * (float) (Math.hypot(dx, dz) / range) : 1.0f;
			int alpha = Math.round(255 * markerOpacity.getFloat() / 100.0f * distanceFade);
			if (heads.get() && entity instanceof Player player) {
				drawHead(g, player, dotX - head / 2, dotY - head / 2, head, alpha, 0xFF000000);
			} else {
				int marker = dotSize.getInt();
				Render2D.rect(g, dotX - marker / 2, dotY - marker / 2, marker, marker,
						ColorUtil.withAlpha(color, alpha));
			}
			drewEntity = true;
		}
		if (editing && HudManager.isPreviewData() && !drewEntity) {
			previewMarker(g, cx + size / 5, cy - size / 6, playerColor.get());
			previewMarker(g, cx - size / 4, cy + size / 5, hostileColor.get());
			previewMarker(g, cx + size / 8, cy + size / 3, passiveColor.get());
		}
		var pin = waypoints.get() ? NavigationPin.current() : null;
		var target = pin == null ? null : WaypointManager.displayPos(pin, WaypointManager.currentDimension());
		if (waypoints.get() && UnluckyClient.INSTANCE.modules.get(Atlas.class).markers.get()) {
			String dim = WaypointManager.currentDimension();
			for (var point : WaypointManager.all()) {
				if (!point.visible || !point.dimension.equals(dim)) continue;
				if (target != null && target.getX() == point.pos.getX() && target.getZ() == point.pos.getZ()) continue;
				waypoint(g, cx, cy, size / 2, point.pos.getX() + .5 - px, point.pos.getZ() + .5 - pz,
						cos, sin, point.color, false);
			}
		}

		// player marker at center
		if (heads.get()) {
			drawHead(g, mc().player, cx - head / 2, cy - head / 2, head, 255, accentAt(1, 1));
		} else {
			Render2D.rect(g, cx - 1, cy - 1, 3, 3, accentAt(1, 1));
		}
		// At long ranges the last few blocks of a route can fall under the player's head.
		if (target != null) waypoint(g, cx, cy, size / 2, target.getX() + .5 - px, target.getZ() + .5 - pz,
				cos, sin, pin.color, true);
		g.disableScissor();
	}

	private static void waypoint(GuiGraphicsExtractor g, int cx, int cy, int radius, double dx, double dz,
			double cos, double sin, int color, boolean active) {
		double x = dx * cos - dz * sin, y = dx * sin + dz * cos;
		// Intersect the ray with the square viewport, including its visible corners.
		double edge = Math.max(Math.abs(x), Math.abs(y));
		boolean outside = edge > radius - 2;
		double factor = Math.min(1, (radius - (outside ? 10 : 6)) / Math.max(1, edge));
		int mx = cx + (int) Math.round(x * factor), my = cy + (int) Math.round(y * factor);
		int ink = 0xFF100F16;
		color |= 0xFF000000;
		if (outside) {
			g.pose().pushMatrix();
			g.pose().translate(mx, my);
			g.pose().rotate((float) Math.atan2(y, x));
			g.pose().scale(1.5f, 1.5f);
			// Chunky arrowhead with a dark keyline on snow and a bright center on caves.
			for (int i = 0; i <= 3; i++) g.fill(-3 + i * 2, i - 4, -1 + i * 2, 4 - i, ink);
			for (int i = 0; i <= 2; i++) g.fill(-2 + i * 2, i - 3, i * 2, 3 - i, color);
			if (active) g.fill(-2, -1, 0, 1, 0xFFFFFFFF);
			g.pose().popMatrix();
		} else {
			int r = active ? 3 : 2;
			for (int i = -r; i <= r; i++) {
				int w = r - Math.abs(i);
				g.fill(mx - w, my + i, mx + w + 1, my + i + 1, ink);
				if (w > 0) g.fill(mx - w + 1, my + i, mx + w, my + i + 1, color);
			}
			if (active) g.fill(mx, my, mx + 1, my + 1, 0xFFFFFFFF);
		}
	}

	private void drawHead(GuiGraphicsExtractor g, Player player, int x, int y, int size, int alpha, int frame) {
		Render2D.rect(g, x - 1, y - 1, size + 2, size + 2, ColorUtil.withAlpha(frame, alpha));
		HeadRenderer.draw(g, player.getUUID(), x, y, size, ColorUtil.withAlpha(0xFFFFFFFF, alpha));
	}

	private int colorFor(Entity entity) {
		if (entity instanceof Player) {
			return players.get() ? playerColor.get() : 0;
		}
		if (entity instanceof Enemy) {
			return hostiles.get() ? hostileColor.get() : 0;
		}
		return passives.get() ? passiveColor.get() : 0;
	}

	private void previewMarker(GuiGraphicsExtractor g, int x, int y, int color) {
		int marker = dotSize.getInt();
		Render2D.rect(g, x - marker / 2, y - marker / 2, marker, marker,
				ColorUtil.withAlpha(color, Math.round(255 * markerOpacity.getFloat() / 100.0f)));
	}
}
