package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import unlucky.utility.client.settings.ItemListSetting;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ItemUtil;
import unlucky.utility.client.util.Render2D;

/**
 * Centered popup for an {@link ItemListSetting}: a search field, then a
 * scrollable list of items with icons and checkboxes.
 *
 * <p>Unlike the block picker, the catalog comes from the whole item registry
 * narrowed by the setting's filter — food-only, tools-only, and so on — which
 * is why the search box exists: even filtered, the list can be long. The
 * catalog (icons included) is built once on open; search only re-filters it.
 */
public final class ItemPickerPopup {
	private static final int WIDTH = 210;
	private static final int HEIGHT = 200;
	private static final int ROW = 18;

	private record Entry(Item item, ItemStack icon, String name, String search) {
	}

	private static ItemListSetting target;
	private static List<Entry> catalog = List.of();
	private static List<Entry> shown = List.of();
	private static final TextBox SEARCH = new TextBox();
	private static int scroll;
	// draggable position; MIN_VALUE = not placed yet, centered on first render
	private static int popX = Integer.MIN_VALUE;
	private static int popY;
	private static boolean draggingPopup;
	private static boolean draggingSearch;
	private static int dragOffX;
	private static int dragOffY;

	static {
		SEARCH.onChange(ItemPickerPopup::refilter);
	}

	private ItemPickerPopup() {
	}

	/** Where the list starts, below the title and the control rows. */
	private static int header() {
		return MenuPanel.metric(27, 34);
	}

	public static boolean isOpen() {
		return target != null;
	}

	public static void open(ItemListSetting setting) {
		target = setting;
		scroll = 0;
		SEARCH.clear();
		List<Entry> built = new ArrayList<>();
		// Names, icons and the filters themselves all read item components, which no
		// world has bound in the main menu — the list stays empty there instead.
		if (ItemUtil.componentsBound()) {
			for (Item item : BuiltInRegistries.ITEM) {
				if (!setting.filter().test(item)) {
					continue;
				}
				ItemStack icon = item.getDefaultInstance();
				if (icon.isEmpty()) {
					continue; // air, and anything else with no real stack
				}
				String name = icon.getHoverName().getString();
				built.add(new Entry(item, icon, name, name.toLowerCase(Locale.ROOT)));
			}
		}
		built.sort(Comparator.comparing(Entry::name));
		catalog = built;
		refilter();
	}

	public static void close() {
		target = null;
		catalog = List.of();
		shown = List.of();
	}

	private static void refilter() {
		String query = SEARCH.text().toLowerCase(Locale.ROOT).trim();
		if (query.isEmpty()) {
			shown = catalog;
		} else {
			List<Entry> matches = new ArrayList<>();
			for (Entry entry : catalog) {
				if (entry.search().contains(query)) {
					matches.add(entry);
				}
			}
			shown = matches;
		}
		scroll = 0;
	}

	public static void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (target == null) {
			return;
		}
		if (popX == Integer.MIN_VALUE) {
			popX = (g.guiWidth() - WIDTH) / 2;
			popY = (g.guiHeight() - HEIGHT) / 2;
		}
		int x = popX;
		int y = popY;

		MenuPanel.popup(g, x, y, WIDTH, HEIGHT);
		String title = target.getName() + "  (" + target.get().size() + ")";
		PopupUi.title(g, x, y, WIDTH, title);

		// search field, with a Clear button beside it
		PopupUi.search(g, SEARCH, x, y, WIDTH, PopupUi.CLEAR_RESERVED, "Search...");
		PopupUi.clear(g, x, y, WIDTH, mouseX, mouseY);

		// item list
		int listTop = y + header();
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		g.enableScissor(x, listTop, x + WIDTH, listTop + listHeight);
		int rowY = listTop - scroll;
		for (Entry entry : shown) {
			if (rowY + ROW >= listTop && rowY <= listTop + listHeight) {
				boolean selected = target.contains(entry.item());
				boolean hover = PopupUi.overRow(mouseX, mouseY, x, rowY, WIDTH, ROW);
				PopupUi.row(g, x, rowY, WIDTH, ROW, selected, hover);
				g.item(entry.icon(), x + 5, rowY + 1);
				Render2D.textNoShadow(g, entry.name(), x + 25, rowY + 5, PopupUi.rowText(selected, hover));
				PopupUi.check(g, x, rowY + 4, WIDTH, selected);
			}
			rowY += ROW;
		}
		if (shown.isEmpty()) {
			String empty = ItemUtil.componentsBound() ? "No matches" : "Join a world first";
			Render2D.textNoShadow(g, empty, x + (WIDTH - Render2D.width(empty)) / 2, listTop + listHeight / 2 - 4,
					Theme.textDim);
		}
		g.disableScissor();

		MenuPanel.scrollbar(g, x + WIDTH, listTop, listHeight, shown.size() * ROW, scroll, Theme.surface);
	}

	/** Consumes every click while open; clicking outside the panel closes it. */
	public static boolean mouseClicked(double mouseX, double mouseY, int button, int guiWidth, int guiHeight) {
		if (target == null) {
			return false;
		}
		int x = popX;
		int y = popY;
		if (!Render2D.hovered(mouseX, mouseY, x, y, WIDTH, HEIGHT)) {
			close();
			return true;
		}
		if (button != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		// drag by the title strip (above the search row)
		if (mouseY < y + PopupUi.dragH()) {
			draggingPopup = true;
			dragOffX = (int) mouseX - x;
			dragOffY = (int) mouseY - y;
			return true;
		}
		if (PopupUi.overSearch(mouseX, mouseY, x, y, WIDTH, PopupUi.CLEAR_RESERVED)) {
			SEARCH.click(mouseX - PopupUi.searchTextX(x));
			draggingSearch = true;
			return true;
		}
		if (PopupUi.overClear(mouseX, mouseY, x, y, WIDTH)) {
			target.clear();
			return true;
		}

		int listTop = y + header();
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		if (mouseY >= listTop && mouseY < listTop + listHeight) {
			int index = ((int) mouseY - listTop + scroll) / ROW;
			if (index >= 0 && index < shown.size()) {
				target.toggle(shown.get(index).item());
			}
		}
		return true;
	}

	public static boolean mouseDragged(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		if (draggingSearch) {
			SEARCH.drag(mouseX - PopupUi.searchTextX(popX));
			return true;
		}
		if (!draggingPopup) {
			return false;
		}
		popX = Math.clamp((int) mouseX - dragOffX, 0, Math.max(guiWidth - WIDTH, 0));
		popY = Math.clamp((int) mouseY - dragOffY, 0, Math.max(guiHeight - HEIGHT, 0));
		return true;
	}

	public static void mouseReleased() {
		draggingPopup = false;
		draggingSearch = false;
	}

	public static boolean mouseScrolled(double scrollY) {
		if (target == null) {
			return false;
		}
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		int max = Math.max(shown.size() * ROW - listHeight, 0);
		scroll = Math.clamp(scroll - PopupUi.wheel(scrollY, 18), 0, max);
		return true;
	}

	public static boolean charTyped(CharacterEvent event) {
		return target != null && SEARCH.charTyped(event);
	}

	public static boolean keyPressed(KeyEvent event) {
		return target != null && SEARCH.keyPressed(event);
	}
}
