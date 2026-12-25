package unlucky.utility.client.gui.clickgui.component;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** Skeet-style slider: label + value above a bordered gradient bar. */
public class SliderComponent extends GuiComponent {
	public static final int HEIGHT = 20;

	private final NumberSetting setting;
	private boolean dragging;
	private final GuiMotion fill = new GuiMotion(90);

	public SliderComponent(NumberSetting setting) {
		this.setting = setting;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		String value = setting.display();
		int valueWidth = Render2D.width(value);
		ScrollingText.draw(g, setting.getName(), x, y + 2, width - valueWidth - 3,
				labelColor(0, hoverAmount(dragging || hovered(mouseX, mouseY))));
		ScrollingText.drawRight(g, value, x, y + 2, width, Theme.text);

		int barY = y + 12;
		int barHeight = 5;
		float fraction = fill.toward(fraction());
		// recessed track with a 1px dark border
		Render2D.rect(g, x - 1, barY - 1, width + 2, barHeight + 2, Theme.borderDark);
		Render2D.rect(g, x, barY, width, barHeight, Theme.surface);
		int filled = (int) (width * fraction);
		if (filled > 0) {
			Render2D.horizontalGradient(g, x, barY, filled, barHeight,
					ClickGuiPalette.accent1(), ClickGuiPalette.accent(fraction));
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == InputConstants.MOUSE_BUTTON_LEFT && hovered(mouseX, mouseY)) {
			dragging = true;
			applyMouse(mouseX);
			return true;
		}
		return false;
	}

	@Override
	public void mouseDragged(double mouseX, double mouseY) {
		if (dragging) {
			applyMouse(mouseX);
			// A click can ease the fill, but a drag follows the pointer exactly.
			fill.snap(fraction());
		}
	}

	@Override
	public void mouseReleased() {
		dragging = false;
	}

	private float fraction() {
		return (float) ((setting.get() - setting.getMin()) / (setting.getMax() - setting.getMin()));
	}

	private void applyMouse(double mouseX) {
		double fraction = Math.clamp((mouseX - x) / width, 0.0, 1.0);
		setting.set(setting.getMin() + fraction * (setting.getMax() - setting.getMin()));
	}
}
