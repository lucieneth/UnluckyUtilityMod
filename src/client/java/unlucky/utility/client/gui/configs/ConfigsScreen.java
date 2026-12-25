package unlucky.utility.client.gui.configs;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.config.ConfigManager;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.FrameBlur;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.module.modules.client.ThemeModule;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.Render2D;
import com.mojang.blaze3d.Blaze3D;
import unlucky.utility.client.util.FileDialogs;

/**
 * The Configs panel behind the toolbar's Configs button (was the "(soon)"
 * placeholder). Named profiles live as plain JSON in
 * {@code config/unlucky/configs/} — one file per profile, the active config
 * stays {@code config.json} beside them, so a profile is just "a config that
 * isn't loaded right now" and sharing one is sending a file.
 *
 * <p>Save snapshots the live settings under the typed name; Load applies a
 * profile <i>and</i> makes it the active config (a load that vanished on
 * restart would read as failed); Import/Export are native file dialogs
 * (SDL, same as the skin picker — asynchronous, the pick arrives as a callback);
 * Open folder is for everything else, like dropping in a friend's file.
 *
 * <p>Layout, scroll and input handling follow {@link
 * unlucky.utility.client.gui.friends.FriendsScreen} — same window, same rows.
 */
public class ConfigsScreen extends Screen implements BlursBackground {
	private static final int W = 280;
	private static final int FIELD_H = 16;
	private static final int ROW_H = 24;
	private static final int PAD = 8;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d.M.yyyy  HH:mm:ss");

	private static final TextBox NAME = new TextBox();
	private static int scroll;

	private int windowX;
	private int windowY;
	private int windowH;
	private String status = "";
	private int statusColor = Theme.textDim;
	private boolean draggingName;
	private boolean backups;
	/** Cached per frame-batch; refreshed after every mutation instead of every draw. */
	private List<Path> profiles = List.of();

	private final Screen parent;

	public ConfigsScreen() {
		this(null);
	}

	public ConfigsScreen(Screen parent) {
		super(Component.literal("Configs"));
		this.parent = parent;
	}

	private ConfigManager config() {
		return UnluckyClient.INSTANCE.config;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	protected void init() {
		TextBox.acceptTyping(this); // SDL only sends typed characters on request
		windowH = Math.min(240, height - 60);
		windowX = (width - W) / 2;
		windowY = (height - windowH) / 2;
		profiles = backups ? config().listBackups() : config().listProfiles();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float a = g.partialTicks();
		if (UnluckyClient.INSTANCE.modules.get(ThemeModule.class).blur.get()) {
			FrameBlur.claim(g);
		}
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x50 << 24);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float a = g.partialTicks();
		Render2D.rect(g, windowX - 2, windowY - 2, W + 4, windowH + 4, Theme.frame);
		Render2D.rect(g, windowX, windowY, W, windowH, Theme.window);
		g.outline(windowX, windowY, W, windowH, Theme.frameBevel);

		int x = windowX + PAD;
		int y = windowY + PAD;
		Render2D.textNoShadow(g, "Configs", x, y, backups ? Theme.textDim : Theme.text);
		Render2D.textNoShadow(g, "Backups", x + 53, y, backups ? Theme.text : Theme.textDim);
		Render2D.rect(g, x + (backups ? 53 : 0), y + 10, Render2D.width(backups ? "Backups" : "Configs"), 1, ClickGuiPalette.accent1());
		toolLink(g, x + 116, y, "Performance", mouseX, mouseY);
		toolLink(g, x + 198, y, "What's New", mouseX, mouseY);
		y += 14;

		if (backups) {
			Render2D.textNoShadow(g, "Restore also backs up your current settings.", x, y + 4, Theme.textDim);
		} else {
			// name field + Save
			int saveW = 34;
			int fieldW = W - 2 * PAD - saveW - 4;
			Render2D.rect(g, x - 1, y - 1, fieldW + 2, FIELD_H + 2, Theme.borderDark);
			Render2D.rect(g, x, y, fieldW, FIELD_H, Theme.surface);
			NAME.render(g, x + 4, y + 4, fieldW - 8, true, "Config name...");
			boolean saveHover = Render2D.hovered(mouseX, mouseY, saveX(), y, saveW, FIELD_H);
			Render2D.rect(g, saveX() - 1, y - 1, saveW + 2, FIELD_H + 2, Theme.borderDark);
			Render2D.rect(g, saveX(), y, saveW, FIELD_H, saveHover ? Theme.surface : Theme.sidebar);
			Render2D.textNoShadow(g, "Save", saveX() + (saveW - Render2D.width("Save")) / 2, y + 4,
					saveHover ? Theme.text : Theme.textDim);
		}
		y += FIELD_H + 4;

		if (status.isEmpty()) {
			Render2D.textNoShadow(g, profiles.size() + " saved", x, y, Theme.textDim);
		} else {
			boolean error = status.startsWith("§c");
			unlucky.utility.client.gui.clickgui.component.ScrollingText.draw(g, error ? status.substring(2) : status,
					x, y, W - 2 * PAD, error ? 0xFFFF5555 : statusColor);
		}
		y += 11;

		// profile list
		int listTop = y;
		int listBottom = windowY + windowH - PAD - FIELD_H - 6;
		int contentH = profiles.size() * ROW_H;
		scroll = Math.clamp(scroll, 0, Math.max(0, contentH - (listBottom - listTop)));
		g.enableScissor(windowX, listTop, windowX + W, listBottom);
		if (profiles.isEmpty()) {
			Render2D.textNoShadow(g, backups ? "Backups appear after your first change." : "No configs yet — name one and hit Save", x, listTop + 4, Theme.textDim);
		}
		int rowY = listTop - scroll;
		for (Path profile : profiles) {
			if (rowY + ROW_H >= listTop && rowY <= listBottom) {
				boolean rowHover = Render2D.hovered(mouseX, mouseY, x, rowY, W - 2 * PAD, ROW_H);
				if (rowHover) {
					Render2D.rect(g, x, rowY, W - 2 * PAD, ROW_H, Theme.surface);
				}
				if (backups) {
					Render2D.textNoShadow(g, modified(profile), x + 4, rowY + 8, Theme.text);
				} else {
					g.enableScissor(x, rowY, loadX() - 3, rowY + ROW_H);
					Render2D.textNoShadow(g, ConfigManager.profileName(profile), x + 4, rowY + 4, Theme.text);
					Render2D.textNoShadow(g, modified(profile), x + 4, rowY + 13, Theme.textDim);
					boolean removeHover = Render2D.hovered(mouseX, mouseY, removeX(), rowY, 12, ROW_H);
					g.disableScissor();
					Render2D.textNoShadow(g, "x", removeX() + 3, rowY + 8,
							removeHover ? 0xFFFF5555 : (rowHover ? Theme.textDim : ColorUtil.withAlpha(Theme.textDim, 90)));
				}
				String action = backups ? "Restore" : "Load";
				int actionW = backups ? 50 : 30;
				boolean loadHover = Render2D.hovered(mouseX, mouseY, loadX(), rowY + 4, actionW, FIELD_H);
				Render2D.rect(g, loadX(), rowY + 4, actionW, FIELD_H, loadHover ? Theme.surface : Theme.sidebar);
				Render2D.textNoShadow(g, action, loadX() + (actionW - Render2D.width(action)) / 2, rowY + 8,
						loadHover ? ClickGuiPalette.accent1() : Theme.textDim);
			}
			rowY += ROW_H;
		}
		g.disableScissor();

		// scrollbar
		int viewH = listBottom - listTop;
		if (contentH > viewH) {
			int barH = Math.max(viewH * viewH / contentH, 10);
			int barY = listTop + (viewH - barH) * scroll / Math.max(1, contentH - viewH);
			Render2D.rect(g, windowX + W - 4, listTop, 2, viewH, Theme.surface);
			Render2D.verticalGradient(g, windowX + W - 4, barY, 2, barH, ClickGuiPalette.accent1(), ClickGuiPalette.accent2());
		}

		// bottom action row: Open folder / Import / Export
		int by = bottomY();
		String[] labels = {"Open folder", "Import", "Export"};
		int bx = x;
		for (String label : labels) {
			int bw = buttonW();
			boolean hover = Render2D.hovered(mouseX, mouseY, bx, by, bw, FIELD_H);
			Render2D.rect(g, bx - 1, by - 1, bw + 2, FIELD_H + 2, Theme.borderDark);
			Render2D.rect(g, bx, by, bw, FIELD_H, hover ? Theme.surface : Theme.sidebar);
			Render2D.textNoShadow(g, label, bx + (bw - Render2D.width(label)) / 2, by + 4,
					hover ? Theme.text : Theme.textDim);
			bx += bw + 4;
		}

		if (FutureClickGuiToolbar.isSelected()) {
			String toolbarLabel = FutureClickGuiToolbar.draw(g, mouseX, mouseY, width, height,
					FutureClickGuiToolbar.CONFIGS);
			if (toolbarLabel != null) {
				FutureClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		} else {
			String toolbarLabel = ClickGuiToolbar.draw(g, mouseX, mouseY, width, ClickGuiToolbar.CONFIGS);
			if (toolbarLabel != null) {
				ClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		}
	}

	private static String modified(Path profile) {
		try {
			return DATE.format(Instant.ofEpochMilli(Files.getLastModifiedTime(profile).toMillis())
					.atZone(ZoneId.systemDefault()));
		} catch (Exception e) {
			return "";
		}
	}

	private int saveX() {
		return windowX + W - PAD - 34;
	}

	private int loadX() {
		return windowX + W - PAD - 50;
	}

	private int removeX() {
		return windowX + W - PAD - 14;
	}

	private int fieldX() {
		return windowX + PAD;
	}

	private int fieldY() {
		return windowY + PAD + 14;
	}

	private int listTop() {
		return fieldY() + FIELD_H + 4 + 11;
	}

	private int bottomY() {
		return windowY + windowH - PAD - FIELD_H;
	}

	private int buttonW() {
		return (W - 2 * PAD - 2 * 4) / 3;
	}

	private void setStatus(String message) {
		status = message;
		statusColor = Theme.textDim;
		profiles = backups ? config().listBackups() : config().listProfiles();
	}

	private void saveTyped() {
		setStatus(config().saveProfile(NAME.text()));
		if (!status.startsWith("§c")) {
			statusColor = ClickGuiPalette.accent1();
			NAME.clear();
		}
	}

	private void toolLink(GuiGraphicsExtractor g, int x, int y, String label, int mx, int my) {
		Render2D.textNoShadow(g, label, x, y, Render2D.hovered(mx, my, x - 3, y - 2, 72, 14)
				? ClickGuiPalette.accent1() : Theme.textDim);
	}

	private void review(Path profile, boolean importing) {
		if (minecraft.gui.screen() != this) return;
		try {
			var preview = config().preview(profile);
			boolean restore = backups && !importing;
			String label = restore ? modified(profile) : ConfigManager.profileName(profile);
			String action = importing ? "Import" : restore ? "Restore" : "Load";
			minecraft.gui.setScreen(new ComparisonScreen(this, preview, action, label, () -> {
				String result = config().confirm(preview, importing);
				setStatus(restore && !result.startsWith("§c") ? "Restored " + label : result);
				if (!status.startsWith("§c")) statusColor = ClickGuiPalette.accent1();
			}));
		} catch (java.io.IOException | RuntimeException e) {
			setStatus("§cCannot read this profile");
		}
	}

	private void importFile() {
		FileDialogs.open("Import Unlucky config", config().configsDir(), "Unlucky config", "json",
				source -> review(source, true));
	}

	/** Export: save the live settings wherever the dialog points (Desktop, Discord drop, ...). */
	private void exportFile() {
		String suggested = NAME.text().trim().isEmpty() ? "unlucky-config" : NAME.text().trim();
		FileDialogs.save("Export Unlucky config", Path.of(suggested + ".json"), "Unlucky config", "json",
				chosen -> {
					try {
						Path path = chosen.toString().endsWith(".json")
								? chosen : Path.of(chosen + ".json");
						config().exportProfile(path);
						setStatus("Exported to " + path.getFileName());
						statusColor = ClickGuiPalette.accent1();
					} catch (Exception e) {
						setStatus("§cExport failed: " + e.getMessage());
					}
				});
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		boolean futureToolbar = FutureClickGuiToolbar.isSelected();
		int toolbarButton = futureToolbar
				? FutureClickGuiToolbar.buttonAt(mx, my, width, height)
				: ClickGuiToolbar.buttonAt(mx, my, width);
		if (toolbarButton >= 0) {
			if (toolbarButton != (futureToolbar ? FutureClickGuiToolbar.CONFIGS : ClickGuiToolbar.CONFIGS)) {
				if (futureToolbar) {
					FutureClickGuiToolbar.activate(toolbarButton, parent);
				} else {
					ClickGuiToolbar.activate(toolbarButton, parent);
				}
			}
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		if (Render2D.hovered(mx, my, fieldX() + 113, windowY + PAD - 2, 72, 14)) {
			minecraft.gui.setScreen(new PerformanceScreen(this));
			return true;
		}
		if (Render2D.hovered(mx, my, fieldX() + 195, windowY + PAD - 2, 72, 14)) {
			minecraft.gui.setScreen(new WhatsNewScreen(this));
			return true;
		}
		if (Render2D.hovered(mx, my, fieldX(), windowY + PAD - 2, 101, 14)) {
			backups = mx >= fieldX() + 50;
			scroll = 0;
			setStatus("");
			return true;
		}
		int fieldW = W - 2 * PAD - 34 - 4;
		if (!backups && Render2D.hovered(mx, my, fieldX(), fieldY(), fieldW, FIELD_H)) {
			NAME.click(mx - (fieldX() + 4));
			draggingName = true;
			return true;
		}
		if (!backups && Render2D.hovered(mx, my, saveX(), fieldY(), 34, FIELD_H)) {
			saveTyped();
			return true;
		}
		// bottom row
		int bx = windowX + PAD;
		int by = bottomY();
		for (int i = 0; i < 3; i++) {
			if (Render2D.hovered(mx, my, bx, by, buttonW(), FIELD_H)) {
				switch (i) {
					case 0 -> {
						try {
							Files.createDirectories(config().configsDir());
						} catch (Exception ignored) {
						}
						Blaze3D.openPath(config().configsDir());
					}
					case 1 -> importFile();
					case 2 -> exportFile();
					default -> { }
				}
				return true;
			}
			bx += buttonW() + 4;
		}
		// rows: Load / delete
		int listTop = listTop();
		int listBottom = windowY + windowH - PAD - FIELD_H - 6;
		int rowY = listTop - scroll;
		for (Path profile : List.copyOf(profiles)) {
			boolean inView = my >= Math.max(rowY, listTop) && my < Math.min(rowY + ROW_H, listBottom);
			if (inView && Render2D.hovered(mx, my, loadX(), rowY + 4, backups ? 50 : 30, FIELD_H)) {
				review(profile, false);
				return true;
			}
			if (!backups && inView && Render2D.hovered(mx, my, removeX(), rowY, 12, ROW_H)) {
				try {
					Files.deleteIfExists(profile);
					setStatus(ConfigManager.profileName(profile) + " deleted");
				} catch (Exception e) {
					setStatus("§cDelete failed: " + e.getMessage());
				}
				return true;
			}
			rowY += ROW_H;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (draggingName) {
			NAME.drag(event.x() - (fieldX() + 4));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingName = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll -= (int) (scrollY * 15);
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!backups && NAME.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (backups) return super.keyPressed(event);
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			saveTyped();
			return true;
		}
		if (NAME.keyPressed(event)) {
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
