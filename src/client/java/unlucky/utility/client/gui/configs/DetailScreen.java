package unlucky.utility.client.gui.configs;

import unlucky.utility.client.gui.clickgui.GuiMotion;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** Shared frame, navigation and clipped list for the tools reached from Configs. */
abstract class DetailScreen extends Screen implements BlursBackground {
	private final Screen parent;
	protected final int rowHeight;
	protected int x, y, w, top, bottom, scroll;
	private final GuiMotion.Scroll motion = new GuiMotion.Scroll();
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
		if (ClickGuiPalette.future()) {
			// Same window, but the content runs to its edges: x, y and w are the window's own.
			x -= 8;
			y -= 8;
			w += 16;
			top = y + MenuPanel.HEADER + 1 + MenuPanel.ROW;
			bottom = height - y - MenuPanel.ROW - 1;
		} else {
			top = y + 38;
			bottom = height - y - 25;
		}
	}

	@Override
	public void onClose() { minecraft.gui.setScreen(parent); }

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		MenuPanel.background(g, 80);
	}

	protected int accent() { return ClickGuiPalette.accent1(); }

	/** Column headings or paging, between the title and the list. */
	protected final int headY() { return y + MenuPanel.metric(MenuPanel.HEADER + 1, 18); }
	protected final int headH() { return MenuPanel.metric(MenuPanel.ROW - 1, 17); }
	protected final int headTextY() { return y + MenuPanel.metric(MenuPanel.HEADER + 4, 23); }
	protected final int footY() { return bottom + MenuPanel.metric(1, 7); }
	protected final int footTextY() { return bottom + MenuPanel.metric(4, 11); }
	protected final int buttonH() { return MenuPanel.metric(MenuPanel.ROW - 1, 16); }

	/** Text on the right of the title bar. Accent text would vanish on Future's accent bar. */
	protected final void status(GuiGraphicsExtractor g, String text, int inset, int skeetColor) {
		boolean future = ClickGuiPalette.future();
		ScrollingText.drawRight(g, text, x + inset, y + (future ? 2 : 3), w - inset - (future ? 3 : 0),
				future ? Theme.text : skeetColor);
	}

	protected void button(GuiGraphicsExtractor g, int left, int by, int size, String label, boolean primary) {
		boolean over = Render2D.hovered(g.mouseX(), g.mouseY(), left, by, size, buttonH());
		if (ClickGuiPalette.future()) {
			int from = Math.max(left, x + 1), to = Math.min(left + size, x + w - 1);
			MenuPanel.cell(g, from, by, to - from, buttonH(), label, primary, over);
			if (from > x + 1) Render2D.rect(g, from - 1, by, 1, buttonH(), ClickGuiPalette.edge());
			if (to < x + w - 1) Render2D.rect(g, to, by, 1, buttonH(), ClickGuiPalette.edge());
			return;
		}
		Render2D.rect(g, left, by, size, 16, over ? ClickGuiPalette.hover() : ClickGuiPalette.inset());
		ScrollingText.drawCentered(g, label, left + 2, by + 4, size - 4, primary || over ? accent() : Theme.textDim);
	}

	/** Seam and hover for a list row under Future, zebra stripes otherwise. */
	protected final void rowBack(GuiGraphicsExtractor g, int index, int ry) {
		boolean over = Render2D.hovered(g.mouseX(), g.mouseY(), x, ry, w, rowHeight)
				&& g.mouseY() >= top && g.mouseY() < listBottom();
		if (ClickGuiPalette.future()) MenuPanel.row(g, x, ry, w, rowHeight, false, over);
		else if (over) Render2D.rect(g, x, ry, w, rowHeight, ClickGuiPalette.hover());
		else if (index % 2 == 0) Render2D.rect(g, x, ry, w, rowHeight, ClickGuiPalette.stripe());
	}

	protected final void scrollToTop() {
		motion.jump(0);
		scroll = 0;
	}

	protected abstract int header(GuiGraphicsExtractor g);
	protected abstract void row(GuiGraphicsExtractor g, int index, int ry);
	protected abstract void click(double mx, double my);
	protected int listBottom() { return bottom; }
	protected String backLabel() { return "Back"; }

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g) {
		GuiMotion.beginFrame();
		boolean future = ClickGuiPalette.future();
		int h = height - 2 * y;
		String title = getTitle().getString();
		if (future) {
			MenuPanel.window(g, x, y, w, h, MenuPanel.HEADER);
			ScrollingText.draw(g, title, x + 5, y + 2, w - 10, Theme.text);
			MenuPanel.seam(g, x, top - 1, w);
			MenuPanel.seam(g, x, bottom, w);
		} else {
			MenuPanel.window(g, x - 8, y - 8, w + 16, h + 16, 23);
			Render2D.textNoShadow(g, title, x, y + 3, Theme.text);
			Render2D.rect(g, x, y + 15, w, 1, Theme.border);
			Render2D.rect(g, x, y + 15, Render2D.width(title), 1, accent());
		}
		button(g, x, footY(), 48, backLabel(), false);
		int count = header(g);
		int view = listBottom() - top;
		maxScroll = Math.max(0, count * rowHeight - view);
		scroll = motion.display(maxScroll);
		if (!future) Render2D.rect(g, x, top, w, view, ClickGuiPalette.inset());
		g.enableScissor(x, top, x + w - (future ? 0 : 4), listBottom());
		for (int i = scroll / rowHeight; i < count; i++) {
			int ry = top + i * rowHeight - scroll;
			if (ry >= listBottom()) break;
			row(g, i, ry);
		}
		g.disableScissor();
		if (future) {
			MenuPanel.scrollbar(g, x + w, top, view, count * rowHeight, scroll, 0);
		} else if (maxScroll > 0) {
			int thumb = Math.max(8, view * view / (view + maxScroll));
			int offset = (int) ((long) scroll * (view - thumb) / maxScroll);
			Render2D.rect(g, x + w - 2, top + offset, 2, thumb, accent());
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (Render2D.hovered(event.x(), event.y(), x, footY(), 48, buttonH())) onClose();
			else click(event.x(), event.y());
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double dx, double dy) {
		motion.move((int) (-dy * MenuPanel.metric(20, rowHeight * 2)), maxScroll);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		switch (event.key()) {
			case InputConstants.KEY_UP -> motion.move(-rowHeight, maxScroll);
			case InputConstants.KEY_DOWN -> motion.move(rowHeight, maxScroll);
			case InputConstants.KEY_PAGEUP -> motion.move(top - bottom, maxScroll);
			case InputConstants.KEY_PAGEDOWN -> motion.move(bottom - top, maxScroll);
			case InputConstants.KEY_HOME -> motion.jump(0);
			case InputConstants.KEY_END -> motion.jump(maxScroll);
			default -> { return super.keyPressed(event); }
		}
		return true;
	}
}
