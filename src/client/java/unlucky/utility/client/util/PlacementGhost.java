package unlucky.utility.client.util;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.mixin.BlockItemInvoker;
import unlucky.utility.client.mixin.RenderSetupAccessor;
import unlucky.utility.client.mixin.RenderTypeAccessor;
import unlucky.utility.client.mixin.TextureBindingAccessor;
import unlucky.utility.client.module.modules.render.BlockOutline;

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

	private PlacementGhost() {
	}

	/** Called once a frame with the camera-relative pose stack. */
	public static void submit(PoseStack poseStack, SubmitNodeCollector collector) {
		BlockOutline module = UnluckyClient.INSTANCE.modules.get(BlockOutline.class);
		if (!module.isEnabled() || !module.placementGhost.get()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gui.hud.isHidden() || player.isSpectator()
				|| !player.getAbilities().mayBuild
				|| !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		InteractionHand hand = player.getMainHandItem().getItem() instanceof BlockItem
				? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		ItemStack stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof BlockItem item)
				|| !player.isSecondaryUseActive() && clickIsUsed(mc, hit.getBlockPos())) {
			return;
		}

		BlockPlaceContext context = new BlockPlaceContext(player, hand, stack, hit);
		if (!item.getBlock().isEnabled(mc.level.enabledFeatures()) || !context.canPlace()) {
			return;
		}
		context = item.updatePlacementContext(context);
		if (context == null || mc.level.isOutsideBuildHeight(context.getClickedPos())) {
			return;
		}
		BlockState state = ((BlockItemInvoker) item).unlucky$getPlacementState(context);
		if (state == null) {
			return;
		}
		state = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).apply(state);

		int alpha = Math.round(module.ghostOpacity.getFloat() / 100.0f * 255.0f);
		BlockPos pos = context.getClickedPos();
		draw(mc, poseStack, collector, state, pos, alpha);

		// doors, tall plants and beds place a second block along with the first
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
				&& state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
			draw(mc, poseStack, collector,
					state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), pos.above(), alpha);
		} else if (state.getBlock() instanceof BedBlock) {
			draw(mc, poseStack, collector, state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD),
					pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING)), alpha);
		}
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

	private static void draw(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector,
			BlockState state, BlockPos pos, int alpha) {
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		Vec3 offset = state.getOffset(pos);
		int light = LightCoordsUtil.getLightCoords(mc.level, pos);

		poseStack.pushPose();
		poseStack.translate(pos.getX() + offset.x - camera.x, pos.getY() + offset.y - camera.y,
				pos.getZ() + offset.z - camera.z);
		poseStack.translate(0.5f, 0.5f, 0.5f);
		poseStack.scale(SCALE, SCALE, SCALE);
		poseStack.translate(-0.5f, -0.5f, -0.5f);

		List<TintedQuad> quads = quads(mc, state, pos, alpha);
		if (!quads.isEmpty()) {
			collector.submitCustomGeometry(poseStack, Sheets.translucentBlockItemSheet(),
					(pose, consumer) -> write(pose, consumer, quads, light));
		}

		if (resolver == null) {
			resolver = new BlockModelResolver(mc.getModelManager());
		}
		BlockModelRenderState special = new BlockModelRenderState();
		resolver.update(special, state, BlockDisplayContext.create());
		special.submit(poseStack, translucent(SubmitNodeCollector.class, collector, alpha), light,
				OverlayTexture.NO_OVERLAY, 0);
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

	private static void write(PoseStack.Pose pose, VertexConsumer consumer, List<TintedQuad> quads, int light) {
		QuadInstance instance = new QuadInstance();
		instance.setLightCoords(light);
		for (TintedQuad quad : quads) {
			instance.setColor(quad.color());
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
	private static <T extends OrderedSubmitNodeCollector> T translucent(Class<T> type, T target, int alpha) {
		InvocationHandler handler = (proxy, method, args) -> {
			if (method.isDefault()) {
				return InvocationHandler.invokeDefault(proxy, method, args);
			}
			switch (method.getName()) {
				case "submitBlockModel" -> {
					return null;
				}
				case "order" -> {
					return translucent(OrderedSubmitNodeCollector.class,
							((SubmitNodeCollector) target).order((int) args[0]), alpha);
				}
				case "submitModel" -> {
					// model, state, pose, render type, light, overlay, colour, uv mapping, outline
					args[3] = blended((RenderType) args[3]);
					int color = (int) args[6];
					args[6] = (color >>> 24) * alpha / 255 << 24 | color & 0xFFFFFF;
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

	/** The see-through version of a model's render type; one without a plain texture stays as it is. */
	private static RenderType blended(RenderType type) {
		if (type.hasBlending()) {
			return type;
		}
		Object binding = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).unlucky$state())
				.unlucky$textures().get("Sampler0");
		return binding instanceof TextureBindingAccessor texture
				? RenderTypes.entityTranslucentCull(texture.unlucky$location()) : type;
	}
}
