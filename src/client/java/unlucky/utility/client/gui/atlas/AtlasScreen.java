package unlucky.utility.client.gui.atlas;

import unlucky.utility.client.util.ColorUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.clickgui.FuturePalette;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.UiSnow;
import unlucky.utility.client.module.modules.render.Atlas;
import unlucky.utility.client.module.modules.render.Waypoints;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.Waypoint;
import unlucky.utility.client.util.waypoints.WaypointManager;

public final class AtlasScreen extends Screen implements BlursBackground {
	private static final int SIZE = AtlasTerrain.SIZE;
	private static final int PAD = 6, HEADER = 26, FOOTER = 18;
	/** Room around the map. Future runs it to the frame, under a plain title bar. */
	private int pad, header, footer;
	private int left, top, right, bottom;

	private enum Control {
		CENTER("Center", 141, 44), OUT("-", 92, 17), IN("+", 39, 17), CLOSE("x", 17, 17);

		final String label;
		final int offset, width;

		Control(String label, int offset, int width) {
			this.label = label;
			this.offset = offset;
			this.width = width;
		}
	}
	private static final Control[] CONTROLS = Control.values();
	private static final Identifier PLAYER = Identifier.withDefaultNamespace("textures/map/decorations/player.png");
	private static final Identifier PIN = Identifier.withDefaultNamespace("textures/map/decorations/red_marker.png");
	private final Atlas atlas;
	private double centerX, centerZ, downX, downY;
	private int zoom = 1;
	private boolean dragging, moved, centered;
	private Waypoint hover;
	/** Where a new waypoint is being named, null when none is. */
	private BlockPos naming;
	private final TextBox name = new TextBox();
	private static final int NAME_W = 130;

	public AtlasScreen(Atlas atlas) {
		super(Component.literal("Atlas"));
		this.atlas = atlas;
	}

	@Override protected void init() {
		TextBox.acceptTyping(this);
		pad = MenuPanel.metric(1, PAD);
		header = MenuPanel.metric(MenuPanel.HEADER + 1, HEADER);
		footer = MenuPanel.metric(MenuPanel.ROW, FOOTER);
		int w = Math.min(width - 20, Math.max(328, Math.round(width * .63f)));
		int h = Math.min(height - 20, Math.max(180, Math.round(height * .69f)));
		left = (width - w) / 2 + pad;
		right = left + w - pad * 2;
		top = (height - h) / 2 + header;
		bottom = top + h - header - footer;
		if (!centered) center();
		atlas.terrain.prepare(minecraft);
	}

	private void center() {
		if (minecraft.player == null) return;
		centerX = minecraft.player.getX();
		centerZ = minecraft.player.getZ();
		centered = true;
	}

	private double scale() { return Math.max(Math.scalb(1.0, zoom), Math.max(right - left, bottom - top) / 1536.0); }
	private int px(double x) { return (int)Math.round((left + right) * .5 + (x - centerX) * scale()); }
	private int py(double z) { return (int)Math.round((top + bottom) * .5 + (z - centerZ) * scale()); }
	private double worldX(double x) { return centerX + (x - (left + right) * .5) / scale(); }
	private double worldZ(double y) { return centerZ + (y - (top + bottom) * .5) / scale(); }
	AtlasTerrain.View visibleChunks() {
		return new AtlasTerrain.View((int)Math.floor(worldX(left)) >> 4, (int)Math.floor(worldZ(top)) >> 4,
				(int)Math.floor(worldX(right)) >> 4, (int)Math.floor(worldZ(bottom)) >> 4);
	}
	private boolean inside(double x, double y) { return x >= left && x < right && y >= top && y < bottom; }

	@Override public boolean isPauseScreen() { return false; }
	@Override public void extractBackground(GuiGraphicsExtractor g) {
		MenuPanel.background(g, 80);
		if (UiSnow.active()) UiSnow.extract(g);
	}

	@Override public void extractRenderState(GuiGraphicsExtractor g) {
		if (minecraft.player == null || minecraft.level == null) return;
		long start = PerformanceMonitor.beginRender();
		int mx = g.mouseX(), my = g.mouseY();
		drawPanel(g, mx, my);
		g.enableScissor(left, top, right, bottom);
		drawTerrain(g);
		hover = null;
		String dim = WaypointManager.currentDimension();
		if (atlas.markers.get()) {
			for (Waypoint point : WaypointManager.all()) {
				if (point.visible && point.dimension.equals(dim)) marker(g, point, mx, my, false);
			}
		}
		var pin = NavigationPin.current();
		if (pin != null && pin.dimension.equals(dim)) marker(g, pin, mx, my, true);
		var player = minecraft.player;
		g.pose().pushMatrix();
		g.pose().translate(px(player.getX()), py(player.getZ()));
		// The sprite points north at rest. Minecraft yaw zero faces south (+Z).
		g.pose().rotate((float)Math.toRadians(player.getYRot() + 180.0f));
		g.blit(GuiPipeline.TEXTURED, PLAYER, -7, -7, 0, 0, 14, 14, 14, 14);
		g.pose().popMatrix();
		if (naming != null) drawNaming(g);
		g.disableScissor();
		if (hover != null && naming == null && inside(mx, my)) g.setTooltipForNextFrame(Component.literal(
				hover.name + "  " + hover.pos.getX() + ", " + hover.pos.getZ()), mx, my);
		PerformanceMonitor.endRender("Atlas", start);
	}

	private int nameX() { return Math.clamp(px(naming.getX() + .5) + 7, left + 2, right - NAME_W - 2); }
	private int nameY() { return Math.clamp(py(naming.getZ() + .5) - 8, top + 2, bottom - 18); }

	private void drawNaming(GuiGraphicsExtractor g) {
		flag(g, px(naming.getX() + .5), py(naming.getZ() + .5), color());
		int x = nameX(), y = nameY();
		g.fill(x, y, x + NAME_W, y + 16, ClickGuiPalette.accent1());
		g.fill(x + 1, y + 1, x + NAME_W - 1, y + 15, 0xFF101010);
		name.render(g, x + 5, y + 4, NAME_W - 10, true, "Waypoint name...");
	}

	private static int color() { return UnluckyClient.INSTANCE.modules.get(Waypoints.class).color.get(); }

	private void startNaming(double mx, double my) {
		int x = (int)Math.floor(worldX(mx)), z = (int)Math.floor(worldZ(my));
		if (Math.abs((long)x) > 29999984 || Math.abs((long)z) > 29999984) return;
		naming = new BlockPos(x, minecraft.player.getBlockY(), z);
		name.clear();
	}

	private void saveNamed() {
		String text = name.text().trim();
		var point = new Waypoint(text.isEmpty() ? "Waypoint" : text, naming, WaypointManager.currentDimension(), color());
		point.ground = true; // the map only knows x and z
		UnluckyClient.INSTANCE.modules.get(Waypoints.class).addShown(point);
		atlas.markers.set(true);
		naming = null;
	}

	private Control controlAt(double x, double y) {
		if (y < top - MenuPanel.metric(header, 20) || y >= top - MenuPanel.metric(0, 4)) return null;
		for (Control c : CONTROLS) {
			if (x >= right - c.offset && x < right - c.offset + c.width) return c;
		}
		return null;
	}

	private void drawPanel(GuiGraphicsExtractor g, int mx, int my) {
		int x = left - pad, y = top - header, w = right - left + 2 * pad, h = bottom - top + header + footer;
		MenuPanel.window(g, x, y, w, h, MenuPanel.metric(MenuPanel.HEADER, header - 3));
		boolean future = ClickGuiPalette.future();
		if (!future) {
			// Rotate one gradient quad instead of drawing a separate strip per column.
			g.pose().pushMatrix();
			g.pose().translate(x + 1, y + 3);
			g.pose().rotate((float) (-Math.PI / 2));
			Render2D.verticalGradient(g, 0, 0, 2, w - 2, Theme.accent1, Theme.accent2);
			g.pose().popMatrix();
		}
		if (future) {
			MenuPanel.seam(g, x, bottom, w);
		} else {
			g.outline(left - 1, top - 1, right - left + 2, bottom - top + 2, ClickGuiPalette.edge());
			g.fill(left, top, right, bottom, Theme.sidebar);
		}

		String dim = WaypointManager.currentDimension();
		String title = switch (dim) {
			case "the_nether" -> "Nether";
			case "the_end" -> "The End";
			case "overworld" -> "Overworld";
			default -> dim;
		};
		int line = top - MenuPanel.metric(11, 16);
		int inset = MenuPanel.metric(4, 2);
		Render2D.textNoShadow(g, "Atlas", left + inset, line, Theme.text);
		int divider = left + Render2D.width("Atlas") + 10;
		if (!future) g.fill(divider, line - 1, divider + 1, line + 9, Theme.frameBevel);
		Render2D.textNoShadow(g, font.plainSubstrByWidth(title, right - divider - Control.CENTER.offset - 12), divider + MenuPanel.metric(0, 8), line, ClickGuiPalette.headerDim());
		Control over = controlAt(mx, my);
		for (Control c : CONTROLS) {
			int bx = right - c.offset;
			boolean enabled = (c != Control.IN || zoom < 3) && (c != Control.OUT || zoom > -2);
			boolean hot = over == c && enabled;
			if (future) {
				Render2D.rect(g, bx, y + 1, 1, MenuPanel.HEADER - 1, FuturePalette.seam(150));
				if (hot) Render2D.rect(g, bx + 1, y + 1, c.width - 1, MenuPanel.HEADER - 1, ColorUtil.withAlpha(Theme.text, 32));
				Render2D.textNoShadow(g, c.label, bx + 1 + (c.width - Render2D.width(c.label)) / 2, line,
						!enabled ? ColorUtil.withAlpha(Theme.text, 90) : hot ? Theme.text : ClickGuiPalette.headerDim());
				continue;
			}
			g.outline(bx, line - 4, c.width, 16, hot ? ClickGuiPalette.accent1() : ClickGuiPalette.edge());
			Render2D.rect(g, bx + 1, line - 3, c.width - 2, 14, hot ? ClickGuiPalette.hover() : ClickGuiPalette.inset());
			Render2D.textNoShadow(g, c.label, bx + (c.width - Render2D.width(c.label)) / 2, line,
					!enabled ? Theme.frameBevel : hot ? Theme.text : ClickGuiPalette.headerDim());
		}
		String factor = Math.round(scale() * 100) + "%";
		Render2D.textNoShadow(g, factor, right - 57 - Render2D.width(factor) / 2, line, Theme.text);

		boolean cursor = inside(mx, my);
		String where = "X " + (int)Math.floor(cursor ? worldX(mx) : centerX)
				+ "   Z " + (int)Math.floor(cursor ? worldZ(my) : centerZ);
		Render2D.textNoShadow(g, where, left + MenuPanel.metric(4, 1), bottom + MenuPanel.metric(4, 5), Theme.text);
		int space = right - left - Render2D.width(where) - MenuPanel.metric(20, 12);
		boolean onPin = hover != null && hover == NavigationPin.current();
		String help = naming != null ? "Enter to save   Esc to cancel" : onPin ? "Right-click to remove"
				: "Drag to pan   Scroll to zoom   Click for a temporary waypoint   Right-click to save one";
		if (Render2D.width(help) > space) help = "Click: temporary   Right-click: save";
		if (Render2D.width(help) > space) help = "Right-click: save";
		if (Render2D.width(help) <= space)
			Render2D.textNoShadow(g, help, right - Render2D.width(help) - MenuPanel.metric(4, 1), bottom + MenuPanel.metric(4, 5), Theme.textDim);
	}

	private void marker(GuiGraphicsExtractor g, Waypoint point, int mx, int my, boolean active) {
		int x = px(point.pos.getX() + .5), y = py(point.pos.getZ() + .5);
		if (!inside(x, y)) return;
		if (active) g.blit(GuiPipeline.TEXTURED, PIN, x - 6, y - 6, 0, 0, 12, 12, 12, 12);
		else flag(g, x, y, point.color);
		if (Math.abs(mx - x) <= 6 && Math.abs(my - y) <= 7) hover = point;
	}

	private static void flag(GuiGraphicsExtractor g, int x, int y, int color) {
		g.fill(x - 1, y - 7, x + 1, y + 1, 0xFF30271F);
		g.fill(x, y - 7, x + 6, y - 3, 0xFF30271F);
		g.fill(x, y - 7, x + 5, y - 4, color | 0xFF000000);
	}

	private void drawTerrain(GuiGraphicsExtractor g) {
		int uploads = 0;
		int firstX = (int)Math.floor(worldX(left) / SIZE), lastX = (int)Math.floor(worldX(right) / SIZE);
		int firstZ = (int)Math.floor(worldZ(top) / SIZE), lastZ = (int)Math.floor(worldZ(bottom) / SIZE);
		for (int z = firstZ; z <= lastZ; z++) {
			for (int x = firstX; x <= lastX; x++) {
				var tile = atlas.terrain.tile(x, z);
				if (tile == null || !tile.known) continue;
				if (uploads < 6 && atlas.terrain.upload(tile)) uploads++;
				if (tile.texture == null) continue;
				int sx = px(x * SIZE), sy = py(z * SIZE);
				g.blit(GuiPipeline.TEXTURED, tile.id, sx, sy, 0, 0,
						px((x + 1) * SIZE) - sx, py((z + 1) * SIZE) - sy, SIZE, SIZE, SIZE, SIZE);
			}
		}
	}

	@Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
		if (!inside(x, y)) return false;
		double bx = worldX(x), bz = worldZ(y);
		zoom = Math.clamp(zoom + (int)Math.signum(dy), -2, 3);
		centerX += bx - worldX(x);
		centerZ += bz - worldZ(y);
		return true;
	}

	@Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (naming != null) {
			if (Render2D.hovered(event.x(), event.y(), nameX(), nameY(), NAME_W, 16)) {
				name.click(event.x() - nameX() - 5);
				return true;
			}
			naming = null; // a click elsewhere cancels, and only that
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) return true;
		}
		Control control = controlAt(event.x(), event.y());
		if (control != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			switch (control) {
				case CENTER -> center();
				case OUT -> zoom = Math.max(-2, zoom - 1);
				case IN -> zoom = Math.min(3, zoom + 1);
				case CLOSE -> onClose();
			}
			return true;
		}
		if (!inside(event.x(), event.y())) return false;
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			if (hover != null && hover == NavigationPin.current()) NavigationPin.clear();
			else startNaming(event.x(), event.y());
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		downX = event.x();
		downY = event.y();
		dragging = true;
		moved = false;
		return true;
	}

	@Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return false;
		if (!moved && Math.hypot(event.x() - downX, event.y() - downY) < 3) return true;
		moved = true;
		centerX = Math.clamp(centerX - dx / scale(), -29999984, 29999984);
		centerZ = Math.clamp(centerZ - dy / scale(), -29999984, 29999984);
		return true;
	}

	@Override public boolean mouseReleased(MouseButtonEvent event) {
		if (!dragging || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		dragging = false;
		if (!moved && inside(event.x(), event.y())) {
			if (hover != null && hover != NavigationPin.current()) NavigationPin.track(hover);
			else NavigationPin.set("Temporary", WaypointManager.currentDimension(), (int)Math.floor(worldX(event.x())),
					null, (int)Math.floor(worldZ(event.y())));
		}
		return true;
	}

	@Override public boolean charTyped(CharacterEvent event) {
		return naming != null && name.charTyped(event) || super.charTyped(event);
	}

	@Override public boolean keyPressed(KeyEvent event) {
		if (naming != null) {
			if (event.key() == InputConstants.KEY_ESCAPE) naming = null;
			else if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) saveNamed();
			else name.keyPressed(event);
			return true;
		}
		if (event.key() == atlas.getKeyBind()) { onClose(); return true; }
		if (event.key() == InputConstants.KEY_SPACE) { center(); return true; }
		return super.keyPressed(event);
	}
}
