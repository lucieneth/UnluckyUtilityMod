package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.BlockPickerPopup;
import unlucky.utility.client.settings.BlockListSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Button row that opens the block picker popup. */
public class BlockListComponent extends GuiComponent {
	private final BlockListSetting setting;

	public BlockListComponent(BlockListSetting setting) {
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
		String label = setting.get().size() + " selected...";
		ScrollingText.draw(g, label, x + 4, boxY + 2, width - 8, ColorUtil.lerp(Theme.textDim, Theme.text, hover));
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == InputConstants.MOUSE_BUTTON_LEFT && hovered(mouseX, mouseY)) {
			BlockPickerPopup.open(setting);
			return true;
		}
		return false;
	}
}
