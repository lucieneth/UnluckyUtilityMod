package unlucky.utility.client.module.modules.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.ActionSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ChatUtil;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render3D;
import unlucky.utility.client.util.waypoints.Waypoint;
import unlucky.utility.client.util.waypoints.WaypointManager;

/**
 * Finds the cave biome you pick in the chunks the server has sent, through rock.
 *
 * <p>Reads the biome palette every chunk section carries (one entry per 4x4x4 cell), so it
 * sees a cave before a single block of it is visible. Chunks with enough matching cells are
 * marked over the height range they were found in, the nearest one gets a tracer, and a chat
 * line with coordinates goes out for each new cave (finds within 64 blocks of an earlier one
 * count as the same cave).
 *
 * <p>Servers that rewrite biomes in chunk packets will fool it; plain servers will not.
 */
public class CaveFinder extends Module {
	private static final int CHUNKS_PER_TICK = 12;
	private static final double SAME_CAVE = 64.0;

	public final ModeSetting cave = add(new ModeSetting("Cave", "Which cave biome to look for", "Ice caves",
			"Ice caves", "Lush caves", "Dripstone caves", "Deep dark", "Sulfur caves"));
	public final NumberSetting minCells = add(new NumberSetting("Min cells",
			"4x4x4 cells of the biome a chunk needs before it is marked", 6, 1, 64, 1));
	public final BooleanSetting tracer = add(new BooleanSetting("Tracer", "Line to the nearest find", true));
	public final BooleanSetting label = add(new BooleanSetting("Label", "Distance label on each find", true));
	public final BooleanSetting announce = add(new BooleanSetting("Announce",
			"Chat line with coordinates for each new cave", true));
	public final ColorSetting color = add(new ColorSetting("Color", "Marker colour",
			ColorUtil.argb(255, 120, 220, 255)));
	public final ActionSetting waypoint = add(new ActionSetting("Waypoint nearest",
			"Add a waypoint at the nearest find", this::waypointNearest));

	private record Find(int chunkX, int chunkZ, int cells, int minY, int maxY) {
		Vec3 centre() {
			return new Vec3(chunkX * 16 + 8, (minY + maxY) / 2.0, chunkZ * 16 + 8);
		}
	}

	private final Map<Long, Find> finds = new HashMap<>();
	private final List<Vec3> announced = new ArrayList<>();
	private final ArrayDeque<Long> queue = new ArrayDeque<>();
	private String lastCave;
	private ClientLevel lastLevel;

	public CaveFinder() {
		super("CaveFinder", "Find the cave biome you pick through walls", Category.WORLD,
				ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onEnable() {
		reset();
	}

	@Override
	protected void onDisable() {
		finds.clear();
		announced.clear();
		queue.clear();
	}

	private void reset() {
		onDisable();
		lastCave = cave.get();
		lastLevel = mc().level;
		if (mc().level == null || mc().player == null) {
			return;
		}
		int radius = mc().options.getEffectiveRenderDistance() + 1;
		ChunkPos centre = mc().player.chunkPosition();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				queue.add(ChunkPos.pack(centre.x() + dx, centre.z() + dz));
			}
		}
	}

	/** Called from ClientPacketListenerMixin's chunk-load handler. */
	public void onChunkLoaded(ClientboundLevelChunkWithLightPacket packet) {
		queue.add(ChunkPos.pack(packet.x(), packet.z()));
	}

	@Override
	public void onTick() {
		if (mc().level == null || mc().player == null) {
			return;
		}
		if (mc().level != lastLevel || !cave.get().equals(lastCave)) {
			reset();
		}
		ResourceKey<Biome> target = target();
		for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
			long packed = queue.poll();
			scan(ChunkPos.getX(packed), ChunkPos.getZ(packed), target);
		}
		render();
	}

	private ResourceKey<Biome> target() {
		if (cave.is("Lush caves")) return Biomes.LUSH_CAVES;
		if (cave.is("Dripstone caves")) return Biomes.DRIPSTONE_CAVES;
		if (cave.is("Deep dark")) return Biomes.DEEP_DARK;
		if (cave.is("Sulfur caves")) return Biomes.SULFUR_CAVES;
		return Biomes.ICE_CAVES;
	}

	private void scan(int chunkX, int chunkZ, ResourceKey<Biome> target) {
		ClientLevel level = mc().level;
		long key = ChunkPos.pack(chunkX, chunkZ);
		if (!level.hasChunk(chunkX, chunkZ)) {
			finds.remove(key);
			return;
		}
		LevelChunk chunk = level.getChunk(chunkX, chunkZ);
		LevelChunkSection[] sections = chunk.getSections();
		int cells = 0;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section == null) {
				continue;
			}
			int baseY = level.getSectionYFromSectionIndex(index) * 16;
			for (int qy = 0; qy < 4; qy++) {
				for (int qx = 0; qx < 4; qx++) {
					for (int qz = 0; qz < 4; qz++) {
						if (section.getBiome(qx, qy, qz).is(target)) {
							cells++;
							minY = Math.min(minY, baseY + qy * 4);
							maxY = Math.max(maxY, baseY + qy * 4 + 4);
						}
					}
				}
			}
		}
		if (cells < minCells.getInt()) {
			finds.remove(key);
			return;
		}
		Find find = new Find(chunkX, chunkZ, cells, minY, maxY);
		finds.put(key, find);
		if (announce.get()) {
			Vec3 centre = find.centre();
			for (Vec3 previous : announced) {
				if (previous.distanceTo(centre) < SAME_CAVE) {
					return;
				}
			}
			announced.add(centre);
			ChatUtil.info("§bCaveFinder: §f" + cave.get() + " at §e" + (int) centre.x + " " + (int) centre.y
					+ " " + (int) centre.z + " §7(" + Math.round(mc().player.position().distanceTo(centre)) + "m)");
		}
	}

	public int findCount() {
		return finds.size();
	}

	/** Centre of the nearest marked chunk, or null. */
	public Vec3 nearestCentre() {
		if (mc().player == null) {
			return null;
		}
		Find best = nearest();
		return best == null ? null : best.centre();
	}

	private Find nearest() {
		Vec3 eye = mc().player.position();
		Find best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Find find : finds.values()) {
			double distance = find.centre().distanceToSqr(eye);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = find;
			}
		}
		return best;
	}

	private void render() {
		if (finds.isEmpty()) {
			return;
		}
		int argb = color.get();
		Vec3 eye = mc().player.getEyePosition();
		for (Find find : finds.values()) {
			double x = find.chunkX() * 16;
			double z = find.chunkZ() * 16;
			Render3D.box(new AABB(x, find.minY(), z, x + 16, find.maxY(), z + 16), argb, 1.5f,
					ColorUtil.withAlpha(argb, 18), true);
			if (label.get()) {
				Vec3 centre = find.centre();
				Render3D.blockLabel(Math.round(eye.distanceTo(centre)) + "m", BlockPos.containing(centre), argb, 1.0f);
			}
		}
		if (tracer.get()) {
			Find best = nearest();
			if (best != null) {
				Render3D.line(eye, best.centre(), argb, 1.5f, true);
			}
		}
	}

	private void waypointNearest() {
		if (mc().player == null || !isEnabled()) {
			return;
		}
		Find best = nearest();
		if (best == null) {
			ChatUtil.info("§7CaveFinder: nothing found yet");
			return;
		}
		WaypointManager.add(new Waypoint(cave.get(), BlockPos.containing(best.centre()),
				WaypointManager.currentDimension(), color.get()));
		ChatUtil.info("§bCaveFinder: §fwaypoint added");
	}
}
