package unlucky.utility.client.gui.clickgui.component;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.util.Render2D;

/** Clip long labels to their assigned width and scroll between both ends. */
public final class ScrollingText {
	private static final long EDGE_PAUSE_MS = 700L;
	private static final double PIXELS_PER_SECOND = 24.0;

	private ScrollingText() {
	}

	public static void draw(GuiGraphicsExtractor g, String text, int x, int y, int availableWidth, int color) {
		if (text == null || text.isEmpty() || availableWidth <= 0) return;
		int textWidth = Render2D.width(text);
		if (textWidth <= availableWidth) {
			Render2D.textNoShadow(g, text, x, y, color);
			return;
		}

		int offset = marqueeOffset(textWidth - availableWidth);
		g.enableScissor(x, y, x + availableWidth, y + 9);
		Render2D.textNoShadow(g, text, x - offset, y, color);
		g.disableScissor();
	}

	public static void drawRight(GuiGraphicsExtractor g, String text, int x, int y, int availableWidth, int color) {
		if (text == null || text.isEmpty() || availableWidth <= 0) return;
		int textWidth = Render2D.width(text);
		if (textWidth <= availableWidth) {
			Render2D.textNoShadow(g, text, x + availableWidth - textWidth, y, color);
			return;
		}
		draw(g, text, x, y, availableWidth, color);
	}

	public static void drawCentered(GuiGraphicsExtractor g, String text, int x, int y, int availableWidth, int color) {
		if (text == null || text.isEmpty() || availableWidth <= 0) return;
		int textWidth = Render2D.width(text);
		if (textWidth <= availableWidth) {
			Render2D.textNoShadow(g, text, x + (availableWidth - textWidth) / 2, y, color);
			return;
		}
		draw(g, text, x, y, availableWidth, color);
	}

	private static int marqueeOffset(int overflow) {
		long travelMs = Math.max(1L, Math.round(overflow * 1000.0 / PIXELS_PER_SECOND));
		long cycleMs = 2L * (EDGE_PAUSE_MS + travelMs);
		long time = Math.floorMod(System.currentTimeMillis(), cycleMs);
		if (time < EDGE_PAUSE_MS) return 0;
		time -= EDGE_PAUSE_MS;
		if (time < travelMs) return (int) Math.round(overflow * (double) time / travelMs);
		time -= travelMs;
		if (time < EDGE_PAUSE_MS) return overflow;
		time -= EDGE_PAUSE_MS;
		return overflow - (int) Math.round(overflow * (double) time / travelMs);
	}
}
