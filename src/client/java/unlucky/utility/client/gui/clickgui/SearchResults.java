package unlucky.utility.client.gui.clickgui;

import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.clickgui.ModuleSearch.Hit;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Same results and keyboard navigation in both skins, clipped by the host panel. */
final class SearchResults {
	static final String HELP = "@enabled  @disabled  @bound  @modified  @conflicts  @render";
	private static final int ROW = 15;
	private static final String[] TABS = {"Favorites", "Recent", "Pins"};
	private static final List<String> FILTERS = List.of("@favorite", "@recent", "@pinned");

	// Share the existing search panel. Tabs disappear while typing a free-form query.
	private boolean tabs() {
		return !detail() && (query.isEmpty() || FILTERS.contains(query));
	}

	private int tabWidth(int i) { return Render2D.width(TABS[i]) + 9; }

	String fieldHint(int right, int mx) {
		if (detail()) return "Esc to return to results";
		if (tabs()) {
			int x = right;
			for (int i = TABS.length - 1; i >= 0; i--) {
				x -= tabWidth(i);
				if (mx >= x) return switch (i) {
					case 0 -> "Star a module on its title";
					case 1 -> "Last 10 edited modules";
					default -> "Middle-click a setting to pin it";
				};
			}
		}
		return HELP;
	}

	int drawTabs(GuiGraphicsExtractor g, int right, int textY) {
		if (!tabs()) return 0;
		int x = right;
		for (int i = TABS.length - 1; i >= 0; i--) {
			int w = tabWidth(i);
			x -= w;
			boolean active = FILTERS.get(i).equals(query);
			Render2D.textNoShadow(g, TABS[i], x + 4, textY, active ? Theme.text : Theme.textDim);
			if (active) Render2D.rect(g, x + 3, textY + 9, w - 7, 1, ClickGuiPalette.accent1());
		}
		Render2D.rect(g, x - 1, textY, 1, 8, Theme.border);
		return right - x + 2;
	}

	boolean clickTab(TextBox input, int right, double mx) {
		if (!tabs()) return false;
		int x = right;
		for (int i = TABS.length - 1; i >= 0; i--) {
			x -= tabWidth(i);
			if (mx < x) continue;
			String filter = FILTERS.get(i);
			input.setText(query.equals(filter) ? "" : filter);
			input.selectAll();
			update(input.text());
			return true;
		}
		return false;
	}
	private List<Hit> hits = List.of();
	private String query = "";
	private int cursor;
	private int offset;
	private final GuiMotion.Scroll wheel = new GuiMotion.Scroll();
	private int height = ROW;
	private long refresh;
	private Hit selected;
	private final Consumer<Hit> open;

	SearchResults(Consumer<Hit> open) {
		this.open = open;
	}

	void update(String text) {
		long now = System.currentTimeMillis();
		boolean changed = !query.equals(text);
		if (changed) {
			query = text;
			selected = null;
			cursor = offset = 0;
			wheel.jump(0);
		} else if (selected != null || !text.contains("@") || now < refresh) {
			return;
		}
		refresh = now + 200;
		hits = text.isBlank() ? List.of() : ModuleSearch.find(UnluckyClient.INSTANCE.modules.all(), text);
		// If there is a single setting match, Enter should reveal it directly.
		if (changed && hits.size() == 2 && hits.getLast().setting() != null) cursor = 1;
		cursor = Math.min(cursor, Math.max(0, hits.size() - 1));
	}

	int count() { return hits.size(); }
	int contentHeight() { return Math.max(1, count()) * ROW; }
	boolean detail() { return selected != null; }

	boolean back() {
		if (!detail()) return false;
		selected = null;
		refresh = 0;
		return true;
	}

	private void select(Hit hit) {
		selected = hit;
		open.accept(hit);
	}

	private int maxScroll() { return Math.max(0, contentHeight() - height); }

	void scroll(double amount) {
		wheel.move(-(int) (amount * ROW * 2), maxScroll());
	}

	boolean key(int key) {
		if (detail()) return key == InputConstants.KEY_ESCAPE && back();
		if (hits.isEmpty()) return false;
		if (key == InputConstants.KEY_RETURN) {
			select(hits.get(cursor));
			return true;
		}
		if (key != InputConstants.KEY_UP && key != InputConstants.KEY_DOWN) return false;
		cursor = Math.clamp(cursor + (key == InputConstants.KEY_UP ? -1 : 1), 0, hits.size() - 1);
		wheel.jump(Math.clamp(offset, Math.max(0, (cursor + 1) * ROW - height), cursor * ROW));
		return true;
	}

	void click(int x, int y, int width, double mx, double my, int button, boolean future) {
		int index = (int) ((my - y + offset) / ROW);
		if (index < 0 || index >= count()) return;
		cursor = index;
		Hit hit = hits.get(index);
		if (hit.setting() == null && mx >= x + width - 16 && button == InputConstants.MOUSE_BUTTON_LEFT) {
			hit.module().setFavorite(!hit.module().isFavorite());
			refresh = 0;
		} else if (future && hit.setting() == null && button == InputConstants.MOUSE_BUTTON_LEFT) {
			QuickAccess.toggle(hit.module());
			refresh = 0;
		} else if (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT) {
			select(hit);
		}
	}

	String draw(GuiGraphicsExtractor g, int x, int y, int width, int height, int mx, int my, boolean future) {
		this.height = Math.max(ROW, height);
		offset = wheel.display(maxScroll());
		if (hits.isEmpty()) {
			String empty = switch (query) {
				case "@favorite" -> "Hover a title and click its star";
				case "@recent" -> "No recent edits";
				case "@pinned" -> "Middle-click a setting to pin it";
				default -> "No matches";
			};
			ScrollingText.draw(g, empty, x + 5, y + 4, width - 10, Theme.textDim);
			return null;
		}
		int accent = ClickGuiPalette.accent1();
		String tooltip = null;
		for (int i = offset / ROW; i < hits.size(); i++) {
			int top = y + i * ROW - offset;
			if (top >= y + height) break;
			Hit hit = hits.get(i);
			var module = hit.module();
			boolean heading = hit.setting() == null;
			boolean hover = my >= y && my < y + height && Render2D.hovered(mx, my, x, top, width, ROW);
			if (hover || i == cursor || heading) {
				Render2D.rect(g, x, top, width - 2, ROW - 1, ColorUtil.withAlpha(
						hover || i == cursor ? accent : Theme.text, hover ? 65 : i == cursor ? 38 : 15));
			}
			if (i == cursor) Render2D.rect(g, x, top, 2, ROW - 1, accent);
			if (heading) {
				String category = module.getCategory().displayName();
				int categoryWidth = width >= 200 ? Render2D.width(category) + 10 : 0;
				ScrollingText.draw(g, module.getName(), x + 6, top + 3, width - 24 - categoryWidth,
						module.isEnabled() ? accent : Theme.text);
				if (categoryWidth > 0) Render2D.textNoShadow(g, category, x + width - 15 - categoryWidth, top + 3, Theme.textDim);
				if (hover) RowTools.star(g, x + width - 15, top + 2, module.isFavorite(), mx >= x + width - 16);
				if (hover) tooltip = mx >= x + width - 16 ? RowTools.favoriteHint(module)
						: future ? "Left click to toggle, right click to open" : module.getDescription();
			} else {
				var setting = hit.setting();
				boolean active = setting.isVisible();
				Render2D.textNoShadow(g, ">", x + 9, top + 3, active ? accent : Theme.textDim);
				ScrollingText.draw(g, setting.getName(), x + 19, top + 3, width - 24, active ? Theme.text : Theme.textDim);
				if (hover) tooltip = module.getName() + " / " + setting.getName()
						+ (active ? "" : "  (inactive in current mode)");
			}
		}
		if (maxScroll() > 0) {
			int h = Math.max(6, height * height / contentHeight());
			Render2D.rect(g, x + width - 2, y + offset * (height - h) / maxScroll(), 2, h, accent);
		}
		return tooltip;
	}
}
