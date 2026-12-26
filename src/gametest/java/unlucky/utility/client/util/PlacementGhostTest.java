package unlucky.utility.client.util;

import java.util.List;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.mixin.FlowingFluidInvoker;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.modules.render.BlockOutline;
import unlucky.utility.test.module.ModuleTest;

public final class PlacementGhostTest implements ModuleTest {
	@Override
	public List<Class<? extends Module>> covers() {
		return List.of(BlockOutline.class);
	}

	@Override
	public void run(ClientGameTestContext context, TestServerContext server) {
		BlockOutline outline = context.computeOnClient(mc -> UnluckyClient.INSTANCE.modules.get(BlockOutline.class));
		boolean enabled = outline.isEnabled();
		boolean ghost = outline.placementGhost.get();
		boolean simulate = outline.simulateFluids.get();
		boolean animated = outline.animatedFlow.get();
		boolean info = outline.placementInfo.get();
		boolean transparency = context.computeOnClient(mc -> mc.options.improvedTransparency().get());
		int slot = context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		String home = context.computeOnClient(mc -> mc.player.getX() + " " + mc.player.getY() + " "
				+ mc.player.getZ() + " " + mc.player.getYRot() + " " + mc.player.getXRot());
		BlockPos pos = context.computeOnClient(mc -> mc.player.blockPosition().offset(18, 8, 0));
		String view = "tp @p " + (pos.getX() - 0.5) + " " + pos.getY() + " " + (pos.getZ() - 2.5) + " ";
		String pad = coords(pos.offset(-10, -1, -10)) + " " + coords(pos.offset(10, -1, 10));
		server.runOnServer(game -> {
			var nether = game.getLevel(Level.NETHER);
			require(FluidGhost.evaporates(nether, new BlockPos(0, 64, 0), Fluids.WATER), "Nether water evaporates");
			require(((FlowingFluidInvoker) Fluids.LAVA).unlucky$dropOff(nether) == 1
					&& Fluids.LAVA.getTickDelay(nether) < Fluids.LAVA.getTickDelay(game.overworld()),
					"Nether lava should travel farther and faster");
		});
		server.runCommand("fill " + pad + " minecraft:grass_block");
		try {
			server.runCommand(view + "-18 27");
			context.setScreen(() -> null);
			context.waitTicks(15);
			context.runOnClient(mc -> {
				require(mc.level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK), "Missing preview test floor");
				FluidSimulation water = flow(mc.level, pos, Fluids.WATER);
				require(water.changes().size() == 1, "Source should appear first");
				water.advance(1);
				require(water.changes().size() == 5, "First wave should reach four neighbours");
				water.advance(64);
				require(water.changes().size() == 113 && water.getFluidState(pos.east(7)).getAmount() == 1,
						"Water should reach seven blocks, got " + water.changes().size() + " cells");
				FluidSimulation lava = flow(mc.level, pos, Fluids.LAVA);
				lava.advance(64);
				require(lava.changes().size() == 25, "Overworld lava should reach three blocks");
				require(mc.level.getBlockState(pos).isAir() && !water.terrainChanged(), "Preview changed real terrain");
				checkMixing(mc.level, pos);
				checkDiversion(mc.level, pos);
				checkPreview(mc.level, pos, outline);
				require(PlacementGhost.obstruction(mc.level, mc.player.blockPosition(), Blocks.STONE.defaultBlockState())
						.equals(mc.player.getBoundingBox()), "Player collision bounds");
				outline.setEnabledSilently(true);
				outline.placementGhost.set(true);
				outline.simulateFluids.set(true);
				outline.animatedFlow.set(false);
				mc.player.getInventory().setSelectedSlot(7);
			});
			for (String item : List.of("magenta_shulker_box", "ender_chest", "water_bucket", "lava_bucket")) {
				server.runCommand("item replace entity @p hotbar.7 with minecraft:" + item);
				context.waitTicks(9);
				context.takeScreenshot("ghost_" + item);
			}
			server.runCommand("fill " + pad + " minecraft:ice");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:water_bucket");
			context.waitTicks(12);
			context.takeScreenshot("ghost_ice_flow");
			context.runOnClient(mc -> outline.simulateFluids.set(false));
			context.waitTicks(5);
			context.takeScreenshot("ghost_ice_source");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:stone");
			context.waitTicks(5);
			context.takeScreenshot("ghost_ice_block");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:ender_chest");
			context.waitTicks(5);
			context.takeScreenshot("ghost_ice_ender_chest");
			context.runOnClient(mc -> mc.options.improvedTransparency().set(true));
			try {
				context.waitTicks(20);
				context.takeScreenshot("ghost_ice_ender_chest_oit");
				server.runCommand("item replace entity @p hotbar.7 with minecraft:stone");
				context.waitTicks(5);
				context.takeScreenshot("ghost_ice_block_oit");
			} finally {
				context.runOnClient(mc -> mc.options.improvedTransparency().set(transparency));
			}
			// Water is contained by an ice rim, so nothing flows off the test floor.
			server.runCommand("fill " + coords(pos.offset(-5, 0, -5)) + " " + coords(pos.offset(5, 0, 5)) + " ice");
			server.runCommand("fill " + coords(pos.offset(-4, 0, -4)) + " " + coords(pos.offset(4, 0, 4)) + " water");
			server.runCommand(view + "-18 27");
			context.waitTicks(20);
			context.takeScreenshot("ghost_through_water");
			for (String item : List.of("ender_chest", "oak_stairs", "lava_bucket")) {
				server.runCommand("item replace entity @p hotbar.7 with minecraft:" + item);
				context.waitTicks(6);
				context.takeScreenshot("ghost_through_water_" + item);
			}
			// A post beside the crosshair: the ghost must not show through it.
			server.runCommand("item replace entity @p hotbar.7 with minecraft:stone");
			server.runCommand("setblock " + coords(pos.offset(0, 0, -1)) + " oak_fence[waterlogged=true]");
			context.waitTicks(8);
			context.takeScreenshot("ghost_through_water_post");
			server.runCommand("fill " + coords(pos.offset(-5, 0, -5)) + " " + coords(pos.offset(5, 0, 5)) + " air");
			server.runCommand(view + "-18 27");
			server.runCommand("fill " + pad + " minecraft:grass_block");
			context.runOnClient(mc -> {
				outline.simulateFluids.set(true);
				outline.placementInfo.set(true);
			});
			server.runCommand("setblock " + coords(pos.east()) + " chest[facing=north]");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:chest");
			context.waitTicks(8);
			context.takeScreenshot("ghost_double_chest");
			server.runCommand("setblock " + coords(pos.east()) + " redstone_wire");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:redstone");
			context.waitTicks(8);
			context.takeScreenshot("ghost_wire");
			server.runCommand("setblock " + coords(pos.east()) + " oak_fence");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:oak_fence");
			context.waitTicks(8);
			context.takeScreenshot("ghost_fence");
			server.runCommand("setblock " + coords(pos.east()) + " torch");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:water_bucket");
			context.waitTicks(8);
			context.takeScreenshot("ghost_consequences");
			server.runCommand("setblock " + coords(pos.east()) + " air");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:stone");
			server.runCommand(view + "0 90");
			context.waitTicks(8);
			context.takeScreenshot("ghost_invalid");
			server.runCommand("setblock " + coords(pos.south()) + " stone");
			server.runCommand("setblock " + coords(pos.below()) + " air");
			server.runCommand("setblock " + coords(pos.below(3)) + " stone");
			server.runCommand(view + "-18 13");
			server.runCommand("item replace entity @p hotbar.7 with minecraft:sand");
			context.waitTicks(8);
			context.runOnClient(mc -> {
				require(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos.south())
						&& hit.getDirection() == Direction.NORTH, "Gravity preview target");
				require(pos.below(2).equals(PlacementView.landing(mc.level, pos)), "Sand should fall two blocks");
			});
			context.takeScreenshot("ghost_gravity");
			server.runCommand("setblock " + coords(pos.south()) + " air");
			server.runCommand("setblock " + coords(pos.below()) + " grass_block");
			server.runCommand("setblock " + coords(pos.below(3)) + " air");
			server.runCommand(view + "-18 27");
			context.runOnClient(mc -> outline.placementInfo.set(false));
			server.runCommand("item replace entity @p hotbar.7 with minecraft:water_bucket");
			context.runOnClient(mc -> outline.simulateFluids.set(false));
			context.waitTicks(9);
			context.takeScreenshot("ghost_source");
			context.runOnClient(mc -> {
				outline.simulateFluids.set(true);
				outline.animatedFlow.set(true);
			});
			context.waitTicks(8);
			context.takeScreenshot("ghost_wave");
			FluidSimulation initial = context.computeOnClient(mc -> {
				FluidSimulation water = flow(mc.level, pos, Fluids.WATER);
				water.advance(64);
				return water;
			});
			server.runCommand("setblock " + coords(pos.east(2).below()) + " air");
			server.runCommand("setblock " + coords(pos.west()) + " oak_slab");
			context.waitTicks(6);
			context.runOnClient(mc -> {
				require(initial.terrainChanged(), "Terrain change did not invalidate flow");
				FluidSimulation water = flow(mc.level, pos, Fluids.WATER);
				water.advance(3);
				require(water.getFluidState(pos.east(2).below()).isFalling()
						&& water.getFluidState(pos.north()).isEmpty(), "Flow should prefer the nearest drop");
				var hit = new BlockHitResult(Vec3.atCenterOf(pos.west()), Direction.UP, pos.west(), false);
				var target = FluidGhost.target(mc.level, mc.player, hit, Fluids.WATER);
				require(target != null && target.pos().equals(pos.west()) && target.state().is(Blocks.OAK_SLAB)
						&& target.state().getFluidState().isSource(), "Water should fill a slab");
			});
		} finally {
			context.runOnClient(mc -> {
				outline.placementGhost.set(ghost);
				outline.simulateFluids.set(simulate);
				outline.animatedFlow.set(animated);
				outline.placementInfo.set(info);
				outline.setEnabledSilently(enabled);
				mc.player.getInventory().setSelectedSlot(slot);
			});
			server.runCommand("item replace entity @p hotbar.7 with air");
			server.runCommand("tp @p " + home);
			server.runCommand("setblock " + coords(pos.south()) + " air");
			server.runCommand("setblock " + coords(pos.below(3)) + " air");
			server.runCommand("setblock " + coords(pos.west()) + " air");
			server.runCommand("setblock " + coords(pos.east()) + " air");
			server.runCommand("fill " + pad + " air");
			context.waitTicks(5);
		}
	}

	private static void checkPreview(ClientLevel level, BlockPos pos, BlockOutline options) {
		require(PlacementView.landing(level, pos.above(5)).equals(pos), "Gravity landing");
		require(FluidGhost.wave(10, 5, 0.5f) == 1 && FluidGhost.wave(10, 5, 2) == 4, "Flow speed");
		BlockPos near = pos.east();
		var before = level.getBlockState(near);
		try {
			for (Block block : List.of(Blocks.OAK_FENCE, Blocks.GLASS_PANE, Blocks.COBBLESTONE_WALL)) {
				var old = block.defaultBlockState();
				level.setBlock(near, old, Block.UPDATE_NONE);
				var view = new PlacementView(level, pos, Blocks.STONE.defaultBlockState());
				require(view.neighbors(options).containsKey(near), "Missing connection for " + block);
				require(level.getBlockState(near) == old && level.getBlockState(pos).isAir(), "Preview changed level");
			}
			var stairs = Blocks.OAK_STAIRS.defaultBlockState();
			level.setBlock(near, stairs.setValue(StairBlock.FACING, Direction.WEST), Block.UPDATE_NONE);
			var corner = new PlacementView(level, pos, stairs.setValue(StairBlock.FACING, Direction.NORTH));
			require(corner.neighbors(options).get(near).getValue(StairBlock.SHAPE) != StairsShape.STRAIGHT, "Stair corner");
			var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
			level.setBlock(near, chest, Block.UPDATE_NONE);
			var left = chest.setValue(ChestBlock.TYPE, ChestType.LEFT);
			var pair = new PlacementView(level, pos, left);
			require(pair.neighbors(options).get(near) == chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), "Chest pair");
			var dust = Blocks.REDSTONE_WIRE.defaultBlockState();
			level.setBlock(near, dust, Block.UPDATE_NONE);
			var wire = new PlacementView(level, pos, dust);
			require(wire.neighbors(options).get(near).getValue(RedstoneWireBlock.WEST).isConnected(), "Wire connection");
			for (Block block : List.of(Blocks.TORCH, Blocks.REDSTONE_WIRE)) {
				level.setBlock(near, block.defaultBlockState(), Block.UPDATE_NONE);
				var flow = flow(level, pos, Fluids.WATER);
				flow.advance(64);
				var effects = flow.effects(pos);
				require(effects.displaced().equals(List.of(near)) && effects.cells() == 113 && effects.distance() == 7,
						"Fluid consequences for " + block + ": " + effects);
			}
			var slab = Blocks.OAK_SLAB.defaultBlockState();
			level.setBlock(near, slab, Block.UPDATE_NONE);
			var logged = new FluidSimulation(level, Fluids.WATER, near, slab.setValue(BlockStateProperties.WATERLOGGED, true), true);
			require(logged.effects(near).displaced().isEmpty(), "Waterlogged slab should survive");
		} finally {
			level.setBlock(near, before, Block.UPDATE_NONE);
		}
	}

	private static String coords(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	// Keep the test fluids stationary for the duration of a single client task.
	private static void checkDiversion(ClientLevel level, BlockPos pos) {
		var original = new java.util.HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
		for (int x = -1; x <= 2; x++) {
			for (int z = -1; z <= 1; z++) {
				var p = pos.offset(x, 0, z);
				original.put(p, level.getBlockState(p));
			}
		}
		try {
			for (int x = -1; x <= 2; x++) {
				var water = x == -1 ? Fluids.WATER.getSource() : Fluids.WATER.getFlowing(7 - x);
				level.setBlock(pos.offset(x, 0, 0), water.createLegacyBlock(), Block.UPDATE_NONE);
			}
			var divert = FluidSimulation.obstruct(level, pos, Blocks.STONE.defaultBlockState());
			divert.advance(64);
			require(divert.getFluidState(pos).isEmpty() && divert.getFluidState(pos.north()).is(Fluids.WATER)
					&& divert.getFluidState(pos.east()).getAmount() == 4, "Water should detour around stone");
			for (int x = -1; x <= 2; x++) {
				for (int z : new int[]{-1, 1}) level.setBlock(pos.offset(x, 0, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_NONE);
			}
			var blocked = FluidSimulation.obstruct(level, pos, Blocks.STONE.defaultBlockState());
			blocked.advance(64);
			require(blocked.draining(pos.east()) && blocked.getFluidState(pos.east()).isEmpty()
					&& level.getFluidState(pos.east()).getAmount() == 6, "Closed channel must drain in preview only");
		} finally {
			original.forEach((p, state) -> level.setBlock(p, state, Block.UPDATE_NONE));
		}
	}

	private static void checkMixing(ClientLevel level, BlockPos pos) {
		var before = level.getBlockState(pos);
		try {
			level.setBlock(pos, Fluids.LAVA.getSource().createLegacyBlock(), Block.UPDATE_NONE);
			var hardened = flow(level, pos.west(), Fluids.WATER);
			require(hardened.getBlockState(pos).is(Blocks.OBSIDIAN) && hardened.effects(pos.west()).obsidian() == 1,
					"Obsidian and effect total");
			level.setBlock(pos, Fluids.LAVA.getFlowing(6).createLegacyBlock(), Block.UPDATE_NONE);
			require(flow(level, pos.above(), Fluids.WATER).getBlockState(pos).is(Blocks.COBBLESTONE), "Cobblestone");
			level.setBlock(pos, Fluids.WATER.getSource().createLegacyBlock(), Block.UPDATE_NONE);
			FluidSimulation water = flow(level, pos.west(2), Fluids.WATER);
			water.advance(1);
			require(water.getFluidState(pos.west()).isSource(), "Water sources should meet over a solid floor");
			FluidSimulation lava = flow(level, pos.above(), Fluids.LAVA);
			lava.advance(1);
			require(lava.getBlockState(pos).is(Blocks.STONE), "Falling lava should make stone");
			require(level.getFluidState(pos).isSourceOfType(Fluids.WATER), "Real water was replaced");
		} finally {
			level.setBlock(pos, before, Block.UPDATE_NONE);
		}
	}

	private static FluidSimulation flow(ClientLevel level, BlockPos pos, FlowingFluid fluid) {
		return new FluidSimulation(level, fluid, pos, fluid.getSource().createLegacyBlock(), true);
	}

	private static void require(boolean passed, String message) {
		if (!passed) {
			throw new AssertionError(message);
		}
	}
}
