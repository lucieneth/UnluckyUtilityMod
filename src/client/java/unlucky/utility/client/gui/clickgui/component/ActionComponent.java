package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.settings.ActionSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** A one-click action button in a module's option list. */
public final class ActionComponent extends GuiComponent {
	public static final int HEIGHT = 13;

	private final ActionSetting setting;

	public ActionComponent(ActionSetting setting) {
		this.setting = setting;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		float hover = hoverAmount(hovered(mouseX, mouseY));
		Render2D.rect(g, x - 1, y, width + 2, 12, Theme.borderDark);
		Render2D.rect(g, x, y + 1, width, 10, ColorUtil.lerp(Theme.surface, Theme.window, hover));
		String label = setting.getName();
		ScrollingText.drawCentered(g, label, x + 2, y + 2, width - 4,
				ColorUtil.lerp(Theme.textDim, ClickGuiPalette.accent2(), hover));
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT || !hovered(mouseX, mouseY)) {
			return false;
		}
		setting.run();
		return true;
	}
}
