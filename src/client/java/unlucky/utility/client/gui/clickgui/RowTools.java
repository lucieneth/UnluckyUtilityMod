package unlucky.utility.client.gui.clickgui;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.component.BindComponent;
import unlucky.utility.client.gui.clickgui.component.GuiComponent;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.EntityListSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Shared hit boxes and affordances. Reserve the gutter even before the first edit
 * so the slider under the mouse never changes width during a drag. */
final class RowTools {
	static final int GUTTER = 11;
	private final Module module;
	private Setting<?> selected;
	private long highlightUntil;
	private Setting<?> hoveredSetting;
	private long showDefaultAt;
	String hint;

	RowTools(Module module) { this.module = module; }

	int reveal(List<GuiComponent> components, Setting<?> target) {
		selected = target;
		highlightUntil = System.currentTimeMillis() + 1800;
		int offset = 0;
		for (GuiComponent row : components) {
			if (row.setting() == target) {
				row.reveal();
				return offset;
			}
			if (row.isVisible()) offset += row.getHeight();
		}
		return target == module.bindSetting() ? offset : 0;
	}

	static String favoriteHint(Module module) {
		return module.isFavorite() ? "Remove from favorites" : "Add to favorites";
	}

	static void star(GuiGraphicsExtractor g, int x, int y, boolean favorite, boolean hover) {
		int color = hover ? Theme.text : favorite ? ClickGuiPalette.accent1() : Theme.textDim;
		// Thin outline for an empty star, solid fill for an existing favorite.
		Render2D.rect(g, x + 5, y + 1, 1, 2, color);
		Render2D.rect(g, x + 4, y + 3, 3, 1, color);
		Render2D.rect(g, x + 1, y + 4, 9, 1, color);
		for (int dx = -1; dx <= 1; dx += 2) {
			Render2D.rect(g, x + 5 + dx * 3, y + 5, 1, 1, color);
			Render2D.rect(g, x + 5 + dx * 2, y + 6, 1, 2, color);
			Render2D.rect(g, x + 5 + dx, y + 8, 1, 1, color);
			Render2D.rect(g, x + 5 + dx * 3, y + 8, 1, 2, color);
		}
		Render2D.rect(g, x + 5, y + 7, 1, 1, color);
		if (favorite) {
			Render2D.rect(g, x + 3, y + 5, 5, 1, color);
			Render2D.rect(g, x + 4, y + 6, 3, 2, color);
			Render2D.rect(g, x + 3, y + 8, 1, 2, color);
			Render2D.rect(g, x + 7, y + 8, 1, 2, color);
		}
	}

	private static void resetIcon(GuiGraphicsExtractor g, int x, int y, boolean hover) {
		int color = hover ? Theme.text : Theme.textDim;
		Render2D.rect(g, x + 2, y + 3, 6, 1, color);
		Render2D.rect(g, x + 8, y + 4, 1, 4, color);
		Render2D.rect(g, x + 3, y + 8, 5, 1, color);
		for (int i = 1; i <= 2; i++) {
			Render2D.rect(g, x + 2 + i, y + 3 - i, 1, 1, color);
			Render2D.rect(g, x + 2 + i, y + 3 + i, 1, 1, color);
		}
	}

	/** Return space used by the actions. Idle titles keep their entire original width. */
	int header(GuiGraphicsExtractor g, int right, int y, int mx, boolean hovered, boolean onBorder) {
		hint = null;
		if (!hovered) return 0;
		boolean modified = module.modified();
		int space = modified ? 2 * GUTTER : GUTTER;
		if (onBorder) Render2D.rect(g, right - space, y, space, GUTTER, Theme.window);
		boolean favorite = mx >= right - GUTTER && mx < right;
		star(g, right - GUTTER, y, module.isFavorite(), favorite);
		if (favorite) hint = favoriteHint(module);
		if (modified) {
			boolean reset = mx >= right - space && mx < right - GUTTER;
			resetIcon(g, right - space, y, reset);
			if (reset) hint = "Reset settings and bind";
		}
		return space;
	}

	boolean headerClick(int right, double mx, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT || mx >= right) return false;
		if (mx >= right - GUTTER) {
			module.setFavorite(!module.isFavorite());
			return true;
		}
		if (mx >= right - 2 * GUTTER && module.modified()) {
			module.resetSettings();
			return true;
		}
		return false;
	}

	void render(GuiGraphicsExtractor g, Setting<?> setting, int x, int y, int width, int mx, int my) {
		boolean inactive = setting == selected && !setting.isVisible();
		if (inactive || setting == selected && System.currentTimeMillis() < highlightUntil) {
			int color = inactive ? 0xFFFFCB60 : ClickGuiPalette.accent1();
			Render2D.rect(g, x - 2, y, width + 2, 12, ColorUtil.withAlpha(color, 46));
			Render2D.rect(g, x - 3, y, 2, 12, color);
		}
		if (!setting.editable()) return;
		if (!Render2D.hovered(mx, my, x, y, width, 12)) {
			if (hoveredSetting == setting) hoveredSetting = null;
			return;
		}
		boolean modified = setting.modified();
		boolean reset = modified && mx >= x + width - GUTTER;
		if (modified) resetIcon(g, x + width - GUTTER, y + 1, reset);
		long now = System.currentTimeMillis();
		if (hoveredSetting != setting) {
			hoveredSetting = setting;
			showDefaultAt = now + 450;
		}
		boolean pinned = QuickAccess.current().pinned(module, setting);
		if (pinned) Render2D.rect(g, x - 3, y + 3, 1, 6, ClickGuiPalette.accent1());
		if (reset || now >= showDefaultAt) {
			String prefix = reset ? "Reset to " : setting.getName() + "  /  Default ";
			hint = prefix + displayDefault(setting) + (inactive ? "  (inactive)" : "");
			if (!reset) hint += pinned ? "  /  MMB unpin" : "  /  MMB pin";
		}
	}

	boolean rowClick(Setting<?> setting, int x, int y, int width, double mx, double my, int button) {
		if (!setting.editable() || !Render2D.hovered(mx, my, x, y, width, 12)) return false;
		if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
			QuickAccess.current().togglePin(module, setting);
			hoveredSetting = setting;
			showDefaultAt = 0;
			return true;
		}
		if (button != InputConstants.MOUSE_BUTTON_LEFT || mx < x + width - GUTTER || !setting.modified()) return false;
		setting.reset();
		return true;
	}

	private static String displayDefault(Setting<?> setting) {
		Object value = setting.defaultValue();
		if (setting instanceof ColorSetting) return String.format(Locale.ROOT, "#%08X", value);
		if (setting instanceof KeybindSetting) return BindComponent.keyName((int) value);
		if (value instanceof Boolean flag) return flag ? "On" : "Off";
		if (value instanceof Collection<?> values) {
			if (setting instanceof EntityListSetting) return values.isEmpty() ? "All allowed" : values.size() + " excluded";
			return values.size() + " entries";
		}
		if (value instanceof Double number) return java.math.BigDecimal.valueOf(number).stripTrailingZeros().toPlainString();
		String text = String.valueOf(value);
		return text.isEmpty() ? "(empty)" : text.length() > 35 ? text.substring(0, 32) + "..." : text;
	}
}
