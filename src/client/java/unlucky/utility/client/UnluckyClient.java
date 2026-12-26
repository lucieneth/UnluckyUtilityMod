package unlucky.utility.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.config.ConfigManager;
import unlucky.utility.client.gui.clickgui.QuickAccess;
import unlucky.utility.client.gui.clickgui.ClickGuiScreen;
import unlucky.utility.client.gui.hud.HudEditorScreen;
import unlucky.utility.client.gui.hud.HudManager;
import unlucky.utility.client.gui.notifications.NotificationManager;
import unlucky.utility.client.module.ModuleManager;
import unlucky.utility.client.module.modules.render.PlayerESP;
import unlucky.utility.client.util.PerfDebug;
import unlucky.utility.client.util.PerformanceMonitor;
import unlucky.utility.client.util.Keys;

/**
 * Central singleton holding every manager of the client.
 */
public final class UnluckyClient {
	public static final UnluckyClient INSTANCE = new UnluckyClient();

	public static final String NAME = "Unlucky";
	/**
	 * Read from the jar's own metadata, so there is exactly one version source:
	 * local builds say "dev", release jars carry the number CI took from the git
	 * tag (see ARCHITECTURE.md §9). Never hardcode a number here.
	 */
	public static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance()
			.getModContainer("unlucky")
			.map(mod -> mod.getMetadata().getVersion().getFriendlyString())
			.orElse("dev");

	public final ModuleManager modules = new ModuleManager();
	public final HudManager hud = new HudManager();
	public final NotificationManager notifications = new NotificationManager();
	public final unlucky.utility.client.util.SessionTracker session = new unlucky.utility.client.util.SessionTracker();
	public final QuickAccess quickAccess = new QuickAccess();
	public final ConfigManager config = new ConfigManager();

	/** Opens the ClickGUI. Rebindable from the GUI itself. */
	public int clickGuiKey = InputConstants.KEY_RSHIFT;
	/** Opens the HUD editor. */
	public int hudEditorKey = InputConstants.KEY_RCONTROL;
	/** Opens the console, CS-style. */
	public int consoleKey = InputConstants.KEY_SEMICOLON;

	private UnluckyClient() {
	}

	void init() {
		unlucky.utility.client.util.ChamsRenderType.init(); // register the chams pipeline early
		modules.init();
		hud.init();
		config.captureDefaults();
		config.load();
		// InventoryInfo tooltips: map each data carrier to its renderer
		net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback.EVENT.register(data -> {
			if (data instanceof unlucky.utility.client.util.tooltip.ContainerTooltipData container) {
				return new unlucky.utility.client.util.tooltip.ContainerPreviewComponent(container.items(),
						unlucky.utility.client.module.modules.misc.InventoryInfo.guiPreviewStyle(), container.enderChest());
			}
			if (data instanceof unlucky.utility.client.util.tooltip.MapTooltipData map) {
				return new unlucky.utility.client.util.tooltip.MapPreviewComponent(map.mapId());
			}
			if (data instanceof unlucky.utility.client.util.tooltip.BannerTooltipData banner) {
				return new unlucky.utility.client.util.tooltip.BannerPreviewComponent(banner.banner());
			}
			if (data instanceof unlucky.utility.client.util.tooltip.BookTooltipData book) {
				return new unlucky.utility.client.util.tooltip.BookPreviewComponent(book.firstPage());
			}
			if (data instanceof unlucky.utility.client.util.tooltip.FoodTooltipData food) {
				return new unlucky.utility.client.util.tooltip.FoodValueComponent(food);
			}
			return null;
		});
		Runtime.getRuntime().addShutdownHook(new Thread(config::save, "unlucky-config-save"));
	}

	void tick() {
		// Before the modules, not after: every consumer of this tick's health changes has to
		// read the same list, whatever order they happen to be registered in.
		unlucky.utility.client.util.HealthChangeTracker.onTickStart();
		var atlas = modules.get(unlucky.utility.client.module.modules.render.Atlas.class);
		if (!atlas.isEnabled()) atlas.tickRadar();
		modules.tick();
		unlucky.utility.client.util.waypoints.NavigationPin.tick();
		if (PerformanceMonitor.active()) PerformanceMonitor.update();
		session.onTick();
		unlucky.utility.client.util.InterpolationProbe.onTick();
		// The shared owners resolve after every module has had its say, so "highest priority
		// wins" is true regardless of who ticked first. Offhand before inventory: the swap it
		// decides on is itself an inventory click the coordinator then tidies up after.
		unlucky.utility.client.util.MovementActionCoordinator.onTickEnd();
		unlucky.utility.client.util.InputActionCoordinator.onTickEnd();
		unlucky.utility.client.util.MiningActionCoordinator.onTickEnd();
		unlucky.utility.client.util.PacketQueueManager.onTickEnd();
		// No MovePacketLimiter here: its window reopens when the tick-end packet goes out,
		// which is before this event. Everything above already counts toward the next one.
		unlucky.utility.client.util.MaceKillPackets.onTickEnd();
		unlucky.utility.client.util.HeldAttack.onTickEnd();
		unlucky.utility.client.util.OffhandManager.onTickEnd();
		unlucky.utility.client.util.InventoryActionCoordinator.onTickEnd();
		unlucky.utility.client.util.RotationManager.onTickEnd();
	}

	private static long overlayTime(String name, long start) {
		if (PerformanceMonitor.active()) {
			PerformanceMonitor.render(name.equals("PlayerESP") ? "2DESP" : name, System.nanoTime() - start);
		}
		if (PerfDebug.ENABLED) PerfDebug.end("overlay." + name, start);
		return PerfDebug.begin();
	}

	void renderHud(GuiGraphicsExtractor graphics, float partialTick) {
		boolean measuring = PerformanceMonitor.active();
		Minecraft mc = Minecraft.getInstance();
		unlucky.utility.client.util.Render3D.beginFrame(); // fresh view-projection for this frame
		unlucky.utility.client.util.EspUniforms.endFrame(); // release last frame's ESP uniform slices
		// ESP overlays draw beneath the HUD widgets
		if (mc.level != null) {
			long start = PerfDebug.ENABLED || measuring ? PerfDebug.begin() : 0L;
			modules.get(unlucky.utility.client.module.modules.render.Waypoints.class).renderOverlay(graphics);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("Waypoints", start);
			modules.get(unlucky.utility.client.module.modules.render.Tracers.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("Tracers", start);
			modules.get(PlayerESP.class).renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("PlayerESP", start);
			modules.get(unlucky.utility.client.module.modules.render.NameTags.class).renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("NameTags", start);
			modules.get(unlucky.utility.client.module.modules.render.LogoutSpots.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("LogoutSpots", start);
			modules.get(unlucky.utility.client.module.modules.render.ItemESP.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("ItemESP", start);
			modules.get(unlucky.utility.client.module.modules.render.HitEffects.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("HitEffects", start);
			modules.get(unlucky.utility.client.module.modules.render.HealthIndicators.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("HealthIndicators", start);
			modules.get(unlucky.utility.client.module.modules.render.EntityOwner.class)
					.renderOverlay(graphics, partialTick);
			if (PerfDebug.ENABLED || measuring) start = overlayTime("EntityOwner", start);
			if (mc.gui.screen() == null && !mc.gui.hud.isHidden()) {
				unlucky.utility.client.util.waypoints.NavigationPin.render(graphics);
				if (!modules.get(unlucky.utility.client.module.modules.render.ContainerMemory.class).render(graphics)
						&& !unlucky.utility.client.util.PlacementGhost.renderInfo(graphics)) {
					modules.get(unlucky.utility.client.module.modules.render.MiningInfo.class).render(graphics);
				}
			}
			if (measuring) PerformanceMonitor.render("BlockOutline", System.nanoTime() - start);
		}
		// The HUD editor renders the widgets itself so they stay interactive.
		if (!(mc.gui.screen() instanceof HudEditorScreen)) {
			long start = measuring ? System.nanoTime() : 0L;
			hud.render(graphics, false);
			if (measuring) PerformanceMonitor.render("HUD", System.nanoTime() - start);
		}
		if (measuring) PerformanceMonitor.frame();
		if (PerfDebug.ENABLED) {
			PerfDebug.flushIfDue();
		}
		// module notifications render through the vanilla ToastManager;
		// item pickups render as a HUD widget in hud.render above
	}

	/**
	 * Called from the keyboard mixin for raw key presses while no screen is open.
	 * Returns true when the event must not reach vanilla — otherwise the same
	 * press would be delivered to a GUI we just opened and instantly close it.
	 */
	public boolean onKeyPress(int key) {
		// Defense in depth: KEY_UNKNOWN is the unbound sentinel for module and
		// client keybinds, so it must never be dispatched as a real key press.
		if (key == Keys.NONE) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != null) {
			// Binds are dropped while a screen has focus, or every letter typed into a search
			// box would also toggle a module. Panic is the one exception worth making: the
			// ClickGUI is exactly where you are standing when you decide you want everything
			// off, and it can say for itself whether the key is currently a character.
			unlucky.utility.client.module.modules.misc.Panic panic =
					modules.get(unlucky.utility.client.module.modules.misc.Panic.class);
			if (key == panic.getKeyBind() && panic.reachableFrom(mc.gui.screen())) {
				panic.onKeyBind();
				return true;
			}
			return false;
		}
		if (key == clickGuiKey) {
			mc.gui.setScreen(ClickGuiScreen.create(null));
			return true;
		}
		if (key == hudEditorKey) {
			mc.gui.setScreen(new HudEditorScreen());
			return true;
		}
		if (key == consoleKey || typesSemicolon(key)) {
			mc.gui.setScreen(new unlucky.utility.client.gui.console.ConsoleScreen());
			return true;
		}
		var atlas = modules.get(unlucky.utility.client.module.modules.render.Atlas.class);
		if (key == atlas.getKeyBind() && mc.player != null && mc.level != null) {
			atlas.onKeyBind();
			return true;
		}
		modules.onKeyPress(key);
		unlucky.utility.client.util.MacroManager.onKeyPress(key);
		return false;
	}

	/**
	 * Layout fallback for the console: key codes are physical (US-positional), so
	 * on layouts where {@code ;} lives elsewhere (Czech has it on the grave key)
	 * the semicolon code never arrives. When the console is on its default bind, any
	 * key whose current-layout character is {@code ;} opens it too.
	 *
	 * <p>26.3 note: the name comes from SDL by way of {@code Key.getDisplayName()},
	 * which is what vanilla labels the controls screen with. Same layout-aware answer
	 * GLFW's {@code glfwGetKeyName} gave, one indirection further away.
	 */
	private boolean typesSemicolon(int key) {
		if (consoleKey != InputConstants.KEY_SEMICOLON) {
			return false; // custom binds stay exact
		}
		String name = InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
		return ";".equals(name);
	}
}
