package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.FrameBlur;
import unlucky.utility.client.gui.chests.ChestPanel;
import unlucky.utility.client.gui.clickgui.FuturePanelLayout.Box;
import unlucky.utility.client.gui.seeds.SeedPanel;
import unlucky.utility.client.gui.clickgui.component.BindComponent;
import unlucky.utility.client.gui.clickgui.component.GuiComponent;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.Keys;

/**
 * Classic Future-inspired ClickGUI. It deliberately does not share layout code
 * with {@link ClickGuiScreen}: Future's identity is all categories visible at
 * once, whereas Skeet is a resizable, tabbed window. Both screens consume the
 * same settings and components, so their behaviour cannot drift apart.
 */
public class FutureClickGuiScreen extends SettingsScreen implements BlursBackground {
	/* Future's original columns are compact 100x12 GUI-pixel controls. */
	private static final int MARGIN = 2;
	private static final int GAP = 2;
	private static final int PANEL_W = 100;
	private static final int MIN_W = 96;
	private static final int HEADER_H = 12;
	private static final int ROW_H = 14;
	private static final int PANEL_TOP = 2;
	private static final int PANEL_BOTTOM = 4;
	private static final int MIN_LIST_HEIGHT = HEADER_H + 2 + ROW_H;
	/** The model viewport pinned under the Preview panel's header, above its module rows. */
	private static final int PREVIEW_H = 120;
	/** The Character / Blocks switch under the Preview header. */
	private static final int SCENE_H = 12;
	private static final int MIN_SCENE_HEIGHT = 36;
	private static final int MIN_PREVIEW_HEIGHT = MIN_LIST_HEIGHT + SCENE_H + MIN_SCENE_HEIGHT;
	private static final String[] PREVIEW_SCENES = {"Character", "Blocks"};
	/** Which Preview scene is showing; remembered across opens like the panel positions. */
	private static boolean previewBlocks;
	/** Preview panel at two columns' width, with a taller viewport to match; saved with the layout. */
	private static boolean previewWide = true;
	private static final int PREVIEW_WIDE_H = 180;
	/** Chests panel at three columns' width with its 3D scene, or one with just the list; saved with the layout. */
	private static boolean chestsWide = true;
	/** Seed Finder at three columns' width with its map, or one with just the controls; saved with the layout. */
	private static boolean seedsWide = true;
	/* v5 discards older layouts so everyone picks up the corner-pinned Preview and Chests. */
	private static final int LAYOUT_VERSION = 5;
	/** Classic GUIs are arranged by the player, not reflowed into a fixed dashboard. */
	private static final Map<Category, Position> POSITIONS = new EnumMap<>(Category.class);
	private static Position searchPosition;
	private static Position previewPosition;
	private static Position chestsPosition;
	private static Position seedsPosition;
	/*
	 * Future is glass over the game, not a modal dialog.  The stock GUI blur API
	 * is deliberately frame-wide (it has no clipped/per-rectangle variant), so
	 * using it here made every pixel behind the ClickGUI blurry.  Keep the world
	 * sharp and let these translucent layers provide the Future look instead.
	 */
	/* Matches Future's visible "Window Alpha 121" backdrop setting. */
	private static final int FUTURE_WINDOW_ALPHA = 121;
	private static final int FUTURE_PANEL_ALPHA = 153;

	private final Screen parent;
	private final GuiMotion openAnim = new GuiMotion(115, 0);
	private final Map<Category, FuturePanel> panels = new EnumMap<>(Category.class);
	private FutureSearchPanel searchPanel;
	/** A live model with the render modules that change its look — Future's Preview tab. */
	private FuturePanel previewPanel;
	private final FutureChestsPanel chestsPanel = new FutureChestsPanel();
	private boolean draggingChestsPanel;
	private final FutureSeedsPanel seedsPanel = new FutureSeedsPanel();
	private boolean draggingSeedsPanel;
	private String hoveredDescription;
	private FuturePanel draggingPanel;
	private boolean draggingSearchPanel;
	private int dragOffsetX, dragOffsetY;

	public FutureClickGuiScreen() {
		this(null);
	}

	public FutureClickGuiScreen(Screen parent) {
		super(Component.literal("Future ClickGUI"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		TextBox.acceptTyping(this); // SDL only sends typed characters on request
		panels.clear();
		ensureDefaultPositions();
		for (Category category : Category.values()) {
			panels.put(category, new FuturePanel(category, UnluckyClient.INSTANCE.modules.byCategory(category), null));
		}
		searchPanel = new FutureSearchPanel();
		List<Module> previewModules = new ArrayList<>();
		for (Class<? extends Module> type : RenderPreview.MODULES) {
			previewModules.add(UnluckyClient.INSTANCE.modules.get(type));
		}
		List<Module> blockModules = new ArrayList<>();
		for (Class<? extends Module> type : BlockScene.MODULES) {
			blockModules.add(UnluckyClient.INSTANCE.modules.get(type));
		}
		previewPanel = new FuturePanel(null, previewModules, new RenderPreview(null, 25.0f))
				.withBlocks(blockModules, new BlockScene());
		chestsPanel.content.open();
		seedsPanel.content.open();
	}

	/** Shows the Preview panel's block scene or character. Used by screen tests. */
	public static void selectPreviewScene(boolean blocks) {
		previewBlocks = blocks;
	}

	/** Every draggable module panel: the categories, then Preview. */
	private List<FuturePanel> allPanels() {
		List<FuturePanel> all = new ArrayList<>(panels.values());
		all.add(previewPanel);
		return all;
	}

	private void ensureDefaultPositions() {
		int available = width - MARGIN * 2 - GAP * (Category.values().length - 1);
		int panelWidth = Math.max(MIN_W, Math.min(PANEL_W, available / Category.values().length));
		// Future starts its strip at the top-left rather than centering it.
		int x = MARGIN;
		for (Category category : Category.values()) {
			POSITIONS.putIfAbsent(category, new Position(x, PANEL_TOP));
			x += panelWidth + GAP;
		}
		if (searchPosition == null) searchPosition = new Position(x, PANEL_TOP);
		x += panelWidth + GAP;
		// Preview pins to the top-right corner, two columns wide when that clears the strip
		if (previewPosition == null) {
			previewWide = x + 2 * PANEL_W + GAP + MARGIN <= width;
			int previewWidth = previewWide ? 2 * PANEL_W + GAP : PANEL_W;
			previewPosition = new Position(Math.max(x, width - previewWidth - MARGIN), PANEL_TOP);
		}
		// and Chests sits in the bottom-right corner under it
		if (chestsPosition == null) {
			int chestsWidth = chestsWide ? 3 * PANEL_W + 2 * GAP : PANEL_W;
			int chestsHeight = chestsWide ? FutureChestsPanel.WIDE_H : FutureChestsPanel.NARROW_H;
			chestsPosition = new Position(width - chestsWidth - MARGIN, height - PANEL_BOTTOM - chestsHeight);
		}
		// Seed Finder goes left of Chests, folded when the map would not fit there
		if (seedsPosition == null) {
			int chestsHeight = chestsWide ? FutureChestsPanel.WIDE_H : FutureChestsPanel.NARROW_H;
			int wide = 3 * PANEL_W + 2 * GAP;
			seedsWide = chestsPosition.x - GAP - wide >= 0;
			int left = chestsPosition.x - GAP - (seedsWide ? wide : PANEL_W);
			if (left < 0) { // Chests was dragged to the left edge: take its other side
				left = chestsPosition.x + (chestsWide ? wide : PANEL_W) + GAP;
			}
			int seedsHeight = seedsWide ? FutureSeedsPanel.WIDE_H : FutureSeedsPanel.NARROW_H;
			seedsPosition = new Position(left, Math.max(0, chestsPosition.y + chestsHeight - seedsHeight));
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		GuiMotion.beginFrame();
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float partialTick = g.partialTicks();
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		// The GuiRenderer mixin converts this stock full-frame blur into the
		// registered panel rectangles before this screen is composited.
		if (theme != null && theme.blur.get() && FrameBlur.claim(g)) {
			FuturePanelBlur.beginFrame();
		}
		// Future keeps its distinct full-screen black shade over the sharp world.
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), ColorUtil.withAlpha(0xFF000000, Math.round(FUTURE_WINDOW_ALPHA * openAnim.toward(1))));
	}

	/** Use the actual, clamped panel rectangles, including the expanded search width.
	 * Reserve all the tops first so drawing order cannot change a list's limit. */
	private void layoutPanels() {
		chestsPanel.setBounds(width, height);
		seedsPanel.setBounds(width, height);
		searchPanel.setBounds(searchPosition.x, searchPosition.y, PANEL_W, width, height);
		if (arrange(false)) return;

		// At very small GUI sizes the two tools can fill the entire screen. Give
		// their item lists less height first, retaining the controls and map.
		chestsPanel.height = Math.min(chestsPanel.height, 134);
		seedsPanel.height = Math.min(seedsPanel.height, 160);
		chestsPanel.y = Math.clamp(chestsPosition.y, 0, Math.max(0, height - PANEL_BOTTOM - chestsPanel.height));
		seedsPanel.y = Math.clamp(seedsPosition.y, 0, Math.max(0, height - PANEL_BOTTOM - seedsPanel.height));
		if (arrange(false)) return;
		// Last resort for cramped windows. The saved wide modes are unchanged.
		int compactWidth = Math.clamp((width - 32 - 3 * GAP) / 4, MIN_W, PANEL_W);
		chestsPanel.width = seedsPanel.width = compactWidth;
		chestsPanel.x = width - 32 - compactWidth;
		seedsPanel.x = chestsPanel.x - GAP - compactWidth;
		chestsPanel.y = height - PANEL_BOTTOM - chestsPanel.height;
		seedsPanel.y = height - PANEL_BOTTOM - seedsPanel.height;
		if (!arrange(true)) compactLayout();
	}

	// Minecraft's smallest GUI is 320 x 240. In that case three short columns
	// can still show every title and at least one scrollable row per list.
	private void compactLayout() {
		int right = width - 32;
		int w = Math.min(PANEL_W, (right - MARGIN - 2 * GAP) / 3);
		chestsPanel.width = seedsPanel.width = w;
		int middle = right - 2 * w - GAP;
		int bottom = height - PANEL_BOTTOM;
		int step = MIN_LIST_HEIGHT + FuturePanelLayout.GAP;
		int top = bottom - 156 - step;
		seedsPanel.x = middle;
		seedsPanel.y = bottom - 156;
		seedsPanel.height = 156;
		chestsPanel.x = right - w;
		searchPanel.width = Math.min(searchPanel.width, right - middle);
		searchPanel.fit(new Box(middle, 0, searchPanel.width, 0), top - FuturePanelLayout.GAP);
		int leftCount = panels.size() - 2;
		int previewH = bottom - leftCount * step;
		previewPanel.slot = new Box(MARGIN, 0, w, previewH);
		previewPanel.fit(previewH);
		int i = 0;
		for (FuturePanel panel : panels.values()) {
			int x = i < leftCount ? MARGIN : i == leftCount ? middle : right - w;
			int y = i < leftCount ? previewH + FuturePanelLayout.GAP + i * step : top;
			int h = (i < leftCount ? y + step : i == leftCount ? seedsPanel.y : chestsPanel.y) - y - FuturePanelLayout.GAP;
			panel.slot = new Box(x, y, w, h);
			panel.fit(h);
			i++;
		}
	}

	private boolean arrange(boolean compact) {
		int column = compact ? chestsPanel.width : PANEL_W;
		var layout = new FuturePanelLayout(width, height - PANEL_BOTTOM);
		layout.reserve(FutureClickGuiToolbar.bounds(width, height));
		Box chests = layout.place(chestsPanel.x, chestsPanel.y, chestsPanel.width, chestsPanel.height);
		Box seeds = layout.place(seedsPanel.x, seedsPanel.y, seedsPanel.width, seedsPanel.height);
		if (chests == null || seeds == null) return false;
		int searchWidth = compact && searchPanel.active() ? 2 * column + GAP : searchPanel.width;
		Box search = layout.place(searchPanel.x, searchPanel.y, searchWidth,
				MIN_LIST_HEIGHT + (searchPanel.active() ? 45 : 0));
		if (search == null) return false;
		int previewW = previewWide && !compact ? 2 * PANEL_W + GAP : column;
		Box preview = layout.place(previewPosition.x, previewPosition.y, previewW, MIN_PREVIEW_HEIGHT);
		if (preview == null) return false;
		for (var entry : panels.entrySet()) {
			Position pos = POSITIONS.get(entry.getKey());
			Box slot = layout.place(pos.x, pos.y, column, MIN_LIST_HEIGHT);
			if (slot == null) return false;
			entry.getValue().slot = slot;
		}
		chestsPanel.x = chests.x();
		chestsPanel.y = chests.y();
		seedsPanel.x = seeds.x();
		seedsPanel.y = seeds.y();
		searchPanel.fit(search, layout.available(search));
		previewPanel.slot = preview;
		previewPanel.fit(layout.available(preview));
		for (FuturePanel panel : panels.values()) panel.fit(layout.available(panel.slot));
		return true;
	}

	/** Visible bounds after clamping and collision resolution, independent of the saved position. */
	public ScreenRectangle seedPanelBounds() {
		return new ScreenRectangle(seedsPanel.x, seedsPanel.y, seedsPanel.width, seedsPanel.height);
	}

	Box searchBounds() {
		return new Box(searchPanel.x, searchPanel.y, searchPanel.width, searchPanel.height);
	}

	Box categoryBounds(Category category) {
		FuturePanel panel = panels.get(category);
		return new Box(panel.x, panel.y, panel.width, panel.height);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		hoveredDescription = null;
		layoutPanels();
		for (FuturePanel panel : allPanels()) {
			panel.render(g, mouseX, mouseY);
			if (panel.hoveredModuleDescription != null) hoveredDescription = panel.hoveredModuleDescription;
		}
		chestsPanel.render(g, mouseX, mouseY);
		seedsPanel.render(g, mouseX, mouseY);
		searchPanel.render(g, mouseX, mouseY);
		if (searchPanel.contains(mouseX, mouseY)) {
			hoveredDescription = searchPanel.hoveredModuleDescription;
		}
		String toolbarLabel = FutureClickGuiToolbar.draw(g, mouseX, mouseY, width, height,
				FutureClickGuiToolbar.CLICKGUI);

		if (hoveredDescription != null && !BlockPickerPopup.isOpen() && !MobPickerPopup.isOpen()
				&& !ItemPickerPopup.isOpen() && !BrewQueuePopup.isOpen() && !PatternPopup.isOpen() && !AreaPopup.isOpen()) {
			drawTooltip(g, hoveredDescription, mouseX, mouseY);
		}
		BlockPickerPopup.render(g, mouseX, mouseY);
		MobPickerPopup.render(g, mouseX, mouseY);
		ItemPickerPopup.render(g, mouseX, mouseY);
		BrewQueuePopup.render(g, mouseX, mouseY);
		PatternPopup.render(g, mouseX, mouseY);
		drawNotice(g);
		AreaPopup.render(g, mouseX, mouseY);
		if (toolbarLabel != null && !BlockPickerPopup.isOpen() && !MobPickerPopup.isOpen()
				&& !ItemPickerPopup.isOpen() && !BrewQueuePopup.isOpen() && !PatternPopup.isOpen() && !AreaPopup.isOpen()) {
			FutureClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
		}
	}

	private void drawTooltip(GuiGraphicsExtractor g, String text, int mouseX, int mouseY) {
		int w = Render2D.width(text);
		int x = mouseX + 10;
		if (x + w + 6 > width) x = mouseX - w - 12;
		x = Math.clamp(x, 3, Math.max(3, width - w - 3));
		mouseY = Math.clamp(mouseY < 26 ? mouseY + 17 : mouseY - 18, 7, Math.max(7, height - 8));
		Render2D.rect(g, x - 3, mouseY - 7, w + 6, 15, FuturePalette.chromeSurface(208));
		g.outline(x - 3, mouseY - 7, w + 6, 15, ColorUtil.withAlpha(FuturePalette.accent(), 212));
		Render2D.textNoShadow(g, text, x, mouseY - 4, 0xFFF2E8E8);
	}

	private static int futureColor() {
		return FuturePalette.accent();
	}

	/**
	 * The important part of the Future look: this is smoky, translucent glass,
	 * not an accent rectangle behind every row. It follows the configured
	 * Future hue at a deliberately dark, low-saturation value so disabled rows
	 * remain readable rather than looking like opaque plastic.
	 */
	private static int futurePanelBody() {
		return FuturePalette.panelSurface(FUTURE_PANEL_ALPHA);
	}

	/** The reference uses the raw accent at a translucent 44% for enabled rows. */
	private static int futureEnabledFill(int accent) {
		return ColorUtil.withAlpha(accent, 112);
	}

	@Override
	protected boolean scroll(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (BlockPickerPopup.mouseScrolled(scrollY, height) || MobPickerPopup.mouseScrolled(scrollY)
				|| BrewQueuePopup.mouseScrolled(scrollY) || ItemPickerPopup.mouseScrolled(scrollY)
				|| PatternPopup.mouseScrolled(scrollY) || AreaPopup.mouseScrolled(scrollY)) return true;
		if (searchPanel.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		if (seedsPanel.content.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		if (chestsPanel.content.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		for (FuturePanel panel : allPanels()) {
			if (panel.mouseScrolled(mouseX, mouseY, scrollY)) return true;
		}
		return true;
	}

	@Override
	protected boolean click(MouseButtonEvent event, boolean doubleClick) {
		double x = event.x(), y = event.y();
		int toolbarButton = FutureClickGuiToolbar.buttonAt(x, y, width, height);
		if (toolbarButton >= 0) {
			if (toolbarButton == FutureClickGuiToolbar.CLOSE) {
				onClose();
			} else if (toolbarButton != FutureClickGuiToolbar.CLICKGUI) {
				FutureClickGuiToolbar.activate(toolbarButton, parent);
			}
			return true;
		}
		if (BlockPickerPopup.mouseClicked(null, x, y, event.button(), width, height)
				|| MobPickerPopup.mouseClicked(x, y, event.button(), width, height)
				|| BrewQueuePopup.mouseClicked(x, y, event.button(), width, height)
				|| PatternPopup.mouseClicked(x, y, event.button(), width, height)
				|| AreaPopup.mouseClicked(x, y, event.button(), width, height)
				|| ItemPickerPopup.mouseClicked(x, y, event.button(), width, height)) return true;
		if (searchPanel.contains(x, y)) {
			seedsPanel.content.unfocus();
			chestsPanel.content.unfocus();
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && searchPanel.headerHovered(x, y)) {
				searchPanel.unfocus();
				chestsPanel.content.unfocus();
				draggingSearchPanel = true;
				dragOffsetX = (int) x - searchPanel.x;
				dragOffsetY = (int) y - searchPanel.y;
				return true;
			}
			return searchPanel.mouseClicked(x, y, event.button());
		}
		searchPanel.unfocus();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (seedsPanel.widthToggleHovered(x, y)) {
				seedsWide = !seedsWide;
				return true;
			}
			if (seedsPanel.headerHovered(x, y)) {
				searchPanel.unfocus();
				chestsPanel.content.unfocus();
				seedsPanel.content.unfocus();
				draggingSeedsPanel = true;
				dragOffsetX = (int) x - seedsPanel.x;
				dragOffsetY = (int) y - seedsPanel.y;
				return true;
			}
		}
		// drawn last, so it is asked before anything it may cover; a click elsewhere drops its focus
		if (seedsPanel.content.mouseClicked(x, y, event.button())) {
			searchPanel.unfocus();
			chestsPanel.content.unfocus();
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (previewPanel.widthToggleHovered(x, y)) {
				previewWide = !previewWide;
				return true;
			}
			if (chestsPanel.widthToggleHovered(x, y)) {
				chestsWide = !chestsWide;
				return true;
			}
			if (chestsPanel.headerHovered(x, y)) {
				searchPanel.unfocus();
				chestsPanel.content.unfocus();
				draggingChestsPanel = true;
				dragOffsetX = (int) x - chestsPanel.x;
				dragOffsetY = (int) y - chestsPanel.y;
				return true;
			}
			for (FuturePanel panel : allPanels()) {
				if (panel.headerHovered(x, y)) {
					searchPanel.unfocus();
					chestsPanel.content.unfocus();
					draggingPanel = panel;
					dragOffsetX = (int) x - panel.x;
					dragOffsetY = (int) y - panel.y;
					return true;
				}
			}
		}
		if (chestsPanel.content.mouseClicked(x, y, event.button())) {
			searchPanel.unfocus();
			return true;
		}
		for (FuturePanel panel : allPanels()) {
			if (panel.mouseClicked(x, y, event.button())) return true;
		}
		return false;
	}

	@Override
	protected boolean drag(MouseButtonEvent event, double dragX, double dragY) {
		double x = event.x(), y = event.y();
		if (BlockPickerPopup.mouseDragged(x, y, width, height) || MobPickerPopup.mouseDragged(x, y, width, height)
				|| ItemPickerPopup.mouseDragged(x, y, width, height) || BrewQueuePopup.mouseDragged(x, y, width, height)
				|| PatternPopup.mouseDragged(x, y, width, height)
				|| AreaPopup.mouseDragged(x, y, width, height)) return true;
		if (draggingPanel != null) {
			draggingPanel.moveTo((int) x - dragOffsetX, (int) y - dragOffsetY, width, height);
			return true;
		}
		if (draggingSearchPanel) {
			searchPanel.moveTo((int) x - dragOffsetX, (int) y - dragOffsetY, width, height);
			return true;
		}
		if (draggingChestsPanel) {
			chestsPanel.moveTo((int) x - dragOffsetX, (int) y - dragOffsetY, width, height);
			return true;
		}
		if (draggingSeedsPanel) {
			seedsPanel.moveTo((int) x - dragOffsetX, (int) y - dragOffsetY, width, height);
			return true;
		}
		if (seedsPanel.content.mouseDragged(x, y)) return true;
		if (chestsPanel.content.mouseDragged(x, y)) return true;
		searchPanel.mouseDragged(x, y);
		for (FuturePanel panel : allPanels()) panel.mouseDragged(x, y);
		return true;
	}

	@Override
	protected boolean release(MouseButtonEvent event) {
		BlockPickerPopup.mouseReleased();
		MobPickerPopup.mouseReleased();
		ItemPickerPopup.mouseReleased();
		BrewQueuePopup.mouseReleased();
		PatternPopup.mouseReleased();
		AreaPopup.mouseReleased();
		draggingPanel = null;
		draggingSearchPanel = false;
		draggingChestsPanel = false;
		draggingSeedsPanel = false;
		seedsPanel.content.mouseReleased();
		chestsPanel.content.mouseReleased(event.x(), event.y());
		searchPanel.mouseReleased();
		for (FuturePanel panel : allPanels()) panel.mouseReleased();
		return false;
	}

	@Override
	protected boolean type(CharacterEvent event) {
		if (BlockPickerPopup.isOpen()) return BlockPickerPopup.charTyped(event);
		if (ItemPickerPopup.isOpen()) return ItemPickerPopup.charTyped(event);
		if (BrewQueuePopup.isOpen()) return BrewQueuePopup.charTyped(event);
		if (seedsPanel.content.charTyped(event)) return true;
		if (chestsPanel.content.charTyped(event)) return true;
		if (searchPanel.charTyped(event)) return true;
		for (FuturePanel panel : allPanels()) if (panel.charTyped(event)) return true;
		return BindComponent.recentlyBound();
	}

	@Override
	protected boolean key(KeyEvent event) {
		if (BlockPickerPopup.isOpen()) {
			if (BlockPickerPopup.keyPressed(event)) return true;
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) BlockPickerPopup.close();
			return true;
		}
		if (MobPickerPopup.isOpen() && event.key() == InputConstants.KEY_ESCAPE) { MobPickerPopup.close(); return true; }
		if (ItemPickerPopup.isOpen()) {
			if (ItemPickerPopup.keyPressed(event)) return true;
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) ItemPickerPopup.close();
			return true;
		}
		if (BrewQueuePopup.isOpen()) {
			if (BrewQueuePopup.keyPressed(event)) return true;
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) BrewQueuePopup.close();
			return true;
		}
		if (AreaPopup.isOpen()) {
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) AreaPopup.close();
			return true;
		}
		if (PatternPopup.isOpen()) {
			if (PatternPopup.keyPressed(event)) return true;
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) PatternPopup.close();
			return true;
		}
		if (seedsPanel.content.keyPressed(event)) return true;
		if (chestsPanel.content.keyPressed(event)) return true;
		if (event.key() == InputConstants.KEY_F && event.hasControlDown() && searchPanel.typing()) { searchPanel.focus(); return true; }
		if (searchPanel.keyPressed(event)) return true;
		for (FuturePanel panel : allPanels()) if (panel.keyPressed(event)) return true;
		if (event.key() == InputConstants.KEY_F && event.hasControlDown()) {
			chestsPanel.content.unfocus();
			seedsPanel.content.unfocus();
			searchPanel.focus();
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE
				|| (key != Keys.NONE && key == UnluckyClient.INSTANCE.clickGuiKey)) {
			onClose();
			return true;
		}
		return false;
	}

	/** Used by InventoryMove so focused HEX/RGB and string fields still own WASD. */
	public boolean isTyping() {
		if (BlockPickerPopup.isOpen() || MobPickerPopup.isOpen() || ItemPickerPopup.isOpen() || BrewQueuePopup.isOpen()
				|| PatternPopup.isOpen() || AreaPopup.isOpen()) return true;
		if (searchPanel.typing() || chestsPanel.content.typing() || seedsPanel.content.typing()) return true;
		for (FuturePanel panel : allPanels()) if (panel.typing()) return true;
		return false;
	}

	@Override
	public void onClose() {
		UnluckyClient.INSTANCE.config.save();
		if (parent != null) minecraft.gui.setScreen(parent);
		else super.onClose();
	}

	@Override
	public boolean isPauseScreen() { return false; }

	/** Stored in normal configs and named profiles, exactly like HUD positions. */
	public static JsonObject positionsJson() {
		JsonObject result = new JsonObject();
		result.addProperty("version", LAYOUT_VERSION);
		for (Category category : Category.values()) {
			Position position = POSITIONS.get(category);
			if (position == null) continue;
			JsonObject point = new JsonObject();
			point.addProperty("x", position.x);
			point.addProperty("y", position.y);
			result.add(category.name(), point);
		}
		if (searchPosition != null) {
			JsonObject point = new JsonObject();
			point.addProperty("x", searchPosition.x);
			point.addProperty("y", searchPosition.y);
			result.add("search", point);
		}
		if (previewPosition != null) {
			JsonObject point = new JsonObject();
			point.addProperty("x", previewPosition.x);
			point.addProperty("y", previewPosition.y);
			result.add("preview", point);
		}
		result.addProperty("previewWide", previewWide);
		if (chestsPosition != null) {
			JsonObject point = new JsonObject();
			point.addProperty("x", chestsPosition.x);
			point.addProperty("y", chestsPosition.y);
			result.add("chests", point);
		}
		result.addProperty("chestsWide", chestsWide);
		if (seedsPosition != null) {
			JsonObject point = new JsonObject();
			point.addProperty("x", seedsPosition.x);
			point.addProperty("y", seedsPosition.y);
			result.add("seeds", point);
			result.addProperty("seedsWide", seedsWide);
		}
		return result;
	}

	public static void loadPositions(JsonObject saved) {
		// Older layouts used wide columns and different offsets. Ignore their
		// geometry so the compact Future baseline starts clean.
		if (!saved.has("version") || saved.get("version").getAsInt() != LAYOUT_VERSION) {
			POSITIONS.clear();
			searchPosition = null;
			previewPosition = null;
			chestsPosition = null;
			seedsPosition = null;
			return;
		}
		for (Category category : Category.values()) {
			if (!saved.has(category.name()) || !saved.get(category.name()).isJsonObject()) continue;
			JsonObject point = saved.getAsJsonObject(category.name());
			if (point.has("x") && point.has("y")) {
				POSITIONS.put(category, new Position(point.get("x").getAsInt(), point.get("y").getAsInt()));
			}
		}
		if (saved.has("search") && saved.get("search").isJsonObject()) {
			JsonObject point = saved.getAsJsonObject("search");
			if (point.has("x") && point.has("y")) {
				searchPosition = new Position(point.get("x").getAsInt(), point.get("y").getAsInt());
			}
		}
		previewWide = !saved.has("previewWide") || saved.get("previewWide").getAsBoolean();
		chestsWide = !saved.has("chestsWide") || saved.get("chestsWide").getAsBoolean();
		// absent from layouts saved before Seed Finder existed; ensureDefaultPositions places it then
		if (saved.has("seeds") && saved.get("seeds").isJsonObject()) {
			JsonObject point = saved.getAsJsonObject("seeds");
			if (point.has("x") && point.has("y")) {
				seedsPosition = new Position(point.get("x").getAsInt(), point.get("y").getAsInt());
				seedsWide = !saved.has("seedsWide") || saved.get("seedsWide").getAsBoolean();
			}
		}
		if (saved.has("chests") && saved.get("chests").isJsonObject()) {
			JsonObject point = saved.getAsJsonObject("chests");
			if (point.has("x") && point.has("y")) {
				chestsPosition = new Position(point.get("x").getAsInt(), point.get("y").getAsInt());
			}
		}
		// absent from layouts saved before the Preview panel existed; ensureDefaultPositions fills it
		if (saved.has("preview") && saved.get("preview").isJsonObject()) {
			JsonObject point = saved.getAsJsonObject("preview");
			if (point.has("x") && point.has("y")) {
				previewPosition = new Position(point.get("x").getAsInt(), point.get("y").getAsInt());
			}
		}
	}

	private static final class Position {
		int x, y;
		Position(int x, int y) { this.x = x; this.y = y; }
	}

	/**
	 * ChestManager's records as a Future window: three columns wide with the 3D scene beside the
	 * list, or folded to one column of just the list. The same {@code ><}/{@code <>} switch as
	 * Preview sits where the other panels count their modules.
	 */
	private static final class FutureChestsPanel {
		private static final int WIDE_H = 240;
		private static final int NARROW_H = 250;
		private static final String NARROW = "><", WIDE = "<>";
		final ChestPanel content = new ChestPanel(ChestPanel.Style.FUTURE);
		int x, y, width, height;

		void setBounds(int screenWidth, int screenHeight) {
			width = Math.max(MIN_W, Math.min(chestsWide ? 3 * PANEL_W + 2 * GAP : PANEL_W, screenWidth - 2 * MARGIN));
			// its own size wherever it sits: it stops at the screen's edge rather than shrinking into it,
			// and only a screen too small for it cuts it down
			height = Math.min(chestsWide ? WIDE_H : NARROW_H, Math.max(HEADER_H + 80, screenHeight - PANEL_BOTTOM));
			x = Math.clamp(chestsPosition.x, 0, Math.max(0, screenWidth - width));
			y = Math.clamp(chestsPosition.y, 0, Math.max(0, screenHeight - PANEL_BOTTOM - height));
		}

		void moveTo(int x, int y, int screenWidth, int screenHeight) {
			this.x = Math.clamp(x, 0, Math.max(0, screenWidth - width));
			this.y = Math.clamp(y, 0, Math.max(0, screenHeight - PANEL_BOTTOM - height));
			chestsPosition.x = this.x;
			chestsPosition.y = this.y;
		}

		private String widthToggle() {
			return chestsWide ? NARROW : WIDE;
		}

		boolean widthToggleHovered(double mouseX, double mouseY) {
			int toggleW = Render2D.width(widthToggle()) + 6;
			return Render2D.hovered(mouseX, mouseY, x + width - toggleW, y, toggleW, HEADER_H);
		}

		boolean headerHovered(double mouseX, double mouseY) {
			return Render2D.hovered(mouseX, mouseY, x, y, width, HEADER_H);
		}

		void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			FuturePanelBlur.registerPanel(x, y, width, height);
			int accent = futureColor();
			g.outline(x, y, width, height, ColorUtil.withAlpha(accent, 212));
			Render2D.rect(g, x + 1, y + 1, width - 2, height - 2, futurePanelBody());
			Render2D.rect(g, x + 1, y + 1, width - 2, HEADER_H - 1, ColorUtil.withAlpha(accent, 135));
			Render2D.rect(g, x + 1, y + HEADER_H, width - 2, 1, FuturePalette.seam(150));
			String toggle = widthToggle();
			ScrollingText.draw(g, "Chests", x + 5, y + 2, width - Render2D.width(toggle) - 11, Theme.text);
			Render2D.textNoShadow(g, toggle, x + width - Render2D.width(toggle) - 3, y + 2,
					widthToggleHovered(mouseX, mouseY) ? Theme.text : Theme.textDim);
			content.render(g, x + 4, y + HEADER_H + 3, width - 8, height - HEADER_H - 7, mouseX, mouseY, accent);
		}
	}

	/**
	 * Seed Finder as a Future window, beside Chests and the same size: controls left of the map, or
	 * folded to one column of just the controls.
	 */
	private static final class FutureSeedsPanel {
		private static final int WIDE_H = 240;
		private static final int NARROW_H = 250;
		private static final String NARROW = "><", WIDE = "<>";
		final SeedPanel content = new SeedPanel(SeedPanel.Style.FUTURE);
		int x, y, width, height;

		void setBounds(int screenWidth, int screenHeight) {
			width = Math.max(MIN_W, Math.min(seedsWide ? 3 * PANEL_W + 2 * GAP : PANEL_W, screenWidth - 2 * MARGIN));
			// its own size wherever it sits: it stops at the screen's edge rather than shrinking into it,
			// and only a screen too small for it cuts it down
			height = Math.min(seedsWide ? WIDE_H : NARROW_H, Math.max(HEADER_H + 80, screenHeight - PANEL_BOTTOM));
			x = Math.clamp(seedsPosition.x, 0, Math.max(0, screenWidth - width));
			y = Math.clamp(seedsPosition.y, 0, Math.max(0, screenHeight - PANEL_BOTTOM - height));
		}

		void moveTo(int x, int y, int screenWidth, int screenHeight) {
			this.x = Math.clamp(x, 0, Math.max(0, screenWidth - width));
			this.y = Math.clamp(y, 0, Math.max(0, screenHeight - PANEL_BOTTOM - height));
			seedsPosition.x = this.x;
			seedsPosition.y = this.y;
		}

		private String widthToggle() {
			return seedsWide ? NARROW : WIDE;
		}

		boolean widthToggleHovered(double mouseX, double mouseY) {
			int toggleW = Render2D.width(widthToggle()) + 6;
			return Render2D.hovered(mouseX, mouseY, x + width - toggleW, y, toggleW, HEADER_H);
		}

		boolean headerHovered(double mouseX, double mouseY) {
			return Render2D.hovered(mouseX, mouseY, x, y, width, HEADER_H);
		}

		void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			FuturePanelBlur.registerPanel(x, y, width, height);
			int accent = futureColor();
			g.outline(x, y, width, height, ColorUtil.withAlpha(accent, 212));
			Render2D.rect(g, x + 1, y + 1, width - 2, height - 2, futurePanelBody());
			Render2D.rect(g, x + 1, y + 1, width - 2, HEADER_H - 1, ColorUtil.withAlpha(accent, 135));
			Render2D.rect(g, x + 1, y + HEADER_H, width - 2, 1, FuturePalette.seam(150));
			String toggle = widthToggle();
			ScrollingText.draw(g, "Seed Finder", x + 5, y + 2, width - Render2D.width(toggle) - 11, Theme.text);
			Render2D.textNoShadow(g, toggle, x + width - Render2D.width(toggle) - 3, y + 2,
					widthToggleHovered(mouseX, mouseY) ? Theme.text : Theme.textDim);
			content.render(g, x + 4, y + HEADER_H + 3, width - 8, height - HEADER_H - 7, mouseX, mouseY, accent);
		}
	}

	/** A compact Future column whose first row is an editor and whose remaining rows are matches. */
	private static final class FutureSearchPanel {
		private final TextBox input = new TextBox();
		private FutureModule detail;
		private int x, y, width, height, scroll;
		private final GuiMotion.Scroll wheel = new GuiMotion.Scroll();
		private boolean focused;
		private boolean draggingText;
		private String hoveredModuleDescription;
		private final SearchResults results = new SearchResults(hit -> {
			detail = new FutureModule(hit.module(), hit.setting());
			int target = detail.reveal(hit.setting());
			wheel.jump(target <= ROW_H ? 0 : Math.max(0, target - Math.clamp((height - MIN_LIST_HEIGHT) / 3, 0, 45)));
			unfocus();
		});

		FutureSearchPanel() {
			input.onChange(() -> results.update(input.text()));
		}

		boolean active() { return focused || !input.isEmpty(); }
		boolean contains(double mx, double my) { return Render2D.hovered(mx, my, x, y, width, height); }

		void setBounds(int left, int top, int baseWidth, int screenWidth, int screenHeight) {
			results.update(input.text());
			int available = active() ? Math.max(baseWidth, screenWidth - 32) : screenWidth;
			width = active() ? Math.min(available, 2 * baseWidth + GAP) : baseWidth;
			x = Math.clamp(left, 0, Math.max(0, available - width));
			y = Math.clamp(top, 0, Math.max(0, screenHeight - (active() ? 105 : HEADER_H)));
			int content = input.text().isBlank() ? 0 : results.detail() ? detail.height() : results.contentHeight();
			height = HEADER_H + ROW_H + 2 + content;
		}

		void fit(Box slot, int available) {
			width = slot.width();
			x = slot.x();
			y = slot.y();
			height = Math.min(height, available);
		}

		boolean headerHovered(double mouseX, double mouseY) {
			return Render2D.hovered(mouseX, mouseY, x, y, width, HEADER_H);
		}

		void moveTo(int x, int y, int screenWidth, int screenHeight) {
			this.x = Math.clamp(x, 0, Math.max(0, screenWidth - width));
			this.y = Math.clamp(y, 0, Math.max(0, screenHeight - HEADER_H));
			searchPosition.x = this.x;
			searchPosition.y = this.y;
		}

		private int inputY() { return y + HEADER_H + 1; }
		private int resultTop() { return inputY() + ROW_H; }
		private int maxScroll() { return Math.max(0, detail.height() - (y + height - 1 - resultTop())); }

		void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			hoveredModuleDescription = null;
			FuturePanelBlur.registerPanel(x, y, width, height);
			int accent = futureColor();
			int outline = ColorUtil.withAlpha(accent, 212);
			g.outline(x, y, width, height, outline);
			Render2D.rect(g, x + 1, y + 1, width - 2, height - 2, active() ? FuturePalette.chromeSurface(251) : futurePanelBody());
			Render2D.rect(g, x + 1, y + 1, width - 2, HEADER_H - 1, ColorUtil.withAlpha(accent, 135));
			Render2D.rect(g, x + 1, y + HEADER_H, width - 2, 1, FuturePalette.seam(150));
			String amount = results.detail() ? detail.module.getName() : "[" + results.count() + "]";
			ScrollingText.draw(g, "Search", x + 5, y + 2,
					width - Render2D.width(amount) - 11, Theme.text);
			Render2D.textNoShadow(g, amount, x + width - Render2D.width(amount) - 3, y + 2, Theme.text);

			int fieldY = inputY();
			boolean fieldHover = Render2D.hovered(mouseX, mouseY, x + 1, fieldY, width - 2, ROW_H);
			if (focused || fieldHover) {
				Render2D.rect(g, x + 1, fieldY, width - 2, ROW_H - 1,
						ColorUtil.withAlpha(focused ? accent : Theme.text, focused ? 54 : 24));
			}
			if (fieldHover) hoveredModuleDescription = active() ? results.fieldHint(x + width - 2, mouseX) : "Search modules and settings";
			Render2D.rect(g, x + 1, fieldY + ROW_H - 1, width - 2, 1, FuturePalette.seam(150));
			int tabs = active() ? results.drawTabs(g, x + width - 2, fieldY + 3) : 0;
			input.render(g, x + 6, fieldY + 3, width - 12 - tabs - (results.detail() ? 40 : 0), focused, "Search...");
			if (results.detail()) Render2D.textNoShadow(g, "< Back", x + width - 40, fieldY + 3, accent);

			int top = resultTop();
			int bottom = y + height - 1;
			if (top >= bottom) return;
			g.enableScissor(x + 1, top, x + width - 1, bottom);
			if (!results.detail()) {
				String hint = results.draw(g, x + 1, top, width - 2, bottom - top, mouseX, mouseY, true);
				if (hint != null) hoveredModuleDescription = hint;
			} else {
				scroll = wheel.display(maxScroll());
				detail.setBounds(x + 1, top - scroll, width - 2);
				detail.render(g, mouseX, mouseY);
				if (mouseY >= top && mouseY < bottom) {
					if (detail.tools.hint != null) hoveredModuleDescription = detail.tools.hint;
					else if (detail.titleHovered(mouseX, mouseY)) hoveredModuleDescription = detail.module.getDescription();
				}
				if (maxScroll() > 0) {
					int h = bottom - top;
					int thumb = Math.min(h, Math.max(10, h * h / detail.height()));
					Render2D.rect(g, x + width - 2, top + (h - thumb) * scroll / maxScroll(), 2, thumb, outline);
				}
			}
			g.disableScissor();
		}

		boolean mouseClicked(double mx, double my, int button) {
			if (!contains(mx, my)) {
				unfocus();
				return false;
			}
			if (button == InputConstants.MOUSE_BUTTON_LEFT && my >= inputY() && my < resultTop()) {
				if (results.detail() && mx >= x + width - 42) {
					results.back();
					focused = true;
					return true;
				}
				boolean showTabs = active();
				focused = true;
				if (showTabs && results.clickTab(input, x + width - 2, mx)) return true;
				input.click(mx - (x + 6));
				draggingText = true;
				return true;
			}
			unfocus();
			if (my >= resultTop() && my < y + height - 1) {
				if (results.detail()) detail.mouseClicked(mx, my, button);
				else results.click(x + 1, resultTop(), width - 2, mx, my, button, true);
			}
			return true;
		}

		boolean mouseScrolled(double mx, double my, double amount) {
			if (!contains(mx, my)) return false;
			if (!results.detail()) results.scroll(amount);
			else if (my < resultTop() || !detail.mouseScrolled(mx, my, amount)) {
				wheel.move(-(int) (amount * 20), maxScroll());
			}
			return true;
		}

		void mouseDragged(double mx, double my) {
			if (draggingText) input.drag(mx - (x + 6));
			else if (results.detail()) detail.mouseDragged(mx, my);
		}

		void mouseReleased() {
			draggingText = false;
			if (results.detail()) detail.mouseReleased();
		}

		boolean charTyped(CharacterEvent event) {
			if (focused) return BindComponent.recentlyBound() || input.charTyped(event);
			return results.detail() && detail.charTyped(event);
		}

		boolean keyPressed(KeyEvent event) {
			if (!focused && results.detail() && detail.keyPressed(event)) return true;
			if (results.detail() && event.key() == InputConstants.KEY_ESCAPE) {
				results.back();
				focused = true;
				return true;
			}
			if (!focused) return false;
			if (results.key(event.key()) || input.keyPressed(event)) return true;
			if (event.key() == InputConstants.KEY_ESCAPE) {
				if (input.isEmpty()) {
					unfocus();
					return false;
				}
				input.clear();
			} else if (event.key() == InputConstants.KEY_RETURN) {
				unfocus();
			}
			return true;
		}

		void focus() {
			focused = true;
			input.selectAll();
		}

		void unfocus() {
			focused = false;
			draggingText = false;
		}

		boolean typing() {
			return focused || results.detail() && detail.typing();
		}
	}

	private static final class FuturePanel {
		/** Null for the Preview panel, which is not a category. */
		private final Category category;
		private final List<FutureModule> modules = new ArrayList<>();
		/** Pinned above the rows when set; they scroll beneath it. */
		private final RenderPreview preview;
		/** The Preview panel's second scene and its rows, swapped in by the scene switch. */
		private final List<FutureModule> blockModules = new ArrayList<>();
		private BlockScene blockScene;
		private int x, y, width, height, scroll;
		private final GuiMotion.Scroll wheel = new GuiMotion.Scroll();
		private Box slot;
		private int sceneHeight;
		private String hoveredModuleDescription;

		FuturePanel(Category category, List<Module> modules, RenderPreview preview) {
			this.category = category;
			this.preview = preview;
			for (Module module : modules) this.modules.add(new FutureModule(module));
		}

		FuturePanel withBlocks(List<Module> modules, BlockScene scene) {
			for (Module module : modules) blockModules.add(new FutureModule(module));
			this.blockScene = scene;
			return this;
		}

		private boolean showingBlocks() {
			return blockScene != null && previewBlocks;
		}

		/** The rows under the preview: the block scene's modules while it is showing. */
		private List<FutureModule> rows() {
			return showingBlocks() ? blockModules : modules;
		}

		private int sceneTabsHeight() {
			return blockScene == null ? 0 : SCENE_H;
		}

		private Position position() {
			return category == null ? previewPosition : POSITIONS.get(category);
		}

		private int previewHeight() {
			return preview == null ? 0 : sceneHeight + sceneTabsHeight();
		}


		/** The width switch where the other panels show their module count. */
		private static final String NARROW = "><", WIDE = "<>";

		private String widthToggle() {
			return previewWide ? NARROW : WIDE;
		}

		boolean widthToggleHovered(double mouseX, double mouseY) {
			if (preview == null) return false;
			int toggleW = Render2D.width(widthToggle()) + 6;
			return Render2D.hovered(mouseX, mouseY, x + width - toggleW, y, toggleW, HEADER_H);
		}

		/** Where the module rows start: under the header and the preview, if any. */
		private int rowsTop() {
			return y + HEADER_H + 1 + previewHeight();
		}

		void fit(int available) {
			x = slot.x();
			y = slot.y();
			width = slot.width();
			// Leave room for scrolling below the live scene even on a short column.
			int normal = width > PANEL_W ? PREVIEW_WIDE_H : PREVIEW_H;
			sceneHeight = Math.clamp(available - HEADER_H - 2 - sceneTabsHeight() - 3 * ROW_H, MIN_SCENE_HEIGHT, normal);
			height = Math.min(HEADER_H + 2 + previewHeight() + contentHeight(), available);
		}

		boolean headerHovered(double mouseX, double mouseY) {
			return Render2D.hovered(mouseX, mouseY, x, y, width, HEADER_H);
		}

		void moveTo(int x, int y, int screenWidth, int screenHeight) {
			this.x = Math.clamp(x, 0, Math.max(0, screenWidth - width));
			this.y = Math.clamp(y, 0, Math.max(0, screenHeight - HEADER_H));
			Position position = position();
			position.x = this.x;
			position.y = this.y;
		}

		private int contentHeight() {
			int total = 0;
			for (FutureModule module : rows()) total += module.height();
			return total;
		}

		private int maxScroll() { return Math.max(0, contentHeight() - (height - HEADER_H - 2 - previewHeight())); }

		void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			hoveredModuleDescription = null;
			FuturePanelBlur.registerPanel(x, y, width, height);
			int accent = futureColor();
			int outline = ColorUtil.withAlpha(accent, 212);
			// Outline, do not fill: the body needs to composite directly over the
			// game world to retain the transparent Future glass effect.
			g.outline(x, y, width, height, outline);
			Render2D.rect(g, x + 1, y + 1, width - 2, height - 2, futurePanelBody());
			Render2D.rect(g, x + 1, y + 1, width - 2, HEADER_H - 1, ColorUtil.withAlpha(accent, 135));
			Render2D.rect(g, x + 1, y + HEADER_H, width - 2, 1, FuturePalette.seam(150));
			String title = category == null ? "Preview" : category.displayName();
			String amount = preview != null ? widthToggle() : "[" + rows().size() + "]";
			ScrollingText.draw(g, title, x + 5, y + 2,
					width - Render2D.width(amount) - 11, Theme.text);
			Render2D.textNoShadow(g, amount, x + width - Render2D.width(amount) - 3, y + 2,
					preview != null && !widthToggleHovered(mouseX, mouseY) ? Theme.textDim : Theme.text);

			if (blockScene != null) {
				drawSceneTabs(g, accent, mouseX, mouseY);
			}
			int sceneY = y + HEADER_H + 3 + sceneTabsHeight();
			if (showingBlocks()) {
				blockScene.render(g, x + 3, sceneY, width - 6, sceneHeight - 4, mouseX, mouseY);
			} else if (preview != null) {
				preview.render(g, x + 3, sceneY, width - 6, sceneHeight - 4, mouseX, mouseY);
			}
			int viewTop = rowsTop();
			int viewBottom = y + height - 1;
			scroll = wheel.display(maxScroll());
			g.enableScissor(x + 1, viewTop, x + width - 1, viewBottom);
			int rowY = viewTop - scroll;
			for (FutureModule module : rows()) {
				module.setBounds(x + 1, rowY, width - 2);
				module.render(g, mouseX, mouseY);
				if (mouseY >= viewTop && mouseY < viewBottom) {
					if (module.tools.hint != null) hoveredModuleDescription = module.tools.hint;
					else if (module.titleHovered(mouseX, mouseY)) hoveredModuleDescription = module.module.getDescription();
				}
				rowY += module.height();
			}
			g.disableScissor();

			if (maxScroll() > 0) {
				int viewH = viewBottom - viewTop;
				int thumbH = Math.min(viewH, Math.max(10, viewH * viewH / contentHeight()));
				int thumbY = viewTop + (viewH - thumbH) * scroll / maxScroll();
				Render2D.rect(g, x + width - 2, viewTop, 2, viewH, ColorUtil.withAlpha(Theme.borderDark, 190));
				Render2D.rect(g, x + width - 2, thumbY, 2, thumbH, outline);
			}
		}

		/** Two halves under the header, the live one lit in the panel's accent. */
		private void drawSceneTabs(GuiGraphicsExtractor g, int accent, int mouseX, int mouseY) {
			int tabY = y + HEADER_H + 1;
			int half = (width - 2) / 2;
			for (int i = 0; i < PREVIEW_SCENES.length; i++) {
				int cellX = x + 1 + i * half;
				int cellW = i == 0 ? half : width - 2 - half;
				boolean active = previewBlocks == (i == 1);
				boolean hover = Render2D.hovered(mouseX, mouseY, cellX, tabY, cellW, SCENE_H - 1);
				if (active || hover) {
					Render2D.rect(g, cellX, tabY, cellW, SCENE_H - 1, ColorUtil.withAlpha(accent, active ? 90 : 40));
				}
				String label = PREVIEW_SCENES[i];
				Render2D.textNoShadow(g, label, cellX + (cellW - Render2D.width(label)) / 2, tabY + 2,
						active ? Theme.text : Theme.textDim);
			}
			Render2D.rect(g, x + 1 + half, tabY + 2, 1, SCENE_H - 5, FuturePalette.seam(150));
			Render2D.rect(g, x + 1, tabY + SCENE_H - 1, width - 2, 1, FuturePalette.seam(150));
		}

		boolean mouseClicked(double mouseX, double mouseY, int button) {
			if (!Render2D.hovered(mouseX, mouseY, x, y, width, height)) return false;
			if (blockScene != null && button == InputConstants.MOUSE_BUTTON_LEFT
					&& Render2D.hovered(mouseX, mouseY, x + 1, y + HEADER_H + 1, width - 2, SCENE_H - 1)) {
				boolean blocks = mouseX >= x + 1 + (width - 2) / 2;
				if (blocks != previewBlocks) {
					previewBlocks = blocks;
					wheel.jump(0);
					scroll = 0; // the other scene's rows are a different list
				}
				return true;
			}
			if (showingBlocks() ? blockScene.mouseClicked(mouseX, mouseY, button)
					: preview != null && preview.mouseClicked(mouseX, mouseY, button)) return true;
			if (mouseY < rowsTop() || mouseY >= y + height - 1) return true;
			int rowY = rowsTop() - scroll;
			for (FutureModule module : rows()) {
				module.setBounds(x + 1, rowY, width - 2);
				if (module.mouseClicked(mouseX, mouseY, button)) return true;
				rowY += module.height();
			}
			return true;
		}

		boolean mouseScrolled(double mouseX, double mouseY, double amount) {
			if (!Render2D.hovered(mouseX, mouseY, x, y, width, height)) return false;
			int rowY = rowsTop() - scroll;
			for (FutureModule module : rows()) {
				module.setBounds(x + 1, rowY, width - 2);
				if (mouseY >= rowsTop() && module.mouseScrolled(mouseX, mouseY, amount)) return true;
				rowY += module.height();
			}
			wheel.move(-(int) (amount * 20), maxScroll());
			return true;
		}

		void mouseDragged(double mouseX, double mouseY) {
			if (preview != null) preview.mouseDragged(mouseX);
			if (blockScene != null) blockScene.mouseDragged(mouseX, mouseY);
			for (FutureModule module : rows()) module.mouseDragged(mouseX, mouseY);
		}
		void mouseReleased() {
			if (preview != null) preview.mouseReleased();
			if (blockScene != null) blockScene.mouseReleased();
			for (FutureModule module : rows()) module.mouseReleased();
		}
		boolean charTyped(CharacterEvent event) { for (FutureModule module : rows()) if (module.charTyped(event)) return true; return false; }
		boolean keyPressed(KeyEvent event) { for (FutureModule module : rows()) if (module.keyPressed(event)) return true; return false; }
		boolean typing() { for (FutureModule module : rows()) if (module.typing()) return true; return false; }
	}

	private static final class FutureModule {
		private final Module module;
		private final List<GuiComponent> components;
		private final RowTools tools;
		private final GuiMotion enabled = new GuiMotion(105);
		private final GuiMotion highlight = new GuiMotion(90);
		private final GuiMotion fold = new GuiMotion(120, 0);
		private boolean expanded;
		private boolean listeningForBind;
		private int x, y, width;

		FutureModule(Module module) {
			this(module, null);
		}

		FutureModule(Module module, Setting<?> target) {
			this.module = module;
			this.components = ModuleComponents.create(module, target);
			this.tools = new RowTools(module);
		}

		int reveal(Setting<?> target) {
			expanded = true;
			return target == null ? 0 : ROW_H + tools.reveal(components, target);
		}

		void setBounds(int x, int y, int width) { this.x = x; this.y = y; this.width = width; }
		boolean titleHovered(double mouseX, double mouseY) { return Render2D.hovered(mouseX, mouseY, x, y, width, ROW_H); }
		int height() {
			if (!expanded) return ROW_H;
			int total = ROW_H + ROW_H;
			for (GuiComponent component : components) if (component.isVisible()) total += component.getHeight();
			return total;
		}

		void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			boolean hover = titleHovered(mouseX, mouseY);
			int accent = futureColor();
			float on = enabled.toward(module.isEnabled());
			float over = highlight.toward(hover);
			if (on > 0 || over > 0) {
				int fill = ColorUtil.lerp(ColorUtil.withAlpha(Theme.text, Math.round(24 * over)), futureEnabledFill(accent), on);
				Render2D.rect(g, x, y, width, ROW_H - 1, fill);
			}
			Render2D.rect(g, x, y + ROW_H - 1, width, 1, FuturePalette.seam(150));
			int actions = tools.header(g, x + width - 2, y + 1, mouseX, hover, false);
			ScrollingText.draw(g, module.getName(), x + 5, y + 3, width - 10 - actions,
					ColorUtil.lerp(ColorUtil.lerp(0xFF7E7E7E, Theme.text, over), accent, on));
			if (!expanded) return;

			int rowY = y + ROW_H;
			Render2D.rect(g, x, rowY, width, height() - ROW_H, futurePanelBody());
			for (GuiComponent component : components) {
				if (!component.isVisible()) continue;
				component.setBounds(x + 5, rowY, width - 10 - RowTools.GUTTER);
				tools.render(g, component.setting(), x + 5, rowY, width - 10, mouseX, mouseY);
				component.render(g, mouseX, mouseY);
				rowY += component.getHeight();
			}
			String bind = listeningForBind ? "Bind: [...]" : "Bind: " + BindComponent.keyName(module.getKeyBind());
			tools.render(g, module.bindSetting(), x + 5, rowY, width - 10, mouseX, mouseY);
			ScrollingText.draw(g, bind, x + 5, rowY + 3, width - 10 - RowTools.GUTTER,
					listeningForBind ? accent : Theme.textDim);
			fold.reveal(g, x, y + ROW_H, width, rowY - y);
		}

		boolean mouseClicked(double mouseX, double mouseY, int button) {
			if (titleHovered(mouseX, mouseY)) {
				if (tools.headerClick(x + width - 2, mouseX, button)) return true;
				if (button == InputConstants.MOUSE_BUTTON_LEFT) { QuickAccess.toggle(module); return true; }
				if (button == InputConstants.MOUSE_BUTTON_RIGHT && !components.isEmpty()) {
					expanded = !expanded;
					if (expanded) fold.snap(1);
					return true;
				}
			}
			if (!expanded) return false;
			int rowY = y + ROW_H;
			for (GuiComponent component : components) {
				if (!component.isVisible()) continue;
				component.setBounds(x + 5, rowY, width - 10 - RowTools.GUTTER);
				if (tools.rowClick(component.setting(), x + 5, rowY, width - 10, mouseX, mouseY, button)
						|| component.mouseClicked(mouseX, mouseY, button)) return true;
				rowY += component.getHeight();
			}
			if (tools.rowClick(module.bindSetting(), x + 5, rowY, width - 10, mouseX, mouseY, button)) return true;
			if (button == InputConstants.MOUSE_BUTTON_LEFT && Render2D.hovered(mouseX, mouseY, x + 5, rowY, width - 10 - RowTools.GUTTER, ROW_H)) {
				listeningForBind = !listeningForBind;
				return true;
			}
			return false;
		}

		boolean mouseScrolled(double mouseX, double mouseY, double amount) {
			if (!expanded) return false;
			int rowY = y + ROW_H;
			for (GuiComponent component : components) {
				if (!component.isVisible()) continue;
				component.setBounds(x + 5, rowY, width - 10 - RowTools.GUTTER);
				if (component.mouseScrolled(mouseX, mouseY, amount)) return true;
				rowY += component.getHeight();
			}
			return false;
		}

		void mouseDragged(double mouseX, double mouseY) { for (GuiComponent component : components) component.mouseDragged(mouseX, mouseY); }
		void mouseReleased() { for (GuiComponent component : components) component.mouseReleased(); }
		boolean charTyped(CharacterEvent event) { for (GuiComponent component : components) if (component.isVisible() && component.charTyped(event)) return true; return false; }
		boolean keyPressed(KeyEvent event) {
			if (listeningForBind) {
				int key = event.key();
				// Unmapped media/consumer keys arrive as KEY_UNKNOWN, which also
				// represents an unbound module. Leave the existing bind alone.
				if (key == Keys.NONE) return true;
				module.setKeyBind(key == InputConstants.KEY_ESCAPE ? Keys.NONE : key);
				unlucky.utility.client.util.BindConflicts.warn(module);
				listeningForBind = false;
				BindComponent.markBound();
				return true;
			}
			for (GuiComponent component : components) if (component.isVisible() && component.keyPressed(event)) return true;
			return false;
		}
		boolean typing() { for (GuiComponent component : components) if (component.isVisible() && component.typing()) return true; return false; }
	}
}
