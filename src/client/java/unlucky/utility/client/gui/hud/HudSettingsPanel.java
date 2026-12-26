package unlucky.utility.client.gui.hud;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.ModuleComponents;
import unlucky.utility.client.gui.clickgui.component.GuiComponent;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.gui.hud.HudWidget.Section;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** A fixed header and tab strip above a clipped list of the same controls as the ClickGUI. */
final class HudSettingsPanel {
	static final int WIDTH = 218;
	private static final int PAD = 8;
	private static final int GAP = 3;
	private static final Section[] SECTIONS = Section.values();
	private static final String[] TITLES = java.util.Arrays.stream(SECTIONS).map(s -> s.title).toArray(String[]::new);
	private final HudWidget widget;
	private final List<GuiComponent> rows = new ArrayList<>();
	private int preferredX, preferredY;
	private boolean moving;
	private int grabX, grabY;
	private Section section;
	private int x, y, height, scroll, maxScroll;
	private final GuiMotion.Scroll wheel = new GuiMotion.Scroll();
	private final GuiMotion underline = new GuiMotion(115);
	private GuiComponent expanding;
	private boolean closed;

	HudSettingsPanel(HudWidget widget, int x, int y) {
		this.widget = widget;
		preferredX = x;
		preferredY = y;
		select(Section.WIDGET);
	}

	private void select(Section next) {
		section = next;
		wheel.jump(0);
		scroll = 0;
		expanding = null;
		rows.clear();
		for (var setting : widget.settings()) {
			if (widget.section(setting) != section) continue;
			GuiComponent row = ModuleComponents.componentFor(setting);
			if (row == null) continue;
			row.owns(setting);
			rows.add(row);
		}
	}

	private void layout(int screenW, int screenH) {
		int minY = 3;
		int available = Math.min(232, screenH - minY - 4);
		x = Math.clamp(preferredX, 3, Math.max(3, screenW - WIDTH - 3));

		int content = 0;
		for (GuiComponent row : rows) {
			if (!row.isVisible()) continue;
			content += row.getHeight() + GAP;
			if (row == expanding && row.isExpanded()) {
				wheel.jump(Math.max(wheel.target(), content - (available - top() - 3)));
			}
		}
		height = Math.min(available, top() + Math.max(18, content) + 3);
		y = Math.clamp(preferredY, minY, Math.max(minY, screenH - 4 - height));
		preferredY = y;
		maxScroll = Math.max(0, top() + content + 3 - height);
		scroll = wheel.display(maxScroll);
		int rowY = y + top() - scroll;
		for (GuiComponent row : rows) {
			if (!row.isVisible()) continue;
			row.setBounds(x + PAD, rowY, WIDTH - 2 * PAD);
			rowY += row.getHeight() + GAP;
		}
	}

	private static int header() { return MenuPanel.metric(MenuPanel.HEADER + 1, 18); }
	private static int tabs() { return MenuPanel.metric(MenuPanel.ROW, 17); }
	private static int top() { return header() + tabs() + MenuPanel.metric(3, 4); }

	private int tabAt(double mx, double my) {
		if (ClickGuiPalette.future()) return MenuPanel.cellAt(mx, my, x, y + header(), WIDTH, tabs(), SECTIONS.length);
		for (int i = 0; i < SECTIONS.length; i++) {
			if (mx >= tabX(i) && mx < tabX(i + 1)) return i;
		}
		return -1;
	}

	private int tabX(int i) { return x + 3 + (WIDTH - 6) * i / SECTIONS.length; }

	void render(GuiGraphicsExtractor g, int mx, int my) {
		layout(g.guiWidth(), g.guiHeight());
		int accent = ClickGuiPalette.accent1();
		if (ClickGuiPalette.future()) {
			MenuPanel.future(g, x, y, WIDTH, height, MenuPanel.HEADER, false);
		} else {
			Render2D.rect(g, x, y, WIDTH, height, Theme.window);
			g.outline(x, y, WIDTH, height, ColorUtil.withAlpha(accent, 145));
		}
		boolean future = ClickGuiPalette.future();
		int titleY = y + MenuPanel.metric(2, 5);
		ScrollingText.draw(g, widget.getDisplayName(), x + MenuPanel.metric(5, PAD), titleY, WIDTH - 96, Theme.text);
		int resetX = x + WIDTH - 86;
		boolean reset = Render2D.hovered(mx, my, resetX, y, 65, header());
		Render2D.textNoShadow(g, "Reset pos.", resetX + 3, titleY, widget.isLayoutLocked() ? ColorUtil.withAlpha(Theme.textDim, 100) : reset ? (ClickGuiPalette.future() ? Theme.text : accent) : ClickGuiPalette.headerDim());
		Render2D.textNoShadow(g, "x", x + WIDTH - MenuPanel.metric(11, 13), titleY,
				Render2D.hovered(mx, my, x + WIDTH - 18, y, 18, header()) ? Theme.text : Theme.textDim);
		if (future) {
			MenuPanel.cells(g, x, y + header(), WIDTH, tabs(), TITLES, section.ordinal(), mx, my);
		} else {
			renderTabs(g, mx, my, accent);
		}
		g.enableScissor(x + 1, y + top() - 1, x + WIDTH - 1, y + height - 2);
		for (GuiComponent row : rows) {
			if (row.isVisible()) row.render(g, mx, my < y + top() ? -10000 : my);
		}
		g.disableScissor();
		if (future) {
			MenuPanel.scrollbar(g, x + WIDTH, y + top(), height - top() - 1, height - top() - 1 + maxScroll, scroll, 0);
		} else if (maxScroll > 0) {
			int track = height - top() - 3;
			int thumb = Math.max(8, track * track / (track + maxScroll));
			Render2D.rect(g, x + WIDTH - 4, y + top() + (track - thumb) * scroll / maxScroll, 2, thumb, accent);
		}
	}

	private void renderTabs(GuiGraphicsExtractor g, int mx, int my, int accent) {
		Render2D.rect(g, x + 1, y + header(), WIDTH - 2, tabs(), ClickGuiPalette.inset());
		for (int i = 0; i < SECTIONS.length; i++) {
			int left = tabX(i), w = tabX(i + 1) - left;
			boolean active = section == SECTIONS[i];
			boolean hover = Render2D.hovered(mx, my, left, y + header(), w, tabs());
			if (active) {
				int marker = x + Math.round(underline.toward(left - x));
				Render2D.rect(g, marker + 3, y + header() + tabs() - 1, w - 6, 1, accent);
			}
			ScrollingText.drawCentered(g, SECTIONS[i].title, left, y + header() + 4, w,
					active || hover ? Theme.text : Theme.textDim);
		}
	}

	HudWidget widget() { return widget; }
	boolean closed() { return closed; }
	boolean contains(double mx, double my) { return Render2D.hovered(mx, my, x, y, WIDTH, height); }

	void click(double mx, double my, int button) {
		expanding = null;
		if (my < y + header()) {
			if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
			if (mx >= x + WIDTH - 18) closed = true;
			else if (mx >= x + WIDTH - 86 && mx < x + WIDTH - 21 && !widget.isLayoutLocked()) widget.resetPosition();
			else if (mx < x + WIDTH - 86) {
				moving = true;
				grabX = (int) mx - x;
				grabY = (int) my - y;
			}
			return;
		}
		if (my < y + top()) {
			if (button == InputConstants.MOUSE_BUTTON_LEFT && my < y + header() + tabs()) {
				int tab = tabAt(mx, my);
				if (tab >= 0) select(SECTIONS[tab]);
			}
			return;
		}
		// Only the first hit edits a value. A mode change can reveal controls that
		// still have bounds from an earlier frame.
		boolean handled = false;
		for (GuiComponent row : rows) {
			if (!row.isVisible()) continue;
			if (handled) {
				if (row.typing()) row.mouseClicked(-1, -1, button);
			} else if (row.mouseClicked(mx, my, button)) {
				handled = true;
				if (row.isExpanded()) expanding = row;
			}
		}
	}

	void scroll(double mx, double my, double dy) {
		if (my < y + top()) return;
		expanding = null;
		for (GuiComponent row : rows) {
			if (row.isVisible() && row.mouseScrolled(mx, my, dy)) return;
		}
		wheel.move(-(int) (dy * MenuPanel.metric(20, 24)), maxScroll);
	}

	void drag(double mx, double my) {
		if (moving) {
			preferredX = (int) mx - grabX;
			preferredY = (int) my - grabY;
			return;
		}
		for (GuiComponent row : rows) if (row.isVisible()) row.mouseDragged(mx, my);
	}

	void release() {
		moving = false;
		for (GuiComponent row : rows) row.mouseReleased();
	}

	boolean type(CharacterEvent event) {
		for (GuiComponent row : rows) if (row.isVisible() && row.charTyped(event)) return true;
		return false;
	}

	boolean key(KeyEvent event) {
		for (GuiComponent row : rows) if (row.isVisible() && row.keyPressed(event)) return true;
		if (event.key() == InputConstants.KEY_ESCAPE) {
			closed = true;
			return true;
		}
		return false;
	}
}
