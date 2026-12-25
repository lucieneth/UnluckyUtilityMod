package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Skeet-style checkbox row. */
public class BooleanComponent extends GuiComponent {
	public static final int HEIGHT = 13;

	private final BooleanSetting setting;
	private final GuiMotion check = new GuiMotion(105);

	public BooleanComponent(BooleanSetting setting) {
		this.setting = setting;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		float active = check.toward(setting.get());
		float hover = hoverAmount(hovered(mouseX, mouseY));
		Render2D.checkbox(g, x, y + 2, 8, active,
				ClickGuiPalette.accent2(), ClickGuiPalette.accent1());
		int labelColor = labelColor(active, hover);
		int hintWidth = setting.getMobList() == null ? 0 : Render2D.width("...") + 3;
		ScrollingText.draw(g, setting.getName(), x + 12, y + 2, width - 12 - hintWidth, labelColor);
		if (setting.getMobList() != null) {
			// hint that a right-click submenu exists
			String dots = "...";
			Render2D.textNoShadow(g, dots, x + width - Render2D.width(dots), y + 2,
					ColorUtil.withAlpha(Theme.textDim, 120 + Math.round(135 * hover)));
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!hovered(mouseX, mouseY)) {
			return false;
		}
		if (button == InputConstants.MOUSE_BUTTON_LEFT) {
			setting.toggle();
			return true;
		}
		if (button == InputConstants.MOUSE_BUTTON_RIGHT && setting.getMobList() != null) {
			unlucky.utility.client.gui.clickgui.MobPickerPopup.open(setting.getMobList(), setting.isMobListHostile());
			return true;
		}
		return false;
	}
}
