package unlucky.utility.client.util;

/**
 * Clamp helpers with the old {@code Mth.clamp} semantics, which 26.4 removed.
 * Unlike {@link Math#clamp}, these never throw when {@code min > max}
 * (min wins), which matters for scroll bounds that go negative.
 */
public final class MathUtil {
	private MathUtil() {}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}

	public static long clamp(long value, long min, long max) {
		return value < min ? min : Math.min(value, max);
	}

	public static float clamp(float value, float min, float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}
}
