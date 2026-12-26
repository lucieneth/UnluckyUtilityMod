package unlucky.utility.client.gui.hotbar;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.player.DonkeyRitual;
import unlucky.utility.client.module.modules.player.HotbarLoadout;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.HotbarVault;
import unlucky.utility.client.util.Render2D;

/**
 * What is actually in your nine saved creative hotbars.
 *
 * <p>Icons only, no names: the point is to recognise a loadout at a glance, and nine
 * rows of item names is a wall of text you have to read rather than see. Clicking a
 * row picks it for both {@link DonkeyRitual} and {@link HotbarLoadout}, so this is
 * the picker as well as the preview.
 */
public class HotbarPreviewScreen extends Screen implements BlursBackground {
	private static final int SLOT = 20;
	private static final int ROW_HEIGHT = 24;
	private static final int PAD = 10;
	private static final int LABEL_WIDTH = 18;
	private static final int HEADER = 26;

	private List<List<HotbarVault.Entry>> groups;

	public HotbarPreviewScreen() {
		super(Component.literal("Saved hotbars"));
	}

	@Override
	protected void init() {
		groups = HotbarVault.readAll();
	}

	// Future: the ClickGUI's thin header and full-width rows. Otherwise inset by PAD.
	private static int pad() { return MenuPanel.metric(5, PAD); }
	private static int panelW() { return LABEL_WIDTH + SLOT * 9 + pad() * 2; }
	private static int headerH() { return MenuPanel.metric(MenuPanel.HEADER + 1, HEADER); }
	private static int panelH() { return headerH() + HotbarVault.GROUPS * ROW_HEIGHT + MenuPanel.metric(1, PAD); }

	/** Which hotbar the modules are currently pointed at. */
	private int selected() {
		return UnluckyClient.INSTANCE.modules.get(DonkeyRitual.class).hotbar.getInt();
	}

	private void select(int group) {
		UnluckyClient.INSTANCE.modules.get(DonkeyRitual.class).hotbar.set((double) group);
		UnluckyClient.INSTANCE.modules.get(HotbarLoadout.class).group.set((double) group);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		MenuPanel.background(g, 80);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		float a = g.partialTicks();
		int width = panelW();
		int height = panelH();
		int x = (this.width - width) / 2;
		int y = (this.height - height) / 2;

		String hint = "click to pick";
		boolean future = ClickGuiPalette.future();
		if (future) {
			MenuPanel.window(g, x, y, width, height, MenuPanel.HEADER);
			MenuPanel.title(g, x, y, width, "Saved hotbars", hint);
		} else {
			Render2D.rect(g, x - 1, y - 1, width + 2, height + 2, Theme.borderDark);
			Render2D.rect(g, x, y, width, height, Theme.window);
			g.outline(x, y, width, height, Theme.border);
			Render2D.textNoShadow(g, "Saved hotbars", x + PAD, y + 8, Theme.text);
			Render2D.textNoShadow(g, hint, x + width - PAD - Render2D.width(hint), y + 8, ClickGuiPalette.headerDim());
		}

		for (int group = 1; group <= HotbarVault.GROUPS; group++) {
			int rowY = y + headerH() + (group - 1) * ROW_HEIGHT;
			List<HotbarVault.Entry> entries = groups.get(group - 1);
			boolean hover = rowHovered(mouseX, mouseY, x, rowY);
			boolean active = group == selected();

			if (future) {
				MenuPanel.row(g, x, rowY, width, ROW_HEIGHT, active, hover);
			} else if (active) {
				Render2D.rect(g, x + PAD - 2, rowY - 1, width - PAD * 2 + 4, ROW_HEIGHT - 1,
						Theme.accent1 & 0x40FFFFFF);
			} else if (hover) {
				Render2D.rect(g, x + PAD - 2, rowY - 1, width - PAD * 2 + 4, ROW_HEIGHT - 1, 0x18FFFFFF);
			}

			Render2D.textNoShadow(g, String.valueOf(group), x + pad(), rowY + MenuPanel.metric(8, 6),
					active ? ClickGuiPalette.accent1() : future ? MenuPanel.rowText(hover) : Theme.textDim);

			// one cell per hotbar slot, so gaps stay visible — a loadout with holes in
			// it should look different from a full one
			for (int slot = 0; slot < 9; slot++) {
				int cellY = rowY + MenuPanel.metric(3, 1);
				int cellX = x + pad() + LABEL_WIDTH + slot * SLOT;
				Render2D.rect(g, cellX, cellY, SLOT - 2, SLOT - 2, future ? ClickGuiPalette.inset() : Theme.surface);
				HotbarVault.Entry entry = entryAt(entries, slot);
				if (entry != null) {
					g.item(entry.stack(), cellX + 1, cellY + 1);
				}
			}

			if (entries.isEmpty()) {
				Render2D.textNoShadow(g, "empty", x + pad() + LABEL_WIDTH + 4, rowY + MenuPanel.metric(8, 6), Theme.textDim);
			}
		}
	}

	private static boolean rowHovered(double mx, double my, int x, int rowY) {
		return ClickGuiPalette.future()
				? Render2D.hovered(mx, my, x + 1, rowY, panelW() - 2, ROW_HEIGHT)
				: Render2D.hovered(mx, my, x + PAD, rowY, panelW() - PAD * 2, ROW_HEIGHT - 2);
	}

	private static HotbarVault.Entry entryAt(List<HotbarVault.Entry> entries, int slot) {
		for (HotbarVault.Entry entry : entries) {
			if (entry.slot() == slot) {
				return entry;
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int width = panelW();
		int height = panelH();
		int x = (this.width - width) / 2;
		int y = (this.height - height) / 2;
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int group = 1; group <= HotbarVault.GROUPS; group++) {
				int rowY = y + headerH() + (group - 1) * ROW_HEIGHT;
				if (rowHovered(event.x(), event.y(), x, rowY)) {
					select(group);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
