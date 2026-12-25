package unlucky.utility.client.gui.configs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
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
		super(parent, "Performance", 15);
		if (!PerformanceMonitor.captured()) PerformanceMonitor.start(false);
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void removed() {
		if (!PerformanceMonitor.captured()) PerformanceMonitor.stop();
		super.removed();
	}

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
	protected int listBottom() { return bottom - 16; }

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
		ScrollingText.drawRight(g, status, x + 84, y + 3, w - 84, accent());
		for (int i = 0; i < COLUMNS.length; i++) {
			int color = i == sort ? accent() : Theme.textDim;
			String text = COLUMNS[i] + (i == sort ? (reverse ^ (i == 0) ? " +" : " -") : "");
			if (i == 0) Render2D.textNoShadow(g, text, x + 5, y + 23, color);
			else ScrollingText.drawRight(g, text, column(i), y + 23, 51, color);
		}
		button(g, x + w - 132, bottom + 7, 54, running ? capture ? "Stop" : "Pause" : "Live", false);
		if (minecraft.level != null && !(running && capture)) button(g, x + w - 74, bottom + 7, 74, "Record 10s", true);
		String hint = Render2D.hovered(g.mouseX(), g.mouseY(), x + w - 74, bottom + 7, 74, 16)
				? "Close menus and sample gameplay" : "- = no render sample";
		ScrollingText.drawCentered(g, hint, x + 50, bottom + 11, w - 184, Theme.textDim);
		Render2D.rect(g, x, listBottom(), w, 1, Theme.border);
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
			ScrollingText.drawCentered(g, label, x, ry + 4, w, Theme.textDim);
			return;
		}
		Row r = rows.get(index);
		if (index % 2 == 0) Render2D.rect(g, x, ry, w, 15, Theme.window);
		if (Render2D.hovered(g.mouseX(), g.mouseY(), x, ry, w, 15)) Render2D.rect(g, x, ry, w, 15, Theme.surface);
		ScrollingText.draw(g, r.name(), x + 5, ry + 4, column(1) - x - 10, Theme.text);
		for (int i = 1; i < 4; i++) {
			double ms = i == 1 ? r.tick() : i == 2 ? r.render() : r.peakTick();
			int color = ms < 0 ? Theme.textDim : ms >= 1 ? 0xFFE9B970 : i == sort ? accent() : Theme.text;
			ScrollingText.drawRight(g, formatted.get(r)[i - 1], column(i), ry + 4, 51, color);
		}
	}

	@Override
	protected void click(double mx, double my) {
		if (Render2D.hovered(mx, my, x, y + 18, w, 17)) {
			int index = 3;
			while (index > 0 && mx < column(index)) index--;
			reverse = sort == index && !reverse;
			sort = index;
			scroll = 0;
			sortRows();
		} else if (Render2D.hovered(mx, my, x + w - 132, bottom + 7, 54, 16)) {
			if (PerformanceMonitor.active()) PerformanceMonitor.stop();
			else PerformanceMonitor.start(false);
		} else if (minecraft.level != null && !(PerformanceMonitor.active() && PerformanceMonitor.captured())
				&& Render2D.hovered(mx, my, x + w - 74, bottom + 7, 74, 16)) {
			PerformanceMonitor.start(true);
			minecraft.gui.setScreen(null);
		}
	}
}
