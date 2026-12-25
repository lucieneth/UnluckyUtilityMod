package unlucky.utility.client.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** On-demand CPU timings. Multiple render hooks for a module share a frame denominator. */
public final class PerformanceMonitor {
	public record Row(String name, double tick, double render, double peakTick) {}
	public record Report(List<Row> rows, int fps, int frames, double seconds) {}
	private static final Report EMPTY = new Report(List.of(), 0, 0, 0);
	private static final long SECOND = 1_000_000_000L;
	private static final Map<String, Counter> counters = new HashMap<>();
	private static volatile boolean running;
	private static boolean capture;
	private static long start;
	private static int frames;
	private static Report report = EMPTY;

	private static final class Counter {
		long tick, render, peak;
		int ticks;
	}

	private PerformanceMonitor() {}

	public static boolean active() { return running; }
	public static boolean captured() { return capture; }
	public static Report report() { return report; }

	public static synchronized void start(boolean gameplay) {
		capture = gameplay;
		report = EMPTY;
		reset(System.nanoTime());
		running = true;
	}

	private static void reset(long now) {
		start = now;
		counters.clear();
		frames = 0;
	}

	public static synchronized void stop() {
		if (running && (capture || report == EMPTY)) publish(System.nanoTime());
		running = false;
	}

	public static synchronized void tick(String name, long elapsed) {
		if (!running) return;
		var counter = counters.computeIfAbsent(name, k -> new Counter());
		counter.tick += elapsed;
		counter.peak = Math.max(elapsed, counter.peak);
		counter.ticks++;
	}

	public static long beginRender() { return running ? PerfDebug.begin() : 0L; }

	public static void endRender(String name, long start) {
		if (start != 0L) render(name, System.nanoTime() - start);
	}

	public static synchronized void render(String name, long elapsed) {
		if (running) counters.computeIfAbsent(name, k -> new Counter()).render += elapsed;
	}

	public static synchronized void frame() {
		if (running) frames++;
	}

	/** Called on the client tick, including when the HUD is hidden or the world has closed. */
	public static synchronized void update() {
		if (!running) return;
		long now = System.nanoTime();
		if (now - start < (capture ? 10 : 1) * SECOND) return;
		publish(now);
		if (capture) running = false;
		else reset(now);
	}

	public static int secondsLeft() {
		return (int) Math.clamp(10 - (System.nanoTime() - start) / SECOND, 0, 10);
	}

	private static void publish(long now) {
		double seconds = Math.max(1L, now - start) / (double) SECOND;
		List<Row> rows = new ArrayList<>();
		counters.forEach((name, c) -> {
			// Even disabled overlays receive a call so they can clear state. Omit those.
			if (c.ticks == 0) return;
			rows.add(new Row(name, c.tick / 1e6 / c.ticks, c.render == 0 || frames == 0 ? -1 : c.render / 1e6 / frames,
					c.peak / 1e6));
		});
		report = new Report(List.copyOf(rows), (int) Math.round(frames / seconds), frames, seconds);
	}
}
