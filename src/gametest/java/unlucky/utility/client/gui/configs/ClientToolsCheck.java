package unlucky.utility.client.gui.configs;

import java.io.IOException;
import java.nio.file.Files;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.util.PerformanceMonitor;

public final class ClientToolsCheck {
	private ClientToolsCheck() {}

	public static void title(ClientGameTestContext context) {
		context.setScreen(TitleScreen::new);
		context.waitTicks(6);
		context.takeScreenshot("tools_title");
		var title = context.computeOnClient(mc -> {
			require(mc.gui.screen() instanceof TitleScreen, "Startup stays on the main menu");
			var screen = mc.gui.screen();
			var link = screen.children().stream().filter(PlainTextButton.class::isInstance)
					.map(PlainTextButton.class::cast).filter(b -> b.getMessage().getString().equals("What's New"))
					.findFirst().orElseThrow();
			click(screen, link.getX() + 2, link.getY() + 3);
			require(mc.gui.screen() instanceof WhatsNewScreen, "Explicit release notes link");
			return screen;
		});
		context.waitTicks(3);
		context.takeScreenshot("tools_title_notes");
		context.runOnClient(mc -> mc.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0, false)));
		context.waitTicks(3);
		context.runOnClient(mc -> require(mc.gui.screen() == title, "Escape returns to the same title screen"));
	}

	public static void run(ClientGameTestContext context) {
		var config = UnluckyClient.INSTANCE.config;
		try {
			Files.createDirectories(config.configsDir());
			var path = Files.createTempFile(config.configsDir(), "Building-", ".json");
			try {
				var original = context.computeOnClient(mc -> config.toJson());
				var profile = original.deepCopy();
				var outline = profile.getAsJsonObject("modules").getAsJsonObject("BlockOutline");
				outline.addProperty("enabled", !outline.get("enabled").getAsBoolean());
				var settings = outline.getAsJsonObject("settings");
				settings.getAsJsonObject("Ghost opacity").addProperty("value", 88);
				settings.getAsJsonObject("Placement ghost").addProperty("value", true);
				profile.getAsJsonObject("hud").getAsJsonObject("Watermark").addProperty("fx", 0.25);
				Files.writeString(path, profile.toString());
				context.setScreen(ConfigsScreen::new);
				context.waitTicks(2);
				context.takeScreenshot("tools_home");
				context.runOnClient(mc -> {
					var screen = mc.gui.screen();
					click(screen, screen.width / 2 + 95, panelY(screen) + 60);
					require(mc.gui.screen() instanceof ComparisonScreen, "Profile review");
					var review = (ComparisonScreen) mc.gui.screen();
					click(review, review.x + 8, review.top + 10);
				});
				context.waitTicks(3);
				context.takeScreenshot("tools_compare");
				context.runOnClient(mc -> {
					mc.gui.screen().onClose();
					require(config.toJson().equals(original), "Cancel comparison leaves all settings unchanged");
					var screen = mc.gui.screen();
					click(screen, screen.width / 2 + 80, tabY(screen));
					require(mc.gui.screen() instanceof WhatsNewScreen, "Release notes link");
				});
				context.waitTicks(3);
				context.takeScreenshot("tools_news");
				context.runOnClient(mc -> mc.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_RIGHT, 0, 0, false)));
				context.waitTicks(2);
				context.takeScreenshot("tools_archive");
				context.runOnClient(mc -> {
					mc.gui.screen().onClose();
					var screen = mc.gui.screen();
					click(screen, screen.width / 2 + 5, tabY(screen));
					require(mc.gui.screen() instanceof PerformanceScreen && PerformanceMonitor.active(), "Live sampling");
				});
				context.waitTicks(10);
				context.runOnClient(mc -> {
					var screen = (PerformanceScreen) mc.gui.screen();
					click(screen, screen.x + screen.w - 110, screen.bottom + 12);
					var report = PerformanceMonitor.report();
					require(!PerformanceMonitor.active() && !report.rows().isEmpty(), "Pause with tick samples");
					require(report.frames() > 0 && report.rows().stream().anyMatch(r -> r.render() >= 0), "Render samples");
				});
				context.waitTicks(2);
				context.takeScreenshot("tools_performance");
				context.runOnClient(mc -> {
					var screen = (PerformanceScreen) mc.gui.screen();
					click(screen, screen.x + screen.w - 35, screen.bottom + 12);
					require(mc.gui.screen() == null && PerformanceMonitor.active() && PerformanceMonitor.captured(), "Measure gameplay");
				});
				long timeout = System.nanoTime() + 16_000_000_000L;
				while (PerformanceMonitor.active() && System.nanoTime() < timeout) context.waitTicks(10);
				context.setScreen(() -> new PerformanceScreen(new ConfigsScreen()));
				context.waitTicks(2);
				context.runOnClient(mc -> {
					var report = PerformanceMonitor.report();
					require(!PerformanceMonitor.active() && PerformanceMonitor.captured(), "Automatic stop, retained capture");
					require(report.frames() > 0 && report.seconds() >= 10 && !report.rows().isEmpty(), "Ten seconds of gameplay");
				});
				context.takeScreenshot("tools_recorded");
				context.runOnClient(mc -> {
					var screen = (PerformanceScreen) mc.gui.screen();
					click(screen, screen.x + screen.w - 110, screen.bottom + 12);
					require(PerformanceMonitor.active() && !PerformanceMonitor.captured(), "Resume live");
					screen.onClose();
					require(!PerformanceMonitor.active(), "Live sampling stops on close");
				});
			} finally {
				Files.deleteIfExists(path);
				context.runOnClient(mc -> mc.gui.setScreen(null));
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static int panelY(Screen screen) { return (screen.height - Math.min(240, screen.height - 60)) / 2; }

	/** The Configs tabs sit in the title bar in Skeet and under it in Future. */
	private static int tabY(Screen screen) {
		return panelY(screen) + (unlucky.utility.client.gui.clickgui.ClickGuiPalette.future() ? 18 : 11);
	}

	private static void click(Screen screen, int x, int y) {
		var event = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
		screen.mouseClicked(event, false);
		screen.mouseReleased(event);
	}

	private static void require(boolean passed, String message) {
		if (!passed) throw new AssertionError(message);
	}
}
