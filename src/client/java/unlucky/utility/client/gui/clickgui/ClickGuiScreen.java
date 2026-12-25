package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.chests.ChestPanel;
import unlucky.utility.client.gui.seeds.SeedPanel;
import unlucky.utility.client.gui.FrameBlur;
import unlucky.utility.client.gui.clickgui.component.BindComponent;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.Keys;
import unlucky.utility.client.ui.TextBox;

/**
 * Skeet-style ClickGUI: one window with a rainbow strip on top, a dark tab
 * sidebar on the left (search cell + category cells) and two columns of module
 * group boxes. Hovering a module title shows its description.
 */
public class ClickGuiScreen extends SettingsScreen implements BlursBackground {
	/** Opens the selected renderer while keeping Skeet as the compatibility default. */
	public static Screen create(Screen parent) {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		return theme != null && theme.clickGuiStyle.is("Future")
				? new FutureClickGuiScreen(parent)
				: new ClickGuiScreen(parent);
	}

	/** Selects a normal category tab. Used by navigation integrations and screen tests. */
	public static void selectCategory(Category category) {
		if (category != null) {
			activeTab = category;
			searchActive = false;
			previewActive = false;
			chestsActive = false;
			seedsActive = false;
		}
	}

	/** Opens the Chests tab. Used by screen tests. */
	public static void selectChests() {
		chestsActive = true;
		seedsActive = false;
		searchActive = false;
		previewActive = false;
	}

	/** Opens the Seed Finder tab. Used by screen tests. */
	public static void selectSeeds() {
		seedsActive = true;
		searchActive = false;
		previewActive = false;
		chestsActive = false;
	}

	/** Opens the Preview tab. Used by screen tests. */
	public static void selectPreview() {
		previewActive = true;
		searchActive = false;
		chestsActive = false;
		seedsActive = false;
	}

	/** Opens the Preview tab on one of its two scenes. Used by screen tests. */
	public static void selectPreview(boolean blocks) {
		selectPreview();
		previewBlocks = blocks;
		FutureClickGuiScreen.selectPreviewScene(blocks);
	}

	private static final int SIDEBAR = 34;
	private static final int TAB_HEIGHT = 34;
	private static final int PAD = 10;
	private static final int SEARCH_FIELD_HEIGHT = 16;
	/**
	 * Module boxes are a fixed width — widening the window adds columns rather than
	 * stretching the boxes. A setting row is a label and a control, and stretching that
	 * to 400px just parks the control a long way from its name; the components were laid
	 * out against this width, so keeping it means resizing can't reflow them badly.
	 */
	private static final int COLUMN_W = 186;
	/** Narrowest window that still fits one full-width column with its padding. */
	private static final int MIN_W = SIDEBAR + 3 + COLUMN_W + 2 * PAD;
	/** Shortest window that still shows the whole tab strip (search, categories, preview, seeds, chests). */
	private static final int MIN_H = 14 + 16 * (4 + Category.values().length);
	private static final int TOOLBAR_SPACE = 32;
	/** Preview tab: below this content width the model stacks above the boxes instead of beside them. */
	private static final int PREVIEW_SIDE_W = 2 * COLUMN_W + 3 * PAD;
	private static final int PREVIEW_STACKED_H = 150;
	private static final int GRIP = 10;
	/** The window's shape in Zoom mode — the size it has always opened at. */
	private static final int BASE_W = 440;
	private static final int BASE_H = 280;
	private static final float MIN_ZOOM = 0.5f;
	private static final float MAX_ZOOM = 3.0f;
	/** The subtle diagonal hatching skeet draws over every surface. */
	private static final Identifier STRIPES = UnluckyClientMod.id("stripes");

	// Pixel-art icons: white-on-transparent PNGs, tinted at draw time (so one
	// texture serves the dim/hover/active states). Sized in GUI pixels below.
	private static final int TAB_ICON = 16;
	private static final Identifier ICON_SEARCH = icon("search");
	private static final Identifier ICON_PREVIEW = icon("preview");
	private static final Identifier ICON_SEEDS = icon("seeds");
	private static final Identifier ICON_CHESTS = icon("chests");
	private static final Map<Category, Identifier> CATEGORY_ICONS = new EnumMap<>(Map.of(
			Category.COMBAT, icon("combat"),
			Category.PLAYER, icon("player"),
			Category.MOVEMENT, icon("movement"),
			Category.RENDER, icon("render"),
			Category.WORLD, icon("world"),
			Category.MISC, icon("misc"),
			Category.CLIENT, icon("client")));

	private static Identifier icon(String name) {
		return UnluckyClientMod.id("textures/gui/icons/" + name + ".png");
	}

	// window state survives closing the GUI
	private static int windowX = Integer.MIN_VALUE;
	private static int windowY;
	/**
	 * The window's size in GUI units, before {@link #zoom}.
	 *
	 * <p>Two modes, two pieces of state, kept apart on purpose. Reflow resizes the window and
	 * lets the column count follow; Zoom leaves the window the shape it has always been and
	 * magnifies it. Switching between them would otherwise carry one mode's 700x400 into the
	 * other, where it means something quite different — so Reflow's size is remembered
	 * separately and restored when you switch back.
	 */
	private static int windowWidth = BASE_W;
	private static int windowHeight = BASE_H;
	private static int reflowW = BASE_W;
	private static int reflowH = BASE_H;
	private static float windowZoom = 1.0f;
	private static Category activeTab = Category.RENDER;
	/** See {@code applyDefaultPage()}: set from Theme's "GUI opens on" once per launch. */
	private static boolean searchActive = true;
	/** The Preview tab: a live model beside the render modules that change how it looks. */
	private static boolean previewActive;
	/** The Chests tab: ChestManager's records, searched, listed and laid out in 3D. */
	private static boolean chestsActive;
	private static final ChestPanel CHEST_PANEL = new ChestPanel(ChestPanel.Style.SKEET);
	/** The Seed Finder tab: a biome map of any seed. */
	private static boolean seedsActive;
	private static final SeedPanel SEED_PANEL = new SeedPanel(SeedPanel.Style.SKEET);
	private static int previewScroll;
	private static final RenderPreview LIVE_PREVIEW = new RenderPreview(null, 25.0f);
	/** The Preview tab's second scene: blocks, for the modules that draw on the world. */
	private static boolean previewBlocks;
	private static int blockScroll;
	private static final BlockScene BLOCK_SCENE = new BlockScene();
	private static final String[] PREVIEW_SCENES = {"Character", "Blocks"};
	/** First open this launch applies the configured page; after that the GUI remembers. */
	private static boolean firstOpen = true;
	private static final unlucky.utility.client.ui.TextBox SEARCH = new unlucky.utility.client.ui.TextBox();
	private static final Map<Category, Integer> SCROLL = new EnumMap<>(Category.class);
	private static int searchScroll;
	private boolean draggingSearch;
	private GroupBox detail;
	private final SearchResults results = new SearchResults(this::openHit);

	private void openHit(ModuleSearch.Hit hit) {
		detail = new GroupBox(hit.module(), hit.setting());
		int offset = detail.reveal(hit.setting());
		searchScroll = Math.clamp(offset - flowHeightCache / 3, 0,
				Math.max(0, detail.getHeight() + 2 * PAD - flowHeightCache));
		contentHeightCache = detail.getHeight() + 2 * PAD;
		wheel.jump(searchScroll);
	}

	private boolean listing() {
		return searchActive && !SEARCH.text().isBlank() && !results.detail();
	}

	static {
		SEARCH.onChange(() -> searchScroll = 0); // new query starts at the top
	}

	private final Map<Category, List<GroupBox>> tabs = new EnumMap<>(Category.class);
	private final List<GroupBox> allBoxes = new ArrayList<>();
	private final List<GroupBox> previewBoxes = new ArrayList<>();
	private final List<GroupBox> blockBoxes = new ArrayList<>();
	private final GuiMotion openAnim = new GuiMotion(115, 0);
	private final GuiMotion.Scroll wheel = new GuiMotion.Scroll();
	private int contentHeightCache;
	/** Height of the scrolling flow area, as the renderer last measured it. */
	private int flowHeightCache;
	private String hoveredDescription;
	/** Animate the tab index so window moves and resizes stay immediate. */
	private final GuiMotion indicator = new GuiMotion(125);
	private final GuiMotion[] tabHover = new GuiMotion[4 + Category.values().length];
	private int lastTab = -1;

	/** Screen to return to on close, or null to close to the game (the in-game default). */
	private final net.minecraft.client.gui.screens.Screen parent;

	public ClickGuiScreen() {
		this(null);
	}

	/** Opened from a menu (e.g. the title screen) — closes back to {@code parent} instead of null. */
	public ClickGuiScreen(net.minecraft.client.gui.screens.Screen parent) {
		super(Component.literal("ClickGUI"));
		this.parent = parent;
		Arrays.setAll(tabHover, i -> new GuiMotion(90, 0));
		applyDefaultPage();
	}

	/**
	 * Theme's "GUI opens on" (a user suggestion): the page the GUI starts on.
	 * Applied only on the FIRST open per launch — mid-session the GUI keeps
	 * remembering your last page, so bouncing to the HUD editor and back through
	 * the toolbar doesn't keep yanking you to the configured page.
	 */
	private void applyDefaultPage() {
		if (!firstOpen) {
			return;
		}
		firstOpen = false;
		String page = UnluckyClient.INSTANCE.modules
				.get(unlucky.utility.client.module.modules.client.ThemeModule.class).guiOpensOn.get();
		searchActive = page.equals("Search");
		previewActive = false;
		chestsActive = false;
		seedsActive = false;
		for (Category category : Category.values()) {
			if (category.displayName().equals(page)) {
				activeTab = category;
			}
		}
	}

	@Override
	protected void init() {
		TextBox.acceptTyping(this); // SDL only sends typed characters on request
		CHEST_PANEL.open();
		SEED_PANEL.open();
		applyMode();
		if (zoomMode()) {
			// the window keeps its shape here, so it is the magnification that has to fit
			windowZoom = Math.clamp(windowZoom, MIN_ZOOM, Math.max(MIN_ZOOM,
					Math.min((float) (width - 20) / BASE_W, (float) (height - TOOLBAR_SPACE - 4) / BASE_H)));
		} else {
			// clamp, don't reset: the size the user dragged the window to has to survive
			// closing the GUI and any screen resize, exactly as the position does
			reflowW = Math.clamp(reflowW, MIN_W, Math.max(width - 20, MIN_W));
			reflowH = Math.clamp(reflowH, MIN_H, Math.max(height - TOOLBAR_SPACE - 4, MIN_H));
			applyMode();
		}
		if (windowX == Integer.MIN_VALUE) {
			windowX = (width - screenWidth()) / 2;
			windowY = (height - screenHeight()) / 2;
		}
		windowX = Math.clamp(windowX, 0, Math.max(width - screenWidth(), 0));
		windowY = fitY(windowY);

		tabs.clear();
		allBoxes.clear();
		for (Category category : Category.values()) {
			List<GroupBox> boxes = new ArrayList<>();
			for (Module module : UnluckyClient.INSTANCE.modules.byCategory(category)) {
				GroupBox box = new GroupBox(module);
				boxes.add(box);
				allBoxes.add(box);
			}
			tabs.put(category, boxes);
		}
		previewBoxes.clear();
		for (Class<? extends Module> type : RenderPreview.MODULES) {
			previewBoxes.add(new GroupBox(UnluckyClient.INSTANCE.modules.get(type)));
		}
		blockBoxes.clear();
		for (Class<? extends Module> type : BlockScene.MODULES) {
			blockBoxes.add(new GroupBox(UnluckyClient.INSTANCE.modules.get(type)));
		}
	}

	private boolean draggingWindow;
	private boolean resizing;
	private int dragOffsetX;
	private int dragOffsetY;

	/** How many fixed-width columns fit in the content area — at least one. */
	private static int columnsFor(int contentWidth) {
		return Math.max(1, (contentWidth - PAD) / (COLUMN_W + PAD));
	}

	private boolean zoomMode() {
		return UnluckyClient.INSTANCE.modules.get(ThemeModule.class).guiScaling.is("Zoom");
	}

	/** Magnification the window is drawn at; always 1 in Reflow, where size is the knob. */
	private float zoom() {
		return zoomMode() ? windowZoom : 1.0f;
	}

	/** Puts {@link #windowWidth} in step with the mode, remembering Reflow's own size. */
	private void applyMode() {
		if (zoomMode()) {
			windowWidth = BASE_W;
			windowHeight = BASE_H;
		} else {
			windowWidth = reflowW;
			windowHeight = Math.min(reflowH, Math.max(130, height - TOOLBAR_SPACE - 4));
		}
		// Switching mode changes the footprint under a window that is already placed, so it
		// has to be re-seated here as well as in init — otherwise going from a small Reflow
		// window to a 3x zoom leaves half the frame off the edge until the GUI is reopened.
		if (windowX != Integer.MIN_VALUE) {
			windowX = Math.clamp(windowX, 0, Math.max(width - screenWidth(), 0));
			windowY = fitY(windowY);
		}
	}

	/** Reserve room above the frame for the unscaled toolbar. */
	private int fitY(int desired) {
		int bottom = Math.max(0, height - screenHeight() - 2);
		return Math.clamp(desired, Math.min(TOOLBAR_SPACE, bottom), bottom);
	}

	private int screenWidth() {
		return Math.round(windowWidth * zoom());
	}

	private int screenHeight() {
		return Math.round(windowHeight * zoom());
	}

	/**
	 * Screen coordinate to window coordinate.
	 *
	 * <p>Everything inside the frame is laid out and hit-tested in unzoomed units and drawn
	 * through one scale about the window's top-left corner, so the two only have to be
	 * reconciled here. The alternative — scaling every rectangle at the point it is drawn —
	 * gets the drawing right and the hit tests wrong, which is the classic way a zoomed menu
	 * ends up looking fine and clicking an inch off.
	 */
	private double toLocalX(double screenX) {
		return windowX + (screenX - windowX) / zoom();
	}

	private double toLocalY(double screenY) {
		return windowY + (screenY - windowY) / zoom();
	}

	/** A sidebar cell's height: full size, or less when the window is too short for the whole strip. */
	private static int tabHeight() {
		return Math.min(TAB_HEIGHT, (windowHeight - 14) / (4 + Category.values().length));
	}

	/** Boxes shown in the current view (a category's, or the search results). */
	private List<GroupBox> activeBoxes() {
		if (chestsActive || seedsActive) {
			return List.of();
		}
		if (previewActive) {
			return previewBlocks ? blockBoxes : previewBoxes;
		}
		if (searchActive) {
			results.update(SEARCH.text());
			if (SEARCH.text().isBlank()) return allBoxes;
			return results.detail() ? List.of(detail) : List.of();
		}
		return tabs.get(activeTab);
	}

	private int activeScroll() {
		return previewActive ? (previewBlocks ? blockScroll : previewScroll) : searchActive ? searchScroll : SCROLL.getOrDefault(activeTab, 0);
	}

	private void setActiveScroll(int value) {
		int clamped = Math.clamp(value, 0, maxScroll());
		if (previewActive && previewBlocks) {
			blockScroll = clamped;
		} else if (previewActive) {
			previewScroll = clamped;
		} else if (searchActive) {
			searchScroll = clamped;
		} else {
			SCROLL.put(activeTab, clamped);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		GuiMotion.beginFrame();
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float a = g.partialTicks();
		if (UnluckyClient.INSTANCE.modules.get(ThemeModule.class).blur.get()) {
			FrameBlur.claim(g);
		}
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (0x50 * openAnim.toward(1)) << 24);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float a = g.partialTicks();
		hoveredDescription = null;
		applyMode();
		// The toolbar and the tooltip live outside the frame and never zoom, so both readings
		// of the cursor are needed: screen for those, window-local for everything inside.
		int screenX = mouseX;
		int screenY = mouseY;
		mouseX = (int) Math.round(toLocalX(mouseX));
		mouseY = (int) Math.round(toLocalY(mouseY));
		var pose = g.pose();
		pose.pushMatrix();
		float zoom = zoom();
		if (zoom != 1.0f) {
			pose.translate(windowX, windowY);
			pose.scale(zoom, zoom);
			pose.translate(-windowX, -windowY);
		}

		// skeet-style frame: 2px dark-navy outer border + a 1px inner bevel highlight
		// gives the window real depth against the world (not a flat black outline)
		Render2D.rect(g, windowX - 2, windowY - 2, windowWidth + 4, windowHeight + 4, Theme.frame);
		Render2D.rect(g, windowX, windowY, windowWidth, windowHeight, Theme.window);

		// clean sidebar + content backgrounds — skeet only hatches the SELECTED tab
		// (done in the tab loop below), so the body itself stays plain dark
		int sidebarTop = windowY + 4;
		Render2D.rect(g, windowX + 1, sidebarTop, SIDEBAR, windowHeight - 5, Theme.sidebar);
		Render2D.rect(g, windowX + 1 + SIDEBAR, sidebarTop, 1, windowHeight - 5, 0xFF1E1E1E);
		g.outline(windowX, windowY, windowWidth, windowHeight, Theme.frameBevel);

		// thin strip at the very top, in whichever style Theme is set to
		drawTopBar(g);
		// crisp dark seam seats the bar cleanly against the content below it
		Render2D.rect(g, windowX + 1, windowY + 3, windowWidth - 2, 1, Theme.borderDark);

		// search cell, then the category cells
		int tabIndex = 0;
		int tabY = sidebarTop + 6;
		boolean searchHover = Render2D.hovered(mouseX, mouseY, windowX + 1, tabY, SIDEBAR, tabHeight());
		if (searchActive) {
			drawActiveTab(g, tabY);
		}
		drawSearchIcon(g, windowX + 1 + SIDEBAR / 2, tabY + tabHeight() / 2,
				tabColor(tabIndex++, searchActive, searchHover));
		tabY += tabHeight();

		for (Category category : Category.values()) {
			boolean active = !searchActive && !previewActive && !chestsActive && !seedsActive && category == activeTab;
			boolean hover = Render2D.hovered(mouseX, mouseY, windowX + 1, tabY, SIDEBAR, tabHeight());
			if (active) {
				drawActiveTab(g, tabY);
			}
			int iconColor = tabColor(tabIndex++, active, hover);
			drawCategoryIcon(g, category, windowX + 1 + SIDEBAR / 2, tabY + tabHeight() / 2, iconColor);
			if (hover) {
				hoveredDescription = category.displayName();
			}
			tabY += tabHeight();
		}

		// the Preview cell, after the categories
		boolean previewHover = Render2D.hovered(mouseX, mouseY, windowX + 1, tabY, SIDEBAR, tabHeight());
		if (previewActive) {
			drawActiveTab(g, tabY);
		}
		drawIcon(g, ICON_PREVIEW, windowX + 1 + SIDEBAR / 2, tabY + tabHeight() / 2, TAB_ICON,
				tabColor(tabIndex++, previewActive, previewHover));
		if (previewHover) {
			hoveredDescription = "Preview";
		}
		tabY += tabHeight();

		// Seed Finder
		boolean seedsHover = Render2D.hovered(mouseX, mouseY, windowX + 1, tabY, SIDEBAR, tabHeight());
		if (seedsActive) {
			drawActiveTab(g, tabY);
		}
		drawIcon(g, ICON_SEEDS, windowX + 1 + SIDEBAR / 2, tabY + tabHeight() / 2, TAB_ICON,
				tabColor(tabIndex++, seedsActive, seedsHover));
		if (seedsHover) {
			hoveredDescription = "Seed Finder";
		}
		tabY += tabHeight();

		// and Chests, last
		boolean chestsHover = Render2D.hovered(mouseX, mouseY, windowX + 1, tabY, SIDEBAR, tabHeight());
		if (chestsActive) {
			drawActiveTab(g, tabY);
		}
		drawIcon(g, ICON_CHESTS, windowX + 1 + SIDEBAR / 2, tabY + tabHeight() / 2, TAB_ICON,
				tabColor(tabIndex, chestsActive, chestsHover));
		if (chestsHover) {
			hoveredDescription = "Chests";
		}

		// flowing accent indicator that slides to whichever cell is active (search
		// cell, or the current category). Tracked window-relative so dragging the
		// window doesn't make it lag behind the tabs.
		int searchCellY = sidebarTop + 6;
		int tab = chestsActive ? 3 + Category.values().length
				: seedsActive ? 2 + Category.values().length
				: previewActive ? 1 + Category.values().length
				: searchActive ? 0 : 1 + activeTab.ordinal();
		if (lastTab != tab) {
			lastTab = tab;
			wheel.jump(activeScroll());
		}
		int indY = searchCellY + Math.round(indicator.toward(tab) * tabHeight());
		Render2D.verticalGradient(g, windowX + 1 + SIDEBAR - 2, indY + 8, 2, tabHeight() - 16,
				Theme.flowingAccent(0.0f), Theme.flowingAccent(0.5f));

		// content region
		int contentX = windowX + 1 + SIDEBAR + 1;
		int contentTop = windowY + 3;
		int contentWidth = windowWidth - SIDEBAR - 3;
		int contentBottom = windowY + windowHeight - 1;

		// diagonal hatching is the content-area background; module boxes paint an
		// opaque interior over it, so the stripes only show in the gaps between them
		g.blitSprite(GuiPipeline.TEXTURED, STRIPES, contentX, sidebarTop, contentWidth, contentBottom - sidebarTop);

		int flowTop = contentTop;
		if (searchActive) {
			results.update(SEARCH.text());
			if (Render2D.hovered(mouseX, mouseY, searchFieldX(), searchFieldY(), searchFieldW(), SEARCH_FIELD_HEIGHT)) {
				hoveredDescription = results.fieldHint(searchFieldX() + searchFieldW() - 2, mouseX);
			}
			drawSearchField(g, contentX + PAD, contentTop + 4, contentWidth - 2 * PAD);
			flowTop = contentTop + SEARCH_FIELD_HEIGHT + 4;
		} else if (previewActive) {
			drawSceneTabs(g, contentX + PAD, contentTop + 4, contentWidth - 2 * PAD, mouseX, mouseY);
			flowTop = contentTop + SEARCH_FIELD_HEIGHT + 4;
		}
		int flowHeight = contentBottom - flowTop;
		flowHeightCache = flowHeight; // what the scroll clamp must measure against

		// Preview tab: the model takes a column of its own beside the boxes when there is room
		// for both, and otherwise rides at the top of the single column, scrolling with it
		int flowX = contentX;
		int flowWidth = contentWidth;
		boolean previewBeside = previewActive && contentWidth >= PREVIEW_SIDE_W;
		if (previewBeside) {
			renderScene(g, contentX + PAD, flowTop + PAD, COLUMN_W, flowHeight - 2 * PAD, mouseX, mouseY);
			flowX = contentX + COLUMN_W + PAD;
			flowWidth = contentWidth - COLUMN_W - PAD;
		}

		g.enableScissor(contentX, flowTop, contentX + contentWidth, contentBottom);
		List<GroupBox> boxes = activeBoxes();
		if (seedsActive) {
			SEED_PANEL.render(g, contentX + PAD, contentTop + PAD, contentWidth - 2 * PAD,
					contentBottom - contentTop - 2 * PAD, mouseX, mouseY, Theme.accent1);
			contentHeightCache = 0;
		} else if (chestsActive) {
			CHEST_PANEL.render(g, contentX + PAD, contentTop + PAD, contentWidth - 2 * PAD,
					contentBottom - contentTop - 2 * PAD, mouseX, mouseY, Theme.accent1);
			contentHeightCache = 0;
		} else if (listing()) {
			String resultHint = results.draw(g, flowX + PAD, flowTop + 1,
					flowWidth - 2 * PAD, flowHeight - 1, mouseX, mouseY, false);
			if (resultHint != null) hoveredDescription = resultHint;
			contentHeightCache = 0;
		} else if (boxes.isEmpty()) {
			String empty = searchActive ? "No matches" : "No modules here yet";
			Render2D.textNoShadow(g, empty, contentX + (contentWidth - Render2D.width(empty)) / 2,
					flowTop + flowHeight / 2 - 4, Theme.textDim);
			contentHeightCache = 0;
		} else {
			if (wheel.target() != activeScroll()) wheel.jump(activeScroll());
			int scroll = wheel.display(maxScroll());
			int columns = searchActive && results.detail() ? 1 : columnsFor(flowWidth);
			// whatever width the columns don't use is shared out between the gutters,
			// so the grid stays centred instead of leaving one ragged strip on the right
			int gutter = PAD + (flowWidth - columns * COLUMN_W - (columns + 1) * PAD) / (columns + 1);
			int[] columnY = new int[columns];
			Arrays.fill(columnY, flowTop + PAD - scroll);
			if (previewActive && !previewBeside) {
				renderScene(g, flowX + gutter, columnY[0], COLUMN_W, PREVIEW_STACKED_H, mouseX, mouseY);
				columnY[0] += PREVIEW_STACKED_H + PAD;
			}
			for (GroupBox box : boxes) {
				// shortest column wins, so boxes of different heights still pack tightly
				int column = 0;
				for (int c = 1; c < columns; c++) {
					if (columnY[c] < columnY[column]) {
						column = c;
					}
				}
				int boxX = flowX + gutter + column * (COLUMN_W + gutter);
				box.setBounds(boxX, columnY[column], COLUMN_W);
				box.render(g, mouseX, mouseY);
				if (mouseY >= flowTop && mouseY < contentBottom && box.hint() != null) {
					hoveredDescription = box.hint();
				} else if (mouseY >= flowTop && mouseY < contentBottom && box.titleHovered(mouseX, mouseY)) {
					hoveredDescription = box.getModule().getDescription();
				}
				columnY[column] += box.getHeight() + PAD;
			}
			int lowest = columnY[0];
			for (int c = 1; c < columns; c++) {
				lowest = Math.max(lowest, columnY[c]);
			}
			contentHeightCache = lowest + scroll - flowTop;

			if (contentHeightCache > flowHeight) {
				int barHeight = Math.max(flowHeight * flowHeight / contentHeightCache, 12);
				int barTravel = flowHeight - barHeight;
				int max = Math.max(0, contentHeightCache - flowHeight);
				int barY = flowTop + (max == 0 ? 0 : barTravel * scroll / max);
				Render2D.rect(g, contentX + contentWidth - 3, flowTop, 2, flowHeight, Theme.surface);
				Render2D.verticalGradient(g, contentX + contentWidth - 3, barY, 2, barHeight, Theme.accent1, Theme.accent2);
			}
		}
		g.disableScissor();

		// resize grip: three diagonal ticks in the bottom-right corner, same as the console
		boolean gripHover = resizing
				|| Render2D.hovered(mouseX, mouseY, gripX(), gripY(), GRIP, GRIP);
		int gripColor = gripHover ? Theme.text : Theme.textDim;
		for (int i = 0; i < 3; i++) {
			Render2D.rect(g, windowX + windowWidth - 3 - i * 3, windowY + windowHeight - 3, 2, 1, gripColor);
			Render2D.rect(g, windowX + windowWidth - 3, windowY + windowHeight - 3 - i * 3, 1, 2, gripColor);
		}
		pose.popMatrix();

		// icon toolbar, unscaled, above the window
		String toolbarLabel = ClickGuiToolbar.draw(g, screenX, screenY, width, ClickGuiToolbar.CLICKGUI);
		if (toolbarLabel != null) {
			hoveredDescription = toolbarLabel;
		}

		// tooltip renders unscaled, on top of everything
		if (hoveredDescription != null && !BlockPickerPopup.isOpen() && !MobPickerPopup.isOpen()
				&& !ItemPickerPopup.isOpen() && !BrewQueuePopup.isOpen() && !PatternPopup.isOpen() && !AreaPopup.isOpen()) {
			drawTooltip(g, hoveredDescription, screenX, screenY);
		}
		BlockPickerPopup.render(g, screenX, screenY);
		MobPickerPopup.render(g, screenX, screenY);
		ItemPickerPopup.render(g, screenX, screenY);
		BrewQueuePopup.render(g, screenX, screenY);
		PatternPopup.render(g, screenX, screenY);
		drawNotice(g);
		AreaPopup.render(g, screenX, screenY);
	}

	/**
	 * The strip along the top of the window, in the style Theme's "Top bar" selects.
	 *
	 * <p>Rainbow keeps the soft saturation it has always had — a full-value wheel up here
	 * reads as a neon glow and fights the window for attention. Accent is the same band
	 * drawn out of your two accent colors instead of the spectrum, and it ping-pongs across
	 * the width so the two ends meet in the same color rather than at a hard seam.
	 */
	private void drawTopBar(GuiGraphicsExtractor g) {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		int span = windowWidth - 2;
		if (theme.barStyle.is("Static")) {
			Render2D.rect(g, windowX + 1, windowY + 1, span, 2, theme.barColor.get());
			return;
		}
		boolean rainbow = theme.barStyle.is("Rainbow");
		float period = Math.max(1000.0f, 8000.0f / Math.max(0.05f, theme.barSpeed.getFloat()));
		float flow = (System.currentTimeMillis() % (long) period) / period;
		for (int i = 0; i < span; i++) {
			float t = ((float) i / span + flow) % 1.0f;
			g.fill(windowX + 1 + i, windowY + 1, windowX + 2 + i, windowY + 3,
					rainbow ? ColorUtil.hsb(t, 0.6f, 0.92f, 255)
							: Theme.accent(t < 0.5f ? t * 2.0f : (1.0f - t) * 2.0f));
		}
	}

	private int tabColor(int index, boolean active, boolean hovered) {
		float over = tabHover[index].toward(hovered);
		if (active) return Theme.text;
		return ColorUtil.lerp(0xFF525258, ColorUtil.lerp(Theme.textDim, Theme.text, 0.5f), over);
	}

	/** The selected tab cell: lighter body + skeet hatching + top/bottom border edges. */
	private void drawActiveTab(GuiGraphicsExtractor g, int tabY) {
		Render2D.rect(g, windowX + 1, tabY, SIDEBAR + 1, tabHeight(), Theme.window);
		g.blitSprite(GuiPipeline.TEXTURED, STRIPES, windowX + 1, tabY, SIDEBAR + 1, tabHeight());
		Render2D.rect(g, windowX + 1, tabY, SIDEBAR + 1, 1, Theme.frameBevel);
		Render2D.rect(g, windowX + 1, tabY + tabHeight() - 1, SIDEBAR + 1, 1, Theme.frameBevel);
	}

	/**
	 * Draws a white-on-transparent icon texture centered at (cx, cy), multiplied by
	 * {@code color} — so the same PNG serves the dim / hover / active tints. Passing
	 * the whole texture size as the "texture dimensions" makes the UVs span 0..1, so
	 * the icon scales to {@code size} regardless of the PNG's native resolution.
	 */
	private void drawIcon(GuiGraphicsExtractor g, Identifier icon, int cx, int cy, int size, int color) {
		g.blit(GuiPipeline.TEXTURED, icon, cx - size / 2, cy - size / 2,
				0.0f, 0.0f, size, size, size, size, color);
	}

	private void drawSearchIcon(GuiGraphicsExtractor g, int cx, int cy, int color) {
		drawIcon(g, ICON_SEARCH, cx, cy, TAB_ICON, color);
	}

	private void drawCategoryIcon(GuiGraphicsExtractor g, Category category, int cx, int cy, int color) {
		drawIcon(g, CATEGORY_ICONS.get(category), cx, cy, TAB_ICON, color);
	}

	private static void renderScene(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
		if (previewBlocks) {
			BLOCK_SCENE.render(g, x, y, w, h, mouseX, mouseY);
		} else {
			LIVE_PREVIEW.render(g, x, y, w, h, mouseX, mouseY);
		}
	}

	/** Character / Blocks switch, in the strip the search field uses on the search page. */
	private void drawSceneTabs(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
		Render2D.rect(g, x - 1, y - 1, w + 2, SEARCH_FIELD_HEIGHT + 2, Theme.borderDark);
		Render2D.rect(g, x, y, w, SEARCH_FIELD_HEIGHT, Theme.surface);
		int half = w / 2;
		for (int i = 0; i < PREVIEW_SCENES.length; i++) {
			int cellX = x + i * half;
			int cellW = i == 0 ? half : w - half;
			boolean active = previewBlocks == (i == 1);
			boolean hover = Render2D.hovered(mouseX, mouseY, cellX, y, cellW, SEARCH_FIELD_HEIGHT);
			if (active) {
				Render2D.rect(g, cellX, y, cellW, SEARCH_FIELD_HEIGHT, Theme.group);
				Render2D.rect(g, cellX, y + SEARCH_FIELD_HEIGHT - 1, cellW, 1, Theme.accent1);
			}
			String label = PREVIEW_SCENES[i];
			Render2D.textNoShadow(g, label, cellX + (cellW - Render2D.width(label)) / 2, y + 4,
					active ? Theme.text : hover ? ColorUtil.lerp(Theme.textDim, Theme.text, 0.5f) : Theme.textDim);
		}
		Render2D.rect(g, x + half, y + 3, 1, SEARCH_FIELD_HEIGHT - 6, Theme.border);
	}

	private void drawSearchField(GuiGraphicsExtractor g, int x, int y, int w) {
		Render2D.rect(g, x - 1, y - 1, w + 2, SEARCH_FIELD_HEIGHT + 2, Theme.borderDark);
		Render2D.rect(g, x, y, w, SEARCH_FIELD_HEIGHT, Theme.surface);
		int back = results.detail() ? 39 : 0;
		int tabs = results.drawTabs(g, x + w - 2, y + 4);
		SEARCH.render(g, x + 4, y + 4, w - 8 - back - tabs, true,
				w - tabs < 140 ? "Search..." : "Search settings or @filter");
		if (back > 0) Render2D.textNoShadow(g, "< Back", x + w - back, y + 4, Theme.accent1);
	}

	// field geometry mirrored from extractRenderState's content-region math, so
	// clicks can be mapped onto the text
	private int searchFieldX() {
		return windowX + 1 + SIDEBAR + 1 + PAD;
	}

	private int searchFieldY() {
		return windowY + 3 + 4;
	}

	private int searchFieldW() {
		return windowWidth - SIDEBAR - 3 - 2 * PAD;
	}

	private int gripX() {
		return windowX + windowWidth - GRIP;
	}

	private int gripY() {
		return windowY + windowHeight - GRIP;
	}

	private void drawTooltip(GuiGraphicsExtractor g, String text, int mouseX, int mouseY) {
		int w = Render2D.width(text);
		int tx = mouseX + 10;
		int ty = mouseY < 26 ? mouseY + 13 : mouseY - 22;
		if (tx + w + 6 > g.guiWidth()) {
			tx = mouseX - w - 12;
		}
		tx = Math.clamp(tx, 3, Math.max(3, g.guiWidth() - w - 3));
		ty = Math.clamp(ty, 3, Math.max(3, g.guiHeight() - 12));
		Render2D.rect(g, tx - 3, ty - 3, w + 6, 15, Theme.panel);
		g.outline(tx - 3, ty - 3, w + 6, 15, Theme.border);
		Render2D.textNoShadow(g, text, tx, ty, Theme.text);
	}

	/**
	 * How far the content can scroll, against the same view height the renderer uses.
	 *
	 * <p>It used to be measured against {@code windowHeight - 4} while the renderer
	 * measured against the flow area, and on the search page those differ by the height
	 * of the search field: scrolling stopped ~20px early and the last row of a tall
	 * module box could not be reached. Plain tabs never showed it, because there the two
	 * happen to be equal.
	 */
	private int maxScroll() {
		return Math.max(contentHeightCache - flowHeightCache, 0);
	}

	@Override
	protected boolean scroll(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (BlockPickerPopup.mouseScrolled(scrollY, height)) {
			return true;
		}
		if (MobPickerPopup.mouseScrolled(scrollY)) {
			return true;
		}
		if (BrewQueuePopup.mouseScrolled(scrollY) || PatternPopup.mouseScrolled(scrollY) || AreaPopup.mouseScrolled(scrollY)) {
			return true;
		}
		if (ItemPickerPopup.mouseScrolled(scrollY)) {
			return true;
		}
		// an open dropdown scrolls its own list instead of the panel
		applyMode();
		if (seedsActive) {
			SEED_PANEL.mouseScrolled(toLocalX(mouseX), toLocalY(mouseY), scrollY);
			return true;
		}
		if (chestsActive) {
			CHEST_PANEL.mouseScrolled(toLocalX(mouseX), toLocalY(mouseY), scrollY);
			return true;
		}
		if (listing()) {
			results.scroll(scrollY);
			return true;
		}
		for (GroupBox box : activeBoxes()) {
			if (box.mouseScrolled(toLocalX(mouseX), toLocalY(mouseY), scrollY)) {
				return true;
			}
		}
		if (wheel.target() != activeScroll()) wheel.jump(activeScroll());
		setActiveScroll(wheel.move(-(int) (scrollY * 24), maxScroll()));
		return true;
	}

	@Override
	protected boolean click(MouseButtonEvent event, boolean doubleClick) {
		applyMode();
		// sx/sy address the unscaled surfaces — the popups and the toolbar; mx/my address
		// everything inside the frame, which zoom moves out from under the cursor
		double sx = event.x();
		double sy = event.y();
		double mx = toLocalX(sx);
		double my = toLocalY(sy);

		// an open picker popup eats all clicks first
		if (BlockPickerPopup.mouseClicked(null, sx, sy, event.button(), width, height)) {
			return true;
		}
		if (MobPickerPopup.mouseClicked(sx, sy, event.button(), width, height)) {
			return true;
		}
		if (BrewQueuePopup.mouseClicked(sx, sy, event.button(), width, height)
				|| PatternPopup.mouseClicked(sx, sy, event.button(), width, height)
				|| AreaPopup.mouseClicked(sx, sy, event.button(), width, height)) {
			return true;
		}
		if (ItemPickerPopup.mouseClicked(sx, sy, event.button(), width, height)) {
			return true;
		}

		// icon toolbar (above the window, so it gets first pick)
		int toolbarButton = ClickGuiToolbar.buttonAt(sx, sy, width);
		if (toolbarButton >= 0) {
			if (toolbarButton != ClickGuiToolbar.CLICKGUI) {
				ClickGuiToolbar.activate(toolbarButton, parent);
			}
			return true;
		}

		// resize grip, ahead of the boxes it sits on top of
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && Render2D.hovered(mx, my, gripX(), gripY(), GRIP, GRIP)) {
			resizing = true;
			return true;
		}

		// search cell (sidebarTop + 6, matching the render)
		int tabY = windowY + 4 + 6;
		if (Render2D.hovered(mx, my, windowX + 1, tabY, SIDEBAR, tabHeight())) {
			searchActive = true;
			previewActive = false;
			chestsActive = false;
			seedsActive = false;
			SEARCH.selectAll(); // returning to search offers the old query up for replacement
			return true;
		}
		tabY += tabHeight();

		// category cells
		for (Category category : Category.values()) {
			if (Render2D.hovered(mx, my, windowX + 1, tabY, SIDEBAR, tabHeight())) {
				activeTab = category;
				searchActive = false;
				previewActive = false;
				chestsActive = false;
				seedsActive = false;
				return true;
			}
			tabY += tabHeight();
		}
		if (Render2D.hovered(mx, my, windowX + 1, tabY, SIDEBAR, tabHeight())) {
			previewActive = true;
			searchActive = false;
			chestsActive = false;
			seedsActive = false;
			return true;
		}
		tabY += tabHeight();
		if (Render2D.hovered(mx, my, windowX + 1, tabY, SIDEBAR, tabHeight())) {
			selectSeeds();
			return true;
		}
		tabY += tabHeight();
		if (Render2D.hovered(mx, my, windowX + 1, tabY, SIDEBAR, tabHeight())) {
			if (!chestsActive) {
				CHEST_PANEL.open(); // catches up in the background, behind loading dots
			}
			chestsActive = true;
			seedsActive = false;
			searchActive = false;
			previewActive = false;
			return true;
		}
		if (seedsActive && SEED_PANEL.mouseClicked(mx, my, event.button())) {
			return true;
		}
		// the Chests tab takes the content area, apart from the empty margin the window drags by
		if (chestsActive && CHEST_PANEL.mouseClicked(mx, my, event.button())) {
			return true;
		}

		// search field: place the caret / start a drag-selection
		if (previewActive && event.button() == InputConstants.MOUSE_BUTTON_LEFT
				&& Render2D.hovered(mx, my, searchFieldX(), searchFieldY(), searchFieldW(), SEARCH_FIELD_HEIGHT)) {
			previewBlocks = mx >= searchFieldX() + searchFieldW() / 2;
			return true;
		}
		if (previewActive && (previewBlocks ? BLOCK_SCENE.mouseClicked(mx, my, event.button())
				: LIVE_PREVIEW.mouseClicked(mx, my, event.button()))) {
			return true;
		}
		if (searchActive && event.button() == InputConstants.MOUSE_BUTTON_LEFT
				&& Render2D.hovered(mx, my, searchFieldX(), searchFieldY(), searchFieldW(), SEARCH_FIELD_HEIGHT)) {
			if (results.detail() && mx >= searchFieldX() + searchFieldW() - 40) {
				results.back();
				return true;
			}
			if (results.clickTab(SEARCH, searchFieldX() + searchFieldW() - 2, mx)) {
				searchScroll = 0;
				return true;
			}
			SEARCH.click(mx - (searchFieldX() + 4));
			draggingSearch = true;
			return true;
		}

		// Do not dispatch to a clipped row behind the search field.
		int top = windowY + 3 + (searchActive || previewActive ? SEARCH_FIELD_HEIGHT + 4 : 0);
		if (my >= top && my < windowY + windowHeight - 1 && listing()
				&& mx >= searchFieldX() && mx < searchFieldX() + searchFieldW()) {
			results.click(searchFieldX(), top + 1, searchFieldW(), mx, my, event.button(), false);
			return true;
		}
		if (my >= top && my < windowY + windowHeight - 1) {
			for (GroupBox box : activeBoxes()) {
				if (box.mouseClicked(mx, my, event.button())) return true;
			}
		}

		// anywhere else on the window drags it. The grab offset is in screen units — the
		// window's position is, and a zoomed offset would make it jump on the first drag.
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && Render2D.hovered(mx, my, windowX, windowY, windowWidth, windowHeight)) {
			draggingWindow = true;
			dragOffsetX = (int) sx - windowX;
			dragOffsetY = (int) sy - windowY;
			return true;
		}
		return false;
	}

	@Override
	protected boolean drag(MouseButtonEvent event, double dx, double dy) {
		applyMode();
		double sx = event.x();
		double sy = event.y();
		if (BlockPickerPopup.mouseDragged(sx, sy, width, height)
				|| MobPickerPopup.mouseDragged(sx, sy, width, height)
				|| ItemPickerPopup.mouseDragged(sx, sy, width, height)
				|| BrewQueuePopup.mouseDragged(sx, sy, width, height)
				|| PatternPopup.mouseDragged(sx, sy, width, height)
				|| AreaPopup.mouseDragged(sx, sy, width, height)) {
			return true;
		}
		if (resizing) {
			// The grip tracks the cursor in screen units either way; what changes is what it
			// writes to — the window's size, or the magnification of a fixed-shape window.
			if (zoomMode()) {
				float fitting = Math.min((float) (width - windowX) / BASE_W,
						(float) (height - windowY) / BASE_H);
				windowZoom = Math.clamp((float) (sx - windowX + 2) / BASE_W, MIN_ZOOM,
						Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, fitting)));
			} else {
				reflowW = Math.clamp((int) sx - windowX + 2, MIN_W, Math.max(width - windowX, MIN_W));
				reflowH = Math.clamp((int) sy - windowY + 2, MIN_H, Math.max(height - windowY, MIN_H));
				applyMode();
			}
			// a taller window can leave the view scrolled past the end of a short page
			setActiveScroll(activeScroll());
			return true;
		}
		if (draggingSearch) {
			SEARCH.drag(toLocalX(sx) - (searchFieldX() + 4));
			return true;
		}
		if (draggingWindow) {
			windowX = Math.clamp((int) sx - dragOffsetX, 0, Math.max(width - screenWidth(), 0));
			windowY = fitY((int) sy - dragOffsetY);
			return true;
		}
		if (SEED_PANEL.mouseDragged(toLocalX(sx), toLocalY(sy))) {
			return true;
		}
		if (CHEST_PANEL.mouseDragged(toLocalX(sx), toLocalY(sy))) {
			return true;
		}
		LIVE_PREVIEW.mouseDragged(toLocalX(sx));
		BLOCK_SCENE.mouseDragged(toLocalX(sx), toLocalY(sy));
		for (GroupBox box : activeBoxes()) {
			box.mouseDragged(toLocalX(sx), toLocalY(sy));
		}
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
		draggingWindow = false;
		draggingSearch = false;
		resizing = false;
		LIVE_PREVIEW.mouseReleased();
		BLOCK_SCENE.mouseReleased();
		SEED_PANEL.mouseReleased();
		CHEST_PANEL.mouseReleased(toLocalX(event.x()), toLocalY(event.y()));
		for (GroupBox box : activeBoxes()) {
			box.mouseReleased();
		}
		return false;
	}

	@Override
	protected boolean type(CharacterEvent event) {
		if (BlockPickerPopup.isOpen()) {
			return BlockPickerPopup.charTyped(event);
		}
		if (ItemPickerPopup.isOpen()) {
			return ItemPickerPopup.charTyped(event);
		}
		if (BrewQueuePopup.isOpen()) {
			return BrewQueuePopup.charTyped(event);
		}
		for (GroupBox box : activeBoxes()) {
			if (box.charTyped(event)) {
				return true;
			}
		}
		// swallow the charTyped that trails a just-completed keybind so the search
		// field doesn't type the bound letter
		if (BindComponent.recentlyBound()) {
			return true;
		}
		if (searchActive && SEARCH.charTyped(event)) {
			return true;
		}
		if (seedsActive && SEED_PANEL.charTyped(event)) {
			return true;
		}
		if (chestsActive && CHEST_PANEL.charTyped(event)) {
			return true;
		}
		return false;
	}

	/**
	 * True when the keyboard belongs to a text field here — the search cell (which
	 * owns the keys whenever its tab is up) or any open picker's filter. InventoryMove
	 * asks before turning WASD into movement, so typing always wins.
	 */
	public boolean isTyping() {
		if (searchActive || chestsActive || seedsActive || BlockPickerPopup.isOpen() || MobPickerPopup.isOpen() || ItemPickerPopup.isOpen()
				|| BrewQueuePopup.isOpen() || PatternPopup.isOpen() || AreaPopup.isOpen()) {
			return true;
		}
		for (GroupBox box : activeBoxes()) {
			if (box.typing()) { // a focused text row (color hex/RGB, string setting)
				return true;
			}
		}
		return false;
	}

	@Override
	protected boolean key(KeyEvent event) {
		if (BlockPickerPopup.isOpen()) {
			// its search field owns the keyboard while it's up
			if (BlockPickerPopup.keyPressed(event)) {
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
				BlockPickerPopup.close();
			}
			return true;
		}
		if (MobPickerPopup.isOpen() && event.key() == InputConstants.KEY_ESCAPE) {
			MobPickerPopup.close();
			return true;
		}
		if (ItemPickerPopup.isOpen()) {
			// its search field owns the keyboard while it's up
			if (ItemPickerPopup.keyPressed(event)) {
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
				ItemPickerPopup.close();
			}
			return true;
		}
		if (BrewQueuePopup.isOpen()) {
			if (BrewQueuePopup.keyPressed(event)) {
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
				BrewQueuePopup.close();
			}
			return true;
		}
		if (AreaPopup.isOpen()) {
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
				AreaPopup.close();
			}
			return true;
		}
		if (PatternPopup.isOpen()) {
			if (!PatternPopup.keyPressed(event)
					&& (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN)) {
				PatternPopup.close();
			}
			return true;
		}
		// boxes first so a focused text field swallows its keys (incl. Ctrl+F)
		for (GroupBox box : activeBoxes()) {
			if (box.keyPressed(event)) {
				return true;
			}
		}
		if (seedsActive && SEED_PANEL.keyPressed(event)) {
			return true;
		}
		// Esc on the Chests tab puts the picked chest down and clears its search before it closes
		if (chestsActive && CHEST_PANEL.keyPressed(event)) {
			return true;
		}
		if (event.key() == InputConstants.KEY_F && event.hasControlDown()) {
			searchActive = true;
			previewActive = false;
			chestsActive = false;
			seedsActive = false;
			SEARCH.selectAll();
			return true;
		}
		if (searchActive) {
			results.update(SEARCH.text());
			if (results.key(event.key())) return true;
			if (SEARCH.keyPressed(event)) {
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE && !SEARCH.isEmpty()) {
				SEARCH.clear();
				return true;
			}
		}
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE
				|| (key != Keys.NONE && key == UnluckyClient.INSTANCE.clickGuiKey)) {
			onClose();
			return true;
		}
		return false;
	}

	@Override
	public void onClose() {
		UnluckyClient.INSTANCE.config.save();
		if (parent != null) {
			minecraft.gui.setScreen(parent);
		} else {
			super.onClose();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
