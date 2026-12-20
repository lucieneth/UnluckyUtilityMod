package unlucky.utility.client.module.modules.render;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ColorSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ChatUtil;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.DamageForecast;
import unlucky.utility.client.util.Render3D;

/**
 * Icicles and pointed dripstone: the spikes that fall on you and the ones you fall on.
 *
 * <p>26.4 put both blocks under one parent, {@link SpeleothemBlock}, with the same rules,
 * so one module covers both:
 * <ul>
 * <li><b>Stalactites</b> (tip pointing down) fall as a damaging block when what holds them
 * goes. Damage grows with the fall and the length of the spike, up to 40.</li>
 * <li><b>Melting icicles</b> come loose on their own: an icicle that is not the root falls
 * when its block light is above 4, a block under it melts icicles
 * ({@code #melts_icicle_above}), or the dimension evaporates water. Each one is a spike
 * waiting to drop, so it gets its own colour.</li>
 * <li><b>Stalagmites</b> (tip pointing up) add 2.5 blocks to your fall and double the
 * damage, the same as dripstone. The landing warning predicts that while you are still
 * in the air.</li>
 * </ul>
 *
 * <p>The scan is cached like VoidESP's, and only opens chunk sections whose palette can
 * hold a speleothem at all, so a cave-free area costs almost nothing.
 */
public class SpikeESP extends Module {
	private static final double MOVE_INVALIDATE = 4.0;
	/** How far below a hanging tip we look for the floor it would hit. */
	private static final int DROP_SEARCH = 48;
	/** SpeleothemBlock's own numbers for a landing on a stalagmite tip. */
	private static final float STALAGMITE_EXTRA_FALL = 2.5f;
	private static final float STALAGMITE_MULTIPLIER = 2.0f;

	public final NumberSetting range = add(new NumberSetting("Range",
			"Blocks scanned around you, sideways", 24, 8, 64, 4));
	public final NumberSetting verticalRange = add(new NumberSetting("Vertical range",
			"Blocks scanned above and below you", 24, 8, 64, 4));
	public final BooleanSetting icicles = add(new BooleanSetting("Icicles",
			"Include icicles", true));
	public final BooleanSetting dripstone = add(new BooleanSetting("Dripstone",
			"Include pointed dripstone", true));

	public final BooleanSetting stalactites = add(new BooleanSetting("Stalactites",
			"Mark hanging tips that can fall on you", true));
	public final ColorSetting stalactiteColor = add(new ColorSetting("Stalactite color",
			"Colour of hanging tips", ColorUtil.argb(255, 120, 200, 255)), stalactites::get);
	public final BooleanSetting dropZone = add(new BooleanSetting("Drop zone",
			"Mark the floor a hanging tip would land on", true), stalactites::get);
	public final BooleanSetting melting = add(new BooleanSetting("Melting icicles",
			"Mark icicles that will melt and fall: too bright, over a melting block, or in the nether",
			true));
	public final ColorSetting meltingColor = add(new ColorSetting("Melting color",
			"Colour of icicles about to fall", ColorUtil.argb(255, 255, 150, 40)), melting::get);
	public final BooleanSetting stalagmites = add(new BooleanSetting("Stalagmites",
			"Mark upward tips, which double fall damage", true));
	public final ColorSetting stalagmiteColor = add(new ColorSetting("Stalagmite color",
			"Colour of upward tips", ColorUtil.argb(255, 255, 70, 70)), stalagmites::get);
	public final BooleanSetting falling = add(new BooleanSetting("Falling spikes",
			"Highlight spikes that are falling right now", true));
	public final ColorSetting fallingColor = add(new ColorSetting("Falling color",
			"Colour of falling spikes", ColorUtil.argb(255, 255, 40, 40)), falling::get);

	public final BooleanSetting landingWarning = add(new BooleanSetting("Landing warning",
			"Warn while falling when you are about to land on a stalagmite", true));
	public final ModeSetting warnOutput = add(new ModeSetting("Warn with",
			"Toast, chat line, or both", "Both", "Toast", "Chat", "Both"), landingWarning::get);

	public final ModeSetting shape = add(new ModeSetting("Shape",
			"Outline, filled faces, or both", "Both", "Outline", "Fill", "Both"));
	public final BooleanSetting throughWalls = add(new BooleanSetting("Through walls",
			"Draw spikes that are behind terrain", true));
	public final NumberSetting refreshInterval = add(new NumberSetting("Refresh interval",
			"Ticks between rescans when you stand still", 20, 5, 100, 5));

	private enum Kind { STALACTITE, MELTING, STALAGMITE }

	private record Spike(BlockPos pos, Kind kind, BlockPos floor) {}

	private final List<Spike> spikes = new ArrayList<>();
	private BlockPos cacheOrigin;
	private int sinceRefresh;
	/** Set once per fall, so a long drop warns once and not every tick. */
	private boolean warnedThisFall;

	public SpikeESP() {
		super("SpikeESP", "Marks icicles and dripstone that can fall on you, and warns before you land on one",
				Category.RENDER, ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onEnable() {
		spikes.clear();
		cacheOrigin = null;
		sinceRefresh = Integer.MAX_VALUE;
		warnedThisFall = false;
	}

	@Override
	protected void onDisable() {
		spikes.clear();
		cacheOrigin = null;
	}

	@Override
	public void onTick() {
		if (mc().player == null || mc().level == null) {
			onDisable();
			return;
		}
		BlockPos here = mc().player.blockPosition();
		sinceRefresh++;
		boolean moved = cacheOrigin == null
				|| here.distSqr(cacheOrigin) > MOVE_INVALIDATE * MOVE_INVALIDATE;
		if (moved || sinceRefresh >= refreshInterval.getInt()) {
			rescan(here);
		}
		for (Spike spike : spikes) {
			draw(spike);
		}
		if (falling.get()) {
			drawFalling();
		}
		if (landingWarning.get()) {
			checkLanding();
		}
	}

	// ── scan ──────────────────────────────────────────────────────────────────

	private boolean tracked(BlockState state) {
		if (!(state.getBlock() instanceof SpeleothemBlock)) {
			return false;
		}
		return state.is(Blocks.ICICLE) ? icicles.get() : dripstone.get();
	}

	private void rescan(BlockPos origin) {
		spikes.clear();
		cacheOrigin = origin;
		sinceRefresh = 0;
		int r = range.getInt();
		int v = verticalRange.getInt();
		int minY = Math.max(mc().level.getMinY(), origin.getY() - v);
		int maxY = Math.min(mc().level.getMaxY(), origin.getY() + v);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int cx = (origin.getX() - r) >> 4; cx <= (origin.getX() + r) >> 4; cx++) {
			for (int cz = (origin.getZ() - r) >> 4; cz <= (origin.getZ() + r) >> 4; cz++) {
				ChunkAccess chunk = mc().level.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
					int index = chunk.getSectionIndexFromSectionY(sy);
					if (index < 0 || index >= chunk.getSectionsCount()) {
						continue;
					}
					LevelChunkSection section = chunk.getSection(index);
					// The palette check: most sections can't hold a spike at all.
					if (section.hasOnlyAir() || !section.maybeHas(this::tracked)) {
						continue;
					}
					scanSection(section, cx, sy, cz, origin, r, minY, maxY, cursor);
				}
			}
		}
	}

	private void scanSection(LevelChunkSection section, int cx, int sy, int cz, BlockPos origin,
			int r, int minY, int maxY, BlockPos.MutableBlockPos cursor) {
		for (int ly = 0; ly < 16; ly++) {
			int y = (sy << 4) + ly;
			if (y < minY || y > maxY) {
				continue;
			}
			for (int lx = 0; lx < 16; lx++) {
				int x = (cx << 4) + lx;
				if (Math.abs(x - origin.getX()) > r) {
					continue;
				}
				for (int lz = 0; lz < 16; lz++) {
					int z = (cz << 4) + lz;
					if (Math.abs(z - origin.getZ()) > r) {
						continue;
					}
					BlockState state = section.getBlockState(lx, ly, lz);
					if (!tracked(state)) {
						continue;
					}
					cursor.set(x, y, z);
					Spike spike = classify(state, cursor.immutable());
					if (spike != null) {
						spikes.add(spike);
					}
				}
			}
		}
	}

	private Spike classify(BlockState state, BlockPos pos) {
		Direction tip = state.getValue(SpeleothemBlock.TIP_DIRECTION);
		SpeleothemThickness thickness = state.getValue(SpeleothemBlock.THICKNESS);
		if (tip == Direction.UP) {
			// Only the tip changes the fall; the rest of the column is ordinary ground.
			return stalagmites.get() && thickness == SpeleothemThickness.TIP
					? new Spike(pos, Kind.STALAGMITE, null) : null;
		}
		if (melting.get() && state.is(Blocks.ICICLE) && !isRoot(pos) && wouldMelt(pos)) {
			return new Spike(pos, Kind.MELTING, isHangingTip(thickness) ? floorBelow(pos) : null);
		}
		if (stalactites.get() && isHangingTip(thickness)) {
			return new Spike(pos, Kind.STALACTITE, floorBelow(pos));
		}
		return null;
	}

	private static boolean isHangingTip(SpeleothemThickness thickness) {
		return thickness == SpeleothemThickness.TIP || thickness == SpeleothemThickness.TIP_MERGE;
	}

	/** The block an icicle hangs from: that one never melts loose, it breaks in place. */
	private boolean isRoot(BlockPos pos) {
		BlockState above = mc().level.getBlockState(pos.above());
		return !(above.getBlock() instanceof SpeleothemBlock);
	}

	/** IcicleBlock.wouldMelt, read from the client's copy of the world. */
	private boolean wouldMelt(BlockPos pos) {
		if (mc().level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos)) {
			return true;
		}
		if (mc().level.getBrightness(LightLayer.BLOCK, pos) > 4) {
			return true;
		}
		return mc().level.getBlockState(pos.below()).is(BlockTags.MELTS_ICICLE_ABOVE)
				|| mc().level.getBlockState(pos.below(2)).is(BlockTags.MELTS_ICICLE_ABOVE);
	}

	/** First solid floor under a hanging tip, or null if it is out of reach. */
	private BlockPos floorBelow(BlockPos tip) {
		BlockPos.MutableBlockPos cursor = tip.mutable();
		for (int i = 0; i < DROP_SEARCH; i++) {
			cursor.move(Direction.DOWN);
			if (mc().level.isOutsideBuildHeight(cursor.getY())) {
				return null;
			}
			BlockState state = mc().level.getBlockState(cursor);
			if (!state.getCollisionShape(mc().level, cursor).isEmpty()) {
				return cursor.above().immutable();
			}
		}
		return null;
	}

	// ── drawing ───────────────────────────────────────────────────────────────

	private void draw(Spike spike) {
		int base = switch (spike.kind()) {
			case STALACTITE -> stalactiteColor.get();
			case MELTING -> meltingColor.get();
			case STALAGMITE -> stalagmiteColor.get();
		};
		BlockPos p = spike.pos();
		// The spike itself is a narrow column; a full-block box would hide the shape.
		box(new AABB(p.getX() + 0.3, p.getY(), p.getZ() + 0.3, p.getX() + 0.7, p.getY() + 1.0, p.getZ() + 0.7),
				base);
		if (dropZone.get() && spike.floor() != null) {
			BlockPos f = spike.floor();
			int line = ColorUtil.withAlpha(base, 140);
			Render3D.box(new AABB(f.getX(), f.getY(), f.getZ(), f.getX() + 1.0, f.getY() + 0.02, f.getZ() + 1.0),
					shape.is("Fill") ? 0 : line, 1.0f, shape.is("Outline") ? 0 : ColorUtil.withAlpha(base, 35),
					throughWalls.get());
		}
	}

	private void box(AABB box, int base) {
		int line = shape.is("Fill") ? 0 : base;
		int fill = shape.is("Outline") ? 0 : ColorUtil.withAlpha(base, 60);
		Render3D.box(box, line, 1.5f, fill, throughWalls.get());
	}

	private void drawFalling() {
		for (Entity entity : mc().level.entitiesForRendering()) {
			if (entity instanceof FallingBlockEntity block && tracked(block.getBlockState())) {
				box(entity.getBoundingBox(), fallingColor.get());
				BlockPos floor = floorBelow(entity.blockPosition());
				if (floor != null) {
					Render3D.line(entity.position(), Vec3.atBottomCenterOf(floor), fallingColor.get(), 1.5f,
							throughWalls.get());
				}
			}
		}
	}

	// ── landing warning ───────────────────────────────────────────────────────

	private void checkLanding() {
		var player = mc().player;
		if (player.onGround() || player.getDeltaMovement().y >= 0 || player.isFallFlying()
				|| player.getAbilities().flying || player.isInWater()) {
			warnedThisFall = false;
			return;
		}
		BlockPos tip = stalagmiteBelow();
		if (tip == null) {
			return;
		}
		box(new AABB(tip).inflate(0.05), stalagmiteColor.get());
		if (warnedThisFall) {
			return;
		}
		warnedThisFall = true;
		double drop = Math.max(0.0, player.getY() - (tip.getY() + 0.6875));
		float distance = (float) (player.fallDistance + drop) + STALAGMITE_EXTRA_FALL;
		float damage = DamageForecast.fallDamage(player, distance) * STALAGMITE_MULTIPLIER;
		boolean lethal = damage >= player.getHealth() + player.getAbsorptionAmount();
		String text = "Stalagmite below, about " + Math.round(damage) + " damage" + (lethal ? " (lethal)" : "");
		if (!warnOutput.is("Chat")) {
			UnluckyClient.INSTANCE.notifications.add("SpikeESP", text, new ItemStack(Items.POINTED_DRIPSTONE));
		}
		if (!warnOutput.is("Toast")) {
			ChatUtil.info((lethal ? "§c" : "§6") + "SpikeESP: §f" + text);
		}
	}

	/**
	 * The stalagmite tip you will land on, if any: the first block with a collision shape
	 * under each corner of your hitbox, checked against the tip state.
	 */
	private BlockPos stalagmiteBelow() {
		AABB bb = mc().player.getBoundingBox();
		double[][] columns = {
				{ bb.getCenter().x, bb.getCenter().z },
				{ bb.minX + 0.01, bb.minZ + 0.01 }, { bb.maxX - 0.01, bb.minZ + 0.01 },
				{ bb.minX + 0.01, bb.maxZ - 0.01 }, { bb.maxX - 0.01, bb.maxZ - 0.01 } };
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (double[] column : columns) {
			int x = (int) Math.floor(column[0]);
			int z = (int) Math.floor(column[1]);
			for (int y = (int) Math.floor(bb.minY); y > bb.minY - DROP_SEARCH; y--) {
				cursor.set(x, y, z);
				if (mc().level.isOutsideBuildHeight(y)) {
					break;
				}
				BlockState state = mc().level.getBlockState(cursor);
				if (state.getCollisionShape(mc().level, cursor).isEmpty()) {
					continue;
				}
				if (state.getBlock() instanceof SpeleothemBlock && tracked(state)
						&& state.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.UP
						&& state.getValue(SpeleothemBlock.THICKNESS) == SpeleothemThickness.TIP) {
					return cursor.immutable();
				}
				break;
			}
		}
		return null;
	}
}
