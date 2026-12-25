package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.BrewQueuePopup;
import unlucky.utility.client.settings.BrewQueueSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Button row that opens the brew queue popup, summarising the queue on its face. */
public class BrewQueueComponent extends GuiComponent {
	private final BrewQueueSetting setting;

	public BrewQueueComponent(BrewQueueSetting setting) {
		this.setting = setting;
	}

	@Override
	public int getHeight() {
		return 26;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		ScrollingText.draw(g, setting.getName(), x, y + 2, width, Theme.textDim);
		int boxY = y + 12;
		float hover = hoverAmount(hovered(mouseX, mouseY));
		Render2D.rect(g, x - 1, boxY - 1, width + 2, 14, Theme.borderDark);
		Render2D.rect(g, x, boxY, width, 12, ColorUtil.lerp(Theme.surface, Theme.panel, hover));
		int orders = setting.get().size();
		String label = orders == 0
				? "Empty — click to add..."
				: orders + (orders == 1 ? " order, " : " orders, ") + setting.total() + " bottles";
		ScrollingText.draw(g, label, x + 4, boxY + 2, width - 8, ColorUtil.lerp(Theme.textDim, Theme.text, hover));
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == InputConstants.MOUSE_BUTTON_LEFT && hovered(mouseX, mouseY)) {
			BrewQueuePopup.open(setting);
			return true;
		}
		return false;
	}
}
