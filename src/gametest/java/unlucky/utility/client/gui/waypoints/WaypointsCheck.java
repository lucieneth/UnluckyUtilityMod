package unlucky.utility.client.gui.waypoints;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.module.modules.render.Waypoints;
import unlucky.utility.client.util.waypoints.NavigationPin;
import unlucky.utility.client.util.waypoints.Waypoint;
import unlucky.utility.client.util.waypoints.WaypointManager;

/** Drives the manager with the mouse and keyboard, then looks at the markers in the world. */
public final class WaypointsCheck {
	private WaypointsCheck() {}

	public static void run(ClientGameTestContext context) {
		var theme = UnluckyClient.INSTANCE.modules.get(ThemeModule.class);
		var module = UnluckyClient.INSTANCE.modules.get(Waypoints.class);
		String style = theme.clickGuiStyle.get();
		boolean enabled = module.isEnabled();
		double beamHeight = module.beamHeight.get();
		List<Waypoint> before = context.computeOnClient(mc -> new ArrayList<>(WaypointManager.all()));
		float yaw = context.computeOnClient(mc -> mc.player.getYRot());
		float pitch = context.computeOnClient(mc -> mc.player.getXRot());
		try {
			context.runOnClient(mc -> {
				WaypointManager.all().forEach(WaypointManager::remove);
				module.setEnabledSilently(false);
				theme.clickGuiStyle.set("Future");
				mc.player.setYRot(0); // facing +Z
				mc.player.setXRot(-5);
				mc.gui.setScreen(new unlucky.utility.client.gui.friends.FriendsScreen());
			});
			context.waitTicks(3);
			context.runOnClient(mc -> {
				Screen friends = mc.gui.screen();
				int y = (friends.height - FutureClickGuiToolbar.height()) / 2 + 2 + FutureClickGuiToolbar.WAYPOINTS * 23 + 10;
				click(friends, friends.width - 15, y);
				require(mc.gui.screen() instanceof WaypointsScreen, "The rail opens the manager");
			});
			int[] at = context.computeOnClient(mc -> new int[]{mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()});
			add(context, "Base", (at[0] + 6) + " " + at[1] + " " + (at[2] + 30));
			add(context, "Farm", (at[0] - 300) + " " + at[1] + " " + (at[2] + 900));
			add(context, "Stash", (at[0] + 4000) + " " + (at[2] + 20000));
			context.runOnClient(mc -> {
				require(WaypointManager.all().size() == 3, "Three added");
				require(module.isEnabled(), "Adding a waypoint shows waypoints");
				require(WaypointManager.all().get(2).pos.getY() == at[1], "x z uses your height");
			});
			add(context, "Broken", "12 abc");
			context.runOnClient(mc -> require(WaypointManager.all().size() == 3, "Bad coordinates are refused"));
			context.waitTicks(2);
			context.takeScreenshot("waypoints-future");
			context.runOnClient(mc -> {
				Screen s = mc.gui.screen();
				s.onClose();
				mc.gui.setScreen(new WaypointsScreen());
			});
			context.waitTicks(3);
			context.runOnClient(mc -> {
				Screen s = mc.gui.screen();
				int x = (s.width - 320) / 2 + 319, top = (s.height - Math.min(240, s.height - 60)) / 2 + 13 + 28;
				click(s, x - 12, top + 12); // remove the nearest
				require(WaypointManager.all().size() == 2, "Remove");
				click(s, x - 200, (s.height + Math.min(240, s.height - 60)) / 2 - 8);
				require(WaypointManager.all().size() == 3, "Undo");
			});
			separateWorlds(context, at);
			context.waitTicks(2);
			context.runOnClient(mc -> {
				Screen s = mc.gui.screen();
				int x = (s.width - 320) / 2 + 319, top = (s.height - Math.min(240, s.height - 60)) / 2 + 13 + 28;
				click(s, x - 95, top + 24 + 12); // track the second
				require(NavigationPin.current() != null && NavigationPin.current().name.equals("Farm"), "Track");
				theme.clickGuiStyle.set("Skeet");
			});
			context.waitTicks(3);
			context.takeScreenshot("waypoints-skeet");
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.waitTicks(5);
			context.takeScreenshot("waypoints-world");
			context.runOnClient(mc -> module.beamHeight.set(320.0));
			context.waitTicks(3);
			context.takeScreenshot("waypoints-tall");
			atlas(context);
			context.runOnClient(mc -> module.setEnabledSilently(false));
			context.waitTicks(3);
			context.takeScreenshot("waypoints-pin-only");
		} finally {
			context.runOnClient(mc -> {
				NavigationPin.clear();
				WaypointManager.all().forEach(WaypointManager::remove);
				before.forEach(WaypointManager::add);
				module.setEnabledSilently(enabled);
				module.beamHeight.set(beamHeight);
				theme.clickGuiStyle.set(style);
				mc.player.setYRot(yaw);
				mc.player.setXRot(pitch);
				mc.gui.setScreen(null);
			});
		}
	}

	/** Left click on the map: temporary, listed in the manager. Right click: named and saved. */
	private static void atlas(ClientGameTestContext context) {
		var atlas = UnluckyClient.INSTANCE.modules.get(unlucky.utility.client.module.modules.render.Atlas.class);
		Waypoint farm = context.computeOnClient(mc -> NavigationPin.current());
		context.runOnClient(mc -> {
			UnluckyClient.INSTANCE.modules.get(ThemeModule.class).clickGuiStyle.set("Future");
			mc.gui.setScreen(new unlucky.utility.client.gui.atlas.AtlasScreen(atlas));
		});
		context.waitTicks(5);
		context.runOnClient(mc -> {
			Screen s = mc.gui.screen();
			click(s, s.width / 2 + 60, s.height / 2 + 30);
			require(NavigationPin.temporary() != null && NavigationPin.current() != farm, "Left click is temporary");
			require(WaypointManager.all().size() == 3, "Left click saves nothing");
			click(s, s.width / 2 - 60, s.height / 2 - 30, InputConstants.MOUSE_BUTTON_RIGHT);
		});
		context.getInput().typeChars("Mine m"); // m is also the key that closes the map
		context.waitTicks(3);
		context.takeScreenshot("waypoints-atlas-name");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
		context.runOnClient(mc -> {
			require(mc.gui.screen() instanceof unlucky.utility.client.gui.atlas.AtlasScreen, "The map stays open");
			var mine = WaypointManager.all().stream().filter(w -> w.name.equals("Mine m")).findFirst().orElseThrow();
			require(!mine.ground && mine.pos.getY() == mc.player.getBlockY(), "It stands on the ground");
		});
		context.takeScreenshot("waypoints-atlas");
		context.runOnClient(mc -> mc.gui.setScreen(new WaypointsScreen()));
		context.waitTicks(3);
		context.takeScreenshot("waypoints-temporary");
		context.runOnClient(mc -> {
			Screen s = mc.gui.screen();
			int x = (s.width - 320) / 2 + 319, top = (s.height - Math.min(240, s.height - 60)) / 2 + 13 + 28;
			click(s, x - 12, top + 12);
			require(NavigationPin.current() == null && WaypointManager.all().size() == 4, "Only the temporary one goes");
			NavigationPin.set("Walk", WaypointManager.currentDimension(), mc.player.getBlockX() + 1, null, mc.player.getBlockZ());
			mc.gui.setScreen(null);
		});
		context.waitTicks(3);
		context.runOnClient(mc -> {
			require(NavigationPin.current() == null, "Walking through it removes it");
			NavigationPin.track(WaypointManager.all().get(1));
		});
	}

	/** Another server's waypoint stays out of sight; an old one without a world can be claimed. */
	private static void separateWorlds(ClientGameTestContext context, int[] at) {
		var pos = new net.minecraft.core.BlockPos(at[0], at[1], at[2] + 2);
		List<Waypoint> extra = context.computeOnClient(mc -> {
			String dimension = WaypointManager.currentDimension();
			Waypoint other = new Waypoint("Elsewhere", pos, dimension, -1);
			other.world = "mp:elsewhere.test";
			Waypoint old = new Waypoint("Old", pos, dimension, -1);
			old.world = null;
			WaypointManager.add(other);
			WaypointManager.add(old);
			require(!WaypointManager.all().contains(other), "Another server's waypoint is hidden");
			require(WaypointManager.all().contains(old), "A waypoint without a world shows everywhere");
			return List.of(other, old);
		});
		try {
			context.waitTicks(3);
			context.takeScreenshot("waypoints-old");
			context.runOnClient(mc -> {
				Screen s = mc.gui.screen();
				int x = (s.width - 320) / 2 + 319, top = (s.height - Math.min(240, s.height - 60)) / 2 + 13 + 28;
				click(s, x - 114 - 28, top + 12);
				require(WaypointManager.currentWorld().equals(extra.get(1).world), "Only here claims it");
				try {
					String json = java.nio.file.Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance()
							.getConfigDir().resolve("unlucky/waypoints.json"));
					require(json.contains("mp:elsewhere.test") && json.contains(WaypointManager.currentWorld()),
							"Both worlds are saved");
				} catch (java.io.IOException e) {
					throw new AssertionError(e);
				}
			});
		} finally {
			context.runOnClient(mc -> extra.forEach(WaypointManager::remove));
		}
	}

	private static void add(ClientGameTestContext context, String name, String coords) {
		context.getInput().typeChars(name);
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_TAB);
		context.getInput().typeChars(coords);
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTick();
	}

	private static void click(Screen screen, int x, int y) {
		click(screen, x, y, InputConstants.MOUSE_BUTTON_LEFT);
	}

	private static void click(Screen screen, int x, int y, int button) {
		var event = new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
		screen.mouseClicked(event, false);
		screen.mouseReleased(event);
	}

	private static void require(boolean passed, String message) {
		if (!passed) throw new AssertionError(message);
	}
}
