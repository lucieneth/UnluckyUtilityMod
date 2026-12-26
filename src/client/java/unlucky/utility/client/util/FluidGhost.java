package unlucky.utility.client.util;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.CacheSlot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.client.ui.Theme;

/** Per-level cache for the held bucket. Only the camera transform and opacity vary every frame. */
final class FluidGhost {
	private static final CacheSlot<ClientLevel, FluidGhost> CACHE = new CacheSlot<>(level -> new FluidGhost());

	record Target(BlockPos pos, FlowingFluid fluid, BlockState state) {}
	private record Face(BlockPos pos, BakedQuad quad, int rgb, int light) {}

	private Target target;
	private List<AABB> draining = List.of();

	static List<String> obstruct(Minecraft mc, BlockOutline module, PoseStack stack, SubmitNodeCollector collector,
			BlockPos pos, BlockState state, int alpha) {
		if (!module.simulateFluids.get() || !state.getFluidState().isEmpty()) return List.of();
		boolean wet = mc.level.getFluidState(pos).is(Fluids.WATER);
		if (!wet) {
			for (var dir : net.minecraft.core.Direction.values()) {
				if (dir != net.minecraft.core.Direction.DOWN && mc.level.getFluidState(pos.relative(dir)).is(Fluids.WATER)) {
					wet = true;
					break;
				}
			}
		}
		if (!wet) return List.of();
		var ghost = CACHE.compute(mc.level);
		ghost.update(mc, new Target(pos, Fluids.WATER, state), module);
		ghost.draw(mc, stack, collector, alpha);
		for (AABB area : ghost.draining) GhostFeedback.outline(stack, collector, area, GhostFeedback.BREAKS);
		if (module.fluidConsequences.get()) {
			for (AABB area : ghost.atRisk) GhostFeedback.outline(stack, collector, area, GhostFeedback.BLOCKED);
		}
		return ghost.info;
	}

	private FluidSimulation create(ClientLevel level) {
		return target.state.getFluidState().isEmpty()
				? FluidSimulation.obstruct(level, target.pos, target.state)
				: new FluidSimulation(level, target.fluid, target.pos, target.state, spread);
	}
	private boolean spread;
	private boolean animated;
	private boolean predicting;
	private float speed;
	private FluidSimulation forecast;
	private List<AABB> atRisk = List.of();
	private List<String> info = List.of();
	private long started;
	private long lastTick;
	private FluidSimulation simulation;
	private FluidRenderer renderer;
	private List<Face> faces = List.of();

	static void submit(Minecraft mc, BlockOutline module, PoseStack stack, SubmitNodeCollector collector,
			BlockHitResult hit, ItemStack held, FlowingFluid fluid, int alpha, GhostFeedback feedback) {
		Target target = target(mc.level, mc.player, hit, fluid);
		if (target == null) {
			BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
			if (module.placementInfo.get() && evaporates(mc.level, pos, fluid)) {
				feedback.show(held.getHoverName().getString(), GhostFeedback.BLOCKED, List.of("Evaporates"));
			}
			return;
		}
		FluidGhost ghost = CACHE.compute(mc.level);
		ghost.update(mc, target, module);
		ghost.draw(mc, stack, collector, alpha);
		if (ghost.spread && module.fluidConsequences.get()) {
			for (AABB area : ghost.atRisk) GhostFeedback.outline(stack, collector, area, GhostFeedback.BREAKS);
		}
		if (module.placementInfo.get()) {
			feedback.show(held.getHoverName().getString(), Theme.accent1, ghost.info);
		}
	}

	/** Sneaking skips the clicked container and tries the adjacent cell, like BucketItem. */
	static Target target(ClientLevel level, LocalPlayer player, BlockHitResult hit, FlowingFluid fluid) {
		BlockPos pos = hit.getBlockPos();
		BlockState clicked = level.getBlockState(pos);
		if (!player.isShiftKeyDown() && clicked.getBlock() instanceof AbstractCauldronBlock) {
			return null;
		}
		if (player.isShiftKeyDown() || fluid != Fluids.WATER
				|| !(clicked.getBlock() instanceof LiquidBlockContainer container)
				|| !container.canPlaceLiquid(player, level, pos, clicked, fluid.getSource())) {
			pos = pos.relative(hit.getDirection());
		}
		if (!level.isInValidBounds(pos) || !level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)
				|| evaporates(level, pos, fluid)) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		if (state.getFluidState().isSourceOfType(fluid)) {
			return null;
		}
		if (fluid == Fluids.WATER && state.getBlock() instanceof LiquidBlockContainer container
				&& state.hasProperty(BlockStateProperties.WATERLOGGED)
				&& container.canPlaceLiquid(player, level, pos, state, fluid.getSource())) {
			return new Target(pos, fluid, state.setValue(BlockStateProperties.WATERLOGGED, true));
		}
		return state.isAir() || state.canBeReplaced(fluid)
				? new Target(pos, fluid, fluid.getSource().createLegacyBlock()) : null;
	}

	static boolean evaporates(Level level, BlockPos pos, FlowingFluid fluid) {
		return fluid == Fluids.WATER && level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos);
	}

	private void update(Minecraft mc, Target next, BlockOutline module) {
		boolean simulate = module.simulateFluids.get();
		boolean animate = simulate && module.animatedFlow.get();
		float rate = module.fluidSpeed.getFloat();
		boolean predict = animate && (next.state.getFluidState().isEmpty() || module.fluidConsequences.get() || module.placementInfo.get());
		ClientLevel level = mc.level;
		long tick = level.getGameTime();
		var models = mc.getModelManager().getFluidStateModelSet();
		boolean reset = simulation == null || !next.equals(target) || spread != simulate || animated != animate
				|| predict != predicting || animate && rate != speed
				|| tick < lastTick || tick - lastTick > 10 || renderer.fluidModels != models
				|| tick != lastTick && forecast.terrainChanged();
		if (reset) {
			target = next;
			spread = simulate;
			animated = animate;
			predicting = predict;
			speed = rate;
			started = tick;
			simulation = create(level);
			renderer = new FluidRenderer(models);
			// The optional warning and totals cover the complete flow from the first
			// frame. Keep that prediction separate from the visible moving front.
			forecast = simulation;
			if (predict) {
				forecast = create(level);
				forecast.advance(FluidSimulation.MAX_STEPS);
			}
		}
		lastTick = tick;
		int step = animated ? wave(tick - started, target.fluid.getTickDelay(level), speed) : FluidSimulation.MAX_STEPS;
		if (simulation.advance(step) || reset) {
			faces = bake();
			if (reset) summarize(level);
		}
	}

	static int wave(long elapsed, int delay, float speed) {
		return (int) (elapsed * speed / Math.max(1, delay));
	}

	private void summarize(ClientLevel level) {
		var totals = forecast.effects(target.pos);
		List<AABB> boxes = new ArrayList<>();
		for (BlockPos pos : totals.displaced()) {
			var shape = level.getBlockState(pos).getShape(level, pos);
			boxes.add(shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos));
		}
		atRisk = boxes;
		List<String> rows = new ArrayList<>();
		if (spread) {
			if (target.state.getFluidState().isEmpty()) {
				draining = forecast.changes().keySet().stream().filter(forecast::draining)
						.map(p -> new AABB(p).contract(0, 0.92, 0)).toList();
				if (!draining.isEmpty()) rows.add("Water recedes  " + draining.size());
				if (totals.cells() > 0) rows.add("Flow changes  " + totals.cells());
				if (totals.limited()) rows.add("Partial prediction");
			} else {
				rows.add("Spread  " + totals.cells() + (totals.limited() ? "+" : ""));
				rows.add("Max distance  " + totals.distance());
			}
			if (!boxes.isEmpty()) {
				Block first = level.getBlockState(totals.displaced().getFirst()).getBlock();
				boolean same = totals.displaced().stream().allMatch(pos -> level.getBlockState(pos).is(first));
				String label = same ? first.getName().getString() : "blocks";
				rows.add("Will break  " + boxes.size() + (same ? " x " : " ") + label);
			}
			if (totals.obsidian() > 0) rows.add("Creates  " + totals.obsidian() + " x Obsidian");
			if (totals.cobble() > 0) rows.add("Creates  " + totals.cobble() + " x Cobblestone");
			if (totals.stone() > 0) rows.add("Creates  " + totals.stone() + " x Stone");
		} else {
			rows.add("Source  " + target.pos.toShortString());
		}
		info = rows;
	}

	private List<Face> bake() {
		List<Face> result = new ArrayList<>();
		simulation.changes().forEach((pos, state) -> {
			if (simulation.changed(pos) && !state.getFluidState().isEmpty()) {
				// FluidRenderer supplies section offsets separately. The quad itself is block-local.
				renderer.tesselate(simulation, pos, (layer, x, y, z, quad, tint, shade, light) -> {
					// Vanilla emits a reversed copy for looking out from underwater. On a
					// translucent ghost that draws the inside of the far wall through the top.
					var normal = quad.direction().getUnitVec3f();
					if (normal.dot(quad.position(0)) < (normal.x() + normal.y() + normal.z()) * 0.5f
							&& quad.direction().getAxis().isHorizontal()) {
						return;
					}
					int rgb = ARGB.multiply(tint, 0xFF000000 | shade * 0x010101);
					result.add(new Face(pos, quad, rgb, light));
				}, state, state.getFluidState());
			}
		});
		return result;
	}

	private void draw(Minecraft mc, PoseStack stack, SubmitNodeCollector collector, int alpha) {
		simulation.changes().forEach((pos, state) -> {
			if (simulation.changed(pos) && !state.isAir() && state.getFluidState().isEmpty()) {
				PlacementGhost.draw(mc, stack, collector, state, pos, alpha);
			}
		});
		if (!faces.isEmpty()) {
			Vec3 camera = mc.gameRenderer.mainCamera().position();
			PlacementGhost.submitQuads(mc, stack, collector, faces,
					face -> PlacementGhost.clear(mc, face.pos, Vec3.atLowerCornerOf(face.pos), face.quad),
					(pose, consumer, list) -> write(pose, consumer, list, camera, alpha));
		}
	}

	// Fluid quads have no MaterialInfo, so putBakedQuad cannot consume them directly.
	private static void write(PoseStack.Pose pose, VertexConsumer consumer, List<Face> faces, Vec3 camera, int alpha) {
		for (Face face : faces) {
			BakedQuad quad = face.quad;
			int color = alpha << 24 | face.rgb & 0xFFFFFF;
			float x = (float) (face.pos.getX() - camera.x);
			float y = (float) (face.pos.getY() - camera.y);
			float z = (float) (face.pos.getZ() - camera.z);
			for (int i = 0; i < 4; i++) {
				var vertex = quad.position(i);
				long uv = quad.packedUV(i);
				consumer.addVertex(pose, x + vertex.x(), y + vertex.y(), z + vertex.z())
						.setColor(color).setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(face.light)
						.setNormal(pose, quad.direction().getUnitVec3f());
			}
		}
	}
}
