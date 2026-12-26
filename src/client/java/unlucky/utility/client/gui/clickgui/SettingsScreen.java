package unlucky.utility.client.gui.clickgui;

import unlucky.utility.client.util.ColorUtil;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/** Both ClickGUIs group edits by gesture. A slider drag or a module reset is one undo. */
abstract class SettingsScreen extends Screen {
	private final ArrayDeque<List<Setting.Snapshot<?>>> history = new ArrayDeque<>();
	private final Map<Setting<?>, Setting.Snapshot<?>> pending = new LinkedHashMap<>();
	private String notice;
	private long noticeUntil;

	protected SettingsScreen(Component title) {
		super(title);
	}

	private void commit() {
		if (pending.isEmpty()) return;
		var changed = pending.values().stream().filter(Setting.Snapshot::changed).toList();
		pending.clear();
		if (changed.isEmpty()) return;
		if (history.size() >= 64) history.removeFirst();
		history.addLast(changed);
		QuickAccess.current().edited(changed);
	}

	private boolean record(BooleanSupplier input, boolean finish) {
		try {
			return Setting.recording(s -> pending.computeIfAbsent(s, Setting::snapshot), input);
		} finally {
			if (finish) commit();
		}
	}

	@Override
	public final boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		commit();
		return record(() -> click(event, twice), false) || super.mouseClicked(event, twice);
	}

	@Override
	public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return record(() -> drag(event, dx, dy), false);
	}

	@Override
	public final boolean mouseReleased(MouseButtonEvent event) {
		return record(() -> release(event), true) || super.mouseReleased(event);
	}

	@Override
	public final boolean mouseScrolled(double x, double y, double dx, double dy) {
		return record(() -> scroll(x, y, dx, dy), true);
	}

	@Override
	public final boolean charTyped(CharacterEvent event) {
		commit();
		return record(() -> type(event), true) || super.charTyped(event);
	}

	@Override
	public final boolean keyPressed(KeyEvent event) {
		commit();
		if (event.hasControlDown() && event.key() == InputConstants.KEY_Z) {
			var edits = history.pollLast();
			if (edits == null) {
				notice = "Nothing to undo";
			} else {
				edits.forEach(Setting.Snapshot::restore);
				QuickAccess.current().edited(edits);
				notice = "Restored " + (edits.size() == 1 ? edits.getFirst().owner().getName() : edits.size() + " settings");
			}
			noticeUntil = System.currentTimeMillis() + 1400;
			return true;
		}
		return record(() -> key(event), true) || super.keyPressed(event);
	}

	protected void drawNotice(GuiGraphicsExtractor g) {
		if (System.currentTimeMillis() >= noticeUntil) return;
		int w = Render2D.width(notice) + 14;
		int x = (width - w) / 2;
		if (ClickGuiPalette.future()) {
			Render2D.rect(g, x, height - 22, w, 15, FuturePalette.chromeSurface(208));
			g.outline(x, height - 22, w, 15, ColorUtil.withAlpha(FuturePalette.accent(), 212));
			Render2D.textNoShadow(g, notice, x + 7, height - 19, Theme.text);
			return;
		}
		Render2D.rect(g, x, height - 23, w, 17, Theme.panel);
		Render2D.rect(g, x, height - 23, 2, 17, ClickGuiPalette.accent1());
		Render2D.textNoShadow(g, notice, x + 7, height - 19, Theme.text);
	}

	protected abstract boolean click(MouseButtonEvent event, boolean twice);
	protected abstract boolean drag(MouseButtonEvent event, double dx, double dy);
	protected abstract boolean release(MouseButtonEvent event);
	protected abstract boolean scroll(double x, double y, double dx, double dy);
	protected abstract boolean type(CharacterEvent event);
	protected abstract boolean key(KeyEvent event);
}
