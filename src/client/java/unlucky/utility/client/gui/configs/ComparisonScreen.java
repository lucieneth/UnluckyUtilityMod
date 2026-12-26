package unlucky.utility.client.gui.configs;

import unlucky.utility.client.gui.clickgui.MenuPanel;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.config.ConfigComparison.Change;
import unlucky.utility.client.config.ConfigComparison.Kind;
import unlucky.utility.client.config.ConfigManager;
import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

final class ComparisonScreen extends DetailScreen {
	private final String action, profile;
	private final Runnable confirm;
	private final List<Change> changes;
	private final ConfigManager.Preview preview;
	private int enabled, disabled;

	ComparisonScreen(ConfigsScreen parent, ConfigManager.Preview preview, String action, String profile, Runnable confirm) {
		super(parent, "Review changes", MenuPanel.metric(MenuPanel.ROW, 18));
		this.action = action;
		this.profile = profile;
		this.confirm = confirm;
		changes = preview.changes();
		this.preview = preview;
		countModules();
	}

	private void countModules() {
		enabled = disabled = 0;
		for (int i = 0; i < changes.size(); i++) {
			if (!preview.selected(i) || changes.get(i).kind() != Kind.MODULE) continue;
			if (changes.get(i).after().equals("ON")) enabled++;
			else disabled++;
		}
	}

	@Override
	protected String backLabel() { return "Cancel"; }

	@Override
	protected int header(GuiGraphicsExtractor g) {
		status(g, profile, 96, accent());
		if (!changes.isEmpty()) {
			check(g, headTextY(), preview.count() == changes.size(), accent());
			Render2D.textNoShadow(g, preview.count() == changes.size() ? "Deselect all" : "Select all", x + 18, headTextY(), Theme.textDim);
		}
		Render2D.textNoShadow(g, "Current", x + w / 2, headTextY(), Theme.textDim);
		Render2D.textNoShadow(g, "Profile", x + 3 * w / 4, headTextY(), accent());
		String summary = preview.count() + "/" + changes.size() + " selected";
		if (enabled + disabled > 0) summary += "   +" + enabled + " / -" + disabled + " modules";
		ScrollingText.drawCentered(g, summary, x + 52, footTextY(), w - 114, Theme.textDim);
		if (preview.count() > 0 || changes.isEmpty()) button(g, x + w - 58, footY(), 58, action, true);
		return Math.max(1, changes.size());
	}

	private void check(GuiGraphicsExtractor g, int y, boolean on, int color) {
		g.outline(x + 5, y, 8, 8, on ? color : Theme.textDim);
		if (on) Render2D.rect(g, x + 7, y + 2, 4, 4, color);
	}

	@Override
	protected void row(GuiGraphicsExtractor g, int index, int ry) {
		int textY = MenuPanel.metric(3, 5);
		if (changes.isEmpty()) {
			ScrollingText.drawCentered(g, "No changes to current settings", x, ry + textY, w, Theme.textDim);
			return;
		}
		var change = changes.get(index);
		boolean module = change.kind() == Kind.MODULE;
		int color = module && change.after().equals("OFF") ? 0xFFE78A83 : accent();
		boolean selected = preview.selected(index);
		if (!selected) color = Theme.textDim;
		rowBack(g, index, ry);
		check(g, ry + textY, selected, color);
		String label = (change.kind() == Kind.HUD ? "HUD / " : "") + change.label();
		ScrollingText.draw(g, label, x + 18, ry + textY, w / 2 - 23, selected ? Theme.text : Theme.textDim);
		ScrollingText.draw(g, change.before(), x + w / 2, ry + textY, w / 4 - 6, Theme.textDim);
		ScrollingText.draw(g, change.after(), x + 3 * w / 4, ry + textY, w / 4 - 8, color);
	}

	@Override
	protected void click(double mx, double my) {
		if (Render2D.hovered(mx, my, x, headY(), w / 2, headH())) {
			preview.selectAll(preview.count() != changes.size());
			countModules();
		} else if (Render2D.hovered(mx, my, x, top, w, bottom - top)) {
			preview.toggle(((int) my - top + scroll) / rowHeight);
			countModules();
		} else if ((preview.count() > 0 || changes.isEmpty()) && Render2D.hovered(mx, my, x + w - 58, footY(), 58, buttonH())) {
			confirm.run();
			onClose();
		}
	}
}
