package unlucky.utility.client.gui.configs;

import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.gui.clickgui.GuiMotion;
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
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.config.ConfigManager;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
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
	private static final GuiMotion.Scroll SCROLL = new GuiMotion.Scroll();
	private static final String[] TABS = {"Configs", "Backups", "Performance", "What's New"};
	private static final String[] ACTIONS = {"Open folder", "Import", "Export"};
	/** Where the list was last drawn, which is what clicks are tested against. */
	private int scroll;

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
		MenuPanel.background(g, 80);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		GuiMotion.beginFrame();
		boolean future = ClickGuiPalette.future();
		MenuPanel.window(g, windowX, windowY, W, windowH, MenuPanel.metric(MenuPanel.HEADER, 19));

		int x = windowX + MenuPanel.metric(6, PAD);
		int y = fieldY();
		String notice = "Restore also backs up your current settings.";
		boolean saveHover = Render2D.hovered(mouseX, mouseY, saveX(), y, saveW(), fieldH());
		boolean error = status.startsWith("§c");
		String statusText = error ? status.substring(2) : status;
		if (future) {
			MenuPanel.title(g, windowX, windowY, W, "Configs", "[" + profiles.size() + "]");
			MenuPanel.cells(g, windowX, windowY + MenuPanel.HEADER + 1, W, MenuPanel.HEADER + 1, TABS, backups ? 1 : 0, mouseX, mouseY);
			MenuPanel.fieldRow(g, windowX, y, W, !backups, false);
			if (backups) {
				ScrollingText.draw(g, notice, x, y + 3, W - 12, Theme.textDim);
			} else {
				MenuPanel.cell(g, saveX(), y, saveW(), fieldH(), "Save", false, saveHover);
			}
			if (!status.isEmpty()) {
				MenuPanel.seam(g, windowX, listBottom(), W);
				ScrollingText.draw(g, statusText, x, listBottom() + 4, W - 12, error ? 0xFFFF5555 : statusColor);
			}
		} else {
			int titleY = windowY + PAD;
			Render2D.textNoShadow(g, "Configs", x, titleY, backups ? ClickGuiPalette.headerDim() : Theme.text);
			Render2D.textNoShadow(g, "Backups", x + 53, titleY, backups ? Theme.text : ClickGuiPalette.headerDim());
			Render2D.rect(g, x + (backups ? 53 : 0), titleY + 10, Render2D.width(backups ? "Backups" : "Configs"), 1, ClickGuiPalette.accent1());
			toolLink(g, x + 116, titleY, "Performance", mouseX, mouseY);
			toolLink(g, x + 198, titleY, "What's New", mouseX, mouseY);
			if (backups) {
				Render2D.textNoShadow(g, notice, x, y + 4, Theme.textDim);
			} else {
				MenuPanel.field(g, x, y, fieldW(), FIELD_H);
				MenuPanel.button(g, saveX(), y, saveW(), FIELD_H, saveHover);
				Render2D.textNoShadow(g, "Save", saveX() + (saveW() - Render2D.width("Save")) / 2, y + 4,
						saveHover ? Theme.text : Theme.textDim);
			}
			y += FIELD_H + 4;
			if (status.isEmpty()) {
				Render2D.textNoShadow(g, profiles.size() + " saved", x, y, Theme.textDim);
			} else {
				ScrollingText.draw(g, statusText, x, y, W - 2 * PAD, error ? 0xFFFF5555 : statusColor);
			}
		}
		if (!backups) {
			NAME.render(g, fieldTextX(), fieldY() + MenuPanel.metric(3, 4), fieldTextW(), true, "Config name...");
		}

		// profile list
		int listTop = listTop();
		int listBottom = listBottom();
		int contentH = profiles.size() * ROW_H;
		scroll = SCROLL.display(Math.max(0, contentH - (listBottom - listTop)));
		g.enableScissor(windowX, listTop, windowX + W, listBottom);
		if (profiles.isEmpty()) {
			Render2D.textNoShadow(g, backups ? "Backups appear after your first change." : "No configs yet — name one and hit Save", x, listTop + 4, Theme.textDim);
		}
		int rowY = listTop - scroll;
		int rowTextX = x + MenuPanel.metric(0, 4);
		for (Path profile : profiles) {
			if (rowY + ROW_H >= listTop && rowY <= listBottom) {
				boolean rowHover = mouseY >= listTop && mouseY < listBottom && (future
						? Render2D.hovered(mouseX, mouseY, windowX + 1, rowY, W - 2, ROW_H)
						: Render2D.hovered(mouseX, mouseY, x, rowY, W - 2 * PAD, ROW_H));
				if (future) {
					MenuPanel.row(g, windowX, rowY, W, ROW_H, false, rowHover);
				} else if (rowHover) {
					Render2D.rect(g, x, rowY, W - 2 * PAD, ROW_H, ClickGuiPalette.hover());
				}
				if (backups) {
					Render2D.textNoShadow(g, modified(profile), rowTextX, rowY + 8, Theme.text);
				} else {
					g.enableScissor(x, rowY, loadX() - 3, rowY + ROW_H);
					Render2D.textNoShadow(g, ConfigManager.profileName(profile), rowTextX, rowY + 4, Theme.text);
					Render2D.textNoShadow(g, modified(profile), rowTextX, rowY + 13, Theme.textDim);
					boolean removeHover = Render2D.hovered(mouseX, mouseY, removeX(), rowY, 12, ROW_H);
					g.disableScissor();
					Render2D.textNoShadow(g, "x", removeX() + 3, rowY + 8,
							removeHover ? 0xFFFF5555 : (rowHover ? Theme.textDim : ColorUtil.withAlpha(Theme.textDim, 90)));
				}
				String action = backups ? "Restore" : "Load";
				int actionW = backups ? 50 : 30;
				boolean loadHover = Render2D.hovered(mouseX, mouseY, loadX(), rowY + MenuPanel.metric(0, 4), actionW, MenuPanel.metric(ROW_H - 1, FIELD_H));
				if (future) MenuPanel.cell(g, loadX(), rowY, actionW, ROW_H - 1, action, false, loadHover);
				else Render2D.rect(g, loadX(), rowY + 4, actionW, FIELD_H, loadHover ? ClickGuiPalette.hover() : ClickGuiPalette.inset());
				if (!future) Render2D.textNoShadow(g, action, loadX() + (actionW - Render2D.width(action)) / 2, rowY + 8,
						loadHover ? ClickGuiPalette.accent1() : Theme.textDim);
			}
			rowY += ROW_H;
		}
		g.disableScissor();

		MenuPanel.scrollbar(g, windowX + W, listTop, listBottom - listTop, contentH, scroll, Theme.sidebar);

		// bottom action row: Open folder / Import / Export
		int by = bottomY();
		int bx = x;
		if (future) {
			MenuPanel.seam(g, windowX, by - 1, W);
			MenuPanel.cells(g, windowX, by, W, MenuPanel.ROW, ACTIONS, -1, mouseX, mouseY);
		} else for (String label : ACTIONS) {
			int bw = buttonW();
			boolean hover = Render2D.hovered(mouseX, mouseY, bx, by, bw, FIELD_H);
			MenuPanel.button(g, bx, by, bw, FIELD_H, hover);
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

	// Future: tabs and the name field as full-width rows, the list to the window's edges
	// and the status line above the footer. Otherwise everything is inset by PAD.

	private int saveW() {
		return MenuPanel.metric(39, 34);
	}

	private int saveX() {
		return windowX + W - saveW() - MenuPanel.metric(1, PAD);
	}

	private int loadX() {
		return windowX + W - PAD - 50;
	}

	private int removeX() {
		return windowX + W - PAD - 14;
	}

	private int fieldX() {
		return windowX + MenuPanel.metric(1, PAD);
	}

	private int fieldY() {
		return windowY + MenuPanel.metric(2 * MenuPanel.HEADER + 2, PAD + 14);
	}

	private int fieldH() {
		return MenuPanel.metric(MenuPanel.ROW - 1, FIELD_H);
	}

	private int fieldW() {
		return saveX() - fieldX() - MenuPanel.metric(0, 4);
	}

	private int fieldTextX() {
		return fieldX() + MenuPanel.metric(5, 4);
	}

	private int fieldTextW() {
		return fieldW() - MenuPanel.metric(10, 8);
	}

	private int listTop() {
		return fieldY() + MenuPanel.metric(MenuPanel.ROW, FIELD_H + 4 + 11);
	}

	private int listBottom() {
		return bottomY() - (ClickGuiPalette.future() ? status.isEmpty() ? 1 : 1 + MenuPanel.ROW : 6);
	}

	private int bottomY() {
		return windowY + windowH - MenuPanel.metric(MenuPanel.ROW, PAD + FIELD_H);
	}

	/** Header tab under the pointer: Configs, Backups, Performance, What's New, or -1. */
	private int tabAt(double mx, double my) {
		if (ClickGuiPalette.future()) {
			return MenuPanel.cellAt(mx, my, windowX, windowY + MenuPanel.HEADER + 1, W, MenuPanel.HEADER, TABS.length);
		}
		int x = windowX + PAD;
		int y = windowY + PAD - 2;
		if (Render2D.hovered(mx, my, x + 113, y, 72, 14)) return 2;
		if (Render2D.hovered(mx, my, x + 195, y, 72, 14)) return 3;
		return Render2D.hovered(mx, my, x, y, 101, 14) ? mx >= x + 50 ? 1 : 0 : -1;
	}

	private int actionAt(double mx, double my) {
		if (ClickGuiPalette.future()) {
			return MenuPanel.cellAt(mx, my, windowX, bottomY(), W, MenuPanel.ROW - 1, ACTIONS.length);
		}
		for (int i = 0; i < ACTIONS.length; i++) {
			if (Render2D.hovered(mx, my, windowX + PAD + i * (buttonW() + 4), bottomY(), buttonW(), FIELD_H)) return i;
		}
		return -1;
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
				? ClickGuiPalette.accent1() : ClickGuiPalette.headerDim());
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
		int tab = tabAt(mx, my);
		if (tab >= 2) {
			minecraft.gui.setScreen(tab == 2 ? new PerformanceScreen(this) : new WhatsNewScreen(this));
			return true;
		}
		if (tab >= 0) {
			backups = tab == 1;
			SCROLL.jump(0);
			setStatus("");
			return true;
		}
		if (!backups && Render2D.hovered(mx, my, fieldX(), fieldY(), fieldW(), fieldH())) {
			NAME.click(mx - fieldTextX());
			draggingName = true;
			return true;
		}
		if (!backups && Render2D.hovered(mx, my, saveX(), fieldY(), saveW(), fieldH())) {
			saveTyped();
			return true;
		}
		// bottom row
		switch (actionAt(mx, my)) {
			case 0 -> {
				try {
					Files.createDirectories(config().configsDir());
				} catch (Exception ignored) {
				}
				Blaze3D.openPath(config().configsDir());
				return true;
			}
			case 1 -> {
				importFile();
				return true;
			}
			case 2 -> {
				exportFile();
				return true;
			}
			default -> { }
		}
		// rows: Load / delete
		int listTop = listTop();
		int listBottom = listBottom();
		int rowY = listTop - scroll;
		for (Path profile : List.copyOf(profiles)) {
			boolean inView = my >= Math.max(rowY, listTop) && my < Math.min(rowY + ROW_H, listBottom);
			if (inView && Render2D.hovered(mx, my, loadX(), rowY + MenuPanel.metric(0, 4), backups ? 50 : 30, MenuPanel.metric(ROW_H - 1, FIELD_H))) {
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
			NAME.drag(event.x() - fieldTextX());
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
		SCROLL.move((int) (-scrollY * MenuPanel.metric(20, 15)),
				Math.max(0, profiles.size() * ROW_H - (listBottom() - listTop())));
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
