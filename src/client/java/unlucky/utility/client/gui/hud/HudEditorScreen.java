package unlucky.utility.client.gui.hud;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import unlucky.utility.client.gui.clickgui.FuturePalette;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.config.ConfigManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.module.modules.hud.HudModule;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Drag HUD widgets around; right-click one for its settings. Positions save on close. */
public class HudEditorScreen extends Screen implements BlursBackground {
	/** 16x16 GUI sprite (mcmeta scaling "tile"): one white dot at (8,8), tinted at draw time. */
	private static final net.minecraft.resources.Identifier GRID_SPRITE =
			unlucky.utility.client.UnluckyClientMod.id("hud_grid");
	private static final int PANEL_W = 132;
	private static final int PANEL_H = 190;
	private static final int SAFE_COLOR = 0x305F9EFF;
	private static final int ACTION_W = 48;
	private static final int ACTION_INNER = ACTION_W - 4;
	private enum Action {
		LEFT("L", "Align left"), CENTER("C", "Center horizontally"), RIGHT("R", "Align right"),
		TOP("T", "Align top"), MIDDLE("M", "Center vertically"), BOTTOM("B", "Align bottom"),
		LOCK("LK", "Lock or unlock selection"), HIDE("HI", "Hide selection"),
		RESET("RS", "Reset position"), DUPLICATE("DP", "Duplicate widget"),
		GROUP("G+", "Group  Ctrl+G"), UNGROUP("G-", "Ungroup  Ctrl+Shift+G"),
		SPACE_X("H=", "Equal horizontal gaps"), SPACE_Y("V=", "Equal vertical gaps"),
		COPY("CP", "Copy style  Ctrl+C"), PASTE("PS", "Paste style  Ctrl+V"),
		UNDO("Z", "Undo  Ctrl+Z"), REDO("Y", "Redo  Ctrl+Y"),
		GRID("#", "Placement grid"), GUIDES("GD", "Safe-area guides"),
		PREVIEW("PV", "Sample data"), SIZE("SZ", "Resolution preview  R");

		final String label, tip;
		Action(String label, String tip) { this.label = label; this.tip = tip; }
	}
	private static final List<Action> SINGLE = java.util.Arrays.stream(Action.values())
			.filter(a -> a != Action.GROUP && a != Action.UNGROUP && a != Action.SPACE_X && a != Action.SPACE_Y).toList();
	private static final List<Action> MULTI = java.util.Arrays.stream(Action.values())
			.filter(a -> a != Action.RESET && a != Action.DUPLICATE).toList();

	private final HudManager manager = UnluckyClient.INSTANCE.hud;
	private final HudSelection selection = new HudSelection(manager);
	private final HudHistory history = new HudHistory(manager, selection);
	private HudSelection.Box dragging;
	private HudWidget pressed;
	private boolean moved, selecting, additive, toolsHidden;
	private int selectX, selectY;
	private JsonObject clipboard;
	private String notice;
	private long noticeUntil;
	private HudResolutionPreview resolution;
	private int dragOffsetX;
	private int dragOffsetY;
	private int snapGuideX = -1;
	private int snapGuideY = -1;
	private boolean previewData = true;
	private HudSettingsPanel settings;
	// mini panel listing every HUD widget: quick toggles + right-click settings
	private static int panelX = Integer.MIN_VALUE; // remembered across opens
	private static int panelY;
	private static int panelScroll;
	private final List<HudWidget> canvas = new ArrayList<>();
	private boolean showAll, collapsed;
	private boolean draggingPanel;
	private int panelDragX;
	private int panelDragY;

	/** Menu we return to on close — null in-game, the title screen when opened from it. */
	private final Screen parent;

	public HudEditorScreen() {
		this(null);
	}

	/** Opens a widget's settings popup at a safe editor-local position. */
	public void openSettings(HudWidget widget) {
		if (widget == null) {
			return;
		}
		selection.select(widget, false);
		settings = new HudSettingsPanel(widget, 3, 3);
	}

	public HudEditorScreen(Screen parent) {
		super(Component.literal("HUD Editor"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		unlucky.utility.client.ui.TextBox.acceptTyping(this); // SDL only sends typed characters on request
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		MenuPanel.background(g, 56);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		GuiMotion.beginFrame();
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		HudManager.setPreviewData(previewData);
		if (resolution != null) {
			resolution.render(g, manager);
			return;
		}
		long perfStart = unlucky.utility.client.util.PerfDebug.ENABLED
				? unlucky.utility.client.util.PerfDebug.begin() : 0L;
		// subtle dot grid so positioning feels intentional — ONE tiled-sprite blit.
		// Never draw this dot-by-dot with g.fill: each fill is its own render state
		// in the 26.2 extract pipeline, and a full screen of dots (~1.6k at dev size,
		// ~14k at 1440p scale 1) tanked the editor to 30 fps (done.md Phase 10).
		var hud = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		if (settings == null && hud.editorGrid.get()) {
			g.blitSprite(net.minecraft.client.gui.GuiPipeline.TEXTURED, GRID_SPRITE,
					0, 0, g.guiWidth(), g.guiHeight(), 0x20FFFFFF);
		}
		if (settings == null && !toolsHidden && hud.editorSafeAreas.get()) {
			drawSafeAreas(g);
		}

		// Render, hit-test and box-select the same widgets in the same order.
		canvas.clear();
		if (settings != null) canvas.add(settings.widget());
		else for (HudWidget widget : manager.widgets()) {
			if (showAll || widget.isVisible()) canvas.add(widget);
		}
		manager.render(g, true, canvas);
		if (settings == null && !toolsHidden && previewData && width >= 640) drawPreviewNotification(g);
		if (snapGuideX >= 0) g.fill(snapGuideX, 0, snapGuideX + 1, g.guiHeight(), 0x905F9EFF);
		if (snapGuideY >= 0) g.fill(0, snapGuideY, g.guiWidth(), snapGuideY + 1, 0x905F9EFF);

		for (HudWidget widget : canvas) {
			boolean hovered = Render2D.hovered(mouseX, mouseY, widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
			int outline = hovered || selection.members.contains(widget)
					? ClickGuiPalette.accent1()
					: ColorUtil.withAlpha(Theme.textDim, widget.isVisible() ? 120 : 45);
			g.outline(widget.getX() - 2, widget.getY() - 2, widget.getWidth() + 4, widget.getHeight() + 4, outline);
		}

		if (selecting) {
			int x = Math.min(selectX, mouseX), y = Math.min(selectY, mouseY);
			int w = Math.abs(mouseX - selectX), h = Math.abs(mouseY - selectY);
			int accent = ClickGuiPalette.accent1();
			Render2D.rect(g, x, y, w, h, ColorUtil.withAlpha(accent, 24));
			g.outline(x, y, w, h, ColorUtil.withAlpha(accent, 175));
		}
		if (settings != null) {
			settings.render(g, mouseX, mouseY);
		} else if (!toolsHidden) {
			drawPanel(g, mouseX, mouseY);
			drawActionToolbar(g, mouseX, mouseY);
		}
		boolean message = System.nanoTime() < noticeUntil;
		if (message || settings == null && !toolsHidden && dragging == null && !selecting) {
			String hint = message ? notice : selection.members.size() > 1
					? "Ctrl+G group   /   Ctrl+Shift+G split   /   Tab hide tools"
					: "Shift+click select   /   Right-click settings   /   Tab hide tools";
			int w = Math.min(width - 8, Render2D.width(hint) + 10);
			int x = (width - w) / 2;
			Render2D.rect(g, x, height - 17, w, 14, ClickGuiPalette.future() ? FuturePalette.chromeSurface(215) : ColorUtil.withAlpha(Theme.window, 215));
			if (ClickGuiPalette.future()) g.outline(x, height - 17, w, 14, ColorUtil.withAlpha(ClickGuiPalette.accent1(), 212));
			ScrollingText.drawCentered(g, hint, x, height - 14, w, message ? Theme.text : Theme.textDim);
		}

		// shared top toolbar (HUD editor highlighted) so you can jump back to the ClickGUI
		if (settings == null && !toolsHidden && FutureClickGuiToolbar.isSelected()) {
			String toolbarLabel = FutureClickGuiToolbar.draw(g, mouseX, mouseY, width, height,
					FutureClickGuiToolbar.HUD_EDITOR);
			if (toolbarLabel != null) {
				FutureClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		} else if (settings == null && !toolsHidden) {
			String toolbarLabel = ClickGuiToolbar.draw(g, mouseX, mouseY, width, ClickGuiToolbar.HUD_EDITOR);
			if (toolbarLabel != null) {
				ClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		}
		if (unlucky.utility.client.util.PerfDebug.ENABLED) {
			unlucky.utility.client.util.PerfDebug.end("editor.extract", perfStart);
		}
	}

	/** Editor-only guides, clipped to the actual Minecraft GUI window. */
	private void drawSafeAreas(GuiGraphicsExtractor g) {
		int w = g.guiWidth();
		int h = g.guiHeight();
		safeRect(g, w / 2 - 91, 2, 182, 48, "Boss bars");
		safeRect(g, w - 102, 2, 100, 28, "Potions");
		safeRect(g, w - 122, Math.max(34, h / 4), 120, Math.min(110, h / 2), "Scoreboard");
		safeRect(g, w / 2 - 91, h - 24, 182, 20, "Hotbar");
		safeRect(g, 2, Math.max(2, h - 128), Math.min(320, w - 4), 110, "Chat");
		safeRect(g, 2, h - 15, Math.max(0, w - 4), 12, "Chat input");
	}

	private void safeRect(GuiGraphicsExtractor g, int x, int y, int w, int h, String label) {
		x = Math.clamp(x, 0, g.guiWidth());
		y = Math.clamp(y, 0, g.guiHeight());
		w = Math.clamp(w, 0, g.guiWidth() - x);
		h = Math.clamp(h, 0, g.guiHeight() - y);
		if (w <= 0 || h <= 0) return;
		g.fill(x, y, x + w, y + h, 0x105F9EFF);
		g.outline(x, y, w, h, SAFE_COLOR);
		if (w > Render2D.width(label) + 6 && h >= 10) Render2D.textNoShadow(g, label, x + 3, y + 2, 0x805F9EFF);
	}

	private void drawPreviewNotification(GuiGraphicsExtractor g) {
		int w = 142;
		int x = Math.max(4, actionX() - w - 6);
		int y = 36;
		if (ClickGuiPalette.future()) {
			MenuPanel.future(g, x, y, w, 27, MenuPanel.HEADER, false);
			MenuPanel.title(g, x, y, w, "Unlucky Client", null);
			Render2D.textNoShadow(g, "Preview notification", x + 5, y + 16, Theme.text);
			return;
		}
		Render2D.roundedRect(g, x, y, w, 30, 4, 0xD0101218);
		g.outline(x, y, w, 30, ColorUtil.withAlpha(ClickGuiPalette.accent1(), 130));
		Render2D.text(g, "Unlucky Client", x + 8, y + 5, ClickGuiPalette.accent1());
		Render2D.text(g, "Preview notification", x + 8, y + 16, Theme.text);
	}

	private void notice(String text) {
		notice = text;
		noticeUntil = System.nanoTime() + 1_300_000_000L;
	}

	private List<Action> actions() { return selection.members.size() > 1 ? MULTI : SINGLE; }
	private int actionX() { return Math.max(2, width - ACTION_W - 34); }
	private int actionY() { return Math.max(2, (height - actionHeight()) / 2); }
	private int cellHeight() { return Math.clamp((height - 60) / 10, 12, 19); }
	private static int actionTop() { return MenuPanel.metric(MenuPanel.HEADER + 1, 17); }
	// Two rows of three alignment buttons, then pairs of related actions.
	private int actionRows() { return 2 + (actions().size() - 6) / 2; }
	private int actionHeight() { return actionTop() + MenuPanel.metric(1, 3) + actionRows() * cellHeight(); }

	private boolean available(Action action) {
		int count = selection.members.size();
		return switch (action) {
			case GRID, GUIDES, PREVIEW, SIZE -> true;
			case UNDO -> history.canUndo();
			case REDO -> history.canRedo();
			case DUPLICATE -> count == 1 && manager.canDuplicate(selection.members.getFirst());
			case GROUP -> count >= 2 && selection.members.stream().anyMatch(w -> w.editorGroup() == null
					|| !w.editorGroup().equals(selection.members.getFirst().editorGroup()));
			case UNGROUP -> selection.members.stream().anyMatch(w -> w.editorGroup() != null);
			case SPACE_X, SPACE_Y -> count >= 3;
			case COPY -> count == 1;
			case PASTE -> count > 0 && clipboard != null;
			case RESET -> count == 1 && !selection.members.getFirst().isLayoutLocked();
			default -> count > 0;
		};
	}

	private void drawActionToolbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = actionX(), y = actionY(), cell = cellHeight();
		int accent = ClickGuiPalette.accent1();
		if (ClickGuiPalette.future()) {
			MenuPanel.future(g, x, y, ACTION_W, actionHeight(), MenuPanel.HEADER, false);
		} else {
			Render2D.roundedRect(g, x, y, ACTION_W, actionHeight(), 4, 0xE811141A);
			g.outline(x, y, ACTION_W, actionHeight(), ColorUtil.withAlpha(accent, 145));
		}
		int count = selection.members.size();
		String title = count == 0 ? "Tools" : count == 1 ? selection.members.getFirst().getDisplayName()
				: available(Action.GROUP) ? count + " items" : "Group";
		ScrollingText.draw(g, title, x + 4, y + MenuPanel.metric(2, 4), ACTION_W - 8, ClickGuiPalette.future() ? Theme.text : count == 0 ? Theme.textDim : accent);
		Action hovered = actionAt(mouseX, mouseY);
		var hud = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		var buttons = actions();
		for (int i = 0; i < buttons.size(); i++) {
			Action action = buttons.get(i);
			int columns = i < 6 ? 3 : 2;
			int row = i < 6 ? i / 3 : 2 + (i - 6) / 2;
			int cellWidth = ACTION_INNER / columns;
			int bx = x + 2 + (ACTION_INNER % columns) / 2 + i % columns * cellWidth, by = y + actionTop() + row * cell;
			boolean active = switch (action) {
				case LOCK -> selection.members.stream().anyMatch(HudWidget::isLayoutLocked);
				case PREVIEW -> previewData;
				case GRID -> hud.editorGrid.get();
				case GUIDES -> hud.editorSafeAreas.get();
				default -> false;
			};
			boolean enabled = available(action);
			if (ClickGuiPalette.future()) {
				int column = i < 6 ? i % 3 : (i - 6) % 2;
				// the outer cells take the spare pixels, so the fills reach the frame
				int from = column == 0 ? x + 1 : bx, to = column == columns - 1 ? x + ACTION_W - 1 : bx + cellWidth;
				if (enabled && (active || hovered == action)) {
					Render2D.rect(g, from, by, to - from, cell - 1, active ? ColorUtil.withAlpha(accent, 112) : ColorUtil.withAlpha(Theme.text, 24));
				}
				if (column > 0) Render2D.rect(g, bx, by, 1, cell - 1, FuturePalette.seam(150));
				else MenuPanel.seam(g, x, by + cell - 1, ACTION_W);
				ScrollingText.drawCentered(g, action.label, bx, by + (cell - 8) / 2, cellWidth,
						!enabled ? 0xFF55555B : active || hovered == action ? Theme.text : Theme.textDim);
				continue;
			}
			if (hovered == action) Render2D.rect(g, bx, by, cellWidth, cell - 1, ColorUtil.withAlpha(accent, enabled ? 45 : 12));
			int color = !enabled ? 0xFF55555B : active || hovered == action ? accent : Theme.textDim;
			ScrollingText.drawCentered(g, action.label, bx, by + (cell - 8) / 2, cellWidth, color);
		}
		if (hovered != null) {
			String tip = hovered.tip;
			if ((hovered == Action.SPACE_X || hovered == Action.SPACE_Y) && count < 3) tip = "Select at least three items";
			if (ClickGuiPalette.future()) {
				FutureClickGuiToolbar.tooltip(g, tip, Math.min(mouseX, x), Math.clamp(mouseY, 6, height - 14));
				return;
			}
			int tw = Render2D.width(tip) + 8;
			int tx = Math.max(2, x - tw - 4), ty = Math.clamp(mouseY - 6, 2, height - 16);
			Render2D.roundedRect(g, tx, ty, tw, 14, 3, 0xF014141A);
			Render2D.textNoShadow(g, tip, tx + 4, ty + 3, Theme.text);
		}
	}

	private Action actionAt(double mx, double my) {
		int x = actionX() + 2, y = actionY() + actionTop();
		if (!Render2D.hovered(mx, my, x, y, ACTION_INNER, actionRows() * cellHeight())) return null;
		int row = (int) (my - y) / cellHeight();
		int columns = row < 2 ? 3 : 2;
		int offset = (int) (mx - x) - (ACTION_INNER % columns) / 2;
		int column = offset / (ACTION_INNER / columns);
		if (offset < 0 || column >= columns) return null;
		return actions().get((row < 2 ? row * 3 : 6 + (row - 2) * 2) + column);
	}

	private void perform(Action action) {
		history.commit();
		if (!available(action)) return;
		var hud = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		var members = selection.members;
		switch (action) {
			case UNDO, REDO -> {
				boolean redo = action == Action.REDO;
				history.step(redo);
				if (settings != null && !selection.members.contains(settings.widget())) settings = null;
				notice(redo ? "Redone" : "Undone");
				return;
			}
			case COPY -> {
				clipboard = ConfigManager.widgetStyle(members.getFirst());
				notice("Style copied");
				return;
			}
			case SIZE -> { resolution = new HudResolutionPreview(); return; }
			case PREVIEW -> { previewData = !previewData; return; }
			default -> {}
		}
		history.begin();
		switch (action) {
			case LEFT, CENTER, RIGHT, TOP, MIDDLE, BOTTOM ->
					selection.align(action.ordinal() < 3, action.ordinal() % 3, width, height);
			case SPACE_X, SPACE_Y -> notice(selection.distribute(action == Action.SPACE_X, width, height));
			case LOCK -> {
				boolean lock = members.stream().noneMatch(HudWidget::isLayoutLocked);
				for (HudWidget w : members) if (w.isLayoutLocked() != lock) w.toggleLayoutLocked();
			}
			case HIDE -> {
				members.forEach(HudWidget::hide);
				if (!showAll) members.clear();
			}
			case RESET -> members.getFirst().resetPosition();
			case GRID -> hud.editorGrid.toggle();
			case GUIDES -> hud.editorSafeAreas.toggle();
			case GROUP, UNGROUP -> {
				selection.group(action == Action.UNGROUP);
				notice(action == Action.GROUP ? "Grouped" : "Ungrouped");
			}
			case PASTE -> {
				for (HudWidget w : members) ConfigManager.applyWidgetStyle(w, clipboard);
				notice("Style applied");
			}
			case DUPLICATE -> {
				HudWidget copy = manager.duplicate(members.getFirst(), width, height);
				if (copy != null) {
					selection.select(copy, false);
					UnluckyClient.INSTANCE.config.save();
				}
			}
			default -> {}
		}
		history.commit();
	}

	private static int panelRow() { return MenuPanel.metric(MenuPanel.ROW, 12); }
	/** The widget list starts this far below the panel's top edge. */
	private static int panelTop() { return MenuPanel.metric(MenuPanel.HEADER + 1, 15); }
	private static int panelBottom() { return MenuPanel.metric(1, 4); }

	/** Panel height shrinks to fit the widget count (capped at PANEL_H). */
	private int panelHeight() {
		if (collapsed) return MenuPanel.metric(MenuPanel.HEADER + 1, 15);
		return Math.min(panelTop() + panelBottom() + MenuPanel.metric(0, 2) + manager.widgets().size() * panelRow(), Math.min(PANEL_H, height - 46));
	}

	private void drawPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (panelX == Integer.MIN_VALUE) {
			panelX = (g.guiWidth() - PANEL_W) / 2;
			panelY = (g.guiHeight() - panelHeight()) / 2;
		}
		panelX = Math.clamp(panelX, 2, Math.max(2, actionX() - PANEL_W - 4));
		panelY = Math.clamp(panelY, 25, Math.max(25, height - panelHeight() - 20));
		panelScroll = Math.clamp(panelScroll, 0, Math.max(0, manager.widgets().size() * panelRow() - panelHeight() + panelTop() + panelBottom()));
		var widgets = UnluckyClient.INSTANCE.hud.widgets();
		int height = panelHeight();
		if (ClickGuiPalette.future()) {
			MenuPanel.future(g, panelX, panelY, PANEL_W, height, MenuPanel.HEADER, false);
		} else {
			Render2D.roundedRect(g, panelX, panelY, PANEL_W, height, 4, 0xF014141A);
			g.outline(panelX, panelY, PANEL_W, height, ColorUtil.withAlpha(ClickGuiPalette.accent1(), 160));
		}
		int accent = ClickGuiPalette.accent1();
		int activeTab = ClickGuiPalette.future() ? Theme.text : accent;
		if (ClickGuiPalette.future()) {
			MenuPanel.title(g, panelX, panelY, PANEL_W, "HUD", null);
			headerCell(g, 46, 43, "Active", !showAll, mouseX, mouseY);
			headerCell(g, 89, 25, "All", showAll, mouseX, mouseY);
			headerCell(g, 114, 17, collapsed ? "+" : "-", false, mouseX, mouseY);
		} else {
			Render2D.text(g, "HUD", panelX + 6, panelY + 4, accent);
			Render2D.textNoShadow(g, "Active", panelX + 51, panelY + 4, showAll ? ClickGuiPalette.headerDim() : accent);
			Render2D.textNoShadow(g, "All", panelX + 94, panelY + 4, showAll ? accent : ClickGuiPalette.headerDim());
			Render2D.textNoShadow(g, collapsed ? "+" : "-", panelX + 120, panelY + 4, Theme.text);
		}
		if (collapsed) return;

		int listTop = panelY + panelTop();
		int listHeight = height - panelTop() - panelBottom();
		g.enableScissor(panelX, listTop, panelX + PANEL_W, listTop + listHeight);
		int rowY = listTop - panelScroll;
		for (HudWidget widget : widgets) {
			if (rowY + panelRow() >= listTop && rowY <= listTop + listHeight && ClickGuiPalette.future()) {
				// a shown widget is filled like an enabled module
				boolean hover = mouseY >= listTop && mouseY < listTop + listHeight
						&& Render2D.hovered(mouseX, mouseY, panelX + 1, rowY, PANEL_W - 2, panelRow());
				MenuPanel.row(g, panelX, rowY, PANEL_W, panelRow(), widget.isVisible(), hover);
				if (selection.members.contains(widget)) {
					Render2D.rect(g, panelX + 1, rowY, 2, panelRow() - 1, Theme.text);
				}
				ScrollingText.draw(g, widget.getDisplayName(), panelX + 5, rowY + 3, PANEL_W - 12,
						MenuPanel.rowText(widget.isVisible(), hover));
			} else if (rowY + panelRow() >= listTop && rowY <= listTop + listHeight) {
				if (Render2D.hovered(mouseX, mouseY, panelX + 2, rowY, PANEL_W - 8, panelRow())) {
					g.fill(panelX + 2, rowY, panelX + PANEL_W - 6, rowY + panelRow(), 0x30FFFFFF);
				}
				if (selection.members.contains(widget)) {
					Render2D.rect(g, panelX + 2, rowY + 1, 2, panelRow() - 2, ClickGuiPalette.accent1());
				}
				ScrollingText.draw(g, widget.getDisplayName(), panelX + 6, rowY + 2, PANEL_W - 14,
						widget.isVisible() ? ClickGuiPalette.accent1() : Theme.textDim);
			}
			rowY += panelRow();
		}
		g.disableScissor();

		int contentHeight = widgets.size() * panelRow();
		if (ClickGuiPalette.future()) {
			MenuPanel.scrollbar(g, panelX + PANEL_W, listTop, listHeight, contentHeight, panelScroll, 0);
		} else if (contentHeight > listHeight) {
			int barHeight = Math.max(listHeight * listHeight / contentHeight, 10);
			int barY = listTop + (listHeight - barHeight) * panelScroll / (contentHeight - listHeight);
			Render2D.rect(g, panelX + PANEL_W - 4, listTop, 2, listHeight, 0x40FFFFFF);
			Render2D.rect(g, panelX + PANEL_W - 4, barY, 2, barHeight, ClickGuiPalette.accent1());
		}
	}

	/** A control inside the title bar; what is active is drawn in full white. */
	private void headerCell(GuiGraphicsExtractor g, int offset, int w, String label, boolean active, int mouseX, int mouseY) {
		int x = panelX + offset;
		boolean hover = Render2D.hovered(mouseX, mouseY, x, panelY, w, panelTop());
		Render2D.rect(g, x, panelY + 1, 1, MenuPanel.HEADER - 1, FuturePalette.seam(150));
		if (active || hover) Render2D.rect(g, x + 1, panelY + 1, w - 1, MenuPanel.HEADER - 1, ColorUtil.withAlpha(Theme.text, active ? 32 : 18));
		Render2D.textNoShadow(g, label, x + (w + 1 - Render2D.width(label)) / 2, panelY + 2,
				active || hover ? Theme.text : ClickGuiPalette.headerDim());
	}

	/** Left = toggle the widget, right = its settings popup, title strip drags. */
	private boolean panelClicked(double mx, double my, int button, boolean shift) {
		if (!Render2D.hovered(mx, my, panelX, panelY, PANEL_W, panelHeight())) {
			return false;
		}
		if (my < panelY + panelTop()) {
			if (button == InputConstants.MOUSE_BUTTON_LEFT) {
				double offset = mx - panelX;
				if (offset >= 114) collapsed = !collapsed;
				else if (offset >= 46) showAll = offset >= 89;
				else {
					draggingPanel = true;
					panelDragX = (int) offset;
					panelDragY = (int) my - panelY;
				}
			}
			return true;
		}
		var widgets = UnluckyClient.INSTANCE.hud.widgets();
		int index = ((int) my - panelY - panelTop() + panelScroll) / panelRow();
		if (index >= 0 && index < widgets.size()) {
			HudWidget widget = widgets.get(index);
			if (button == InputConstants.MOUSE_BUTTON_LEFT) {
				selection.select(widget, shift);
				if (!shift && widget.toggle() != null) {
					history.begin();
					widget.toggle().toggle();
					if (!showAll && !widget.isVisible()) selection.members.clear();
					history.commit();
				}
			} else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
				showPanel(widget);
			}
		}
		return true;
	}

	private void showPanel(HudWidget widget) {
		selection.select(widget, false);
		int right = width - HudSettingsPanel.WIDTH - 8;
		int x = widget.getX() + widget.getWidth() / 2 < width / 2 ? right : 8;
		settings = new HudSettingsPanel(widget, x, Math.max(8, (height - 232) / 2));
	}

	private int[] snappedPosition(int x, int y, HudSelection.Box box) {
		snapGuideX = -1;
		snapGuideY = -1;
		if (precisePlacement()) return new int[]{x, y};
		var hud = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		if (hud.editorGrid.get()) {
			x = Math.round(x / 16.0f) * 16;
			y = Math.round(y / 16.0f) * 16;
		}
		int threshold = 10; // comfortably catches an edge after the 16px grid rounds it
		// Snap to the same gap the HUD actually renders at, so an edge-snapped widget
		// does not jump once the screen padding is changed.
		int snapMargin = hud.screenPadding.getInt();
		int left = snapMargin;
		int right = width - box.width - snapMargin;
		int centered = (width - box.width) / 2;
		if (Math.abs(x - left) <= threshold) { x = left; snapGuideX = snapMargin; }
		else if (Math.abs(x - right) <= threshold) { x = right; snapGuideX = width - snapMargin; }
		else if (Math.abs(x - centered) <= threshold) { x = centered; snapGuideX = width / 2; }
		int top = snapMargin;
		int bottom = height - box.height - snapMargin;
		int middle = (height - box.height) / 2;
		if (Math.abs(y - top) <= threshold) { y = top; snapGuideY = snapMargin; }
		else if (Math.abs(y - bottom) <= threshold) { y = bottom; snapGuideY = height - snapMargin; }
		else if (Math.abs(y - middle) <= threshold) { y = middle; snapGuideY = height / 2; }
		return new int[]{Math.clamp(x, 0, Math.max(0, width - box.width)),
				Math.clamp(y, 0, Math.max(0, height - box.height))};
	}

	private boolean precisePlacement() {
		// 26.3 moved off GLFW: InputConstants asks SDL directly and no longer needs
		// the window handle, so the old glfwGetKey(handle, key) pair collapses to this.
		return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
				|| InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		history.commit();
		double x = event.x(), y = event.y();
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		if (resolution != null) {
			if (left && !resolution.click(x, y, width)) resolution = null;
			return true;
		}
		if (settings != null) {
			if (settings.contains(x, y)) {
				history.begin();
				settings.click(x, y, event.button());
				if (settings.closed()) settings = null;
			} else settings = null;
			return true;
		}
		if (!toolsHidden) {
			boolean future = FutureClickGuiToolbar.isSelected();
			int button = future ? FutureClickGuiToolbar.buttonAt(x, y, width, height)
					: ClickGuiToolbar.buttonAt(x, y, width);
			if (button >= 0) {
				if (left && button != (future ? FutureClickGuiToolbar.HUD_EDITOR : ClickGuiToolbar.HUD_EDITOR)) {
					if (future) FutureClickGuiToolbar.activate(button, parent);
					else ClickGuiToolbar.activate(button, parent);
				}
				return true;
			}
			if (Render2D.hovered(x, y, actionX(), actionY(), ACTION_W, actionHeight())) {
				Action action = actionAt(x, y);
				if (left && action != null) perform(action);
				return true;
			}
			if (panelClicked(x, y, event.button(), event.hasShiftDown())) return true;
		}

		// The last painted widget is the one the cursor actually sees.
		for (HudWidget widget : canvas.reversed()) {
			if (!Render2D.hovered(x, y, widget.getX() - 2, widget.getY() - 2, widget.getWidth() + 4, widget.getHeight() + 4)) continue;
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				showPanel(widget);
			} else if (left && event.hasShiftDown()) {
				selection.select(widget, true);
			} else if (left) {
				if (!selection.members.contains(widget)) selection.select(widget, false);
				pressed = widget;
				moved = false;
				dragging = new HudSelection.Box(selection.members, width, height);
				dragOffsetX = (int) x - dragging.x;
				dragOffsetY = (int) y - dragging.y;
			}
			return true;
		}
		if (!left) return super.mouseClicked(event, doubleClick);
		selecting = true;
		additive = event.hasShiftDown();
		selectX = (int) x;
		selectY = (int) y;
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (resolution != null || selecting) return true;
		if (settings != null) {
			settings.drag(event.x(), event.y());
			return true;
		}
		if (draggingPanel) {
			panelX = Math.clamp((int) event.x() - panelDragX, 0, Math.max(width - PANEL_W, 0));
			panelY = Math.clamp((int) event.y() - panelDragY, 0, Math.max(height - panelHeight(), 0));
			return true;
		}
		if (dragging != null) {
			if (!moved) {
				if (dragging.locked) notice("Unlock the selection first");
				else history.begin();
				moved = true;
			}
			if (!dragging.locked) {
				int[] position = snappedPosition((int) event.x() - dragOffsetX, (int) event.y() - dragOffsetY, dragging);
				dragging.move(position[0], position[1], width, height);
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (selecting) selection.rectangle(canvas, selectX, selectY, (int) event.x(), (int) event.y(), additive);
			if (pressed != null && !moved) selection.select(pressed, false);
			dragging = null;
			pressed = null;
			selecting = draggingPanel = false;
			snapGuideX = snapGuideY = -1;
		}
		if (settings != null) settings.release();
		history.commit();
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (resolution != null) {
			if (scrollY != 0) resolution.cycle(scrollY > 0 ? -1 : 1);
			return true;
		}
		if (settings != null) {
			if (settings.contains(mouseX, mouseY)) settings.scroll(mouseX, mouseY, scrollY);
			return true;
		}
		if (!toolsHidden && !collapsed && Render2D.hovered(mouseX, mouseY, panelX, panelY, PANEL_W, panelHeight())) {
			int listHeight = panelHeight() - panelTop() - panelBottom();
			int max = Math.max(UnluckyClient.INSTANCE.hud.widgets().size() * panelRow() - listHeight, 0);
			panelScroll = Math.clamp(panelScroll - (int) (scrollY * MenuPanel.metric(20, 18)), 0, max);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (settings == null) return super.charTyped(event);
		history.begin();
		boolean handled = settings.type(event);
		history.commit();
		return handled || super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (resolution != null) {
			if (!resolution.key(key)) resolution = null;
			return true;
		}
		if (dragging != null || selecting || draggingPanel) return true;
		if (event.hasControlDown()) {
			Action shortcut = switch (key) {
				case InputConstants.KEY_Z -> event.hasShiftDown() ? Action.REDO : Action.UNDO;
				case InputConstants.KEY_Y -> Action.REDO;
				case InputConstants.KEY_G -> event.hasShiftDown() ? Action.UNGROUP : Action.GROUP;
				case InputConstants.KEY_C -> Action.COPY;
				case InputConstants.KEY_V -> Action.PASTE;
				default -> null;
			};
			if (shortcut != null && (settings == null || shortcut == Action.UNDO || shortcut == Action.REDO)) {
				perform(shortcut);
				return true;
			}
		}
		if (settings != null) {
			history.begin();
			boolean handled = settings.key(event);
			history.commit();
			if (settings.closed()) settings = null;
			if (handled) return true;
		} else if (key == InputConstants.KEY_TAB) {
			toolsHidden = !toolsHidden;
			return true;
		} else if (key == InputConstants.KEY_R && !event.hasControlDown()) {
			perform(Action.SIZE);
			return true;
		} else if (key == InputConstants.KEY_ESCAPE && toolsHidden) {
			toolsHidden = false;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		HudManager.setPreviewData(false);
		UnluckyClient.INSTANCE.config.save();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
