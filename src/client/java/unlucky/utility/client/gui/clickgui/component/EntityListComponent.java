package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.MobPickerPopup;
import unlucky.utility.client.settings.EntityListSetting;
import unlucky.utility.client.ui.Theme;

/** A search result for a mob picker normally reached through a toggle's submenu. */
public final class EntityListComponent extends GuiComponent {
	private final EntityListSetting list;
	private final Boolean hostile;

	public EntityListComponent(EntityListSetting list, Boolean hostile) {
		this.list = list;
		this.hostile = hostile;
	}

	@Override public int getHeight() { return 13; }

	@Override
	public void render(GuiGraphicsExtractor g, int mx, int my) {
		ScrollingText.draw(g, list.getName() + "...", x, y + 2, width, Theme.text);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (button != InputConstants.MOUSE_BUTTON_LEFT || !hovered(mx, my)) return false;
		MobPickerPopup.open(list, hostile);
		return true;
	}
}
