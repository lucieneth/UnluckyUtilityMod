package unlucky.utility.client.gui.configs;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.FrameBlur;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** Shared frame, navigation and clipped list for the tools reached from Configs. */
abstract class DetailScreen extends Screen implements BlursBackground {
	private final Screen parent;
	protected final int rowHeight;
	protected int x, y, w, top, bottom, scroll;
	private int maxScroll;

	DetailScreen(Screen parent, String title, int rowHeight) {
		super(Component.literal(title));
		this.parent = parent;
		this.rowHeight = rowHeight;
	}

	@Override
	protected void init() {
		layout(Math.min(390, width - 44), Math.min(284, height - 40));
	}

	protected final void layout(int panelWidth, int panelHeight) {
		w = panelWidth;
		x = (width - w) / 2;
		y = (height - panelHeight) / 2;
		top = y + 38;
		bottom = height - y - 25;
	}

	@Override
	public void onClose() { minecraft.gui.setScreen(parent); }

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		if (UnluckyClient.INSTANCE.modules.get(ThemeModule.class).blur.get()) FrameBlur.claim(g);
		g.fill(0, 0, width, height, 0x50000000);
	}

	protected int accent() { return ClickGuiPalette.accent1(); }

	protected void button(GuiGraphicsExtractor g, int left, int by, int size, String label, boolean primary) {
		boolean over = Render2D.hovered(g.mouseX(), g.mouseY(), left, by, size, 16);
		Render2D.rect(g, left, by, size, 16, over ? Theme.surface : Theme.sidebar);
		ScrollingText.drawCentered(g, label, left + 2, by + 4, size - 4, primary || over ? accent() : Theme.textDim);
	}

	protected abstract int header(GuiGraphicsExtractor g);
	protected abstract void row(GuiGraphicsExtractor g, int index, int ry);
	protected abstract void click(double mx, double my);
	protected int listBottom() { return bottom; }
	protected String backLabel() { return "Back"; }

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g) {
		int h = height - 2 * y;
		Render2D.rect(g, x - 10, y - 10, w + 20, h + 20, Theme.frame);
		Render2D.rect(g, x - 8, y - 8, w + 16, h + 16, Theme.window);
		g.outline(x - 8, y - 8, w + 16, h + 16, Theme.frameBevel);
		Render2D.textNoShadow(g, getTitle().getString(), x, y + 3, Theme.text);
		Render2D.rect(g, x, y + 15, w, 1, Theme.border);
		Render2D.rect(g, x, y + 15, Render2D.width(getTitle().getString()), 1, accent());
		button(g, x, bottom + 7, 48, backLabel(), false);
		int count = header(g);
		int view = listBottom() - top;
		maxScroll = Math.max(0, count * rowHeight - view);
		scroll = Math.clamp(scroll, 0, maxScroll);
		Render2D.rect(g, x, top, w, view, Theme.sidebar);
		g.enableScissor(x, top, x + w - 4, listBottom());
		for (int i = scroll / rowHeight; i < count; i++) {
			int ry = top + i * rowHeight - scroll;
			if (ry >= listBottom()) break;
			row(g, i, ry);
		}
		g.disableScissor();
		if (maxScroll > 0) {
			int thumb = Math.max(8, view * view / (view + maxScroll));
			int offset = (int) ((long) scroll * (view - thumb) / maxScroll);
			Render2D.rect(g, x + w - 2, top + offset, 2, thumb, accent());
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (Render2D.hovered(event.x(), event.y(), x, bottom + 7, 48, 16)) onClose();
			else click(event.x(), event.y());
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
		scroll = Math.clamp(scroll - (int) (dy * rowHeight * 2), 0, maxScroll);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		switch (event.key()) {
			case InputConstants.KEY_UP -> scroll -= rowHeight;
			case InputConstants.KEY_DOWN -> scroll += rowHeight;
			case InputConstants.KEY_PAGEUP -> scroll -= bottom - top;
			case InputConstants.KEY_PAGEDOWN -> scroll += bottom - top;
			case InputConstants.KEY_HOME -> scroll = 0;
			case InputConstants.KEY_END -> scroll = maxScroll;
			default -> { return super.keyPressed(event); }
		}
		return true;
	}
}
