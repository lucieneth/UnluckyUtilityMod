package unlucky.utility.client.gui.clickgui;

import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;

/**
 * Menu and control colors resolved from the active style. Future uses the same
 * accent at both ends of a gradient and derives its glass surfaces from that hue.
 */
public final class ClickGuiPalette {
	private ClickGuiPalette() {
	}

	/** True while the Future renderer is the selected style, and so the one drawing. */
	public static boolean future() {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		return theme != null && theme.clickGuiStyle.is("Future");
	}

	public static int popupButton(boolean active) {
		if (future()) return active ? hover() : inset();
		return active ? Theme.panel : Theme.surface;
	}

	public static int edge() { return future() ? FuturePalette.seam(205) : Theme.borderDark; }
	public static int inset() { return future() ? FuturePalette.chromeSurface(155) : Theme.sidebar; }
	public static int hover() { return future() ? ColorUtil.withAlpha(FuturePalette.accent(), 85) : Theme.surface; }
	public static int stripe() { return future() ? FuturePalette.panelSurface(100) : Theme.window; }
	public static int headerDim() { return future() ? 0xFFDADAE1 : Theme.textDim; }

	/** Gradient start, or Future's single accent. */
	public static int accent1() {
		return future() ? FuturePalette.accent() : Theme.accent1;
	}

	/** Gradient end, or Future's single accent. */
	public static int accent2() {
		return future() ? FuturePalette.accent() : Theme.accent2;
	}

	/** Point on the accent ramp, t in [0, 1] — flat under Future. */
	public static int accent(float t) {
		return future() ? FuturePalette.accent() : Theme.accent(t);
	}
}
