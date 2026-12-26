package unlucky.utility.client.gui.seeds;

import unlucky.utility.client.gui.clickgui.FuturePalette;
import java.util.ArrayList;
import unlucky.utility.client.util.waypoints.NavigationPin;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.WorldOptions;
import unlucky.utility.client.gui.seeds.SeedWorld.Dimension;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/**
 * Seed Finder: type a seed, see its biomes on a map and jump to the nearest one of a kind. Drawn
 * inside both ClickGUIs, which only hand it a rectangle and their input. What is typed and shown
 * is shared between them and outlives the screen.
 */
public final class SeedPanel {
	public enum Style {
		SKEET, FUTURE
	}

	private enum Shape {
		/** Map on top, controls under it. */
		STACKED,
		/** Controls in a column left of the map. */
		SIDE,
		/** Controls only. */
		NARROW
	}

	private enum Field {
		NONE, SEED, SEARCH
	}

	private record Rect(int x, int y, int w, int h) {
		static final Rect NONE = new Rect(0, 0, 0, 0);

		boolean has(double mouseX, double mouseY) {
			return w > 0 && h > 0 && Render2D.hovered(mouseX, mouseY, x, y, w, h);
		}
	}

	private static final int PAD = 6;
	private static final int GAP = 4;
	private static final int FIELD_H = 16;
	private static final int TABS_H = 12;
	private static final int STATUS_H = 12;
	private static final int ITEM_H = 12;
	private static final int STRIP_H = 3 * (FIELD_H + GAP) + TABS_H;
	/** Typing settles this long before the map follows. */
	private static final long SETTLE_MS = 300;
	private static final long NOTICE_MS = 3000;

	/** Package-private for the gametest. */
	static final SeedMap MAP = new SeedMap();
	private static final TextBox SEED = new TextBox();
	private static final TextBox SEARCH = new TextBox();
	/** The seed typed in each world, by {@link #currentWorld()}. */
	private static final Map<String, String> SEEDS = new LinkedHashMap<>();
	/** The world the seed field belongs to; null until the panel first comes up in one. */
	private static String world;
	private static String seedText = "";
	private static long seedChangedAt;
	private static boolean seedSettled = true;
	private static boolean centered;
	private static int scroll;
	private static String notice = "";
	private static long noticeAt;

	private final Style style;
	private Field focus;
	private Field selecting = Field.NONE;
	private boolean panning, dragged;
	private static boolean structures;
	private Rect filter = Rect.NONE;
	private double panX, panY;

	private Rect bounds = Rect.NONE, seedField = Rect.NONE, worldButton = Rect.NONE, tabs = Rect.NONE;
	private Rect searchField = Rect.NONE, list = Rect.NONE, nearest = Rect.NONE, center = Rect.NONE;
	private Rect map = Rect.NONE, status = Rect.NONE;
	private int columns = 1;

	public SeedPanel(Style style) {
		this.style = style;
		focus = style == Style.SKEET ? Field.SEED : Field.NONE;
	}

	/** Called when the panel comes up: the first time, the map starts at the player. */
	public void open() {
		followWorld();
		if (!centered && Minecraft.getInstance().player != null) {
			centered = true;
			centerOnPlayer();
		}
	}

	public boolean contains(double mouseX, double mouseY) {
		return bounds.has(mouseX, mouseY);
	}

	/** Whether the keyboard is this panel's. Skeet's tab owns it for as long as it is up. */
	public boolean typing() {
		return focus != Field.NONE;
	}

	public void unfocus() {
		if (style == Style.FUTURE) {
			focus = Field.NONE;
		}
	}

	// ---- layout

	private void layout(int x, int y, int w, int h) {
		bounds = new Rect(x, y, w, h);
		boolean singleplayer = Minecraft.getInstance().getSingleplayerServer() != null;
		Shape shape = style == Style.SKEET && h >= 180 && w >= 260 ? Shape.STACKED
				: w >= 220 ? Shape.SIDE : Shape.NARROW;
		columns = 1;
		map = status = Rect.NONE;
		if (shape == Shape.STACKED) {
			int mapH = h - STATUS_H - GAP - Math.max(STRIP_H, h * 35 / 100);
			map = new Rect(x, y, w, mapH);
			status = new Rect(x, y + mapH, w, STATUS_H);
			int top = y + mapH + STATUS_H + GAP, bottom = y + h;
			int left = Math.clamp(w / 3, 100, 180);
			int rowY = controls(x, top, left, singleplayer);
			buttons(x, rowY, left);
			int rightX = x + left + PAD, rightW = w - left - PAD;
			searchField = new Rect(rightX, top, rightW, FIELD_H);
			list = new Rect(rightX, top + FIELD_H + GAP, rightW, bottom - top - FIELD_H - GAP);
			columns = Math.clamp(rightW / 110, 1, 3);
			return;
		}
		int columnW = shape == Shape.SIDE ? Math.clamp(w / 3, 100, 200) : w;
		int bottom = y + h;
		if (shape == Shape.SIDE) {
			map = new Rect(x + columnW + PAD, y, w - columnW - PAD, h - STATUS_H);
			status = new Rect(map.x, y + h - STATUS_H, map.w, STATUS_H);
		} else {
			// no map to write under, so the answer gets two lines of its own
			status = new Rect(x, bottom - 2 * STATUS_H, w, 2 * STATUS_H);
			bottom = status.y - 2;
		}
		int rowY = controls(x, y, columnW, singleplayer);
		searchField = new Rect(x, rowY, columnW, FIELD_H);
		rowY += FIELD_H + GAP;
		buttons(x, bottom - FIELD_H, columnW);
		list = new Rect(x, rowY, columnW, Math.max(0, bottom - FIELD_H - GAP - rowY));
	}

	/** Seed, the world's own seed and the dimension; returns the next free row. */
	private int controls(int x, int y, int w, boolean singleplayer) {
		seedField = new Rect(x, y, w, FIELD_H);
		y += FIELD_H + GAP;
		worldButton = singleplayer ? new Rect(x, y, w, FIELD_H) : Rect.NONE;
		y += singleplayer ? FIELD_H + GAP : 0;
		tabs = new Rect(x, y, w, TABS_H);
		return y + TABS_H + GAP;
	}

	private void buttons(int x, int y, int w) {
		int half = (w - GAP) / 2;
		nearest = new Rect(x, y, half, FIELD_H);
		center = new Rect(x + half + GAP, y, w - half - GAP, FIELD_H);
	}

	// ---- drawing

	public void render(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY, int accent) {
		layout(x, y, w, h);
		int toggle = searchField.w >= 150 ? 72 : 42;
		filter = new Rect(searchField.x + searchField.w - toggle, searchField.y, toggle, FIELD_H);
		searchField = new Rect(searchField.x, searchField.y, searchField.w - toggle - GAP, FIELD_H);
		followWorld();
		settleSeed(false);
		if (MAP.poll()) {
			MAP.center(MAP.result().x(), MAP.result().z());
		}
		field(g, seedField, SEED, focus == Field.SEED, "Seed", mouseX, mouseY, accent);
		if (worldButton.w > 0) {
			button(g, worldButton, label(worldButton.w, "Use this world's seed", "This world's seed", "This world"),
					true, mouseX, mouseY);
		}
		drawTabs(g, mouseX, mouseY, accent);
		field(g, searchField, SEARCH, focus == Field.SEARCH, "Search", mouseX, mouseY, accent);
		button(g, filter, structures ? label(filter.w, "Structures", "Sites") : label(filter.w, "Biomes", "Biome"), true, mouseX, mouseY);
		if (filter.has(mouseX, mouseY)) g.setTooltipForNextFrame(Component.literal(structures
				? "Show biomes" : "Show predicted structures"), mouseX, mouseY);
		drawList(g, mouseX, mouseY, accent);
		button(g, nearest, "Nearest", canSearch(), mouseX, mouseY);
		button(g, center, "Center", true, mouseX, mouseY);
		if (map.w > 0 && map.h > 0) {
			drawMap(g, mouseX, mouseY);
			drawStatus(g, mouseX, mouseY);
		} else {
			drawAnswer(g);
		}
	}

	private int fieldColor(boolean hover) {
		if (style == Style.FUTURE) return hover ? ColorUtil.withAlpha(FuturePalette.accent(), 40) : FuturePalette.chromeSurface(110);
		return hover ? Theme.surface : Theme.sidebar;
	}

	private void field(GuiGraphicsExtractor g, Rect r, TextBox box, boolean typing, String placeholder,
			int mouseX, int mouseY, int accent) {
		if (style == Style.FUTURE) {
			Render2D.rect(g, r.x, r.y, r.w, r.h, typing ? ColorUtil.withAlpha(accent, 54) : fieldColor(r.has(mouseX, mouseY)));
			box.render(g, r.x + 4, r.y + (r.h - 8) / 2, r.w - 8, typing, placeholder);
			return;
		}
		Render2D.rect(g, r.x, r.y, r.w, r.h, typing ? ColorUtil.withAlpha(accent, 200) : Theme.borderDark);
		Render2D.rect(g, r.x + 1, r.y + 1, r.w - 2, r.h - 2, fieldColor(r.has(mouseX, mouseY)));
		box.render(g, r.x + 4, r.y + 4, r.w - 8, typing, placeholder);
	}

	private void button(GuiGraphicsExtractor g, Rect r, String text, boolean enabled, int mouseX, int mouseY) {
		boolean hover = enabled && r.has(mouseX, mouseY);
		if (style == Style.FUTURE) {
			Render2D.rect(g, r.x, r.y, r.w, r.h, fieldColor(hover));
		} else {
			Render2D.rect(g, r.x, r.y, r.w, r.h, Theme.borderDark);
			Render2D.rect(g, r.x + 1, r.y + 1, r.w - 2, r.h - 2, fieldColor(hover));
		}
		Render2D.textNoShadow(g, text, r.x + (r.w - Render2D.width(text)) / 2, r.y + 4,
				!enabled ? ColorUtil.withAlpha(Theme.textDim, 110) : hover ? Theme.text : Theme.textDim);
	}

	private String tabLabel(Dimension dimension) {
		return dimension == Dimension.OVERWORLD
				? label(tabs.w / 3 + 4, "Overworld", "World", "OW") : dimension.label;
	}

	/** Left edge of a dimension tab; each is as wide as its label plus an equal share of the spare room. */
	private int tabLeft(int index) {
		Dimension[] all = Dimension.values();
		int before = 0, total = 0;
		for (int i = 0; i < all.length; i++) {
			int w = Render2D.width(tabLabel(all[i]));
			total += w;
			if (i < index) {
				before += w;
			}
		}
		return tabs.x + before + (tabs.w - total) * index / all.length;
	}

	private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY, int accent) {
		Dimension[] all = Dimension.values();
		for (int i = 0; i < all.length; i++) {
			int left = tabLeft(i), right = tabLeft(i + 1);
			boolean active = all[i] == MAP.dimension();
			boolean hover = tabs.has(mouseX, mouseY) && mouseX >= left && mouseX < right;
			if (style == Style.FUTURE) {
				Render2D.rect(g, left, tabs.y, right - left, tabs.h, active ? ColorUtil.withAlpha(accent, 90) : fieldColor(hover));
			}
			String text = tabLabel(all[i]);
			Render2D.textNoShadow(g, text, left + (right - left - Render2D.width(text)) / 2, tabs.y + (style == Style.FUTURE ? (tabs.h - 8) / 2 : 1),
					active || hover ? Theme.text : Theme.textDim);
			if (active && style == Style.SKEET) {
				Render2D.rect(g, left, tabs.y + tabs.h - 1, right - left, 1, accent);
			}
			if (i > 0) {
				Render2D.rect(g, left, tabs.y, 1, tabs.h, style == Style.FUTURE ? FuturePalette.seam(150) : Theme.borderDark);
			}
		}
	}

	private List<String> matches() {
		String query = SEARCH.text().trim().toLowerCase(Locale.ROOT);
		List<String> found = new ArrayList<>();
		for (String biome : structures && MAP.seed() != null ? SeedStructures.filters(MAP.dimension()) : MAP.biomes()) {
			if (query.isEmpty() || name(biome).toLowerCase(Locale.ROOT).contains(query)
					|| biome.contains(query.replace(' ', '_'))) {
				found.add(biome);
			}
		}
		return found;
	}

	private static String name(String biome) {
		if (biome.startsWith("#")) return SeedStructures.name(biome);
		return Component.translatable("biome.minecraft." + biome).getString();
	}

	private int rows(int count) {
		return (count + columns - 1) / columns;
	}

	private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY, int accent) {
		if (list.h <= 0) {
			return;
		}
		List<String> biomes = matches();
		if (biomes.isEmpty()) {
			String text = MAP.seed() == null ? "Enter a seed" : MAP.failed() ? "Failed to load"
					: MAP.biomes().isEmpty() ? loadingText() : "No matches";
			Render2D.textNoShadow(g, fit(text, list.w), list.x + 2, list.y + 2, Theme.textDim);
			return;
		}
		int total = rows(biomes.size()) * ITEM_H;
		scroll = Math.clamp(scroll, 0, Math.max(0, total - list.h));
		int cellW = (list.w - 4) / columns;
		g.enableScissor(list.x, list.y, list.x + list.w, list.y + list.h);
		for (int i = 0; i < biomes.size(); i++) {
			String biome = biomes.get(i);
			int x = list.x + i % columns * cellW, y = list.y + i / columns * ITEM_H - scroll;
			if (y + ITEM_H <= list.y || y >= list.y + list.h) {
				continue;
			}
			boolean picked = biome.equals(MAP.selected());
			boolean hover = list.has(mouseX, mouseY) && Render2D.hovered(mouseX, mouseY, x, y, cellW, ITEM_H);
			if (style == Style.FUTURE) {
				if (picked) Render2D.rect(g, x, y, cellW, ITEM_H, ColorUtil.withAlpha(accent, 112));
				else if (hover) Render2D.rect(g, x, y, cellW, ITEM_H, ColorUtil.withAlpha(Theme.text, 24));
			} else if (picked) {
				Render2D.rect(g, x, y, cellW, ITEM_H, fieldColor(true));
				Render2D.rect(g, x, y, 2, ITEM_H, accent);
			} else if (hover) {
				Render2D.rect(g, x, y, cellW, ITEM_H, ColorUtil.withAlpha(Theme.surface, 150));
			}
			Render2D.rect(g, x + 4, y + 2, 8, 8, Theme.borderDark);
			Render2D.rect(g, x + 5, y + 3, 6, 6, structures ? 0xFFFFCF65 : SeedWorld.color(biome));
			String full = name(biome), text = fit(full, cellW - 17);
			Render2D.textNoShadow(g, text, x + 15, y + 2, picked || hover ? Theme.text : Theme.textDim);
			if (hover && !text.equals(full)) {
				g.setTooltipForNextFrame(Component.literal(full), mouseX, mouseY);
			}
		}
		g.disableScissor();
		if (total > list.h) {
			int thumb = Math.max(10, list.h * list.h / total);
			int thumbY = list.y + (list.h - thumb) * scroll / (total - list.h);
			Render2D.rect(g, list.x + list.w - 2, list.y, 2, list.h,
					style == Style.FUTURE ? ColorUtil.withAlpha(Theme.borderDark, 190) : ColorUtil.withAlpha(Theme.surface, 200));
			Render2D.rect(g, list.x + list.w - 2, thumbY, 2, thumb, style == Style.FUTURE ? ColorUtil.withAlpha(accent, 212) : accent);
		}
	}

	private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		MAP.render(g, map.x, map.y, map.w, map.h);
		if (MAP.seed() == null) {
			String text = "Enter a seed to see its map";
			Render2D.textNoShadow(g, fit(text, map.w - 8),
					map.x + Math.max(4, (map.w - Render2D.width(text)) / 2), map.y + map.h / 2 - 4, Theme.textDim);
			return;
		}
		g.enableScissor(map.x, map.y, map.x + map.w, map.y + map.h);
		for (var site : MAP.sites()) {
			int sx = map.x + MAP.pixelX(site.x()), sy = map.y + MAP.pixelY(site.z());
			if (map.has(sx, sy)) {
				Render2D.rect(g, sx - 2, sy - 2, 5, 5, 0xFF3B2517);
				Render2D.rect(g, sx - 1, sy - 1, 3, 3, 0xFFFFCF65);
			}
		}
		int[] player = player();
		if (player != null) {
			marker(g, player[0], player[1], 0xFFFFFFFF);
		}
		SeedMap.Result result = MAP.result();
		if (result != null && result.found()) {
			marker(g, result.x(), result.z(), 0xFFFF3B3B);
		}
		var pin = NavigationPin.current();
		if (pin != null && pin.dimension.equals(MAP.dimension().level.identifier().getPath())) {
			marker(g, pin.pos.getX(), pin.pos.getZ(), 0xFF44FFCC);
		}
		g.disableScissor();
	}

	private void marker(GuiGraphicsExtractor g, int blockX, int blockZ, int color) {
		int x = map.x + MAP.pixelX(blockX), y = map.y + MAP.pixelY(blockZ);
		Render2D.rect(g, x - 3, y - 3, 7, 7, 0xFF000000);
		Render2D.rect(g, x - 2, y - 2, 5, 5, color);
	}

	/** Under the map: what the cursor is on, else the last answer; the map's own state on the right. */
	private void drawStatus(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		String right = MAP.seed() == null ? "" : MAP.failed() ? "Failed to load" : MAP.loading() ? loadingText()
				: (MAP.blockY() == SeedWorld.SURFACE_Y || MAP.dimension() != Dimension.OVERWORLD
						? "" : "Y " + MAP.blockY() + ", ") + MAP.step() + " blocks/px";
		int rightW = Render2D.width(right);
		Render2D.textNoShadow(g, right, status.x + status.w - rightW, status.y + 3, Theme.textDim);
		String left;
		if (noticeUp()) {
			left = notice;
		} else if (MAP.seed() != null && map.has(mouseX, mouseY)) {
			var site = nearby(mouseX, mouseY);
			String biome = MAP.biomeAt(mouseX - map.x, mouseY - map.y);
			left = site != null ? name(MAP.selected()) + " ?  " + site.x() + ", " + site.z()
					: MAP.blockX(mouseX - map.x) + ", " + MAP.blockZ(mouseY - map.y)
							+ (biome == null ? "" : " " + name(biome));
		} else {
			String[] answer = answer();
			left = answer[0] + (answer[1].isEmpty() ? "" : ", " + answer[1]);
		}
		Render2D.textNoShadow(g, fit(left, status.w - rightW - 6), status.x, status.y + 3, Theme.text);
	}

	private void drawAnswer(GuiGraphicsExtractor g) {
		String[] answer = answer();
		Render2D.textNoShadow(g, fit(answer[0], status.w), status.x, status.y + 2, Theme.text);
		Render2D.textNoShadow(g, fit(answer[1], status.w), status.x, status.y + 2 + STATUS_H, Theme.textDim);
	}

	private static String[] answer() {
		if (MAP.searching()) {
			return new String[] {"Searching" + dots(), ""};
		}
		SeedMap.Result result = MAP.result();
		if (result == null) {
			return new String[] {MAP.structure() ? "Predicted sites" : "Click to track", ""};
		}
		if (!result.found()) {
			return new String[] {"None found", "within " + SeedMap.REACH + " blocks"};
		}
		return new String[] {result.x() + ", " + result.z(), result.distance() + " away"};
	}

	private static boolean noticeUp() {
		return System.currentTimeMillis() - noticeAt < NOTICE_MS;
	}

	private static String dots() {
		return ".".repeat(1 + (int) (System.currentTimeMillis() / 350 % 3));
	}

	private static String loadingText() {
		return "Loading" + dots();
	}

	private static String fit(String text, int width) {
		if (Render2D.width(text) <= width) {
			return text;
		}
		return Render2D.font().plainSubstrByWidth(text, Math.max(0, width - Render2D.width(".."))) + "..";
	}

	private static String label(int width, String... options) {
		for (String option : options) {
			if (Render2D.width(option) <= width - 6) {
				return option;
			}
		}
		return fit(options[options.length - 1], width - 4);
	}

	// ---- actions

	/** What is typed in the seed field, kept in {@code config.json} between launches. */
	public static String savedSeed() {
		return SEED.text();
	}

	public static void restoreSeed(String seed) {
		SEED.setText(seed);
	}

	/** Every world's seed, kept in {@code config.json} beside the one on show. */
	public static JsonObject savedSeeds() {
		rememberSeed();
		JsonObject json = new JsonObject();
		SEEDS.forEach(json::addProperty);
		return json;
	}

	public static void restoreSeeds(JsonObject json) {
		SEEDS.clear();
		for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
			SEEDS.put(entry.getKey(), entry.getValue().getAsString());
		}
	}

	private static void rememberSeed() {
		if (world == null) {
			return;
		}
		if (SEED.text().isBlank()) {
			SEEDS.remove(world);
		} else {
			SEEDS.put(world, SEED.text());
		}
	}

	/** Swaps in the seed of the world the player is in now, and starts its map at the player. */
	private static void followWorld() {
		String now = unlucky.utility.client.util.WorldRecordStore.currentWorld();
		if (now == null || now.equals(world)) {
			return;
		}
		// A seed from before worlds were told apart goes to the first one opened
		boolean unclaimed = world == null && SEEDS.isEmpty();
		rememberSeed();
		world = now;
		if (!unclaimed) {
			SEED.setText(SEEDS.getOrDefault(now, ""));
		}
		settleSeed(true);
		if (Minecraft.getInstance().player != null) {
			centered = true;
			centerOnPlayer();
		}
	}

	/** Hands the typed seed to the map once typing pauses, read the way world creation reads it. */
	private static void settleSeed(boolean now) {
		if (!SEED.text().equals(seedText)) {
			seedText = SEED.text();
			seedChangedAt = System.currentTimeMillis();
			seedSettled = false;
		}
		if (seedSettled || !now && System.currentTimeMillis() - seedChangedAt < SETTLE_MS) {
			return;
		}
		seedSettled = true;
		OptionalLong parsed = seedText.isBlank() ? OptionalLong.empty() : WorldOptions.parseSeed(seedText);
		Long seed = parsed.isPresent() ? (Long) parsed.getAsLong() : null;
		if (!Objects.equals(seed, MAP.seed())) {
			MAP.setSeed(seed);
		}
	}

	private static boolean canSearch() {
		return MAP.seed() != null && MAP.selected() != null && !MAP.searching() && !MAP.failed();
	}

	private static void useWorldSeed() {
		var server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) {
			SEED.setText(Long.toString(server.getWorldGenSettings().options().seed()));
			settleSeed(true);
			centerOnPlayer();
		}
	}

	/** The player's block column in the shown dimension, or null when they have no place in it. */
	private static int[] player() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return null;
		}
		double x = mc.player.getX(), z = mc.player.getZ();
		var here = mc.level.dimension();
		var shown = MAP.dimension().level;
		if (here != shown) {
			if (here == Level.NETHER && shown == Level.OVERWORLD) {
				x *= 8;
				z *= 8;
			} else if (here == Level.OVERWORLD && shown == Level.NETHER) {
				x /= 8;
				z /= 8;
			} else {
				return null;
			}
		}
		return new int[] {(int) Math.floor(x), (int) Math.floor(z)};
	}

	private static void centerOnPlayer() {
		int[] at = player();
		MAP.center(at == null ? 0 : at[0], at == null ? 0 : at[1]);
	}

	private static void findNearest() {
		settleSeed(true);
		if (canSearch()) {
			int[] from = player();
			MAP.findNearest(from == null ? 0 : from[0], from == null ? 0 : from[1]);
		}
	}

	private static void pick(String biome) {
		MAP.select(biome.equals(MAP.selected()) ? null : biome);
	}

	// ---- input

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!contains(mouseX, mouseY)) {
			unfocus();
			return false;
		}
		boolean leftClick = button == InputConstants.MOUSE_BUTTON_LEFT;
		boolean rightClick = button == InputConstants.MOUSE_BUTTON_RIGHT;
		if (leftClick && filter.has(mouseX, mouseY)) {
			structures = !structures;
			MAP.select(null);
			SEARCH.clear();
			scroll = 0;
			focus = Field.SEARCH;
			return true;
		}
		if (seedField.has(mouseX, mouseY) || searchField.has(mouseX, mouseY)) {
			boolean seed = seedField.has(mouseX, mouseY);
			TextBox box = seed ? SEED : SEARCH;
			focus = seed ? Field.SEED : Field.SEARCH;
			if (rightClick) {
				box.clear();
			} else if (leftClick) {
				selecting = focus;
				box.click(mouseX - ((seed ? seedField : searchField).x + 4));
			}
			return true;
		}
		unfocus();
		if (map.has(mouseX, mouseY) && MAP.seed() != null) {
			if (leftClick) {
				panning = true;
				dragged = false;
				panX = mouseX;
				panY = mouseY;
			} else if (rightClick) {
				String at = MAP.blockX((int) mouseX - map.x) + " " + MAP.blockZ((int) mouseY - map.y);
				Minecraft.getInstance().keyboardHandler.setClipboard(at);
				notice = "Copied " + at;
				noticeAt = System.currentTimeMillis();
			}
			return true;
		}
		if (!leftClick) {
			return true;
		}
		if (worldButton.has(mouseX, mouseY)) {
			useWorldSeed();
		} else if (tabs.has(mouseX, mouseY)) {
			Dimension[] all = Dimension.values();
			int index = all.length - 1;
			while (index > 0 && mouseX < tabLeft(index)) {
				index--;
			}
			Dimension next = all[index];
			if (next != MAP.dimension()) {
				MAP.setDimension(next);
				scroll = 0;
				centerOnPlayer();
			}
		} else if (nearest.has(mouseX, mouseY)) {
			findNearest();
		} else if (center.has(mouseX, mouseY)) {
			centerOnPlayer();
		} else if (list.has(mouseX, mouseY)) {
			int cellW = (list.w - 4) / columns;
			int column = (int) (mouseX - list.x) / cellW;
			int index = ((int) (mouseY - list.y) + scroll) / ITEM_H * columns + column;
			List<String> biomes = matches();
			if (column < columns && index < biomes.size()) {
				pick(biomes.get(index));
			}
		}
		return true;
	}

	public boolean mouseDragged(double mouseX, double mouseY) {
		if (panning) {
			if (!dragged && Math.hypot(mouseX - panX, mouseY - panY) < 3) return true;
			dragged = true;
			MAP.pan(mouseX - panX, mouseY - panY);
			panX = mouseX;
			panY = mouseY;
			return true;
		}
		if (selecting != Field.NONE) {
			boolean seed = selecting == Field.SEED;
			(seed ? SEED : SEARCH).drag(mouseX - ((seed ? seedField : searchField).x + 4));
			return true;
		}
		return false;
	}

	private SeedStructures.Site nearby(double mx, double my) {
		SeedStructures.Site best = null;
		double distance = 5;
		for (var site : MAP.sites()) {
			double d = Math.hypot(mx - map.x - MAP.pixelX(site.x()), my - map.y - MAP.pixelY(site.z()));
			if (d < distance) {
				best = site;
				distance = d;
			}
		}
		return best;
	}

	public void mouseReleased() {
		if (panning && !dragged && MAP.seed() != null && Minecraft.getInstance().player != null) {
			var site = nearby(panX, panY);
			int x = site == null ? MAP.blockX((int)panX - map.x) : site.x();
			int z = site == null ? MAP.blockZ((int)panY - map.y) : site.z();
			NavigationPin.set(site == null ? "Seed" : name(MAP.selected()) + " ?", MAP.dimension().level.identifier().getPath(), x, null, z);
			notice = "Tracking " + x + " " + z;
			noticeAt = System.currentTimeMillis();
		}
		panning = false;
		selecting = Field.NONE;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (!contains(mouseX, mouseY)) {
			return false;
		}
		if (map.has(mouseX, mouseY)) {
			MAP.zoom(amount > 0 ? -1 : amount < 0 ? 1 : 0, mouseX - map.x, mouseY - map.y);
		} else if (list.has(mouseX, mouseY)) {
			scroll = Math.max(0, scroll - (int) Math.round(amount * 2 * ITEM_H));
		}
		return true;
	}

	private TextBox focused() {
		return focus == Field.SEED ? SEED : focus == Field.SEARCH ? SEARCH : null;
	}

	public boolean charTyped(CharacterEvent event) {
		TextBox box = focused();
		return box != null && box.charTyped(event);
	}

	public boolean keyPressed(KeyEvent event) {
		TextBox box = focused();
		if (box == null) {
			return false;
		}
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE) {
			// Esc backs out one thing at a time; the seed itself stays
			if (MAP.selected() != null) {
				MAP.select(null);
				return true;
			}
			if (!SEARCH.isEmpty()) {
				SEARCH.clear();
				return true;
			}
			if (style == Style.FUTURE) {
				unfocus();
				return true;
			}
			return false;
		}
		if (key == InputConstants.KEY_TAB) {
			focus = focus == Field.SEED ? Field.SEARCH : Field.SEED;
			return true;
		}
		if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			if (focus == Field.SEED) {
				settleSeed(true);
			} else {
				List<String> biomes = matches();
				if (!biomes.isEmpty() && !biomes.getFirst().equals(MAP.selected())) {
					MAP.select(biomes.getFirst());
				} else if (!biomes.isEmpty()) {
					findNearest(); // Enter picks the top match, Enter again goes to it
				}
			}
			return true;
		}
		return box.keyPressed(event);
	}
}
