package unlucky.utility.client.gui.console;

import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.command.CommandManager;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;
import unlucky.utility.client.util.Keys;

/**
 * CS:GO-style developer console (default key: semicolon, with a layout
 * fallback for keyboards that put {@code ;} elsewhere). A movable, resizable
 * window — drag the title bar, drag the bottom-right grip, close on the
 * title-bar {@code x} — defaulting to the ClickGUI's 440x280. Commands are
 * bare words ("bind", "friend add x" — see {@link CommandManager}), unlike
 * the chat's dot prefix. Log, input history, scroll and window geometry are
 * all static so the console picks up exactly where it left off.
 */
public class ConsoleScreen extends Screen implements BlursBackground {
	private static final int PAD = 10;
	private static final int TITLE_H = 18;
	private static final int INPUT_H = 16;
	private static final int LINE_H = 11;
	private static final int MAX_LINES = 500;
	private static final int MIN_W = 280;
	private static final int MIN_H = 160;

	private record Line(String text, int color) {
	}

	private static final List<Line> LOG = new ArrayList<>();
	private static final TextBox INPUT = new TextBox();
	private static final List<String> HISTORY = new ArrayList<>();
	private static int historyIndex = -1;
	private static int scroll; // lines up from the bottom
	private static boolean greeted;

	// window geometry survives closing the console (ClickGUI-style defaults)
	private static int winX = Integer.MIN_VALUE;
	private static int winY;
	private static int winW = 440;
	private static int winH = 280;

	private final long openedAt = System.currentTimeMillis();
	private boolean draggingInput;
	private boolean draggingWindow;
	private boolean resizing;
	private int dragOffsetX;
	private int dragOffsetY;

	/** Menu we return to on close — null in-game, the title screen when opened from it. */
	private final Screen parent;

	public ConsoleScreen() {
		this(null);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	public ConsoleScreen(Screen parent) {
		super(Component.literal("Console"));
		this.parent = parent;
		if (!greeted) {
			greeted = true;
			print("Unlucky console - type help for commands", Theme.textDim);
		}
	}

	/** Appends a line; callable from async command feedback at any time. */
	public static void print(String text, int color) {
		LOG.add(new Line(text, color));
		if (LOG.size() > MAX_LINES) {
			LOG.remove(0);
		}
		scroll = 0; // new output snaps the view back to the bottom
	}

	@Override
	protected void init() {
		TextBox.acceptTyping(this); // SDL only sends typed characters on request
		winW = Math.clamp(winW, MIN_W, Math.max(width - 20, MIN_W));
		winH = Math.clamp(winH, MIN_H, Math.max(height - 40, MIN_H));
		if (winX == Integer.MIN_VALUE) {
			winX = (width - winW) / 2;
			winY = (height - winH) / 2;
		}
		winX = Math.clamp(winX, 0, Math.max(width - winW, 0));
		winY = Math.clamp(winY, 0, Math.max(height - winH, 0));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		MenuPanel.background(g, 80);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		// frame + title bar
		boolean future = ClickGuiPalette.future();
		MenuPanel.window(g, winX, winY, winW, winH, titleH() - 1);
		if (!future) Render2D.rect(g, winX + 1, winY + TITLE_H - 1, winW - 2, 1, Theme.borderDark);
		if (future) MenuPanel.title(g, winX, winY, winW, "Console", null);
		else Render2D.text(g, "Console", winX + PAD, winY + 5, Theme.text);

		// close cross, CS-style top right
		boolean closeHover = Render2D.hovered(mouseX, mouseY, closeX(), winY + MenuPanel.metric(0, 3), 12, 12);
		Render2D.textNoShadow(g, "x", closeX() + 3, winY + MenuPanel.metric(2, 5), closeHover ? 0xFFFF5555 : ClickGuiPalette.headerDim());

		// output pane
		int outTop = winY + titleH() + MenuPanel.metric(0, 4);
		int outBottom = inputY() - MenuPanel.metric(1, 6);
		int outX = winX + pad();
		int outW = winW - 2 * pad();
		if (!future) {
			g.outline(outX - 1, outTop - 1, outW + 2, outBottom - outTop + 2, ClickGuiPalette.edge());
			Render2D.rect(g, outX, outTop, outW, outBottom - outTop, ClickGuiPalette.inset());
		}

		int visible = Math.max(1, (outBottom - outTop - 6) / LINE_H);
		scroll = Math.clamp(scroll, 0, Math.max(0, LOG.size() - visible));
		g.enableScissor(outX, outTop, outX + outW, outBottom);
		int start = Math.max(0, LOG.size() - visible - scroll);
		int end = Math.min(LOG.size(), start + visible);
		int lineY = outBottom - 4 - (end - start) * LINE_H;
		for (int i = start; i < end; i++) {
			Line line = LOG.get(i);
			Render2D.textNoShadow(g, line.text(), outX + MenuPanel.metric(5, 4), lineY + 2, line.color());
			lineY += LINE_H;
		}
		g.disableScissor();

		// scrollbar
		if (LOG.size() > visible) {
			int viewH = outBottom - outTop;
			int barH = Math.max(viewH * visible / LOG.size(), 10);
			int maxScroll = LOG.size() - visible;
			int barY = outTop + (viewH - barH) * (maxScroll - scroll) / maxScroll;
			if (future) {
				MenuPanel.scrollbar(g, winX + winW, outTop, viewH, viewH * LOG.size() / visible,
						(viewH * LOG.size() / visible - viewH) * (maxScroll - scroll) / maxScroll, 0);
			} else {
				Render2D.rect(g, outX + outW - 3, outTop, 2, viewH, ClickGuiPalette.inset());
				Render2D.verticalGradient(g, outX + outW - 3, barY, 2, barH, ClickGuiPalette.accent1(), ClickGuiPalette.accent2());
			}
		}

		// input line + submit
		int inY = inputY();
		int submitW = 44;
		int inW = inputW();
		boolean submitHover = Render2D.hovered(mouseX, mouseY, submitX(), inY, submitW, inputH());
		if (future) {
			MenuPanel.seam(g, winX, inY - 1, winW);
			Render2D.rect(g, outX, inY, inW, inputH(), ColorUtil.withAlpha(ClickGuiPalette.accent1(), 54));
			MenuPanel.cell(g, submitX(), inY, submitW, inputH(), "Submit", false, submitHover);
		} else {
			MenuPanel.field(g, outX, inY, inW, INPUT_H);
			MenuPanel.button(g, submitX(), inY, submitW, INPUT_H, submitHover);
			Render2D.textNoShadow(g, "Submit", submitX() + (submitW - Render2D.width("Submit")) / 2, inY + 4,
					submitHover ? Theme.text : Theme.textDim);
		}
		INPUT.render(g, inputTextX(), inY + MenuPanel.metric(3, 4), inW - 8, true, "help");

		// resize grip: three diagonal ticks in the bottom-right corner
		boolean gripHover = resizing || Render2D.hovered(mouseX, mouseY, winX + winW - 10, winY + winH - 10, 10, 10);
		int gripColor = gripHover ? Theme.text : Theme.textDim;
		for (int i = 0; i < 3; i++) {
			Render2D.rect(g, winX + winW - 3 - i * 3, winY + winH - 3, 2, 1, gripColor);
			Render2D.rect(g, winX + winW - 3, winY + winH - 3 - i * 3, 1, 2, gripColor);
		}

		if (FutureClickGuiToolbar.isSelected()) {
			String toolbarLabel = FutureClickGuiToolbar.draw(g, mouseX, mouseY, width, height,
					FutureClickGuiToolbar.CONSOLE);
			if (toolbarLabel != null) {
				FutureClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		} else {
			String toolbarLabel = ClickGuiToolbar.draw(g, mouseX, mouseY, width, ClickGuiToolbar.CONSOLE);
			if (toolbarLabel != null) {
				ClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		}
	}

	// Future: output and input run to the window's edges, on the glass itself.

	private static int titleH() {
		return MenuPanel.metric(MenuPanel.HEADER + 1, TITLE_H);
	}

	private static int pad() {
		return MenuPanel.metric(1, PAD);
	}

	private static int inputH() {
		return MenuPanel.metric(MenuPanel.ROW - 1, INPUT_H);
	}

	private int closeX() {
		return winX + winW - MenuPanel.metric(13, 15);
	}

	private int inputY() {
		return winY + winH - pad() - inputH();
	}

	private int inputW() {
		return submitX() - winX - pad() - MenuPanel.metric(0, 4);
	}

	private int inputTextX() {
		return winX + pad() + MenuPanel.metric(5, 4);
	}

	/** Under Future the button stops short of the resize grip in the corner. */
	private int submitX() {
		return winX + winW - MenuPanel.metric(11, PAD) - 44;
	}

	private void submit() {
		String line = INPUT.text().trim();
		if (line.isEmpty()) {
			return;
		}
		print("> " + line, Theme.textDim);
		HISTORY.add(line);
		historyIndex = -1;
		INPUT.clear();
		if (line.equalsIgnoreCase("clear")) {
			LOG.clear();
			return;
		}
		CommandManager.execute(line, text -> print(text, Theme.text));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		boolean futureToolbar = FutureClickGuiToolbar.isSelected();
		int toolbarButton = futureToolbar
				? FutureClickGuiToolbar.buttonAt(mx, my, width, height)
				: ClickGuiToolbar.buttonAt(mx, my, width);
		if (toolbarButton >= 0) {
			if (toolbarButton != (futureToolbar ? FutureClickGuiToolbar.CONSOLE : ClickGuiToolbar.CONSOLE)) {
				if (futureToolbar) {
					FutureClickGuiToolbar.activate(toolbarButton, parent);
				} else {
					ClickGuiToolbar.activate(toolbarButton, parent);
				}
			}
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (Render2D.hovered(mx, my, closeX(), winY + MenuPanel.metric(0, 3), 12, 12)) {
				onClose();
				return true;
			}
			if (Render2D.hovered(mx, my, winX + winW - 10, winY + winH - 10, 10, 10)) {
				resizing = true;
				return true;
			}
			if (Render2D.hovered(mx, my, submitX(), inputY(), 44, inputH())) {
				submit();
				return true;
			}
			if (Render2D.hovered(mx, my, winX + pad(), inputY(), inputW(), inputH())) {
				INPUT.click(mx - inputTextX());
				draggingInput = true;
				return true;
			}
			if (Render2D.hovered(mx, my, winX, winY, winW, titleH())) {
				draggingWindow = true;
				dragOffsetX = (int) mx - winX;
				dragOffsetY = (int) my - winY;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (resizing) {
			winW = Math.clamp((int) event.x() - winX + 2, MIN_W, Math.max(width - winX, MIN_W));
			winH = Math.clamp((int) event.y() - winY + 2, MIN_H, Math.max(height - winY, MIN_H));
			return true;
		}
		if (draggingWindow) {
			winX = Math.clamp((int) event.x() - dragOffsetX, 0, Math.max(width - winW, 0));
			winY = Math.clamp((int) event.y() - dragOffsetY, 0, Math.max(height - winH, 0));
			return true;
		}
		if (draggingInput) {
			INPUT.drag(event.x() - inputTextX());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingInput = false;
		draggingWindow = false;
		resizing = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll += (int) scrollY * 3;
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		// swallow the ';' that trails the open keypress so it doesn't type itself
		if (System.currentTimeMillis() - openedAt < 200 && ";".equals(event.codepointAsString())) {
			return true;
		}
		if (INPUT.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		switch (event.key()) {
			case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
				submit();
				return true;
			}
			case InputConstants.KEY_UP -> {
				if (!HISTORY.isEmpty()) {
					historyIndex = historyIndex < 0 ? HISTORY.size() - 1 : Math.max(0, historyIndex - 1);
					INPUT.setText(HISTORY.get(historyIndex));
					INPUT.moveCaretToEnd();
				}
				return true;
			}
			case InputConstants.KEY_DOWN -> {
				if (historyIndex >= 0) {
					historyIndex++;
					if (historyIndex >= HISTORY.size()) {
						historyIndex = -1;
						INPUT.clear();
					} else {
						INPUT.setText(HISTORY.get(historyIndex));
						INPUT.moveCaretToEnd();
					}
				}
				return true;
			}
			case InputConstants.KEY_PAGEUP -> {
				scroll += 10;
				return true;
			}
			case InputConstants.KEY_PAGEDOWN -> {
				scroll -= 10;
				return true;
			}
			default -> {
			}
		}
		if (INPUT.keyPressed(event)) {
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE
				|| (key != Keys.NONE && key == UnluckyClient.INSTANCE.consoleKey && INPUT.isEmpty())) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
