package unlucky.utility.client.gui.waypoints;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.module.modules.render.Waypoints;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.Waypoint;
import unlucky.utility.client.util.waypoints.WaypointManager;

/** Saved places behind the toolbar's Waypoints button: add, edit, track, hide and remove. */
public class WaypointsScreen extends Screen implements BlursBackground {
	private static final int W = 320;
	private static final int PAD = 8;
	private static final int ROW_H = 24;
	private static final int[] COLORS = {0xFF4A9BFF, 0xFF4AE3E3, 0xFF55FF55, 0xFFFFD24A, 0xFFFF9A3C,
			0xFFFF5555, 0xFFC77DFF, 0xFFFFFFFF};
	private static final int RED = 0xFFFF5555;

	/** Row buttons, left to right, with the space each takes. */
	private static final int TRACK = 0, EDIT = 1, SHOW = 2, REMOVE = 3;
	private static final int[] ACTION_W = {36, 28, 30, 16};
	/** Extra button left of those, on waypoints that have no world recorded. */
	private static final int ONLY_HERE = 4, ONLY_HERE_W = 56;

	private final TextBox name = new TextBox();
	private final TextBox coords = new TextBox();
	private final GuiMotion.Scroll motion = new GuiMotion.Scroll();
	private final Screen parent;
	/** What was last drawn, which is what clicks are tested against. */
	private List<Waypoint> rows = List.of();
	private int scroll;

	private TextBox focus = name;
	private TextBox dragging;
	private Waypoint editing;
	private Waypoint removed;
	private String status = "";
	private int statusColor = Theme.textDim;
	private int windowX, windowY, windowH;

	public WaypointsScreen() { this(null); }

	public WaypointsScreen(Screen parent) {
		super(Component.literal("Waypoints"));
		this.parent = parent;
	}

	@Override public void onClose() { minecraft.gui.setScreen(parent); }

	@Override
	protected void init() {
		TextBox.acceptTyping(this);
		windowH = Math.min(240, height - 60);
		windowX = (width - W) / 2;
		windowY = (height - windowH) / 2;
	}

	private static Waypoints module() { return UnluckyClient.INSTANCE.modules.get(Waypoints.class); }

	// ---- layout, shared by drawing and clicks

	private int left() { return windowX + MenuPanel.metric(1, PAD); }
	private int right() { return windowX + W - MenuPanel.metric(1, PAD); }
	private int fieldY() { return windowY + MenuPanel.metric(MenuPanel.HEADER + 1, 22); }
	private int fieldH() { return MenuPanel.metric(MenuPanel.ROW - 1, 16); }
	private int coordsX() { return left() + 130; }
	private int addX() { return right() - 40; }
	private int toggleY() { return fieldY() + MenuPanel.metric(MenuPanel.ROW, 21); }
	private int listTop() { return toggleY() + MenuPanel.metric(MenuPanel.ROW, 20); }
	private int listBottom() { return windowY + windowH - 1 - MenuPanel.ROW; }
	private int actionsX() { return right() - 4 - 110; }
	private int maxScroll() { return Math.max(0, rows.size() * ROW_H - (listBottom() - listTop())); }

	private int boxX(TextBox box) { return (box == name ? left() : coordsX()) + MenuPanel.metric(5, 4); }
	private int boxW(TextBox box) { return (box == name ? coordsX() : addX()) - MenuPanel.metric(0, 4) - boxX(box) - 5; }

	private boolean canClaim(Waypoint point) { return point.world == null && minecraft.level != null; }

	/** The map's temporary destination, listed only so that it can be removed. */
	private static boolean temporary(Waypoint point) { return point == NavigationPin.current(); }

	private int actionAt(Waypoint point, double mx) {
		int x = actionsX();
		if (temporary(point)) return mx >= right() - 4 - ACTION_W[REMOVE] ? REMOVE : -1;
		if (canClaim(point) && mx >= x - ONLY_HERE_W && mx < x) return ONLY_HERE;
		for (int i = 0; i < ACTION_W.length; i++) {
			if (mx >= x && mx < x + ACTION_W[i]) return i;
			x += ACTION_W[i];
		}
		return -1;
	}

	private Waypoint rowAt(double mx, double my) {
		if (mx < left() || mx >= right() || my < listTop() || my >= listBottom()) return null;
		int index = (int) (my - listTop() + scroll) / ROW_H;
		return index < rows.size() ? rows.get(index) : null;
	}

	// ---- drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { MenuPanel.background(g, 80); }

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mx = g.mouseX(), my = g.mouseY();
		GuiMotion.beginFrame();
		boolean future = ClickGuiPalette.future();
		int count = WaypointManager.all().size();
		MenuPanel.window(g, windowX, windowY, W, windowH, MenuPanel.metric(MenuPanel.HEADER, 19));
		if (future) {
			MenuPanel.title(g, windowX, windowY, W, "Waypoints", "[" + count + "]");
		} else {
			Render2D.text(g, "Waypoints", left(), windowY + PAD, Theme.text);
			String saved = count + " saved";
			Render2D.textNoShadow(g, saved, right() - Render2D.width(saved), windowY + PAD, ClickGuiPalette.headerDim());
		}

		drawBox(g, name, "Name...", mx, my);
		drawBox(g, coords, minecraft.player == null ? "x y z" : "x y z (empty = here)", mx, my);
		button(g, addX(), fieldY(), 40, fieldH(), editing == null ? "Add" : "Save", false,
				Render2D.hovered(mx, my, addX(), fieldY(), 40, fieldH()));
		if (future) MenuPanel.seam(g, windowX, fieldY() + MenuPanel.ROW - 1, W);

		boolean on = module().isEnabled();
		button(g, left(), toggleY(), right() - left(), fieldH(),
				on ? "Shown in the world: on" : "Shown in the world: off", on,
				Render2D.hovered(mx, my, left(), toggleY(), right() - left(), fieldH()));
		if (future) MenuPanel.seam(g, windowX, toggleY() + MenuPanel.ROW - 1, W);

		drawList(g, mx, my, future);
		if (future) MenuPanel.seam(g, windowX, listBottom(), W);
		String line = status.isEmpty() ? "Click a color to change it" : status;
		boolean undo = removed != null && Render2D.hovered(mx, my, left(), listBottom(), right() - left(), MenuPanel.ROW);
		ScrollingText.draw(g, line, left() + 5, listBottom() + 4, right() - left() - 10,
				undo ? Theme.text : status.isEmpty() ? Theme.textDim : statusColor);

		if (FutureClickGuiToolbar.isSelected()) {
			String tip = FutureClickGuiToolbar.draw(g, mx, my, width, height, FutureClickGuiToolbar.WAYPOINTS);
			if (tip != null) FutureClickGuiToolbar.tooltip(g, tip, mx, my);
		} else {
			String tip = ClickGuiToolbar.draw(g, mx, my, width, ClickGuiToolbar.WAYPOINTS);
			if (tip != null) ClickGuiToolbar.tooltip(g, tip, mx, my);
		}
	}

	private void drawBox(GuiGraphicsExtractor g, TextBox box, String hint, int mx, int my) {
		int x = box == name ? left() : coordsX(), w = boxW(box) + 10;
		if (ClickGuiPalette.future()) {
			MenuPanel.fieldRow(g, x - 1, fieldY(), w + 2, focus == box, Render2D.hovered(mx, my, x, fieldY(), w, fieldH()));
		} else {
			MenuPanel.field(g, x, fieldY(), w, fieldH());
		}
		box.render(g, boxX(box), fieldY() + MenuPanel.metric(3, 4), boxW(box), focus == box, hint);
	}

	private static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean on, boolean hover) {
		if (ClickGuiPalette.future()) {
			MenuPanel.cell(g, x, y, w, h, label, on, hover);
			return;
		}
		MenuPanel.button(g, x, y, w, h, hover);
		Render2D.textNoShadow(g, label, x + (w - Render2D.width(label)) / 2, y + 4,
				on ? ClickGuiPalette.accent1() : hover ? Theme.text : Theme.textDim);
	}

	private void drawList(GuiGraphicsExtractor g, int mx, int my, boolean future) {
		rows = sorted();
		int top = listTop(), bottom = listBottom();
		scroll = motion.display(maxScroll());
		Waypoint hovered = rowAt(mx, my);
		g.enableScissor(windowX, top, windowX + W, bottom);
		if (rows.isEmpty()) {
			Render2D.textNoShadow(g, "No waypoints yet - type a name and press Add", left() + 5, top + 4, Theme.textDim);
		}
		int y = top - scroll;
		for (Waypoint point : rows) {
			if (y + ROW_H > top && y < bottom) drawRow(g, point, y, mx, point == hovered, future);
			y += ROW_H;
		}
		g.disableScissor();
		MenuPanel.scrollbar(g, windowX + W, top, bottom - top, rows.size() * ROW_H, scroll, Theme.sidebar);
	}

	private void drawRow(GuiGraphicsExtractor g, Waypoint point, int y, int mx, boolean hover, boolean future) {
		if (future) {
			MenuPanel.row(g, windowX, y, W, ROW_H, point == editing, hover);
		} else if (hover || point == editing) {
			Render2D.rect(g, left(), y, right() - left(), ROW_H, ClickGuiPalette.hover());
		}
		int x = left() + 5;
		Render2D.rect(g, x, y + 7, 9, 9, Theme.borderDark);
		Render2D.rect(g, x + 1, y + 8, 7, 7, point.color | 0xFF000000);
		int textX = x + 15, textW = (temporary(point) ? right() - 4 - ACTION_W[REMOVE] : actionsX()) - textX - 6 - (canClaim(point) ? ONLY_HERE_W : 0);
		ScrollingText.draw(g, point.name, textX, y + 3, textW, point.visible ? Theme.text : Theme.textDim);
		ScrollingText.draw(g, details(point), textX, y + 13, textW, Theme.textDim);

		int over = hover ? actionAt(point, mx) : -1;
		int ax = actionsX();
		if (canClaim(point)) {
			String label = "Only here";
			Render2D.textNoShadow(g, label, ax - ONLY_HERE_W + (ONLY_HERE_W - Render2D.width(label)) / 2, y + 8,
					over == ONLY_HERE ? Theme.text : Theme.textDim);
		}
		for (int i = 0; i < ACTION_W.length; i++) {
			if (temporary(point) && i != REMOVE) {
				ax += ACTION_W[i];
				continue;
			}
			String label = switch (i) {
				case TRACK -> "Track";
				case EDIT -> "Edit";
				case SHOW -> point.visible ? "Hide" : "Show";
				default -> "x";
			};
			int color = i == TRACK && tracked(point) ? ClickGuiPalette.accent1()
					: over != i ? Theme.textDim : i == REMOVE ? RED : Theme.text;
			Render2D.textNoShadow(g, label, ax + (ACTION_W[i] - Render2D.width(label)) / 2, y + 8, color);
			ax += ACTION_W[i];
		}
	}

	private String details(Waypoint point) {
		String dimension = switch (point.dimension) {
			case "overworld" -> "Overworld";
			case "the_nether" -> "Nether";
			case "the_end" -> "End";
			default -> point.dimension;
		};
		double distance = distance(point);
		return point.pos.getX() + " " + point.pos.getY() + " " + point.pos.getZ() + "  " + dimension
				+ (temporary(point) ? "  temporary" : point.world == null ? "  all worlds" : minecraft.level == null ? "  " + worldName(point.world) : "")
				+ (distance == Double.MAX_VALUE ? "" : "  " + Math.round(distance) + "m");
	}

	/** The address or save folder without its "mp:" or "sp:" prefix. */
	private static String worldName(String world) { return world.substring(world.indexOf(':') + 1); }

	/** Blocks to walk in this dimension, or MAX_VALUE when it cannot be reached from here. */
	private double distance(Waypoint point) {
		BlockPos pos = minecraft.player == null ? null
				: WaypointManager.displayPos(point, WaypointManager.currentDimension());
		return pos == null ? Double.MAX_VALUE
				: Math.sqrt(minecraft.player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5));
	}

	private List<Waypoint> sorted() {
		List<Waypoint> list = new ArrayList<>(WaypointManager.all());
		list.sort(Comparator.comparingDouble(this::distance));
		Waypoint temporary = NavigationPin.temporary();
		if (temporary != null) list.addFirst(temporary);
		return list;
	}

	// ---- actions

	private static boolean tracked(Waypoint point) {
		return NavigationPin.tracks(point);
	}

	private void say(String text, int color) {
		status = text;
		statusColor = color;
		removed = null;
	}

	private void submit() {
		String label = name.text().trim();
		if (label.isEmpty()) {
			focus = name;
			say("Type a name first", RED);
			return;
		}
		if (editing == null && minecraft.level == null) {
			say("Join a world first", RED);
			return;
		}
		BlockPos pos = position(coords.text().trim());
		if (pos == null) return;
		if (editing != null) {
			boolean wasTracked = tracked(editing);
			editing.name = label;
			if (!pos.equals(editing.pos)) editing.ground = false;
			editing.pos = pos;
			if (wasTracked) track(editing);
			WaypointManager.save();
			say(label + " saved", ClickGuiPalette.accent1());
		} else {
			module().addShown(new Waypoint(label, pos, WaypointManager.currentDimension(), module().color.get()));
			say(label + " added", ClickGuiPalette.accent1());
		}
		stopEditing();
	}

	/** "x y z", "x z", or your own position when empty. Null, with a message, when invalid. */
	private BlockPos position(String text) {
		var player = minecraft.player;
		if (text.isEmpty()) {
			if (player != null) return player.blockPosition();
			say("Type coordinates, or join a world", RED);
			return null;
		}
		String[] parts = text.split("[\\s,]+");
		try {
			if (parts.length == 2 || parts.length == 3) {
				int x = Integer.parseInt(parts[0]), z = Integer.parseInt(parts[parts.length - 1]);
				int y = parts.length == 3 ? Integer.parseInt(parts[1])
						: editing != null ? editing.pos.getY() : player == null ? 64 : player.getBlockY();
				if (x >= -29999984 && x <= 29999984 && z >= -29999984 && z <= 29999984 && y >= -2032 && y <= 2031) {
					return new BlockPos(x, y, z);
				}
			}
		} catch (NumberFormatException ignored) {
			// reported below
		}
		focus = coords;
		say("Coordinates must be x y z or x z", RED);
		return null;
	}

	private static void track(Waypoint point) {
		NavigationPin.track(point);
	}

	private void stopEditing() {
		editing = null;
		name.clear();
		coords.clear();
		focus = name;
	}

	private void act(int action, Waypoint point) {
		switch (action) {
			case TRACK -> {
				if (tracked(point)) {
					NavigationPin.clear();
					say("Stopped tracking " + point.name, Theme.textDim);
				} else if (minecraft.player == null) {
					say("Join a world first", RED);
				} else {
					track(point);
					say("Tracking " + point.name, ClickGuiPalette.accent1());
				}
			}
			case EDIT -> {
				if (editing == point) {
					stopEditing();
					return;
				}
				editing = point;
				name.setText(point.name);
				coords.setText(point.pos.getX() + " " + point.pos.getY() + " " + point.pos.getZ());
				focus = name;
				say("Editing " + point.name + " - Enter saves, Esc cancels", Theme.textDim);
			}
			case SHOW -> {
				point.visible = !point.visible;
				WaypointManager.save();
			}
			case REMOVE -> {
				if (temporary(point)) {
					NavigationPin.clear();
					say(point.name + " removed", Theme.textDim);
					return;
				}
				WaypointManager.remove(point);
				if (editing == point) stopEditing();
				say(point.name + " removed - click here to undo", Theme.textDim);
				removed = point;
			}
			case ONLY_HERE -> {
				point.world = WaypointManager.currentWorld();
				WaypointManager.save();
				say(point.name + " now shows only in this world", ClickGuiPalette.accent1());
			}
			default -> { }
		}
	}

	private static void nextColor(Waypoint point) {
		int next = 0;
		for (int i = 0; i < COLORS.length; i++) {
			if (COLORS[i] == (point.color | 0xFF000000)) next = (i + 1) % COLORS.length;
		}
		point.color = COLORS[next];
		WaypointManager.save();
	}

	// ---- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		boolean future = FutureClickGuiToolbar.isSelected();
		int tool = future ? FutureClickGuiToolbar.buttonAt(mx, my, width, height) : ClickGuiToolbar.buttonAt(mx, my, width);
		if (tool >= 0) {
			if (tool != ClickGuiToolbar.WAYPOINTS) {
				if (future) FutureClickGuiToolbar.activate(tool, parent);
				else ClickGuiToolbar.activate(tool, parent);
			}
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick);
		if (Render2D.hovered(mx, my, addX(), fieldY(), 40, fieldH())) {
			submit();
			return true;
		}
		if (Render2D.hovered(mx, my, left(), fieldY(), addX() - left(), fieldH())) {
			focus = dragging = mx < coordsX() ? name : coords;
			focus.click(mx - boxX(focus));
			return true;
		}
		if (Render2D.hovered(mx, my, left(), toggleY(), right() - left(), fieldH())) {
			module().toggle();
			return true;
		}
		if (removed != null && Render2D.hovered(mx, my, left(), listBottom(), right() - left(), MenuPanel.ROW)) {
			WaypointManager.add(removed);
			say(removed.name + " restored", ClickGuiPalette.accent1());
			return true;
		}
		Waypoint point = rowAt(mx, my);
		if (point != null) {
			if (mx < left() + 18 && !temporary(point)) nextColor(point);
			else act(actionAt(point, mx), point);
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == null) return super.mouseDragged(event, dx, dy);
		dragging.drag(event.x() - boxX(dragging));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = null;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		motion.move((int) (-scrollY * MenuPanel.metric(20, 15)), maxScroll());
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return focus.charTyped(event) || super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			submit();
			return true;
		}
		if (event.key() == InputConstants.KEY_TAB) {
			focus = focus == name ? coords : name;
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) {
			if (editing != null) {
				stopEditing();
				say("", Theme.textDim);
			} else {
				onClose();
			}
			return true;
		}
		return focus.keyPressed(event) || super.keyPressed(event);
	}
}
