package unlucky.utility.client.gui.friends;

import unlucky.utility.client.gui.clickgui.component.ScrollingText;
import unlucky.utility.client.gui.clickgui.GuiMotion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.gui.clickgui.ClickGuiPalette;
import unlucky.utility.client.gui.clickgui.MenuPanel;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.gui.BlursBackground;
import unlucky.utility.client.gui.clickgui.ClickGuiToolbar;
import unlucky.utility.client.gui.clickgui.FutureClickGuiToolbar;
import unlucky.utility.client.ui.TextBox;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.ColorUtil;
import unlucky.utility.client.util.FriendManager;
import unlucky.utility.client.util.MojangLookup;
import unlucky.utility.client.util.PlayerSprite;
import unlucky.utility.client.util.Render2D;

/**
 * The Friends panel behind the toolbar's Friends button: type a name to add
 * (resolved from the current tablist, falling back to Mojang's profile API for
 * offline players), and a scrollable list of friends with per-row remove.
 * Middle-clicking players in-game remains the quick path; this is management.
 */
public class FriendsScreen extends Screen implements BlursBackground {
	private static final int W = 280;
	private static final int FIELD_H = 16;
	private static final int ROW_H = 24;
	private static final int PAD = 8;

	private static final TextBox NAME = new TextBox();
	private static final GuiMotion.Scroll SCROLL = new GuiMotion.Scroll();
	/** Where the list was last drawn, which is what clicks are tested against. */
	private int scroll;

	private int windowX;
	private int windowY;
	private int windowH;
	/** Feedback from the last add attempt ("Player not found: x"), dim when ok. */
	private String status = "";
	private int statusColor = Theme.textDim;
	private boolean draggingName;
	private boolean lookupBusy;

	/** Menu we return to on close — null in-game, the title screen when opened from it. */
	private final Screen parent;

	public FriendsScreen() {
		this(null);
	}

	public FriendsScreen(Screen parent) {
		super(Component.literal("Friends"));
		this.parent = parent;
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
		int fieldY = fieldY();
		boolean addHover = Render2D.hovered(mouseX, mouseY, addX(), fieldY, addW(), fieldH());
		String addLabel = lookupBusy ? "..." : "Add";
		if (future) {
			MenuPanel.title(g, windowX, windowY, W, "Friends", "[" + FriendManager.all().size() + "]");
			MenuPanel.fieldRow(g, windowX, fieldY, W, true, false);
			MenuPanel.cell(g, addX(), fieldY, addW(), fieldH(), addLabel, false, addHover);
			if (!status.isEmpty()) {
				MenuPanel.seam(g, windowX, listBottom(), W);
				ScrollingText.draw(g, status, x, listBottom() + 4, W - 12, statusColor);
			}
		} else {
			int y = windowY + PAD;
			Render2D.text(g, "Friends", x, y, Theme.text);
			String count = FriendManager.all().size() + " added";
			Render2D.textNoShadow(g, count, windowX + W - PAD - Render2D.width(count), y, ClickGuiPalette.headerDim());
			MenuPanel.field(g, x, fieldY, fieldW(), FIELD_H);
			MenuPanel.button(g, addX(), fieldY, addW(), FIELD_H, addHover);
			Render2D.textNoShadow(g, addLabel, addX() + (addW() - Render2D.width(addLabel)) / 2, fieldY + 4,
					addHover ? Theme.text : Theme.textDim);
			if (!status.isEmpty()) {
				Render2D.textNoShadow(g, status, x, fieldY + FIELD_H + 4, statusColor);
			}
		}
		NAME.render(g, fieldTextX(), fieldY + MenuPanel.metric(3, 4), fieldTextW(), true, "Player name...");

		// friend list
		int listTop = listTop();
		int listBottom = listBottom();
		List<Map.Entry<UUID, String>> friends = new ArrayList<>(FriendManager.all().entrySet());
		int contentH = friends.size() * ROW_H;
		scroll = SCROLL.display(Math.max(0, contentH - (listBottom - listTop)));
		g.enableScissor(windowX, listTop, windowX + W, listBottom);
		if (friends.isEmpty()) {
			Render2D.textNoShadow(g, "No friends yet — middle-click a player", x, listTop + 4, Theme.textDim);
		}
		int rowY = listTop - scroll;
		for (Map.Entry<UUID, String> entry : friends) {
			if (rowY + ROW_H >= listTop && rowY <= listBottom) {
				boolean rowHover = mouseY >= listTop && mouseY < listBottom && (future
						? Render2D.hovered(mouseX, mouseY, windowX + 1, rowY, W - 2, ROW_H)
						: Render2D.hovered(mouseX, mouseY, x, rowY, W - 2 * PAD, ROW_H));
				if (future) {
					MenuPanel.row(g, windowX, rowY, W, ROW_H, false, rowHover);
				} else if (rowHover) {
					Render2D.rect(g, x, rowY, W - 2 * PAD, ROW_H, ClickGuiPalette.hover());
				}
				// chibi sprite icon (async-composed); flat face until it cooks
				var sprite = PlayerSprite.get(entry.getKey());
				if (sprite != null) {
					PlayerSprite.draw(g, sprite, x + 2, rowY + 2, ROW_H - 4);
				} else {
					unlucky.utility.client.util.HeadRenderer.draw(g, entry.getKey(), x + 4, rowY + 6, 12);
				}
				int textX = x + 2 + PlayerSprite.widthAt(ROW_H - 4) + 5;
				String mark = UnluckyClient.INSTANCE.modules
						.get(unlucky.utility.client.module.modules.misc.Friends.class).markerText() + " ";
				Render2D.textNoShadow(g, mark, textX, rowY + 8, FriendManager.COLOR);
				Render2D.textNoShadow(g, entry.getValue(), textX + Render2D.width(mark),
						rowY + 8, Theme.text);
				boolean removeHover = Render2D.hovered(mouseX, mouseY, removeX(), rowY, 12, ROW_H);
				Render2D.textNoShadow(g, "x", removeX() + 3, rowY + 8,
						removeHover ? 0xFFFF5555 : (rowHover ? Theme.textDim : ColorUtil.withAlpha(Theme.textDim, 90)));
			}
			rowY += ROW_H;
		}
		g.disableScissor();

		MenuPanel.scrollbar(g, windowX + W, listTop, listBottom - listTop, contentH, scroll, Theme.sidebar);

		if (FutureClickGuiToolbar.isSelected()) {
			String toolbarLabel = FutureClickGuiToolbar.draw(g, mouseX, mouseY, width, height,
					FutureClickGuiToolbar.FRIENDS);
			if (toolbarLabel != null) {
				FutureClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		} else {
			String toolbarLabel = ClickGuiToolbar.draw(g, mouseX, mouseY, width, ClickGuiToolbar.FRIENDS);
			if (toolbarLabel != null) {
				ClickGuiToolbar.tooltip(g, toolbarLabel, mouseX, mouseY);
			}
		}
	}

	// Future: a full-width field row under the header, rows to the window's edges and
	// the status line at the bottom. Otherwise everything is inset by PAD.

	private int addW() {
		return MenuPanel.metric(39, 34);
	}

	private int addX() {
		return windowX + W - addW() - MenuPanel.metric(1, PAD);
	}

	private int removeX() {
		return windowX + W - MenuPanel.metric(18, PAD + 14);
	}

	private int fieldX() {
		return windowX + MenuPanel.metric(1, PAD);
	}

	private int fieldY() {
		return windowY + MenuPanel.metric(MenuPanel.HEADER + 1, PAD + 14);
	}

	private int fieldH() {
		return MenuPanel.metric(MenuPanel.ROW - 1, FIELD_H);
	}

	private int fieldW() {
		return addX() - fieldX() - MenuPanel.metric(0, 4);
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
		return windowY + windowH - (ClickGuiPalette.future() ? status.isEmpty() ? 1 : 1 + MenuPanel.ROW : PAD);
	}

	private void submit() {
		String name = NAME.text().trim();
		if (name.isEmpty() || lookupBusy) {
			return;
		}
		lookupBusy = true;
		status = "Looking up " + name + "...";
		statusColor = Theme.textDim;
		MojangLookup.resolve(name,
				(uuid, realName) -> {
					lookupBusy = false;
					boolean added = FriendManager.add(uuid, realName);
					status = realName + (added ? " added" : " already added (name refreshed)");
					statusColor = added ? ClickGuiPalette.accent1() : Theme.textDim;
					NAME.clear();
				},
				message -> {
					lookupBusy = false;
					status = message;
					statusColor = 0xFFFF5555;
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
			if (toolbarButton != (futureToolbar ? FutureClickGuiToolbar.FRIENDS : ClickGuiToolbar.FRIENDS)) {
				if (futureToolbar) {
					FutureClickGuiToolbar.activate(toolbarButton, parent);
				} else {
					ClickGuiToolbar.activate(toolbarButton, parent);
				}
			}
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && Render2D.hovered(mx, my, fieldX(), fieldY(), fieldW(), fieldH())) {
			NAME.click(mx - fieldTextX());
			draggingName = true;
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && Render2D.hovered(mx, my, addX(), fieldY(), addW(), fieldH())) {
			submit();
			return true;
		}
		// remove buttons in the list
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int listTop = listTop();
			int listBottom = listBottom();
			int rowY = listTop - scroll;
			for (Map.Entry<UUID, String> entry : new ArrayList<>(FriendManager.all().entrySet())) {
				if (my >= Math.max(rowY, listTop) && my < Math.min(rowY + ROW_H, listBottom)
						&& Render2D.hovered(mx, my, removeX(), rowY, 12, ROW_H)) {
					FriendManager.remove(entry.getKey());
					status = entry.getValue() + " removed";
					statusColor = Theme.textDim;
					return true;
				}
				rowY += ROW_H;
			}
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
				Math.max(0, FriendManager.all().size() * ROW_H - (listBottom() - listTop())));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (NAME.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			submit();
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
