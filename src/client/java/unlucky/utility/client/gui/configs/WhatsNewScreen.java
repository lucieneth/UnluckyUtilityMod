package unlucky.utility.client.gui.configs;

import unlucky.utility.client.gui.clickgui.MenuPanel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.UnluckyClientMod;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** Read bundled notes only when the player opens the archive. */
public final class WhatsNewScreen extends DetailScreen {
	private record Release(String label, String notes) {}
	private record Line(String text, int indent, boolean heading) {}
	private static List<Release> archive;
	private final List<Line> lines = new ArrayList<>();
	private int page;

	public WhatsNewScreen(Screen parent) {
		super(parent, "What's New", 12);
		if (archive == null) archive = load();
	}

	private static List<Release> load() {
		List<Release> releases = new ArrayList<>();
		try {
			Path dir = FabricLoader.getInstance().getModContainer(UnluckyClientMod.MOD_ID).orElseThrow()
					.findPath("unlucky-changelogs").orElseThrow();
			var versions = new java.util.TreeMap<Version, Path>(Comparator.reverseOrder());
			try (var files = Files.list(dir)) {
				for (Path file : files.toList()) {
					String name = file.getFileName().toString();
					if (name.matches("v[0-9]+(\\.[0-9]+)+\\.md")) {
						versions.put(Version.parse(name.substring(1, name.length() - 3)), file);
					}
				}
			}
			String current = UnluckyClient.VERSION;
			Path draft = dir.resolve("unreleased.md");
			if (Files.exists(draft) && !Files.exists(dir.resolve("v" + current + ".md"))) {
				releases.add(new Release(current.equals("dev") ? "Development" : "v" + current, Files.readString(draft)));
			}
			for (var entry : versions.entrySet()) {
				releases.add(new Release("v" + entry.getKey().getFriendlyString(), Files.readString(entry.getValue())));
			}
		} catch (Exception e) {
			UnluckyClientMod.LOGGER.warn("Could not read the bundled release notes", e);
		}
		return List.copyOf(releases);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		if (minecraft.level == null) extractPanorama(g);
		else super.extractBackground(g);
	}

	@Override
	protected void init() {
		layout(Math.min(340, width - 72), Math.min(232, height - 72));
		wrap();
	}

	private void wrap() {
		lines.clear();
		if (archive.isEmpty()) {
			lines.add(new Line("No bundled release notes available.", 0, false));
			return;
		}
		for (String raw : archive.get(page).notes.lines().toList()) {
			if (raw.isBlank()) continue;
			boolean heading = raw.startsWith("**") || raw.startsWith("#");
			boolean bullet = raw.startsWith("- ");
			String text = raw.replace("**", "").replace("`", "").replaceFirst("^#+ +", "").strip();
			if (heading && !lines.isEmpty()) lines.add(new Line("", 0, false));
			int indent = 0;
			while (!text.isEmpty()) {
				int end = minecraft.font.plainSubstrByWidth(text, w - 16 - indent).length();
				if (end < text.length() && text.lastIndexOf(' ', end) > 0) end = text.lastIndexOf(' ', end);
				end = Math.max(1, end);
				lines.add(new Line(text.substring(0, end), indent, heading));
				text = text.substring(end).stripLeading();
				if (bullet) indent = 10;
			}
		}
	}

	private void move(int delta) {
		if (archive.size() < 2) return;
		page = Math.floorMod(page + delta, archive.size());
		scrollToTop();
		wrap();
	}

	private int pageY() { return headY() + MenuPanel.metric(0, 1); }

	@Override
	protected int header(GuiGraphicsExtractor g) {
		if (archive.isEmpty()) return lines.size();
		String count = (page + 1) + " / " + archive.size();
		status(g, count, w / 2, Theme.textDim);
		button(g, x, pageY(), 52, "< Newer", false);
		button(g, x + w - 52, pageY(), 52, "Older >", false);
		ScrollingText.drawCentered(g, archive.get(page).label, x + 56, headTextY(), w - 112, accent());
		ScrollingText.drawRight(g, "Left / Right to switch releases", x + 54, footTextY(), w - 54 - MenuPanel.metric(5, 0), Theme.textDim);
		return lines.size();
	}

	@Override
	protected void row(GuiGraphicsExtractor g, int index, int ry) {
		Line line = lines.get(index);
		Render2D.textNoShadow(g, line.text, x + 6 + line.indent, ry + 2, line.heading ? accent() : Theme.text);
	}

	@Override
	protected void click(double mx, double my) {
		if (Render2D.hovered(mx, my, x, pageY(), 52, buttonH())) move(-1);
		if (Render2D.hovered(mx, my, x + w - 52, pageY(), 52, buttonH())) move(1);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_LEFT) move(-1);
		else if (event.key() == InputConstants.KEY_RIGHT) move(1);
		else return super.keyPressed(event);
		return true;
	}
}
