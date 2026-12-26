package unlucky.utility.client.util.waypoints;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** One transient destination per connection. Never edits the saved waypoint list. */
public final class NavigationPin {
	private static Waypoint pin;
	private static Object connection;
	private static boolean exactHeight;

	private NavigationPin() {}

	public static Waypoint current() {
		if (pin != null && Minecraft.getInstance().getConnection() != connection) clear();
		return pin;
	}

	public static void clear() {
		pin = null;
		connection = null;
	}

	public static void set(String name, String dimension, int x, Integer y, int z) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || dimension == null || Math.abs((long)x) > 29999984 || Math.abs((long)z) > 29999984) return;
		connection = mc.getConnection();
		exactHeight = y != null;
		pin = new Waypoint(name, new BlockPos(x, y == null ? mc.player.getBlockY() : y, z), dimension, Theme.accent1);
	}

	/** Heads for a saved waypoint. */
	public static void track(Waypoint point) {
		set(point.name, point.dimension, point.pos.getX(), point.ground ? null : point.pos.getY(), point.pos.getZ());
	}

	public static boolean tracks(Waypoint point) {
		return current() != null && pin.dimension.equals(point.dimension)
				&& pin.pos.getX() == point.pos.getX() && pin.pos.getZ() == point.pos.getZ()
				&& (!exactHeight || pin.pos.getY() == point.pos.getY());
	}

	/** The destination when it is only temporary, not one of the saved waypoints. */
	public static Waypoint temporary() {
		return current() == null || WaypointManager.all().stream().anyMatch(NavigationPin::tracks) ? null : pin;
	}

	public static void tick() {
		var mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			clear();
			return;
		}
		if (current() == null || !pin.dimension.equals(WaypointManager.currentDimension())) return;
		double distance = Math.hypot(pin.pos.getX() + .5 - mc.player.getX(), pin.pos.getZ() + .5 - mc.player.getZ());
		if (distance < 4 && (!exactHeight || Math.abs(pin.pos.getY() - mc.player.getY()) < 5)) {
			clear();
		}
	}

	/** Where to draw the pin here, on the ground when only x and z were given. Null in other dimensions. */
	public static BlockPos displayPos(String dimension) {
		if (current() == null) return null;
		var level = Minecraft.getInstance().level;
		BlockPos pos = WaypointManager.displayPos(pin, dimension);
		if (pos != null && !exactHeight && level != null && level.isLoaded(pos) && !level.dimensionType().hasCeiling()) {
			return level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos);
		}
		return pos;
	}

	public static void render(GuiGraphicsExtractor g) {
		var mc = Minecraft.getInstance();
		if (current() == null || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
		String dim = WaypointManager.currentDimension();
		BlockPos dest = WaypointManager.displayPos(pin, dim);
		String text = pin.name + "  " + pin.dimension;
		if (dest != null) {
			double dx = dest.getX() + .5 - mc.player.getX(), dz = dest.getZ() + .5 - mc.player.getZ();
			double turn = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot());
			text = (turn < -6 ? "<  " : "") + pin.name + "  "
					+ (WaypointManager.isProjected(pin, dim) ? "~" : "") + Math.round(Math.hypot(dx, dz)) + "m"
					+ (exactHeight && pin.dimension.equals(dim) ? "  Y " + dest.getY() : "")
					+ (turn > 6 ? "  >" : "");
		}
		int w = Render2D.width(text), x = (g.guiWidth() - w) / 2, y = g.guiHeight() - 69;
		Render2D.rect(g, x - 5, y - 3, w + 10, 14, 0xA0101010);
		Render2D.rect(g, x - 5, y - 3, 1, 14, pin.color);
		Render2D.text(g, text, x, y, 0xFFFFFFFF);
	}
}
