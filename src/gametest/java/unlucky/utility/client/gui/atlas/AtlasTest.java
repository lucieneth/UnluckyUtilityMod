package unlucky.utility.client.gui.atlas;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.gui.hud.widgets.RadarWidget;
import unlucky.utility.client.module.modules.hud.HudModule;
import unlucky.utility.client.module.modules.render.Atlas;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.WaypointManager;
import unlucky.utility.test.module.ModuleTest;

/** Time a fixed set of already loaded chunks, including the first tile reads. */
public final class AtlasTest implements ModuleTest {
	@Override public List<Class<? extends Module>> covers() {
		return List.of(Atlas.class);
	}

	private static boolean ready(AtlasTerrain terrain, int x, int z) {
		var tile = terrain.tile(x >> 3, z >> 3);
		return tile != null && tile.sampledAt[(z & 7) * 8 + (x & 7)] != 0;
	}

	@Override public void run(ClientGameTestContext context, TestServerContext server) {
		Atlas atlas = UnluckyClient.INSTANCE.modules.get(Atlas.class);
		boolean enabled = atlas.isEnabled();
		var radar = UnluckyClient.INSTANCE.hud.widgets().stream()
				.filter(w -> w instanceof RadarWidget && w.isPrimaryInstance()).map(RadarWidget.class::cast).findFirst().orElseThrow();
		var hud = UnluckyClient.INSTANCE.modules.get(HudModule.class);
		boolean radarOn = radar.enabled.get(), terrainOn = radar.terrain.get(), hudOn = hud.isEnabled();
		boolean rotate = radar.rotateWithCamera.get(), pins = radar.waypoints.get();
		var center = context.computeOnClient(mc -> mc.player.chunkPosition());
		float yaw = context.computeOnClient(mc -> mc.player.getYRot());
		context.waitFor(mc -> {
			for (int z = -4; z <= 4; z++) for (int x = -4; x <= 4; x++)
				if (!mc.level.hasChunk(center.x() + x, center.z() + z)) return false;
			return true;
		}, 150);
		var block = context.computeOnClient(mc -> mc.player.blockPosition().offset(17, 7, 12));
		String patch = block.getX() + " " + block.getY() + " " + block.getZ() + " "
				+ (block.getX() + 8) + " " + block.getY() + " " + (block.getZ() + 8);
		try {
			context.runOnClient(mc -> {
				atlas.setEnabledSilently(false);
				radar.enabled.set(false);
				atlas.terrain.reset();
				mc.player.setYRot(45);
			});
			// A hidden radar must still notice terrain changes before the first M press.
			context.waitFor(mc -> ready(atlas.terrain, block.getX() >> 4, block.getZ() >> 4), 80);
			int index = (block.getZ() & 127) * 128 + (block.getX() & 127);
			var shared = context.computeOnClient(mc -> atlas.terrain.tile(block.getX() >> 7, block.getZ() >> 7));
			byte before = context.computeOnClient(mc -> shared.data[index]);
			server.runCommand("fill " + patch + " red_concrete");
			context.waitFor(mc -> shared.data[index] != before, 80);
			context.runOnClient(mc -> {
				hud.setEnabledSilently(true);
				radar.enabled.set(true);
				radar.terrain.set(true);
				radar.waypoints.set(true);
				radar.rotateWithCamera.set(true);
				NavigationPin.set("Atlas", WaypointManager.currentDimension(), block.getX() + 4, null, block.getZ() + 4);
			});
			context.waitFor(mc -> shared.texture != null && shared.uploadedRevision == shared.revision, 80);
			context.waitTicks(8);
			context.takeScreenshot("radar-shared");
			var texture = context.computeOnClient(mc -> shared.texture);
			context.runOnClient(mc -> atlas.onKeyBind());
			context.waitTicks(2);
			if (!context.computeOnClient(mc -> atlas.terrain.tile(block.getX() >> 7, block.getZ() >> 7) == shared
					&& shared.texture == texture)) throw new AssertionError("Atlas discarded Radar's terrain");
			context.takeScreenshot("atlas-shared");
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				NavigationPin.set("Seed", WaypointManager.currentDimension(), mc.player.getBlockX() + 800, null,
						mc.player.getBlockZ() - 200);
			});
			context.waitTicks(4);
			context.takeScreenshot("radar-arrow-rotated");
			context.runOnClient(mc -> radar.rotateWithCamera.set(false));
			context.waitTicks(4);
			context.takeScreenshot("radar-arrow-north");
			context.runOnClient(mc -> NavigationPin.clear());
			byte recorded = context.computeOnClient(mc -> shared.data[index]);
			context.runOnClient(mc -> {
				mc.gui.setScreen(null);
				radar.enabled.set(false);
			});
			// The worker must save the old snapshot before reading the tile back.
			// Inspect its compressed bytes separately so a terrain rescan cannot mask a lost write.
			context.runOnClient(mc -> atlas.terrain.reset());
			context.waitFor(mc -> ready(atlas.terrain, block.getX() >> 4, block.getZ() >> 4), 80);
			try (var in = new java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(shared.path))) {
				in.skipNBytes(index);
				if (in.read() != (recorded & 255)) throw new AssertionError("Radar change missing from disk");
			} catch (java.io.IOException e) {
				throw new AssertionError("Cannot read saved Radar tile", e);
			}
			long[] start = context.computeOnClient(mc -> {
				atlas.terrain.reset();
				mc.player.setYRot(0);
				long[] opened = {mc.player.tickCount, System.nanoTime()};
				atlas.onKeyBind();
				return opened;
			});
			context.waitFor(mc -> ready(atlas.terrain, center.x(), center.z()), 100);
			measure(context, start, "center");
			context.waitFor(mc -> {
				for (int z = -4; z <= 4; z++) for (int x = -4; x <= 4; x++)
					if (!ready(atlas.terrain, center.x() + x, center.z() + z)) return false;
				return true;
			}, 150);
			measure(context, start, "9x9");
			context.waitTicks(3);
			context.takeScreenshot("atlas-south");
			context.runOnClient(mc -> mc.player.setYRot(90));
			context.waitTicks(3);
			context.takeScreenshot("atlas-west");
		} finally {
			server.runCommand("fill " + patch + " air");
			context.runOnClient(mc -> {
				NavigationPin.clear();
				radar.waypoints.set(pins);
				radar.rotateWithCamera.set(rotate);
				radar.enabled.set(radarOn);
				radar.terrain.set(terrainOn);
				hud.setEnabledSilently(hudOn);
				mc.player.setYRot(yaw);
				mc.gui.setScreen(null);
				atlas.setEnabledSilently(enabled);
			});
		}
	}

	private static void measure(ClientGameTestContext context, long[] start, String area) {
		context.runOnClient(mc -> System.out.printf("[atlas-load] %s: %d ticks, %d ms%n", area,
				mc.player.tickCount - start[0], (System.nanoTime() - start[1]) / 1_000_000));
	}
}
