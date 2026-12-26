package unlucky.utility.client.gui.hud;

import unlucky.utility.client.gui.clickgui.MenuPanel;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.FuturePalette;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** A read-only viewport. The window, GUI scale option and stored fractions never change. */
final class HudResolutionPreview {
	private record Size(int w, int h) {}
	private static final Size[] SIZES = {
			new Size(1280, 720), new Size(1920, 1080), new Size(2560, 1440),
			new Size(3440, 1440), new Size(1024, 768), new Size(1280, 1024)
	};
	private int index = 1;

	void cycle(int direction) {
		index = Math.floorMod(index + direction, SIZES.length);
	}

	boolean key(int key) {
		switch (key) {
			case InputConstants.KEY_LEFT -> cycle(-1);
			case InputConstants.KEY_RIGHT -> cycle(1);
			case InputConstants.KEY_ESCAPE, InputConstants.KEY_R -> { return false; }
			default -> {}
		}
		return true;
	}

	boolean click(double mx, double my, int width) {
		if (my < 4 || my >= 22) return true;
		int offset = (int) mx - width / 2;
		if (offset >= 84 && offset < 114) return false;
		if (offset >= -114 && offset < -94) cycle(-1);
		if (offset >= 58 && offset < 78) cycle(1);
		return true;
	}

	void render(GuiGraphicsExtractor g, HudManager hud) {
		Size res = SIZES[index];
		int scale = Math.clamp(Minecraft.getInstance().getWindow().getGuiScale(), 1, Math.min(res.w / 320, res.h / 240));
		int w = Math.ceilDiv(res.w, scale), h = Math.ceilDiv(res.h, scale);
		int width = g.guiWidth(), height = g.guiHeight();
		float zoom = Math.min((width - 16f) / w, (height - 50f) / h);
		int rw = Math.round(w * zoom), rh = Math.round(h * zoom);
		int x = (width - rw) / 2, y = 27 + (height - 50 - rh) / 2;
		int accent = ClickGuiPalette.accent1();
		g.fill(0, 0, width, height, 0x90000000);
		g.fill(x, y, x + rw, y + rh, ClickGuiPalette.future() ? FuturePalette.panelSurface(140) : ColorUtil.withAlpha(Theme.window, 140));
		g.outline(x - 1, y - 1, rw + 2, rh + 2, ColorUtil.withAlpha(accent, 160));
		g.enableScissor(x, y, x + rw, y + rh);
		var pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(x, y);
			pose.scale(zoom, zoom);
			for (HudWidget widget : hud.widgets()) {
				if (!widget.isVisible()) continue;
				widget.prepareFrame(w, h, true);
				widget.render(g, true);
			}
		} finally {
			pose.popMatrix();
			g.disableScissor();
		}

		int mid = width / 2;
		boolean future = ClickGuiPalette.future();
		if (future) {
			Render2D.rect(g, mid - 114, 4, 228, 18, FuturePalette.chromeSurface(245));
			g.outline(mid - 114, 4, 228, 18, ColorUtil.withAlpha(accent, 212));
		} else {
			Render2D.rect(g, mid - 114, 4, 228, 18, Theme.window);
		}
		button(g, mid - 114, 20, "<");
		String label = res.w + " x " + res.h + "  /  GUI " + scale + "x";
		Render2D.textNoShadow(g, label, mid - 18 - Render2D.width(label) / 2, 9, future ? Theme.text : accent);
		button(g, mid + 58, 20, ">");
		button(g, mid + 84, 30, "Back");
		String hint = "Preview only   /   Left & Right to switch   /   Esc to return";
		Render2D.text(g, hint, mid - Render2D.width(hint) / 2, height - 15, Theme.textDim);
	}

	private void button(GuiGraphicsExtractor g, int x, int w, String label) {
		boolean over = Render2D.hovered(g.mouseX(), g.mouseY(), x, 4, w, 18);
		if (ClickGuiPalette.future()) {
			// one pixel in, inside the bar's outline
			MenuPanel.cell(g, x + 1, 5, w - 2, 16, label, false, over);
			return;
		}
		Render2D.textNoShadow(g, label, x + (w - Render2D.width(label)) / 2, 9, over ? ClickGuiPalette.accent1() : Theme.text);
	}
}
