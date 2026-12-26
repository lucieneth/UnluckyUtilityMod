package unlucky.utility.client.util;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.CacheSlot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.mixin.BlockItemInvoker;
import unlucky.utility.client.mixin.RenderSetupAccessor;
import unlucky.utility.client.mixin.RenderTypeAccessor;
import unlucky.utility.client.mixin.TextureBindingAccessor;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.client.ui.Theme;

/**
 * BlockOutline's placement ghost: the held block, see-through, where a right click would put it.
 *
 * <p><b>The state is vanilla's answer, not a guess.</b> It runs the same steps as
 * {@code BlockItem.place} up to the point where the world would change, so facing, slab halves,
 * stair corners, wall torches and "it does not fit here" all come out the way the click would.
 *
 * <p><b>Two kinds of model.</b> Most blocks are baked quads, which are written here with the
 * ghost's alpha. Chests, heads, banners and the like are entity-style models that submit
 * themselves; those go through a {@link #translucent} collector that fades what they submit.
 */
public final class PlacementGhost {
	/** Just larger than the block, so a slab merging into its other half does not z-fight it. */
	private static final float SCALE = 1.002f;

	private static BlockModelResolver resolver;
	private static boolean afterTerrain;
	/** The target is behind water or translucent terrain, which would paint over the ghost. */
	private static boolean seenThrough;
	private static final CacheSlot<ClientLevel, PlacementGhost> CACHE = new CacheSlot<>(level -> new PlacementGhost());
	private final GhostFeedback feedback = new GhostFeedback();
	private BlockPos previous;
	private BlockState previousState;
	private Vec3 shift = Vec3.ZERO;
	private long started, refreshed;
	private BlockPos landing;
	private Map<BlockPos, BlockState> neighbors = Map.of();

	public static boolean renderInfo(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		BlockOutline module = UnluckyClient.INSTANCE.modules.get(BlockOutline.class);
		if (module.isEnabled() && module.placementGhost.get() && module.placementInfo.get()
				&& mc.level != null && !mc.gui.hud.isHidden() && mc.gui.screen() == null) {
			var panel = CACHE.compute(mc.level).feedback;
			panel.render(g);
			return panel.visible();
		}
		return false;
	}

	private PlacementGhost() {
	}

	/** Returns the temporary partner render state to restore after vanilla submits the scene. */
	public static ChestRenderState submit(PoseStack poseStack, SubmitNodeCollector collector, LevelRenderState frame) {
		BlockOutline module = UnluckyClient.INSTANCE.modules.get(BlockOutline.class);
		if (!module.isEnabled() || !module.placementGhost.get()) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return null;
		PlacementGhost ghost = CACHE.compute(mc.level);
		ghost.feedback.clear();
		boolean shown;
		seenThrough = !improvedTransparency(mc) && behindTranslucent(mc);
		afterTerrain = !improvedTransparency(mc) && !seenThrough;
		try {
			shown = ghost.preview(mc, module, poseStack, collector);
		} finally {
			afterTerrain = false;
			seenThrough = false;
		}
		if (!shown) {
			ghost.previous = null;
			return null;
		}
		if (ghost.previousState.getBlock() instanceof ChestBlock && !ghost.neighbors.isEmpty()
				&& module.doubleChestPreview.get()) {
			for (var entity : frame.blockEntityRenderStates) {
				if (!(entity instanceof ChestRenderState chest) || chest.type != ChestType.SINGLE) continue;
				BlockState paired = ghost.neighbors.get(chest.blockPos);
				if (paired != null && paired.getBlock() instanceof ChestBlock) {
					chest.type = paired.getValue(ChestBlock.TYPE);
					return chest;
				}
			}
		}
		return null;
	}

	/** True while the ghost submits models that belong after ice, glass and water. */
	public static boolean afterTerrain() {
		return afterTerrain;
	}

	private static boolean improvedTransparency(Minecraft mc) {
		return mc.options.improvedTransparency().get();
	}

	/**
	 * Whether the target is seen through water or a translucent block. That terrain writes depth,
	 * so a ghost drawn after it has to ignore depth, see {@link #submitQuads}.
	 */
	private static boolean behindTranslucent(Minecraft mc) {
		if (!(mc.hitResult instanceof BlockHitResult hit)) return false;
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		boolean submerged = mc.level.getFluidState(BlockPos.containing(camera)).is(FluidTags.WATER);
		var models = mc.getModelManager().getBlockStateModelSet();
		return BlockGetter.traverseBlocks(camera, hit.getLocation(), mc.level, (level, pos) -> {
			if (pos.equals(hit.getBlockPos())) return false;
			BlockState state = level.getBlockState(pos);
			return state.getFluidState().is(FluidTags.WATER) != submerged
					|| models.get(state).hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT) ? true : null;
		}, level -> false);
	}

	/**
	 * Submits ghost quads. Behind water, a quad with nothing solid in front of it is drawn over
	 * the surface without a depth test; the others stay under it, so none shows through a wall.
	 */
	static <T> void submitQuads(Minecraft mc, PoseStack stack, SubmitNodeCollector collector, List<T> quads,
			Predicate<T> clear, QuadWriter<T> writer) {
		if (seenThrough) {
			List<T> over = quads.stream().filter(clear).toList();
			if (!over.isEmpty()) {
				afterTerrain = true;
				collector.submitCustomGeometry(stack, PREVIEW_OVER,
						(pose, consumer) -> writer.write(pose, consumer, over));
				afterTerrain = false;
			}
			quads = quads.stream().filter(clear.negate()).toList();
		}
		if (quads.isEmpty()) return;
		List<T> rest = quads;
		collector.submitCustomGeometry(stack,
				// Improved transparency needs pipelines PREVIEW does not have; vanilla throws without them.
				improvedTransparency(mc) ? Sheets.translucentBlockItemSheet() : PREVIEW,
				(pose, consumer) -> writer.write(pose, consumer, rest));
	}

	interface QuadWriter<T> {
		void write(PoseStack.Pose pose, VertexConsumer consumer, List<T> quads);
	}

	/** Whether no solid block stands between the camera and a quad of the ghost at {@code pos}. */
	static boolean clear(Minecraft mc, BlockPos pos, Vec3 origin, BakedQuad quad) {
		Vec3[] corners = new Vec3[4];
		for (int i = 0; i < 4; i++) corners[i] = origin.add(new Vec3(quad.position(i)));
		return clear(mc, pos, corners);
	}

	private static boolean clear(Minecraft mc, BlockPos pos, Vec3... corners) {
		Vec3 centre = Vec3.ZERO;
		for (Vec3 corner : corners) centre = centre.add(corner.scale(1.0 / corners.length));
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		var models = mc.getModelManager().getBlockStateModelSet();
		for (Vec3 corner : corners) {
			// Inset, so rays do not graze the neighbours the quad touches.
			Vec3 point = corner.lerp(centre, 0.1);
			if (BlockGetter.traverseBlocks(camera, point, mc.level, (level, at) -> {
				if (at.equals(pos)) return null;
				BlockState state = level.getBlockState(at);
				if (state.isAir() || models.get(state).hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT)) return null;
				return state.getCollisionShape(level, at).clip(camera, point, at) != null ? true : null;
			}, level -> false)) return false;
		}
		return true;
	}

	/** The same test for a model whose quads are not at hand, on the sides of its box facing the camera. */
	private static boolean clear(Minecraft mc, BlockPos pos, BlockState state) {
		VoxelShape shape = state.getShape(mc.level, pos);
		AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		for (Direction side : Direction.values()) {
			Direction.Axis axis = side.getAxis();
			boolean max = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
			double plane = max ? box.max(axis) : box.min(axis);
			if (max ? camera.get(axis) <= plane : camera.get(axis) >= plane) continue;
			Vec3[] corners = new Vec3[4];
			for (int i = 0; i < 4; i++) {
				boolean u = (i & 1) != 0, v = (i & 2) != 0;
				corners[i] = switch (axis) {
					case X -> new Vec3(plane, u ? box.maxY : box.minY, v ? box.maxZ : box.minZ);
					case Y -> new Vec3(u ? box.maxX : box.minX, plane, v ? box.maxZ : box.minZ);
					case Z -> new Vec3(u ? box.maxX : box.minX, v ? box.maxY : box.minY, plane);
				};
			}
			if (!clear(mc, pos, corners)) return false;
		}
		return true;
	}

	private boolean preview(Minecraft mc, BlockOutline module, PoseStack stack, SubmitNodeCollector collector) {
		LocalPlayer player = mc.player;
		if (player == null || mc.gui.hud.isHidden() || player.isSpectator() || !player.getAbilities().mayBuild) {
			return false;
		}
		var main = player.getMainHandItem().getItem();
		InteractionHand hand = main instanceof BlockItem || main instanceof BucketItem
				? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		ItemStack held = player.getItemInHand(hand);
		if (!(held.getItem() instanceof BlockItem || held.getItem() instanceof BucketItem)) return false;
		// If an entity intercepted the ray, only show a blocked candidate behind it.
		Entity blocker = mc.hitResult instanceof EntityHitResult entity ? entity.getEntity() : null;
		HitResult ray = blocker == null ? mc.hitResult : player.pick(player.blockInteractionRange(), 1, false);
		if (!(ray instanceof BlockHitResult hit) || ray.getType() != HitResult.Type.BLOCK
				|| !player.isSecondaryUseActive() && clickIsUsed(mc, hit.getBlockPos())) return false;
		int alpha = Math.round(module.ghostOpacity.getFloat() * 255f / 100f);
		if (held.getItem() instanceof BucketItem bucket && blocker == null
				&& (bucket.getContent() == Fluids.WATER || bucket.getContent() == Fluids.LAVA)) {
			FluidGhost.submit(mc, module, stack, collector, hit, held, (FlowingFluid) bucket.getContent(), alpha, feedback);
			return false;
		}
		if (!(held.getItem() instanceof BlockItem item) || !item.getBlock().isEnabled(mc.level.enabledFeatures())) {
			return false;
		}

		BlockPlaceContext initial = new BlockPlaceContext(player, hand, held, hit);
		BlockPlaceContext context = initial.canPlace() ? item.updatePlacementContext(initial) : null;
		BlockPos pos = (context == null ? initial : context).getClickedPos();
		if (!mc.level.isOutsideBuildHeight(pos) && !mc.level.isLoaded(pos)) return false;
		BlockState state = context == null || !mc.level.isInValidBounds(pos)
				|| !mc.level.getWorldBorder().isWithinBounds(pos) ? null
				: ((BlockItemInvoker) item).unlucky$getPlacementState(context);
		if (state == null || blocker != null) {
			if (!module.invalidPlacement.get()) return false;
			if (state == null && context != null && mc.level.isInValidBounds(pos)) {
				state = item.getBlock().getStateForPlacement(context);
			}
			if (state == null) state = item.getBlock().defaultBlockState();
			draw(mc, stack, collector, state, pos, alpha, true);
			if (module.collisionHighlight.get()) {
				AABB obstruction = blocker != null ? blocker.getBoundingBox() : obstruction(mc.level, pos, state);
				if (obstruction.contains(mc.gameRenderer.mainCamera().position())) obstruction = new AABB(pos);
				GhostFeedback.outline(stack, collector, obstruction, GhostFeedback.BLOCKED);
			}
			if (module.placementInfo.get()) feedback.show(held.getHoverName().getString(),
					GhostFeedback.BLOCKED, List.of("Cannot place"));
			return false;
		}
		state = held.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).apply(state);
		if (!module.doubleChestPreview.get() && state.getBlock() instanceof ChestBlock) {
			state = state.setValue(ChestBlock.TYPE, ChestType.SINGLE);
		}
		long now = System.nanoTime();
		boolean moved = !pos.equals(previous) || previousState.getBlock() != state.getBlock();
		if (moved) {
			shift = previous != null && previous.distManhattan(pos) == 1
					? Vec3.atLowerCornerOf(previous.subtract(pos)).scale(0.12) : Vec3.ZERO;
			started = now;
		}
		// Placement validity is checked every frame. Reuse the more expensive surroundings
		// scan until either the target changes or the level advances one tick.
		if (moved || previousState != state || refreshed != mc.level.getGameTime()) {
			refreshed = mc.level.getGameTime();
			landing = module.gravitySimulation.get() && state.getBlock() instanceof FallingBlock
					? PlacementView.landing(mc.level, pos) : pos;
			neighbors = module.neighborUpdates.get() || module.redstonePreview.get() || module.doubleChestPreview.get()
					? new PlacementView(mc.level, pos, state).neighbors(module) : Map.of();
			previous = pos;
			previousState = state;
		}
		double fade = module.placementAnimation.get() ? Math.max(0, 1 - (now - started) / 100_000_000.0) : 0;
		fade *= fade;
		alpha = (int) Math.round(alpha * (1 - 0.45 * fade));
		stack.pushPose();
		stack.translate(shift.x * fade, shift.y * fade, shift.z * fade);
		draw(mc, stack, collector, state, pos, alpha);
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
				&& state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
			draw(mc, stack, collector,
					state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), pos.above(), alpha);
		} else if (state.getBlock() instanceof BedBlock) {
			draw(mc, stack, collector, state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD),
					pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING)), alpha);
		}
		stack.popPose();
		for (var entry : neighbors.entrySet()) {
			if (entry.getValue().getBlock() instanceof ChestBlock) continue;
			draw(mc, stack, collector, entry.getValue(), entry.getKey(), alpha);
		}
		if (landing != null && !pos.equals(landing)) {
			draw(mc, stack, collector, state, landing, alpha * 2 / 3);
		}
		List<String> water = pos.equals(landing)
				? FluidGhost.obstruct(mc, module, stack, collector, pos, state, alpha) : List.of();
		if (module.placementInfo.get()) {
			String detail = landing == null ? "Falls into void" : !pos.equals(landing)
					? "Lands at Y " + landing.getY() : "Place at " + pos.toShortString();
			var rows = new java.util.ArrayList<String>();
			rows.add(detail);
			if (!neighbors.isEmpty()) rows.add("Connections  " + neighbors.size());
			rows.addAll(water);
			feedback.show(held.getHoverName().getString(), Theme.accent1, rows);
		}
		return true;
	}

	static AABB obstruction(ClientLevel level, BlockPos pos, BlockState state) {
		VoxelShape shape = state.getCollisionShape(level, pos).move(pos);
		if (!shape.isEmpty()) {
			for (Entity entity : level.getEntities((Entity) null, shape.bounds())) {
				if (entity.blocksBuilding && !entity.isSpectator()
						&& Shapes.joinIsNotEmpty(shape, Shapes.create(entity.getBoundingBox()), BooleanOp.AND)) {
					return entity.getBoundingBox();
				}
			}
		}
		BlockPos occupied = pos;
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !level.getBlockState(pos.above()).canBeReplaced()) {
			occupied = pos.above();
		} else if (state.getBlock() instanceof BedBlock) {
			BlockPos head = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
			if (!level.getBlockState(head).canBeReplaced()) occupied = head;
		}
		VoxelShape existing = level.getBlockState(occupied).getShape(level, occupied);
		return existing.isEmpty() ? new AABB(occupied) : existing.bounds().move(occupied);
	}

	/** Whether the block being clicked would take the click itself (open, toggle) instead. */
	private static boolean clickIsUsed(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		return state.getMenuProvider(mc.level, pos) != null
				|| state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()
				|| state.getBlock() instanceof FenceGateBlock
				|| state.getBlock() instanceof TrapDoorBlock && !state.is(Blocks.IRON_TRAPDOOR)
				|| state.getBlock() instanceof ButtonBlock
				|| state.getBlock() instanceof LeverBlock
				|| state.getBlock() instanceof BedBlock;
	}

	static void draw(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector,
			BlockState state, BlockPos pos, int alpha) {
		draw(mc, poseStack, collector, state, pos, alpha, false);
	}

	private static void draw(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector,
			BlockState state, BlockPos pos, int alpha, boolean blocked) {
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		Vec3 offset = state.getOffset(pos);
		int light = blocked ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(mc.level, pos);

		poseStack.pushPose();
		poseStack.translate(pos.getX() + offset.x - camera.x, pos.getY() + offset.y - camera.y,
				pos.getZ() + offset.z - camera.z);
		if (state.is(Blocks.REDSTONE_WIRE)) poseStack.translate(0, 0.003, 0);
		poseStack.translate(0.5f, 0.5f, 0.5f);
		poseStack.scale(SCALE, SCALE, SCALE);
		poseStack.translate(-0.5f, -0.5f, -0.5f);

		List<TintedQuad> quads = quads(mc, state, pos, alpha);
		Vec3 origin = Vec3.atLowerCornerOf(pos).add(offset);
		submitQuads(mc, poseStack, collector, quads, quad -> clear(mc, pos, origin, quad.quad()),
				(pose, consumer, list) -> write(pose, consumer, list, light, blocked));

		if (resolver == null) {
			resolver = new BlockModelResolver(mc.getModelManager());
		}
		BlockModelRenderState special = new BlockModelRenderState();
		resolver.update(special, state, BlockDisplayContext.create());
		// The two container passes have no improved-transparency pipelines.
		boolean closed = !improvedTransparency(mc) && (state.getBlock() instanceof ChestBlock
				|| state.getBlock() instanceof EnderChestBlock || state.getBlock() instanceof ShulkerBoxBlock);
		if (!special.isEmpty()) {
			boolean over = seenThrough && clear(mc, pos, state);
			boolean before = afterTerrain;
			afterTerrain |= over;
			special.submit(poseStack, translucent(SubmitNodeCollector.class, collector, collector, 0, alpha,
					closed, over, blocked), light, OverlayTexture.NO_OVERLAY, 0);
			afterTerrain = before;
		}
		poseStack.popPose();
	}

	private record TintedQuad(BakedQuad quad, int color) {
	}

	private static List<TintedQuad> quads(Minecraft mc, BlockState state, BlockPos pos, int alpha) {
		List<BlockStateModelPart> parts = new ArrayList<>();
		mc.getModelManager().getBlockStateModelSet().get(state)
				.collectParts(RandomSource.create(state.getSeed(pos)), parts);
		List<TintedQuad> quads = new ArrayList<>();
		for (BlockStateModelPart part : parts) {
			for (Direction side : Direction.values()) {
				addQuads(mc, state, pos, alpha, part.getQuads(side), quads);
			}
			addQuads(mc, state, pos, alpha, part.getQuads(null), quads);
		}
		return quads;
	}

	private static void addQuads(Minecraft mc, BlockState state, BlockPos pos, int alpha,
			List<BakedQuad> from, List<TintedQuad> to) {
		for (BakedQuad quad : from) {
			int rgb = 0xFFFFFF;
			if (quad.materialInfo().isTinted()) {
				BlockTintSource tint = mc.getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
				if (tint != null) {
					rgb = tint.colorInWorld(state, mc.level, pos) & 0xFFFFFF;
				}
			}
			to.add(new TintedQuad(quad, alpha << 24 | rgb));
		}
	}

	private static void write(PoseStack.Pose pose, VertexConsumer consumer, List<TintedQuad> quads, int light, boolean blocked) {
		QuadInstance instance = new QuadInstance();
		instance.setLightCoords(light);
		for (TintedQuad quad : quads) {
			instance.setColor(blocked ? ColorUtil.withAlpha(GhostFeedback.BLOCKED, quad.color() >>> 24) : quad.color());
			consumer.putBakedQuad(pose, quad.quad(), instance);
		}
	}

	/**
	 * A collector that passes entity-style models on with the ghost's alpha.
	 *
	 * <p>A proxy rather than a class because every convenience overload of {@code submitModel} is a
	 * default method ending in the one abstract one: run the defaults on the proxy and there is a
	 * single call to change. Baked block models are dropped, since {@link #quads} already drew them.
	 */
	private static <T extends OrderedSubmitNodeCollector> T translucent(Class<T> type, T target,
			SubmitNodeCollector root, int order, int alpha, boolean closed, boolean over, boolean blocked) {
		InvocationHandler handler = (proxy, method, args) -> {
			if (method.isDefault()) {
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			switch (method.getName()) {
				case "submitBlockModel" -> {
					return null;
				}
				case "order" -> {
					int next = (int) args[0];
					return translucent(OrderedSubmitNodeCollector.class, root.order(next), root, next,
							alpha, closed, over, blocked);
				}
				case "submitModel" -> {
					Object destination = target;
					// model, state, pose, render type, light, overlay, colour, uv mapping, outline
					RenderType original = (RenderType) args[3];
					Identifier texture = texture(original);
					if ((closed || over) && texture != null) {
						// Write the nearest surface before blending. Otherwise the lid, latch and
						// inner walls of a closed container all tint the same pixels.
						args[3] = (over ? DEPTH_OVER : DEPTH).apply(texture);
						call(target, method, args);
						args[3] = SHELL.apply(texture);
						// Render types within one order are unsorted; the shell must follow its depth.
						destination = root.order(order + 1);
					} else if (!original.hasBlending() && texture != null) {
						args[3] = RenderTypes.entityTranslucentCull(texture);
					}
					int color = blocked ? GhostFeedback.BLOCKED : (int) args[6];
					args[6] = (color >>> 24) * alpha / 255 << 24 | color & 0xFFFFFF;
					return call(destination, method, args);
				}
				default -> {
				}
			}
			return call(target, method, args);
		};
		return type.cast(Proxy.newProxyInstance(PlacementGhost.class.getClassLoader(), new Class<?>[] {type}, handler));
	}

	private static Object call(Object target, Method method, Object[] args) throws Throwable {
		try {
			return method.invoke(target, args);
		} catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}

	private static Identifier texture(RenderType type) {
		Object binding = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).unlucky$state())
				.unlucky$textures().get("Sampler0");
		return binding instanceof TextureBindingAccessor texture ? texture.unlucky$location() : null;
	}

	// Test against the world without writing depth: when the ghost is seen through water it
	// draws before translucent terrain, which must still be able to cover it.
	private static final RenderType PREVIEW = preview("ghost_preview", CompareOp.GREATER_THAN_OR_EQUAL);
	private static final RenderType PREVIEW_OVER = preview("ghost_preview_over", CompareOp.ALWAYS_PASS);

	private static RenderType preview(String name, CompareOp compare) {
		return RenderType.create(name, RenderSetup.nonOitBuilder(
				ChamsRenderType.baseBuilder("pipeline/unlucky_" + name,
						Optional.of(new DepthStencilState(compare, false))).withCull(true).build())
				.withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS).useOverlay().useLightmap()
				.sortOnUpload().createRenderSetup());
	}

	private static final Function<Identifier, RenderType> DEPTH =
			containerPass("ghost_depth", CompareOp.GREATER_THAN_OR_EQUAL, true);
	/** Replaces the water's depth. Sorted back to front, so the nearest surface is written last. */
	private static final Function<Identifier, RenderType> DEPTH_OVER =
			containerPass("ghost_depth_over", CompareOp.ALWAYS_PASS, true);
	private static final Function<Identifier, RenderType> SHELL = containerPass("ghost_shell", CompareOp.EQUAL, false);

	private static Function<Identifier, RenderType> containerPass(String name, CompareOp compare, boolean depth) {
		var builder = ChamsRenderType.baseBuilder("pipeline/unlucky_" + name,
				Optional.of(new DepthStencilState(compare, depth))).withCull(true);
		if (depth) {
			builder.withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE));
		}
		var pipeline = builder.build();
		return Util.memoize(texture -> RenderType.create(name, RenderSetup.nonOitBuilder(pipeline)
				.withTexture("Sampler0", texture).useOverlay().useLightmap().sortOnUpload().createRenderSetup()));
	}
}
