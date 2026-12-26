package unlucky.utility.client.gui.clickgui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/**
 * The parts every picker popup shares: title, search row with a flat button beside it, and
 * list rows. Future follows the module panels (see {@link MenuPanel}); the other style keeps
 * its boxed controls. Drawing and hit tests read the same positions from here.
 */
final class PopupUi {
	private PopupUi() {
	}

	/** Top of the first control row under the title. */
	static int toolY(int y) {
		return y + MenuPanel.metric(MenuPanel.HEADER + 1, 16);
	}

	/** Height of the strip a popup is dragged by. */
	static int dragH() {
		return MenuPanel.metric(MenuPanel.HEADER + 1, 15);
	}

	/** Space between the list and the popup's bottom edge. */
	static int bottomPad() {
		return MenuPanel.metric(1, 4);
	}

	static int listHeight(int height, int header) {
		return height - header - bottomPad();
	}

	static void title(GuiGraphicsExtractor g, int x, int y, int w, String title) {
		if (ClickGuiPalette.future()) {
			// "Blocks (19)" splits into the name and the "[19]" a module list has
			int count = title.endsWith(")") ? title.lastIndexOf(" (") : -1;
			if (count < 0) MenuPanel.title(g, x, y, w, title, null);
			else MenuPanel.title(g, x, y, w, title.substring(0, count), "[" + title.substring(count + 2, title.length() - 1) + "]");
		}
		else Render2D.textNoShadow(g, title, x + 6, y + 5, Theme.text);
	}

	// ---- search; reserved is the room kept free on the right for buttons

	private static int searchLeft(int x) {
		return x + MenuPanel.metric(1, 6);
	}

	private static int searchW(int w, int reserved) {
		return w - reserved - MenuPanel.metric(2, 12);
	}

	static int searchTextX(int x) {
		return x + MenuPanel.metric(6, 9);
	}

	static void search(GuiGraphicsExtractor g, TextBox box, int x, int y, int w, int reserved, String hint) {
		int left = searchLeft(x), top = toolY(y), width = searchW(w, reserved);
		if (ClickGuiPalette.future()) {
			Render2D.rect(g, left, top, width, MenuPanel.ROW - 1, ColorUtil.withAlpha(ClickGuiPalette.accent1(), 54));
			MenuPanel.seam(g, x, top + MenuPanel.ROW - 1, w);
			box.render(g, searchTextX(x), top + 3, width - 10, true, hint);
			return;
		}
		Render2D.rect(g, left - 1, top - 1, width + 2, 15, ClickGuiPalette.edge());
		Render2D.rect(g, left, top, width, 13, Theme.surface);
		box.render(g, searchTextX(x), top + 2, width - 6, true, hint);
	}

	static boolean overSearch(double mx, double my, int x, int y, int w, int reserved) {
		return Render2D.hovered(mx, my, searchLeft(x), toolY(y), searchW(w, reserved), 13);
	}

	// ---- the "Clear" button at the end of the search row

	static final int CLEAR_RESERVED = 40;

	private static int clearX(int x, int w) {
		return x + w - MenuPanel.metric(40, 42);
	}

	private static int clearW() {
		return MenuPanel.metric(39, 36);
	}

	static void clear(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		boolean hover = overClear(mx, my, x, y, w);
		int left = clearX(x, w), top = toolY(y);
		if (ClickGuiPalette.future()) {
			button(g, left, top, clearW(), "Clear", hover);
			return;
		}
		Render2D.rect(g, left - 1, top - 1, 38, 15, ClickGuiPalette.edge());
		Render2D.rect(g, left, top, 36, 13, ClickGuiPalette.popupButton(hover));
		Render2D.textNoShadow(g, "Clear", left + 7, top + 3, hover ? Theme.text : Theme.textDim);
	}

	static boolean overClear(double mx, double my, int x, int y, int w) {
		return Render2D.hovered(mx, my, clearX(x, w), toolY(y), clearW(), 13);
	}

	/** 13px high button. Under Future a cell with a divider on its left, in the pixel before it. */
	static void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean hover) {
		if (ClickGuiPalette.future()) {
			Render2D.rect(g, x - 1, y, 1, 13, ClickGuiPalette.edge());
			MenuPanel.cell(g, x, y, w, 13, label, false, hover);
			return;
		}
		Render2D.rect(g, x - 1, y - 1, w + 2, 15, ClickGuiPalette.edge());
		Render2D.rect(g, x, y, w, 13, ClickGuiPalette.popupButton(hover));
		Render2D.textNoShadow(g, label, x + (w - Render2D.width(label)) / 2, y + 3, hover ? Theme.text : Theme.textDim);
	}

	// ---- rows

	static boolean overRow(double mx, double my, int x, int rowY, int w, int h) {
		return ClickGuiPalette.future()
				? Render2D.hovered(mx, my, x + 1, rowY, w - 2, h)
				: Render2D.hovered(mx, my, x + 2, rowY, w - 8, h);
	}

	/** Future marks a chosen row by filling it, as an enabled module is; otherwise see {@link #check}. */
	static void row(GuiGraphicsExtractor g, int x, int rowY, int w, int h, boolean selected, boolean hover) {
		if (ClickGuiPalette.future()) MenuPanel.row(g, x, rowY, w, h, selected, hover);
		else if (hover) Render2D.rect(g, x + 2, rowY, w - 8, h, 0x18FFFFFF);
	}

	static void check(GuiGraphicsExtractor g, int x, int boxY, int w, boolean selected) {
		if (ClickGuiPalette.future()) return;
		int boxX = x + w - 18;
		Render2D.rect(g, boxX - 1, boxY - 1, 11, 11, ClickGuiPalette.edge());
		Render2D.rect(g, boxX, boxY, 9, 9,
				selected ? ClickGuiPalette.accent1() : ColorUtil.withAlpha(Theme.textDim, 70));
	}

	static int rowText(boolean selected, boolean hover) {
		if (ClickGuiPalette.future()) return MenuPanel.rowText(selected, hover);
		return selected ? Theme.text : Theme.textDim;
	}

	static int wheel(double scrollY, int skeet) {
		return (int) (scrollY * MenuPanel.metric(20, skeet));
	}
}
