package unlucky.utility.client.module.modules.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BlockListSetting;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render3D;
import unlucky.utility.client.util.SightFilter;

/**
 * Finds any block you pick and boxes it through walls. Built on the ESP stack:
 * a time-sliced chunk-section scan on the tick thread (bounded per tick so a big
 * radius never stalls the game — {@link LevelChunkSection#maybeHas} rejects
 * sections without a target block before touching individual states), with the
 * matched boxes cached and re-emitted every tick like TreasureESP.
 *
 * <p>Everything here runs on the client tick thread reading loaded client chunks,
 * which is main-thread safe — unlike the section <em>compiler</em> (see
 * ARCHITECTURE.md §6), no worker thread and no live render state is touched.
 */
public class Search extends Module {
	public final BooleanSetting labels = add(new BooleanSetting("Labels", "Show each matching block's name", false));
	public final NumberSetting labelScale = add(new NumberSetting("Label scale", "Size of block labels", 1.0, 0.5, 2.0, 0.1), labels::get);
	private static final Set<String> PRESET = Set.of(
			"minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:ancient_debris");

	public final BlockListSetting blocks = add(new BlockListSetting("Blocks", "Blocks to find — right-click to pick", PRESET));
	public final NumberSetting range = add(new NumberSetting("Range", "Scan radius in chunks", 4, 1, 12, 1));
	public final NumberSetting maxResults = add(new NumberSetting("Max results", "Cap on boxes drawn (protects FPS)", 500, 50, 4000, 50));
	public final BooleanSetting throughWalls = add(new BooleanSetting("Through walls", "Show boxes behind blocks", true));
	public final ColorSetting color = add(new ColorSetting("Color", "Box color", 0xFF5CD6FF));
	public final BooleanSetting fill = add(new BooleanSetting("Fill", "Translucent fill", true));
	public final NumberSetting fillOpacity = add(new NumberSetting("Fill opacity", "Alpha of the fill", 40, 10, 160, 5));
	public final BooleanSetting tracers = add(new BooleanSetting("Tracers", "Line from the camera to each result", false));
	public final ColorSetting tracerColor = add(new ColorSetting("Tracer color", "Tracer line color", 0xFF5CD6FF));
	public final NumberSetting tracerWidth = add(new NumberSetting("Tracer width", "Width of result tracer lines", 1.0, 0.5, 4.0, 0.1), tracers::get);
	public final BooleanSetting occlusion = add(new BooleanSetting("Occlusion cull", "Hide boxes hidden behind other result boxes (less clutter)", true));

	// resolved target blocks; rebuilt only when the picker list changes
	private final Set<Block> targets = new HashSet<>();
	private Set<String> lastList;
	private final Predicate<BlockState> matches = state -> targets.contains(state.getBlock());

	// published results (rendered) and the parallel boxes; `building` is the in-progress scan
	private final List<BlockPos> results = new ArrayList<>();
	private final List<AABB> boxes = new ArrayList<>();
	private final List<BlockPos> building = new ArrayList<>();
	private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue(); // packed ChunkPos still to scan this cycle
	private final List<AABB> boxScratch = new ArrayList<>();

	// chunk offsets of the scan ring as (dx, dz) pairs, nearest first; depends only on the range
	private int[] ringOffsets = new int[0];
	private int ringRange = -1;

	// Narrows the boxes one result is clipped against to the few between it and
	// the eye, so thousands of results don't each get tested against all the rest.
	private final SightFilter sight = new SightFilter();
	// Which boxes are hidden behind other boxes. That depends only on the boxes and
	// the eye, so it is worked out again when one of them changes — not on every
	// tick spent standing still.
	private boolean[] hidden = new boolean[0];
	private Vec3 lastOcclusionEye;
	private boolean occlusionDirty = true;
	// Block names for the labels, per block: resolving the translation for every
	// box on every tick builds the same strings over and over. Dropped whenever
	// the loaded language changes.
	private final Map<Block, String> labelCache = new IdentityHashMap<>();
	private Language labelLanguage;
	// Geometry is expensive to clip, but only changes when the result set, camera
	// position or occlusion setting changes. Re-emitting it each tick is cheap.
	private final List<Render3D.BoxGeom> geomCache = new ArrayList<>();
	// Which cached shapes were clipped from lastGeomCamera. A box that was hidden
	// at that moment has none yet, and gets its own the tick it comes into view.
	private boolean[] geomValid = new boolean[0];
	private Vec3 lastGeomCamera;
	private boolean lastCull;
	private boolean geometryDirty = true;
	// A finished scan pass redraws the boxes from wherever the camera is by then.
	// When the pass found the same boxes, the camera has not moved and the ground
	// under them is as it was, that redraw would give the shapes already cached.
	private boolean republished;
	// Whether each box rested on a solid block when its shape was clipped: the one
	// thing a shape takes from the world rather than from the boxes and the camera.
	private boolean[] grounded = new boolean[0];
	private static final double GEOM_INVALIDATE_DIST_SQ = 0.2 * 0.2;

	private Level lastLevel;

	// per-tick scan budget: a hard chunk cap plus a wall-clock cap, whichever hits first
	private static final int MAX_CHUNKS_PER_TICK = 16;
	private static final long TICK_BUDGET_NANOS = 1_500_000L;

	public Search() {
		super("Search", "Find any block and see it through walls", Category.WORLD, ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onEnable() {
		reset();
	}

	@Override
	protected void onDisable() {
		reset();
	}

	private void reset() {
		results.clear();
		boxes.clear();
		building.clear();
		pending.clear();
		lastList = null;
		geomCache.clear();
		lastGeomCamera = null;
		geometryDirty = true;
		republished = false;
		lastOcclusionEye = null;
		occlusionDirty = true;
	}

	@Override
	public void onTick() {
		if (mc().level == null || mc().player == null) {
			return;
		}
		if (mc().level != lastLevel) {
			lastLevel = mc().level;
			reset();
		}
		resolveTargets();
		scanStep();
		render();
	}

	/** Re-resolve the block id list into Block instances when it changes. */
	private void resolveTargets() {
		Set<String> current = blocks.get();
		if (current.equals(lastList)) {
			return;
		}
		lastList = new HashSet<>(current);
		targets.clear();
		for (String id : current) {
			Identifier parsed = Identifier.tryParse(id);
			if (parsed != null) {
				BuiltInRegistries.BLOCK.getOptional(parsed).ifPresent(targets::add);
			}
		}
		pending.clear(); // restart the scan against the new target set
		building.clear();
	}

	/** Scans a bounded slice of the chunk ring each tick, publishing when a full pass finishes. */
	private void scanStep() {
		if (targets.isEmpty()) {
			results.clear();
			boxes.clear();
			return;
		}
		if (pending.isEmpty()) {
			refillRing();
		}
		int cap = maxResults.getInt();
		int processed = 0;
		long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
		while (!pending.isEmpty() && processed < MAX_CHUNKS_PER_TICK && System.nanoTime() < deadline) {
			long packed = pending.dequeueLong();
			scanChunk(ChunkPos.getX(packed), ChunkPos.getZ(packed), cap);
			processed++;
			if (building.size() >= cap) {
				pending.clear(); // hit the cap — end this pass early
			}
		}
		if (pending.isEmpty()) {
			publish();
		}
	}

	/**
	 * Queue every chunk within range of the player's current chunk for the next
	 * pass, <b>nearest first</b>. Ordering matters: when a dense block hits the
	 * {@code Max results} cap mid-pass we stop scanning, so the cap must keep the
	 * closest matches (a blob around you) instead of whichever corner we happened
	 * to poll first.
	 */
	private void refillRing() {
		building.clear();
		int r = range.getInt();
		ChunkPos center = mc().player.chunkPosition();
		int cx = center.x();
		int cz = center.z();
		if (r != ringRange) {
			List<int[]> ring = new ArrayList<>();
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					ring.add(new int[]{dx, dz});
				}
			}
			ring.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
			ringOffsets = new int[ring.size() * 2];
			for (int i = 0; i < ring.size(); i++) {
				ringOffsets[i * 2] = ring.get(i)[0];
				ringOffsets[i * 2 + 1] = ring.get(i)[1];
			}
			ringRange = r;
		}
		for (int i = 0; i < ringOffsets.length; i += 2) {
			pending.enqueue(ChunkPos.pack(cx + ringOffsets[i], cz + ringOffsets[i + 1]));
		}
	}

	private void scanChunk(int cx, int cz, int cap) {
		LevelChunk chunk = mc().level.getChunkSource().getChunkNow(cx, cz);
		if (chunk == null) {
			return;
		}
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section == null || section.hasOnlyAir() || !section.maybeHas(matches)) {
				continue;
			}
			int baseX = cx << 4;
			int baseZ = cz << 4;
			int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
			for (int ly = 0; ly < 16; ly++) {
				for (int lz = 0; lz < 16; lz++) {
					for (int lx = 0; lx < 16; lx++) {
						if (targets.contains(section.getBlockState(lx, ly, lz).getBlock())) {
							building.add(new BlockPos(baseX + lx, baseY + ly, baseZ + lz));
							if (building.size() >= cap) {
								return;
							}
						}
					}
				}
			}
		}
	}

	/** Swap the finished scan into the rendered set and rebuild the box list. */
	private void publish() {
		results.clear();
		results.addAll(building);
		// A section scan is deterministic but not distance-ordered inside a chunk.
		// Sorting once per completed pass keeps the result cap and optional tracers
		// focused on the nearest useful finds rather than an arbitrary Y/Z order.
		Vec3 player = mc().player.position();
		double px = player.x, py = player.y, pz = player.z;
		// squared distance from the block's center, as Vec3.atCenterOf(pos).distanceToSqr(player) computes it
		results.sort(java.util.Comparator.comparingDouble(pos -> {
			double dx = px - (pos.getX() + 0.5);
			double dy = py - (pos.getY() + 0.5);
			double dz = pz - (pos.getZ() + 0.5);
			return dx * dx + dy * dy + dz * dz;
		}));
		boxScratch.clear();
		for (BlockPos pos : results) {
			VoxelShape shape = mc().level.getBlockState(pos).getShape(mc().level, pos);
			boxScratch.add(shape.isEmpty() ? new AABB(pos).deflate(0.01) : shape.bounds().move(pos).inflate(0.002));
		}
		// most passes find exactly what the last one did: only a different set of
		// boxes can change which of them hide each other, or how they clip each other
		if (!boxScratch.equals(boxes)) {
			boxes.clear();
			boxes.addAll(boxScratch);
			sight.setBoxes(boxes);
			occlusionDirty = true;
			geometryDirty = true;
		}
		boxScratch.clear();
		republished = true;
	}

	/** True when the block under a result was placed or broken since that result's shape was clipped. */
	private boolean groundChanged() {
		for (int i = 0, n = Math.min(boxes.size(), geomValid.length); i < n; i++) {
			if (geomValid[i] && Render3D.onGround(boxes.get(i)) != grounded[i]) {
				return true;
			}
		}
		return false;
	}

	private void render() {
		if (results.isEmpty()) {
			return;
		}
		int outline = color.get() | 0xFF000000;
		int fillArgb = fill.get() ? ColorUtil.withAlpha(color.get(), fillOpacity.getInt()) : 0;
		boolean cull = occlusion.get() && boxes.size() > 1;
		boolean through = throughWalls.get();
		Vec3 eye = mc().player.getEyePosition();
		Vec3 camera = mc().gameRenderer.mainCamera().position();
		if (cull && (occlusionDirty || !eye.equals(lastOcclusionEye))) {
			if (hidden.length < boxes.size()) {
				hidden = new boolean[boxes.size()];
			}
			for (int i = 0; i < boxes.size(); i++) {
				AABB box = boxes.get(i);
				hidden[i] = Render3D.occluded(box, eye, sight.relevant(box, eye));
			}
			lastOcclusionEye = eye;
			occlusionDirty = false;
		}
		boolean showTracers = tracers.get();
		boolean showLabels = labels.get();
		if (showLabels && Language.getInstance() != labelLanguage) {
			labelLanguage = Language.getInstance();
			labelCache.clear();
		}
		boolean rebuildGeom = geometryDirty || lastGeomCamera == null || cull != lastCull
				|| camera.distanceToSqr(lastGeomCamera) > GEOM_INVALIDATE_DIST_SQ
				|| republished && (!camera.equals(lastGeomCamera) || groundChanged());
		republished = false;
		if (rebuildGeom) {
			while (geomCache.size() < boxes.size()) {
				geomCache.add(new Render3D.BoxGeom());
			}
			if (geomValid.length < boxes.size()) {
				geomValid = new boolean[boxes.size()];
				grounded = new boolean[boxes.size()];
			}
			java.util.Arrays.fill(geomValid, 0, boxes.size(), false);
			lastGeomCamera = camera;
			lastCull = cull;
			geometryDirty = false;
		}
		// one gizmo for all boxes: the game then skips the ones outside the view each frame
		Render3D.beginBatch();
		try {
			for (int i = 0; i < boxes.size(); i++) {
				AABB box = boxes.get(i);
				if (cull && hidden[i]) {
					continue;
				}
				Render3D.BoxGeom geom = geomCache.get(i);
				if (!geomValid[i]) {
					// Geometry clipping is camera-relative (not player-eye-relative in
					// Freecam), just like Render3D.box's immediate path.
					List<AABB> geomRelevant = cull ? sight.relevant(box, lastGeomCamera) : List.of();
					Render3D.computeGeometry(box, lastGeomCamera, geomRelevant, geom);
					grounded[i] = Render3D.onGround(box);
					geomValid[i] = true;
				}
				Render3D.emitGeometry(geom, box, outline, 2.0f, fillArgb, through);
				if (showTracers) {
					Render3D.line(camera, box.getCenter(), tracerColor.get() | 0xFF000000, tracerWidth.getFloat(), through);
				}
				if (showLabels) {
					// still read the block every tick, so a result that was mined since the scan shows what is there now
					BlockPos pos = results.get(i);
					Block block = mc().level.getBlockState(pos).getBlock();
					String name = labelCache.get(block);
					if (name == null) {
						name = block.getName().getString();
						labelCache.put(block, name);
					}
					Render3D.blockLabel(name, pos, color.get(), labelScale.getFloat());
				}
			}
		} finally {
			Render3D.endBatch();
		}
	}
}
