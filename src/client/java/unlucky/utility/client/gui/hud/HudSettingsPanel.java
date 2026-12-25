package unlucky.utility.client.gui.hud;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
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
	private static final int HEADER = 18;
	private static final int TABS = 17;
	private static final int TOP = HEADER + TABS + 4;
	private static final int PAD = 8;
	private static final int GAP = 3;
	private static final Section[] SECTIONS = Section.values();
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
				wheel.jump(Math.max(wheel.target(), content - (available - TOP - 3)));
			}
		}
		height = Math.min(available, TOP + Math.max(18, content) + 3);
		y = Math.clamp(preferredY, minY, Math.max(minY, screenH - 4 - height));
		preferredY = y;
		maxScroll = Math.max(0, TOP + content + 3 - height);
		scroll = wheel.display(maxScroll);
		int rowY = y + TOP - scroll;
		for (GuiComponent row : rows) {
			if (!row.isVisible()) continue;
			row.setBounds(x + PAD, rowY, WIDTH - 2 * PAD);
			rowY += row.getHeight() + GAP;
		}
	}

	private int tabX(int i) { return x + 3 + (WIDTH - 6) * i / SECTIONS.length; }

	void render(GuiGraphicsExtractor g, int mx, int my) {
		layout(g.guiWidth(), g.guiHeight());
		int accent = ClickGuiPalette.accent1();
		Render2D.rect(g, x, y, WIDTH, height, Theme.window);
		g.outline(x, y, WIDTH, height, ColorUtil.withAlpha(accent, 145));
		ScrollingText.draw(g, widget.getDisplayName(), x + PAD, y + 5, WIDTH - 96, Theme.text);
		int resetX = x + WIDTH - 86;
		boolean reset = Render2D.hovered(mx, my, resetX, y, 65, HEADER);
		Render2D.textNoShadow(g, "Reset pos.", resetX + 3, y + 5, widget.isLayoutLocked() ? ColorUtil.withAlpha(Theme.textDim, 100) : reset ? accent : Theme.textDim);
		Render2D.textNoShadow(g, "x", x + WIDTH - 13, y + 5,
				Render2D.hovered(mx, my, x + WIDTH - 18, y, 18, HEADER) ? Theme.text : Theme.textDim);
		Render2D.rect(g, x + 1, y + HEADER, WIDTH - 2, TABS, Theme.sidebar);
		for (int i = 0; i < SECTIONS.length; i++) {
			int left = tabX(i), w = tabX(i + 1) - left;
			boolean active = section == SECTIONS[i];
			boolean hover = Render2D.hovered(mx, my, left, y + HEADER, w, TABS);
			if (active) {
				int marker = x + Math.round(underline.toward(left - x));
				Render2D.rect(g, marker + 3, y + HEADER + TABS - 1, w - 6, 1, accent);
			}
			ScrollingText.drawCentered(g, SECTIONS[i].title, left, y + HEADER + 4, w,
					active || hover ? Theme.text : Theme.textDim);
		}
		g.enableScissor(x + 1, y + TOP - 1, x + WIDTH - 1, y + height - 2);
		for (GuiComponent row : rows) {
			if (row.isVisible()) row.render(g, mx, my < y + TOP ? -10000 : my);
		}
		g.disableScissor();
		if (maxScroll > 0) {
			int track = height - TOP - 3;
			int thumb = Math.max(8, track * track / (track + maxScroll));
			Render2D.rect(g, x + WIDTH - 4, y + TOP + (track - thumb) * scroll / maxScroll, 2, thumb, accent);
		}
	}

	HudWidget widget() { return widget; }
	boolean closed() { return closed; }
	boolean contains(double mx, double my) { return Render2D.hovered(mx, my, x, y, WIDTH, height); }

	void click(double mx, double my, int button) {
		expanding = null;
		if (my < y + HEADER) {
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
		if (my < y + TOP) {
			if (button == InputConstants.MOUSE_BUTTON_LEFT && my < y + HEADER + TABS) {
				for (int i = 0; i < SECTIONS.length; i++) {
					if (mx >= tabX(i) && mx < tabX(i + 1)) select(SECTIONS[i]);
				}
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
		if (my < y + TOP) return;
		expanding = null;
		for (GuiComponent row : rows) {
			if (row.isVisible() && row.mouseScrolled(mx, my, dy)) return;
		}
		wheel.move(-(int) (dy * 24), maxScroll);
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
