package unlucky.utility.client.gui.clickgui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.FrameBlur;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Shared window chrome for the ClickGUI and standalone tools. Style is read on each draw
 * so loading a profile while a window is open also updates its backdrop and controls. */
public final class MenuPanel {
	private MenuPanel() {}

	public static void background(GuiGraphicsExtractor g, int skeetDim) {
		if (ClickGuiPalette.future()) {
			futureBackground(g, 1);
		} else {
			if (FrameBlur.screenWillClaim()) FrameBlur.claim(g);
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), skeetDim << 24);
		}
	}

	static void futureBackground(GuiGraphicsExtractor g, float progress) {
		var theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		if (theme.blur.get() && FrameBlur.claim(g)) FuturePanelBlur.beginFrame();
		int dim = Math.round(theme.backgroundDim.getFloat() * 2.55f * progress);
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), dim << 24);
	}

	static int glass() {
		var theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		return FuturePalette.panelSurface(Math.round(theme.panelOpacity.getFloat() * 2.55f));
	}

	/** Overlays cover other UI text, so they use the denser search-panel background. */
	public static void future(GuiGraphicsExtractor g, int x, int y, int w, int h, int header, boolean overlay) {
		FuturePanelBlur.registerPanel(x, y, w, h);
		int accent = FuturePalette.accent();
		g.outline(x, y, w, h, ColorUtil.withAlpha(accent, 212));
		Render2D.rect(g, x + 1, y + 1, w - 2, h - 2, overlay ? FuturePalette.chromeSurface(251) : glass());
		int bar = Math.min(header, h - 1);
		Render2D.rect(g, x + 1, y + 1, w - 2, bar - 1, ColorUtil.withAlpha(accent, 135));
		if (bar < h - 1) Render2D.rect(g, x + 1, y + bar, w - 2, 1, FuturePalette.seam(150));
	}

	public static void window(GuiGraphicsExtractor g, int x, int y, int w, int h, int header) {
		if (ClickGuiPalette.future()) {
			future(g, x, y, w, h, header, false);
			return;
		}
		Render2D.rect(g, x - 2, y - 2, w + 4, h + 4, Theme.frame);
		Render2D.rect(g, x, y, w, h, Theme.window);
		g.outline(x, y, w, h, Theme.frameBevel);
	}

	static void popup(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		if (ClickGuiPalette.future()) {
			future(g, x, y, w, h, HEADER, true);
			return;
		}
		Render2D.rect(g, x - 1, y - 1, w + 2, h + 2, Theme.borderDark);
		Render2D.rect(g, x, y, w, h, Theme.window);
		g.outline(x, y, w, h, Theme.border);
	}

	public static void field(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.outline(x - 1, y - 1, w + 2, h + 2, ClickGuiPalette.edge());
		Render2D.rect(g, x, y, w, h, ClickGuiPalette.future() ? FuturePalette.chromeSurface(190) : Theme.surface);
	}

	public static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover) {
		g.outline(x - 1, y - 1, w + 2, h + 2, hover && ClickGuiPalette.future()
				? ClickGuiPalette.accent1() : ClickGuiPalette.edge());
		Render2D.rect(g, x, y, w, h, hover ? ClickGuiPalette.hover() : ClickGuiPalette.inset());
	}

	// ---- Future controls, on the metrics of the module panels: 12px header, 14px
	// rows running edge to edge with a seam under each, and no boxes around controls.
	// x and w are always the window's own bounds; the 1px outline is left alone.

	public static final int HEADER = 12;
	public static final int ROW = 14;

	/** Picks between the Future layout's value and the original one. */
	public static int metric(int future, int skeet) {
		return ClickGuiPalette.future() ? future : skeet;
	}

	/** Header text: title on the left, an optional "[n]" or status on the right. */
	public static void title(GuiGraphicsExtractor g, int x, int y, int w, String title, String right) {
		int rightW = right == null || right.isEmpty() ? 0 : Math.min(w / 2, Render2D.width(right));
		ScrollingText.draw(g, title, x + 5, y + 2, w - rightW - 12, Theme.text);
		if (rightW > 0) ScrollingText.draw(g, right, x + w - rightW - 3, y + 2, rightW, Theme.text);
	}

	public static void seam(GuiGraphicsExtractor g, int x, int y, int w) {
		Render2D.rect(g, x + 1, y, w - 2, 1, FuturePalette.seam(150));
	}

	/** Row fill plus the seam in its last pixel. */
	public static void row(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean active, boolean hover) {
		if (active) Render2D.rect(g, x + 1, y, w - 2, h - 1, ColorUtil.withAlpha(FuturePalette.accent(), 112));
		if (hover) Render2D.rect(g, x + 1, y, w - 2, h - 1, ColorUtil.withAlpha(Theme.text, 24));
		seam(g, x, y + h - 1, w);
	}

	/** Flat text field filling part of a row; draw its text at x + 6, y + 3. */
	public static void fieldRow(GuiGraphicsExtractor g, int x, int y, int w, boolean focused, boolean hover) {
		if (focused) {
			Render2D.rect(g, x + 1, y, w - 2, ROW - 1, ColorUtil.withAlpha(FuturePalette.accent(), 54));
		} else if (hover) {
			Render2D.rect(g, x + 1, y, w - 2, ROW - 1, ColorUtil.withAlpha(Theme.text, 24));
		}
		seam(g, x, y + ROW - 1, w);
	}

	/** Tab or flat button: a filled cell with centred text. Bounds are the cell's own. */
	public static void cell(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean active, boolean hover) {
		if (active || hover) {
			Render2D.rect(g, x, y, w, h, ColorUtil.withAlpha(FuturePalette.accent(), active ? 90 : 40));
		}
		ScrollingText.drawCentered(g, label, x + 1, y + (h - 8) / 2, w - 2, active || hover ? Theme.text : Theme.textDim);
	}

	/** Equal cells across a window, split by seams, with one underneath. {@code active} may be -1. */
	public static void cells(GuiGraphicsExtractor g, int x, int y, int w, int h, String[] labels, int active, double mx, double my) {
		int hover = cellAt(mx, my, x, y, w, h, labels.length);
		for (int i = 0; i < labels.length; i++) {
			int left = cellLeft(x, w, i, labels.length);
			int right = cellLeft(x, w, i + 1, labels.length);
			if (i > 0) Render2D.rect(g, left++, y, 1, h - 1, FuturePalette.seam(150));
			cell(g, left, y, right - left, h - 1, labels[i], i == active, i == hover);
		}
		seam(g, x, y + h - 1, w);
	}

	private static int cellLeft(int x, int w, int index, int count) {
		return x + 1 + (w - 2) * index / count;
	}

	/** Cell under the pointer for the same bounds as {@link #cells}, or -1. */
	public static int cellAt(double mx, double my, int x, int y, int w, int h, int count) {
		if (!Render2D.hovered(mx, my, x + 1, y, w - 2, h)) return -1;
		for (int i = count - 1; i > 0; i--) {
			if (mx >= cellLeft(x, w, i, count)) return i;
		}
		return 0;
	}

	/** Scrollbar on the window's right edge, or the original gradient bar with {@code skeetTrack}. */
	public static void scrollbar(GuiGraphicsExtractor g, int right, int top, int viewH, int contentH, int scroll, int skeetTrack) {
		if (contentH <= viewH || viewH <= 0) return;
		int barH = Math.min(viewH, Math.max(viewH * viewH / contentH, 10));
		int barY = top + (viewH - barH) * scroll / (contentH - viewH);
		if (ClickGuiPalette.future()) {
			Render2D.rect(g, right - 2, top, 2, viewH, ColorUtil.withAlpha(Theme.borderDark, 190));
			Render2D.rect(g, right - 2, barY, 2, barH, ColorUtil.withAlpha(FuturePalette.accent(), 212));
		} else {
			Render2D.rect(g, right - 4, top, 2, viewH, skeetTrack);
			Render2D.verticalGradient(g, right - 4, barY, 2, barH, Theme.accent1, Theme.accent2);
		}
	}

	/** Row text; what is on takes the accent, as an enabled module does. */
	public static int rowText(boolean active, boolean hover) {
		return active ? FuturePalette.accent() : rowText(hover);
	}

	/** Text that is off, or being pointed at, as on a module row. */
	public static int rowText(boolean hover) {
		return hover ? Theme.text : 0xFF7E7E7E;
	}
}
