package unlucky.utility.client.gui.seeds;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.gui.seeds.SeedWorld.Dimension;
import unlucky.utility.client.util.ClientTextures;
import unlucky.utility.client.util.ColorUtil;

/**
 * A map of one seed's biomes that can be panned and zoomed. Tiles of biome indices are sampled on
 * background threads and composed into a single texture the size of the view, so highlighting a
 * biome only recolours what is already known. Everything except the workers runs on the render
 * thread.
 */
final class SeedMap {
	private static final int TILE = 64;
	private static final int MAX_TILES = 1024;
	/** Blocks per pixel is 4 at zoom 0 and doubles each step. */
	static final int MAX_ZOOM = 4;
	private static final int WORLD_EDGE = 29_999_984;
	private static final int EMPTY = 0xFF17171B;
	/** A queued tile nobody has looked at for this long is dropped instead of sampled. */
	private static final long STALE_NANOS = 500_000_000L;
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("unlucky", "seed_map");

	private static final int FINE_STEP = 32;
	private static final int FINE_REACH = 8192;
	private static final int COARSE_STEP = 64;
	static final int REACH = 32768;

	private static final ExecutorService TILES = pool(
			Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4), "Unlucky seed map");
	private static final ExecutorService SEARCH = pool(1, "Unlucky seed search");

	private static ExecutorService pool(int threads, String name) {
		return Executors.newFixedThreadPool(threads, task -> {
			Thread thread = new Thread(task, name);
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			return thread;
		});
	}

	private record Key(int zoom, int x, int z) {
	}

	private static final class Tile {
		volatile byte[] data;
		volatile boolean queued;
		volatile long wantedAt;
	}

	/** One seed, dimension and height, with the tiles sampled from it. */
	private static final class Layer {
		final long seed;
		final Dimension dimension;
		final int blockY;
		final AtomicInteger finished = new AtomicInteger();
		volatile SeedWorld world;
		volatile boolean failed;
		final Map<Key, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<Key, Tile> eldest) {
				return size() > MAX_TILES;
			}
		};

		Layer(long seed, Dimension dimension, int blockY) {
			this.seed = seed;
			this.dimension = dimension;
			this.blockY = blockY;
		}

		/** Worker threads only: the first caller builds the generator. */
		synchronized SeedWorld world() {
			if (world == null) {
				world = new SeedWorld(seed, dimension, blockY);
			}
			return world;
		}
	}

	/** Where a search ended; {@code found} is false when nothing lies within {@link #REACH}. */
	record Result(String biome, boolean found, int x, int z, int distance) {
	}

	private volatile Layer layer;
	private record View(Layer layer, String filter, int x, int z, int w, int h) {}
	private volatile View requested;
	private record Sites(View view, List<SeedStructures.Site> points) {}
	private volatile Sites sites;
	private static final ExecutorService STRUCTURES = pool(1, "Unlucky structure map");

	boolean structure() { return selected != null && selected.startsWith("#"); }
	List<SeedStructures.Site> sites() {
		var ready = sites;
		return ready != null && ready.view == requested ? ready.points : List.of();
	}

	private void requestSites(Layer current) {
		if (!structure()) return;
		// Align to 1024-block cells so small drags reuse the existing search.
		int x = blockX(0) >> 10, z = blockZ(0) >> 10;
		var view = new View(current, selected, x, z, blockX(width) >> 10, blockZ(height) >> 10);
		if (view.equals(requested)) return;
		requested = view;
		STRUCTURES.execute(() -> {
			if (requested != view) return;
			try {
				var found = current.world().structures().scan(view.filter, x << 10, z << 10,
						(view.w + 1) * 1024 - 1, (view.h + 1) * 1024 - 1, () -> requested != view);
				if (requested == view) sites = new Sites(view, found);
			} catch (RuntimeException error) {
				UnluckyClientMod.LOGGER.warn("Structure preview failed for {}", view.filter, error);
			}
		});
	}
	private Long seed;
	private Dimension dimension = Dimension.OVERWORLD;
	private String selected;
	private double centerX, centerZ;
	private int zoom = 2;

	private volatile int searchId;
	private volatile Result pending;
	private volatile boolean searching;
	private Result result;

	private NativeImage pixels;
	private TextureResources texture;
	private int width, height;
	private boolean dirty = true;
	private boolean loading;
	private int composedTiles = -1;

	Long seed() {
		return seed;
	}

	Dimension dimension() {
		return dimension;
	}

	String selected() {
		return selected;
	}

	int step() {
		return 4 << zoom;
	}

	int blockY() {
		return SeedWorld.heightFor(selected);
	}

	Result result() {
		return result;
	}

	boolean searching() {
		return searching;
	}

	boolean loading() {
		return loading;
	}

	boolean failed() {
		Layer current = layer;
		return current != null && current.failed;
	}

	void setSeed(Long seed) {
		this.seed = seed;
		changed();
	}

	void setDimension(Dimension dimension) {
		if (this.dimension != dimension) {
			this.dimension = dimension;
			selected = null;
			changed();
		}
	}

	void select(String biome) {
		selected = biome;
		changed();
	}

	private void changed() {
		requested = null;
		sites = null;
		cancelSearch();
		result = null;
		dirty = true;
		Layer old = layer;
		if (seed == null) {
			layer = null;
		} else if (old == null || old.seed != seed || old.dimension != dimension || old.blockY != blockY()) {
			Layer next = new Layer(seed, dimension, blockY());
			layer = next;
			composedTiles = -1;
			// the biome list is wanted even when the map is folded away
			TILES.execute(() -> guarded(next, next::world));
		}
	}

	private void guarded(Layer owner, Runnable work) {
		if (layer != owner || owner.failed) {
			return;
		}
		try {
			work.run();
		} catch (Throwable error) {
			owner.failed = true;
			UnluckyClientMod.LOGGER.error("Seed Finder could not sample the world", error);
		}
	}

	/** Biomes of this dimension, empty until the generator is ready. */
	List<String> biomes() {
		Layer current = layer;
		SeedWorld world = current == null ? null : current.world;
		return world == null ? List.of() : world.biomes;
	}

	void center(double x, double z) {
		centerX = Math.clamp(x, -WORLD_EDGE, WORLD_EDGE);
		centerZ = Math.clamp(z, -WORLD_EDGE, WORLD_EDGE);
		dirty = true;
	}

	void pan(double pixelsX, double pixelsY) {
		center(centerX - pixelsX * step(), centerZ - pixelsY * step());
	}

	/** Zooms by whole steps, keeping the block under the given view pixel where it is. */
	void zoom(int steps, double pixelX, double pixelY) {
		int next = Math.clamp(zoom + steps, 0, MAX_ZOOM);
		if (next == zoom) {
			return;
		}
		double fromCenterX = pixelX - width / 2, fromCenterY = pixelY - height / 2;
		double blockX = centerX + fromCenterX * step(), blockZ = centerZ + fromCenterY * step();
		zoom = next;
		center(blockX - fromCenterX * step(), blockZ - fromCenterY * step());
	}

	private int originX() {
		return Math.floorDiv((int) Math.floor(centerX), step()) - width / 2;
	}

	private int originZ() {
		return Math.floorDiv((int) Math.floor(centerZ), step()) - height / 2;
	}

	int blockX(int pixelX) {
		return (originX() + pixelX) * step() + step() / 2;
	}

	int blockZ(int pixelY) {
		return (originZ() + pixelY) * step() + step() / 2;
	}

	/** View pixel of a block; may lie outside the view. */
	int pixelX(int blockX) {
		return Math.floorDiv(blockX, step()) - originX();
	}

	int pixelY(int blockZ) {
		return Math.floorDiv(blockZ, step()) - originZ();
	}

	/** Biome shown at a view pixel, or null while it is still loading. */
	String biomeAt(int pixelX, int pixelY) {
		Layer current = layer;
		if (current == null || current.world == null) {
			return null;
		}
		int x = originX() + pixelX, z = originZ() + pixelY;
		Tile tile = current.tiles.get(new Key(zoom, Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)));
		byte[] data = tile == null ? null : tile.data;
		int index = data == null ? -1 : data[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)];
		return index < 0 ? null : current.world.biomes.get(index);
	}

	/** Picks up a finished search; true once, when it found something the map should move to. */
	boolean poll() {
		Result done = pending;
		if (done == null) {
			return false;
		}
		pending = null;
		result = done;
		return done.found && done.biome.equals(selected);
	}

	void render(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		resize(w, h);
		Layer current = layer;
		if (current != null) {
			request(current);
			requestSites(current);
		} else {
			loading = false;
		}
		int tiles = current == null ? 0 : current.finished.get();
		if (dirty || tiles != composedTiles) {
			compose(current);
			ClientTextures.upload(texture, pixels);
			composedTiles = tiles;
			dirty = false;
		}
		g.blit(GuiPipeline.TEXTURED, TEXTURE, x, y, 0.0f, 0.0f, w, h, w, h, 0xFFFFFFFF);
	}

	private void resize(int w, int h) {
		if (pixels != null && width == w && height == h) {
			return;
		}
		NativeImage old = pixels;
		width = w;
		height = h;
		pixels = new NativeImage(w, h, true);
		texture = ClientTextures.register(TEXTURE, pixels);
		if (old != null) {
			old.close();
		}
		dirty = true;
	}

	/** Queues every visible tile that is missing. */
	private void request(Layer current) {
		loading = false;
		long now = System.nanoTime();
		int x0 = originX(), z0 = originZ();
		for (int tz = Math.floorDiv(z0, TILE); tz <= Math.floorDiv(z0 + height - 1, TILE); tz++) {
			for (int tx = Math.floorDiv(x0, TILE); tx <= Math.floorDiv(x0 + width - 1, TILE); tx++) {
				Key key = new Key(zoom, tx, tz);
				Tile tile = current.tiles.computeIfAbsent(key, k -> new Tile());
				tile.wantedAt = now;
				if (tile.data != null) {
					continue;
				}
				loading = !current.failed;
				if (!tile.queued && !current.failed) {
					tile.queued = true;
					TILES.execute(() -> guarded(current, () -> sample(current, key, tile)));
				}
			}
		}
	}

	private static void sample(Layer owner, Key key, Tile tile) {
		if (System.nanoTime() - tile.wantedAt > STALE_NANOS) {
			tile.queued = false; // scrolled past; asked for again if it comes back into view
			return;
		}
		SeedWorld world = owner.world();
		int step = 4 << key.zoom;
		byte[] data = new byte[TILE * TILE];
		for (int z = 0; z < TILE; z++) {
			int blockZ = (key.z * TILE + z) * step + step / 2;
			for (int x = 0; x < TILE; x++) {
				data[z * TILE + x] = (byte) world.sample((key.x * TILE + x) * step + step / 2, blockZ);
			}
		}
		tile.data = data;
		owner.finished.incrementAndGet();
	}

	private void compose(Layer current) {
		SeedWorld world = current == null ? null : current.world;
		if (world == null) {
			pixels.fillRect(0, 0, width, height, EMPTY);
			return;
		}
		int[] palette = new int[world.biomes.size()];
		for (int i = 0; i < palette.length; i++) {
			String biome = world.biomes.get(i);
			int color = SeedWorld.color(biome);
			palette[i] = selected == null || structure() || selected.equals(biome) ? color : dim(color);
		}
		int x0 = originX(), z0 = originZ();
		int[] row = new int[width];
		for (int py = 0; py < height; py++) {
			int z = z0 + py;
			Arrays.fill(row, EMPTY);
			for (int px = 0; px < width; ) {
				int x = x0 + px;
				int tx = Math.floorDiv(x, TILE);
				int end = Math.min(width, (tx + 1) * TILE - x0);
				Tile tile = current.tiles.get(new Key(zoom, tx, Math.floorDiv(z, TILE)));
				byte[] data = tile == null ? null : tile.data;
				int shift = 0;
				// until a tile arrives, a coarser one already sampled stands in for it
				while (data == null && zoom + ++shift <= MAX_ZOOM) {
					tile = current.tiles.get(new Key(zoom + shift,
							Math.floorDiv(x >> shift, TILE), Math.floorDiv(z >> shift, TILE)));
					data = tile == null ? null : tile.data;
				}
				if (data != null) {
					int offset = Math.floorMod(z >> shift, TILE) * TILE;
					for (int i = px; i < end; i++) {
						int index = data[offset + Math.floorMod((x0 + i) >> shift, TILE)];
						if (index >= 0) {
							row[i] = palette[index];
						}
					}
				}
				px = end;
			}
			for (int px = 0; px < width; px++) {
				pixels.setPixel(px, py, row[px]);
			}
		}
	}

	/** Greyed and darkened, so the highlighted biome stands out but the coastlines still read. */
	private static int dim(int color) {
		int grey = ((color >> 16 & 0xFF) * 3 + (color >> 8 & 0xFF) * 6 + (color & 0xFF)) / 10 / 4 + 18;
		return ColorUtil.argb(255, grey, grey, grey + 3);
	}

	void cancelSearch() {
		searchId++;
		searching = false;
		pending = null;
	}

	/** Looks for the selected biome closest to a block, in the background. */
	void findNearest(int fromX, int fromZ) {
		Layer current = layer;
		String biome = selected;
		if (current == null || biome == null) {
			return;
		}
		cancelSearch();
		result = null;
		int id = searchId;
		searching = true;
		SEARCH.execute(() -> {
			guarded(current, () -> {
				Result found = search(current.world(), biome, fromX, fromZ, id);
				if (searchId == id) {
					pending = found;
				}
			});
			if (searchId == id) {
				searching = false;
			}
		});
	}

	private Result search(SeedWorld world, String biome, int fromX, int fromZ, int id) {
		if (biome.startsWith("#")) return world.structures().nearest(biome, fromX, fromZ, () -> searchId != id);
		int target = world.biomes.indexOf(biome);
		Result best = rings(world, biome, target, fromX, fromZ, FINE_STEP, 0, FINE_REACH, id);
		if (best == null) {
			best = rings(world, biome, target, fromX, fromZ, COARSE_STEP, FINE_REACH, REACH, id);
		}
		return best != null ? best : new Result(biome, false, 0, 0, 0);
	}

	/**
	 * Walks square rings outwards. A ring's corners are farther away than its sides, so after the
	 * first hit it keeps going until no later ring could hold anything closer.
	 */
	private Result rings(SeedWorld world, String biome, int target, int fromX, int fromZ, int step,
			int from, int to, int id) {
		long bestSquared = Long.MAX_VALUE;
		int bestX = 0, bestZ = 0;
		for (int ring = from / step; ring <= to / step; ring++) {
			long reach = (long) ring * step;
			if (searchId != id || reach * reach >= bestSquared) {
				break;
			}
			for (int dz = -ring; dz <= ring; dz++) {
				int stride = Math.abs(dz) == ring || ring == 0 ? 1 : 2 * ring;
				for (int dx = -ring; dx <= ring; dx += stride) {
					long squared = ((long) dx * dx + (long) dz * dz) * step * step;
					int x = fromX + dx * step, z = fromZ + dz * step;
					if (squared < bestSquared && world.sample(x, z) == target) {
						bestSquared = squared;
						bestX = x;
						bestZ = z;
					}
				}
			}
		}
		return bestSquared == Long.MAX_VALUE ? null
				: new Result(biome, true, bestX, bestZ, (int) Math.round(Math.sqrt(bestSquared)));
	}
}
