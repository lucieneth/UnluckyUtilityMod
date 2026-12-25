package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.settings.GroupSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Header row for a {@link GroupSetting}: click anywhere on it to open or shut the group. */
public class GroupComponent extends GuiComponent {
	public static final int HEIGHT = 13;

	private final GroupSetting setting;
	private final GuiMotion open = new GuiMotion(105);

	public GroupComponent(GroupSetting setting) {
		this.setting = setting;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		float active = open.toward(setting.isExpanded());
		float hover = hoverAmount(hovered(mouseX, mouseY));
		int labelColor = labelColor(active, hover);

		// the trailing dots are the only affordance, matching the list settings: an
		// open group already announces itself by the rows underneath it
		String dots = "...";
		int hintWidth = Render2D.width(dots) + 3;
		ScrollingText.draw(g, setting.getName(), x, y + 2, width - hintWidth, labelColor);
		Render2D.textNoShadow(g, dots, x + width - Render2D.width(dots), y + 2,
				ColorUtil.withAlpha(Theme.textDim, 120 + Math.round(135 * Math.max(hover, active))));
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT || !hovered(mouseX, mouseY)) {
			return false;
		}
		setting.toggle();
		return true;
	}
}
