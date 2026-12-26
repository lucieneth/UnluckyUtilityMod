package unlucky.utility.client.gui.configs;

import unlucky.utility.client.gui.clickgui.MenuPanel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.util.PerformanceMonitor.Report;
import unlucky.utility.client.util.PerformanceMonitor.Row;
import unlucky.utility.client.util.Render2D;

final class PerformanceScreen extends DetailScreen {
	private static final String[] COLUMNS = {"Module", "Tick", "Render", "Tick peak"};
	private final List<Row> rows = new ArrayList<>();
	private Report last;
	private String totalTick = "-", totalRender = "-";
	private final java.util.Map<Row, String[]> formatted = new java.util.HashMap<>();
	private int sort = 2;
	private boolean reverse;

	PerformanceScreen(Screen parent) {
		super(parent, "Performance", MenuPanel.metric(MenuPanel.ROW, 15));
		if (!PerformanceMonitor.captured()) PerformanceMonitor.start(false);
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void removed() {
		if (!PerformanceMonitor.captured()) PerformanceMonitor.stop();
		super.removed();
	}

	/** Reaches the next button under Future, where the cells share a divider. */
	private int toggleW() { return MenuPanel.metric(57, 54); }

	private int column(int i) { return i == 0 ? x : x + w - (4 - i) * 55 - 4; }

	private void sortRows() {
		Comparator<Row> order = switch (sort) {
			case 0 -> Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER);
			case 1 -> Comparator.comparingDouble(Row::tick).reversed();
			case 2 -> Comparator.comparingDouble(Row::render).reversed().thenComparing(Comparator.comparingDouble(Row::tick).reversed());
			default -> Comparator.comparingDouble(Row::peakTick).reversed();
		};
		rows.sort((reverse ? order.reversed() : order).thenComparing(Row::name));
	}

	@Override
	protected int listBottom() { return bottom - MenuPanel.metric(MenuPanel.ROW, 16); }

	@Override
	protected int header(GuiGraphicsExtractor g) {
		if (last != PerformanceMonitor.report()) {
			last = PerformanceMonitor.report();
			rows.clear();
			rows.addAll(last.rows());
			formatted.clear();
			double ticks = 0, renders = 0;
			for (Row r : rows) {
				ticks += r.tick();
				if (r.render() >= 0) renders += r.render();
				formatted.put(r, new String[]{time(r.tick()), time(r.render()), time(r.peakTick())});
			}
			totalTick = rows.isEmpty() ? "-" : time(ticks);
			totalRender = renders == 0 ? "-" : time(renders);
			sortRows();
		}
		boolean running = PerformanceMonitor.active();
		boolean capture = PerformanceMonitor.captured();
		String phase = capture ? running ? "Recording " + PerformanceMonitor.secondsLeft() + "s" : "Recorded"
				: running ? "Live" : "Paused";
		int fps = last.frames() == 0 ? minecraft.getFps() : last.fps();
		String status = phase + "   " + fps + " FPS   /   CPU ms";
		status(g, status, 84, accent());
		for (int i = 0; i < COLUMNS.length; i++) {
			int color = i == sort ? accent() : Theme.textDim;
			String text = COLUMNS[i] + (i == sort ? (reverse ^ (i == 0) ? " +" : " -") : "");
			if (i == 0) Render2D.textNoShadow(g, text, x + 5, headTextY(), color);
			else ScrollingText.drawRight(g, text, column(i), headTextY(), 51, color);
		}
		button(g, x + w - 132, footY(), toggleW(), running ? capture ? "Stop" : "Pause" : "Live", false);
		if (minecraft.level != null && !(running && capture)) button(g, x + w - 74, footY(), 74, "Record 10s", true);
		String hint = Render2D.hovered(g.mouseX(), g.mouseY(), x + w - 74, footY(), 74, buttonH())
				? "Close menus and sample gameplay" : "- = no render sample";
		ScrollingText.drawCentered(g, hint, x + 50, footTextY(), w - 184, Theme.textDim);
		if (ClickGuiPalette.future()) MenuPanel.seam(g, x, listBottom(), w);
		else Render2D.rect(g, x, listBottom(), w, 1, Theme.border);
		Render2D.textNoShadow(g, "Measured total", x + 5, bottom - 11, Theme.text);
		ScrollingText.drawRight(g, totalTick, column(1), bottom - 11, 51, accent());
		ScrollingText.drawRight(g, totalRender, column(2), bottom - 11, 51, accent());
		return Math.max(1, rows.size());
	}

	private static String time(double ms) {
		return ms < 0 ? "-" : ms < 0.001 ? "<0.001" : String.format(Locale.ROOT, "%.3f", ms);
	}

	@Override
	protected void row(GuiGraphicsExtractor g, int index, int ry) {
		if (rows.isEmpty()) {
			String label = PerformanceMonitor.active() ? "Collecting samples..." : "No samples";
			ScrollingText.drawCentered(g, label, x, ry + MenuPanel.metric(3, 4), w, Theme.textDim);
			return;
		}
		Row r = rows.get(index);
		rowBack(g, index, ry);
		ScrollingText.draw(g, r.name(), x + 5, ry + MenuPanel.metric(3, 4), column(1) - x - 10, Theme.text);
		for (int i = 1; i < 4; i++) {
			double ms = i == 1 ? r.tick() : i == 2 ? r.render() : r.peakTick();
			int color = ms < 0 ? Theme.textDim : ms >= 1 ? 0xFFE9B970 : i == sort ? accent() : Theme.text;
			ScrollingText.drawRight(g, formatted.get(r)[i - 1], column(i), ry + MenuPanel.metric(3, 4), 51, color);
		}
	}

	@Override
	protected void click(double mx, double my) {
		if (Render2D.hovered(mx, my, x, headY(), w, headH())) {
			int index = 3;
			while (index > 0 && mx < column(index)) index--;
			reverse = sort == index && !reverse;
			sort = index;
			scrollToTop();
			sortRows();
		} else if (Render2D.hovered(mx, my, x + w - 132, footY(), toggleW(), buttonH())) {
			if (PerformanceMonitor.active()) PerformanceMonitor.stop();
			else PerformanceMonitor.start(false);
		} else if (minecraft.level != null && !(PerformanceMonitor.active() && PerformanceMonitor.captured())
				&& Render2D.hovered(mx, my, x + w - 74, footY(), 74, buttonH())) {
			PerformanceMonitor.start(true);
			minecraft.gui.setScreen(null);
		}
	}
}
