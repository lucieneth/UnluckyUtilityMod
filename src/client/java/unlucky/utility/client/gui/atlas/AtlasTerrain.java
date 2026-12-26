package unlucky.utility.client.gui.atlas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.util.ClientTextures;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.WorldRecordStore;

/** Single byte per explored column, in vanilla's packed map format. Only the client
 * tick reads terrain. The IO worker handles immutable snapshots and never touches a level. */
public final class AtlasTerrain {
	static final int SIZE = 128;
	private static final int CAPACITY = 384;
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("Unlucky atlas storage").factory());
	private final AtomicInteger reads = new AtomicInteger();
	private final LinkedHashMap<Long, Tile> tiles = new LinkedHashMap<>(64, .75f, true);
	private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
	private final ArrayList<ChunkPos> offsets = new ArrayList<>();
	private final ArrayList<ChunkPos> visible = new ArrayList<>();
	private View view;
	private int nextVisible;
	record View(int left, int top, int right, int bottom) {
		boolean near(int x, int z) {
			// Include a one-chunk margin for short drags.
			return x >= left - 1 && x <= right + 1 && z >= top - 1 && z <= bottom + 1;
		}
	}
	private Path directory;
	private int radius, cursor, ticks, localCursor, localCount, localRadius;
	private NativeImage staging;
	private int centerX, centerZ;
	private java.lang.ref.WeakReference<ClientLevel> world = new java.lang.ref.WeakReference<>(null);

	static final class Tile {
		final Path path;
		final Identifier id;
		TextureResources texture;
		int uploadedRevision = -1;
		int drawnAt;
		final CompletableFuture<byte[]> loading;
		final int[] sampledAt = new int[64];
		byte[] data;
		boolean dirty, known;
		int revision;

		Tile(Path directory, int x, int z, AtomicInteger reads) {
			path = directory.resolve(x + "_" + z + ".gz");
			id = Identifier.fromNamespaceAndPath("unlucky", "atlas/" + x + "_" + z);
			reads.incrementAndGet();
			loading = CompletableFuture.supplyAsync(() -> {
				try {
					if (Files.exists(path)) {
						try (var in = new GZIPInputStream(Files.newInputStream(path))) {
							byte[] result = in.readNBytes(SIZE * SIZE);
							if (result.length == SIZE * SIZE) return result;
						}
					}
				} catch (IOException e) {
					UnluckyClientMod.LOGGER.warn("Could not read map tile {}", path, e);
				} finally {
					reads.decrementAndGet();
				}
				return new byte[SIZE * SIZE];
			}, IO);
		}

		void release() {
			if (texture != null) {
				ClientTextures.release(id);
				texture = null;
				uploadedRevision = -1;
			}
		}

		void save() {
			if (!dirty) return;
			dirty = false;
			byte[] copy = data.clone();
			IO.execute(() -> {
				try {
					Files.createDirectories(path.getParent());
					Path temp = path.resolveSibling(path.getFileName() + ".tmp");
					try (var out = new GZIPOutputStream(Files.newOutputStream(temp))) {
						out.write(copy);
					}
					Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException e) {
					UnluckyClientMod.LOGGER.warn("Could not save map tile {}", path, e);
				}
			});
		}
	}

	public void flush() {
		tiles.values().forEach(Tile::save);
	}

	public void reset() {
		flush();
		tiles.values().forEach(Tile::release);
		if (staging != null) {
			staging.close();
			staging = null;
		}
		tiles.clear();
		directory = null;
		cursor = 0;
		view = null;
		visible.clear();
		nextVisible = 0;
		world.clear();
	}

	Tile tile(int x, int z) {
		if (directory == null) return null;
		long key = ChunkPos.pack(x, z);
		var tile = tiles.get(key);
		if (tile == null) {
			if (reads.get() >= 16) return null;
			if (tiles.size() >= CAPACITY) {
				var oldest = tiles.pollFirstEntry().getValue();
				oldest.save();
				oldest.release();
			}
			tile = new Tile(directory, x, z, reads);
			tiles.put(key, tile);
		}
		if (tile.data == null) {
			tile.data = tile.loading.getNow(null);
			if (tile.data != null) {
				for (byte value : tile.data) {
					if (value != 0) {
						tile.known = true;
						break;
					}
				}
			}
		}
		return tile.data == null ? null : tile;
	}

	/** One upload per changed tile, shared by every radar and the full-screen map. */
	boolean upload(Tile tile) {
		tile.drawnAt = ticks;
		if (tile.uploadedRevision == tile.revision) return false;
		if (staging == null) staging = new NativeImage(SIZE, SIZE, false);
		for (int i = 0; i < tile.data.length; i++) {
			staging.setPixel(i & 127, i >> 7, MapColor.getColorFromPackedId(tile.data[i] & 255));
		}
		if (tile.texture == null) tile.texture = ClientTextures.register(tile.id, staging);
		else ClientTextures.upload(tile.texture, staging);
		tile.uploadedRevision = tile.revision;
		return true;
	}

	/** Scissor is owned by the widget. Rotate terrain around the same point as its entity markers. */
	public void drawRadar(GuiGraphicsExtractor g, int cx, int cy, int size, float scale, float angle, int alpha) {
		var mc = Minecraft.getInstance();
		if (world.get() != mc.level || mc.player == null || directory == null) return;
		double px = mc.player.getX(), pz = mc.player.getZ();
		double extent = size * (angle == 0 ? 0.5 : Math.sqrt(0.5)) / scale;
		int left = (int)Math.floor(px - extent) >> 7, right = (int)Math.floor(px + extent) >> 7;
		int top = (int)Math.floor(pz - extent) >> 7, bottom = (int)Math.floor(pz + extent) >> 7;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate(angle);
		g.pose().scale(scale, scale);
		// Subtract in double precision first so movement remains smooth far from spawn.
		g.pose().translate((float)(left * SIZE - px), (float)(top * SIZE - pz));
		int uploads = 0;
		for (int z = top; z <= bottom; z++) {
			for (int x = left; x <= right; x++) {
				var tile = tile(x, z);
				if (tile == null || !tile.known) continue;
				if (uploads < 4 && upload(tile)) uploads++;
				if (tile.texture != null) g.blit(GuiPipeline.TEXTURED, tile.id, (x - left) * SIZE, (z - top) * SIZE,
						0, 0, SIZE, SIZE, SIZE, SIZE, ColorUtil.withAlpha(0xFFFFFFFF, alpha));
			}
		}
		g.pose().popMatrix();
	}

	private boolean ensureWorld(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			if (directory != null) reset();
			return false;
		}
		if (world.get() != mc.level) {
			reset();
			String id = WorldRecordStore.currentWorld();
			if (id == null) return false;
			world = new java.lang.ref.WeakReference<>(mc.level);
			String key = id + "/" + mc.level.dimension().identifier();
			directory = FabricLoader.getInstance().getConfigDir().resolve("unlucky/atlas")
					.resolve(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString());
		}
		return true;
	}

	/** Start disk reads at screen open so the first terrain tick can use the results.
	 * Queue the player's tile first even when zoomed out over a large saved map. */
	void prepare(Minecraft mc) {
		if (!ensureWorld(mc)) return;
		int tx = mc.player.getBlockX() >> 7, tz = mc.player.getBlockZ() >> 7;
		tile(tx, tz);
		for (int z = -1; z <= 1; z++) {
			for (int x = -1; x <= 1; x++) {
				if (x != 0 || z != 0) tile(tx + x, tz + z);
			}
		}
		view = null;
	}

	public void tick(Minecraft mc, int chunks, int radarRange, boolean expanded) {
		if (!ensureWorld(mc)) return;
		int maxDistance = Math.clamp(mc.options.getEffectiveRenderDistance(), 2, 32);
		// Include the corners of a rotated radar and the player's offset within a chunk.
		int nearby = Math.min(maxDistance, (int)Math.ceil(radarRange * 1.55 / 16.0) + 1);
		int distance = expanded ? maxDistance : nearby;
		int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
		boolean moved = distance != radius || localRadius != nearby || cx != centerX || cz != centerZ;
		if (distance != radius) {
			radius = distance;
			offsets.clear();
			for (int z = -radius; z <= radius; z++)
				for (int x = -radius; x <= radius; x++) offsets.add(new ChunkPos(x, z));
			offsets.sort(Comparator.comparingInt(p -> p.x() * p.x() + p.z() * p.z()));
			cursor = 0;
		}
		if (moved) {
			localRadius = nearby;
			localCursor = 0;
			localCount = 0;
			for (var p : offsets) {
				if (p.x() * p.x() + p.z() * p.z() > nearby * nearby) break;
				localCount++;
			}
			centerX = cx;
			centerZ = cz;
			cursor = 0;
		}
		if (++ticks % 100 == 0) flush();
		if (ticks % 20 == 0) {
			for (var tile : tiles.values()) if (ticks - tile.drawnAt > 60) tile.release();
		}
		View next = mc.gui.screen() instanceof AtlasScreen screen ? screen.visibleChunks() : null;
		if (moved || !Objects.equals(view, next)) {
			view = next;
			visible.clear();
			nextVisible = 0;
			if (view != null) {
				// Leave the background sweep intact. A pan or zoom only changes the priority pass.
				for (ChunkPos offset : offsets) {
					if (view.near(cx + offset.x(), cz + offset.z())) visible.add(offset);
				}
			}
		}
		boolean filling = nextVisible < visible.size();
		long deadline = System.nanoTime() + (filling ? 1_600_000 : 850_000);
		int limit = filling ? 48 : chunks;
		int scanned = 0;
		for (int i = 0; i < (filling ? 384 : Math.min(offsets.size(), 128)) && scanned < limit; i++) {
			if (System.nanoTime() >= deadline) break;
			if (filling && nextVisible == visible.size()) break;
			// Interleave the near ring with the outer sweep. Long render distances must
			// not delay local building changes or leave holes in Radar after a turn.
			boolean local = !filling && expanded && localCount < offsets.size() && (i + ticks) % 2 == 0;
			int index = filling ? nextVisible : local ? localCursor : cursor;
			ChunkPos offset = filling ? visible.get(index) : offsets.get(index);
			if (filling) nextVisible++;
			else if (local) localCursor = (index + 1) % localCount;
			else cursor = (index + 1) % offsets.size();
			int x = cx + offset.x(), z = cz + offset.z();
			LevelChunk chunk = mc.level.getChunkSource().getChunkNow(x, z);
			if (chunk == null) continue;
			var tile = tile(x >> 3, z >> 3);
			if (tile == null) {
				// Retry on the next tick instead of skipping the center for a whole sweep.
				if (filling) nextVisible--;
				else if (local) localCursor = index;
				else cursor = index;
				break;
			}
			int slot = (z & 7) * 8 + (x & 7);
			boolean near = offset.x() * offset.x() + offset.z() * offset.z() <= nearby * nearby;
			// A distant chunk becomes eligible for fast updates as soon as it enters Radar.
			if (tile.sampledAt[slot] != 0 && ticks - tile.sampledAt[slot] < (near ? 10 : 200)) continue;
			tile.sampledAt[slot] = ticks;
			scan(mc.level, chunk, tile, x << 4, z << 4, mc.player.getBlockY());
			scanned++;
		}
	}

	private void scan(ClientLevel level, LevelChunk chunk, Tile tile, int ox, int oz, int playerY) {
		boolean changed = false;
		boolean ceiling = level.dimensionType().hasCeiling();
		var above = ceiling ? null : level.getChunkSource().getChunkNow(ox >> 4, (oz - 1) >> 4);
		int minY = level.getMinY();
		for (int x = ox; x < ox + 16; x++) {
			int north = above == null ? Integer.MIN_VALUE : above.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, 15);
			for (int z = oz; z < oz + 16; z++) {
				int y = ceiling ? playerY + 2 : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
				int bottom = Math.max(minY, y - (ceiling ? 64 : 24));
				if (ceiling) {
					while (y > bottom && !chunk.getBlockState(probe.set(x, y, z)).isAir()) y--;
				}
				MapColor color = MapColor.NONE;
				for (; y >= bottom; y--) {
					var state = chunk.getBlockState(probe.set(x, y, z));
					color = state.getMapColor(level, probe);
					if (color != MapColor.NONE) break;
				}
				var light = north == Integer.MIN_VALUE || y == north ? MapColor.Brightness.NORMAL
						: y > north ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
				if (color == MapColor.WATER) {
					int depth = 1;
					while (depth < 10 && !chunk.getFluidState(x, y - depth, z).isEmpty()) depth++;
					double value = depth * .1 + ((x + z) & 1) * .2;
					light = value < .5 ? MapColor.Brightness.HIGH : value > .9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
				}
				north = y;
				int index = (z & 127) * SIZE + (x & 127);
				byte packed = color == MapColor.NONE ? 0 : color.getPackedId(light);
				if (tile.data[index] != packed) {
					tile.data[index] = packed;
					changed = true;
				}
			}
		}
		if (changed) {
			tile.known = true;
			tile.dirty = true;
			tile.revision++;
		}
	}
}
