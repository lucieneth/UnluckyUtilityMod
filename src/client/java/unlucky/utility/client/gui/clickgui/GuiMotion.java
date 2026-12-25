package unlucky.utility.client.gui.clickgui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;

/** Visual transitions only. All controls in an extracted frame share one clock. */
public final class GuiMotion {
	private static long now;
	private static float speed = 1;

	public static void beginFrame() {
		ThemeModule theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		frame(System.nanoTime(), theme == null ? 1 : theme.guiAnimationSpeed.getFloat());
	}

	static void frame(long nanos, float rate) {
		now = nanos;
		speed = rate;
	}

	private final int normalMillis;
	private long start;
	private float from, value, duration, target = Float.NaN;

	public GuiMotion(int millis) {
		// Match the previous 0.5x timing, including its 180 ms cap. Apply the
		// user's multiplier afterwards so slower speeds still have an effect.
		normalMillis = Math.min(180, millis * 2);
	}

	public GuiMotion(int millis, float initial) {
		this(millis);
		snap(initial);
	}

	public void snap(float next) {
		from = value = target = next;
	}

	public float toward(boolean on) {
		return toward(on ? 1 : 0);
	}

	public float toward(float next) {
		if (value == next && target == next) return next;
		if (speed == 0 || Float.isNaN(target)) {
			snap(next);
			return next;
		}
		if (next != target) {
			// Reverse from the last displayed value. Give feedback on the first frame.
			from = value;
			target = next;
			start = now - 8_000_000L;
			duration = normalMillis / speed;
		}
		float t = (now - start) * 0.000001f / duration;
		if (t >= 1) return value = target;
		float remaining = 1 - t;
		return value = target + (from - target) * remaining * remaining * remaining;
	}

	/** Fade a light shade off the newly visible rows without moving their hit boxes. */
	public void reveal(GuiGraphicsExtractor g, int x, int y, int width, int height) {
		int alpha = Math.round(92 * toward(0));
		if (alpha > 0 && height > 0) {
			Render2D.verticalGradient(g, x, y, width, height,
					ColorUtil.withAlpha(Theme.window, alpha / 3), ColorUtil.withAlpha(Theme.window, alpha));
		}
	}

	/** Only the last few pixels of a wheel step coast. Never queue previous steps. */
	public static final class Scroll {
		private final GuiMotion tail = new GuiMotion(80, 0);
		private int target;

		public void jump(int position) {
			target = position;
			tail.snap(0);
		}

		public int target() {
			return target;
		}

		public int move(int delta, int max) {
			int next = Math.clamp((long) target + delta, 0, max);
			if (next != target) {
				tail.snap(Math.clamp((target - next) * 0.2f, -4f, 4f));
				target = next;
			}
			return target;
		}

		/** Keep the result for hit testing until the next render. */
		public int display(int max) {
			if (target > max) jump(max);
			return Math.clamp(target + Math.round(tail.toward(0)), 0, max);
		}
	}
}
