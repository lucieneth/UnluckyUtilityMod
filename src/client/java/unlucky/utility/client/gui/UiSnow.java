package unlucky.utility.client.gui;

import java.time.LocalDate;
import java.time.Month;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.atlas.AtlasScreen;
import unlucky.utility.client.module.modules.client.ThemeModule;

/**
 * Snowfall over the client's own menus in winter.
 *
 * <p>Stateless on purpose: every flake's position is a pure function of its index and the
 * clock, so there is nothing to tick, nothing to reset on resize, and a screen opened mid-fall
 * is already full of snow instead of starting with an empty sky. Flakes come in three depth
 * layers; nearer ones are bigger, brighter, faster and sway wider, which is what sells the
 * depth without any blur.
 */
public final class UiSnow {
	private UiSnow() {
	}

	/** Flakes per square GUI unit at amount 1.0: about 140 on a 480x270 GUI. */
	private static final double DENSITY = 1.0 / 900.0;
	private static final int MAX_FLAKES = 900;
	private static final int COLOR = 0xEEF4FF; // a cold white, not paper white
	private static final long START = System.nanoTime();

	/** Our screens and the title screen we decorate; never containers, never vanilla menus. */
	public static boolean appliesTo(Screen screen) {
		if (screen instanceof AtlasScreen) return false; // Drawn in its backdrop so terrain stays legible.
		if (screen instanceof AbstractContainerScreen<?>) {
			return false; // PeekScreen and friends: item grids stay clean
		}
		return screen instanceof TitleScreen || screen.getClass().getName().startsWith("unlucky.");
	}

	public static boolean active() {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		if (theme.snow.is("Off")) {
			return false;
		}
		return theme.snow.is("Always") || isWinter(LocalDate.now());
	}

	/** Meteorological winter, northern hemisphere: December through February. */
	public static boolean isWinter(LocalDate date) {
		Month m = date.getMonth();
		return m == Month.DECEMBER || m == Month.JANUARY || m == Month.FEBRUARY;
	}

	public static void extract(GuiGraphicsExtractor g) {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		int w = g.guiWidth();
		int h = g.guiHeight();
		int count = (int) Math.min(MAX_FLAKES, w * h * DENSITY * theme.snowAmount.get());
		double t = (System.nanoTime() - START) / 1.0e9;

		g.nextStratum(); // above the screen's own content; tooltips are deferred and still land on top
		for (int i = 0; i < count; i++) {
			long seed = mix(i);
			double rx = unit(seed);
			double ry = unit(seed >>> 13);
			double rp = unit(seed >>> 26); // sway phase
			int layer = (int) ((seed >>> 39) % 3); // 0 far, 1 mid, 2 near

			int size = layer + 1;
			double speed = 9 + layer * 9 + unit(seed >>> 45) * 6; // GUI units per second
			double sway = 3 + layer * 4;
			int alpha = 0x70 + layer * 0x38;

			double span = h + 2.0 * size;
			double y = (ry * span + t * speed) % span - size;
			double x = rx * (w + 20) - 10 + Math.sin(t * (0.6 + rp * 0.5) + rp * Math.PI * 2) * sway
					+ t * 2.5; // a light wind to the right
			x = ((x % (w + 20)) + w + 20) % (w + 20) - 10;

			flake(g, (float) x, (float) y, size, alpha << 24 | COLOR);
		}
	}

	private static void flake(GuiGraphicsExtractor g, float x, float y, int size, int argb) {
		g.pose().pushMatrix();
		g.pose().translate(x, y); // sub-pixel: integer steps look like stutter at high GUI scale
		if (size < 3) {
			g.fill(0, 0, size, size, argb);
		} else {
			// a 3px plus reads as a soft round flake instead of a square
			g.fill(1, 0, 2, 3, argb);
			g.fill(0, 1, 1, 2, argb);
			g.fill(2, 1, 3, 2, argb);
		}
		g.pose().popMatrix();
	}

	private static long mix(long z) {
		z = (z + 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	private static double unit(long bits) {
		return (bits & 0x1FFF) / 8192.0;
	}
}
