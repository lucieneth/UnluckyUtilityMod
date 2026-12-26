package unlucky.utility.client.gui.clickgui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import unlucky.utility.client.settings.EntityListSetting;
import unlucky.utility.client.ui.Theme;
import unlucky.utility.client.util.Render2D;

/**
 * Centered popup for an EntityListSetting: All/None buttons on top, then a
 * scrollable list of mobs with a small live render and a checkbox each.
 * The catalog (one never-ticked display entity per type) is built once on
 * open and dropped on close; render states are extracted only for the rows
 * currently on screen — the same path the inventory player preview uses.
 */
public final class MobPickerPopup {
	private static final int WIDTH = 210;
	private static final int HEIGHT = 220;
	private static final int ROW = 20;
	private static final String[] BUTTONS = {"All", "None"};
	private static final int BUTTON_W = (WIDTH - 18) / 2;
	private static final Quaternionf FLIP = new Quaternionf().rotateZ((float) Math.PI);

	private record Entry(EntityType<?> type, Mob mob, String name) {
	}

	private static EntityListSetting target;
	private static List<Entry> entries = List.of();
	private static int scroll;
	// draggable position; MIN_VALUE = not placed yet, centered on first render
	private static int popX = Integer.MIN_VALUE;
	private static int popY;
	private static boolean draggingPopup;
	private static int dragOffX;
	private static int dragOffY;

	private MobPickerPopup() {
	}

	/** Where the list starts, below the title and the control rows. */
	private static int header() {
		return MenuPanel.metric(27, 34);
	}

	public static boolean isOpen() {
		return target != null;
	}

	public static void open(EntityListSetting setting, Boolean hostile) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		target = setting;
		scroll = 0;
		List<Entry> built = new ArrayList<>();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			Entity created;
			try {
				created = type.create(mc.level, EntitySpawnReason.LOAD);
			} catch (Exception e) {
				continue; // some types can't exist client-side; skip them
			}
			// hostile = implements Enemy (covers ghasts, slimes, the dragon...)
			if (!(created instanceof Mob mob) || hostile != null && created instanceof Enemy != hostile) {
				continue;
			}
			// display-only entities never join the level, so no ID gets assigned —
			// but render state extraction reads getId(); hand out fake negative ones
			mob.setId(-1000 - built.size());
			built.add(new Entry(type, mob, type.getDescription().getString()));
		}
		built.sort(Comparator.comparing(Entry::name));
		entries = built;
	}

	public static void close() {
		target = null;
		entries = List.of();
	}

	public static void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (target == null) {
			return;
		}
		if (popX == Integer.MIN_VALUE) {
			popX = (g.guiWidth() - WIDTH) / 2;
			popY = (g.guiHeight() - HEIGHT) / 2;
		}
		int x = popX;
		int y = popY;

		MenuPanel.popup(g, x, y, WIDTH, HEIGHT);
		PopupUi.title(g, x, y, WIDTH, target.getName());

		// All / None buttons
		if (ClickGuiPalette.future()) {
			MenuPanel.cells(g, x, PopupUi.toolY(y), WIDTH, MenuPanel.ROW, BUTTONS, -1, mouseX, mouseY);
		} else {
			for (int i = 0; i < BUTTONS.length; i++) {
				boolean hover = buttonAt(mouseX, mouseY) == i;
				PopupUi.button(g, x + 6 + i * (BUTTON_W + 6), PopupUi.toolY(y), BUTTON_W, BUTTONS[i], hover);
			}
		}

		// mob list
		int listTop = y + header();
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		g.enableScissor(x, listTop, x + WIDTH, listTop + listHeight);
		int rowY = listTop - scroll;
		for (Entry entry : entries) {
			if (rowY + ROW >= listTop && rowY <= listTop + listHeight) {
				boolean selected = target.allows(entry.type());
				boolean hover = PopupUi.overRow(mouseX, mouseY, x, rowY, WIDTH, ROW);
				PopupUi.row(g, x, rowY, WIDTH, ROW, selected, hover);
				drawMob(g, entry.mob(), x + 4, rowY + 1, x + 22, rowY + ROW - 1);
				Render2D.textNoShadow(g, entry.name(), x + 27, rowY + 6,
						PopupUi.rowText(selected, hover));
				PopupUi.check(g, x, rowY + 5, WIDTH, selected);
			}
			rowY += ROW;
		}
		g.disableScissor();

		MenuPanel.scrollbar(g, x + WIDTH, listTop, listHeight, entries.size() * ROW, scroll, Theme.surface);
	}

	private static int buttonAt(double mouseX, double mouseY) {
		if (ClickGuiPalette.future()) {
			return MenuPanel.cellAt(mouseX, mouseY, popX, PopupUi.toolY(popY), WIDTH, MenuPanel.ROW, BUTTONS.length);
		}
		for (int i = 0; i < BUTTONS.length; i++) {
			if (Render2D.hovered(mouseX, mouseY, popX + 6 + i * (BUTTON_W + 6), PopupUi.toolY(popY), BUTTON_W, 13)) {
				return i;
			}
		}
		return -1;
	}

	/** Submits the mob into the given box, angled slightly (shared HudEntity path). */
	private static void drawMob(GuiGraphicsExtractor g, Mob mob, int x0, int y0, int x1, int y1) {
		unlucky.utility.client.util.HudEntity.draw(g, mob, x0, y0, x1, y1, 25.0f, 0.0f, 0.0f);
	}

	/** Consumes every click while open; clicking outside the panel closes it. */
	public static boolean mouseClicked(double mouseX, double mouseY, int button, int guiWidth, int guiHeight) {
		if (target == null) {
			return false;
		}
		int x = popX;
		int y = popY;
		if (!Render2D.hovered(mouseX, mouseY, x, y, WIDTH, HEIGHT)) {
			close();
			return true;
		}
		if (button != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		// drag by the title strip (above the All/None buttons)
		if (mouseY < y + PopupUi.dragH()) {
			draggingPopup = true;
			dragOffX = (int) mouseX - x;
			dragOffY = (int) mouseY - y;
			return true;
		}

		// All / None
		int pressed = buttonAt(mouseX, mouseY);
		if (pressed == 0) {
			target.allowAll();
			return true;
		}
		if (pressed == 1) {
			var all = new TreeSet<String>();
			for (Entry entry : entries) {
				all.add(BuiltInRegistries.ENTITY_TYPE.getKey(entry.type()).toString());
			}
			target.setAll(all);
			return true;
		}

		// rows
		int listTop = y + header();
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		if (mouseY >= listTop && mouseY < listTop + listHeight) {
			int index = ((int) mouseY - listTop + scroll) / ROW;
			if (index >= 0 && index < entries.size()) {
				target.toggle(entries.get(index).type());
			}
		}
		return true;
	}

	public static boolean mouseDragged(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		if (!draggingPopup) {
			return false;
		}
		popX = Math.clamp((int) mouseX - dragOffX, 0, Math.max(guiWidth - WIDTH, 0));
		popY = Math.clamp((int) mouseY - dragOffY, 0, Math.max(guiHeight - HEIGHT, 0));
		return true;
	}

	public static void mouseReleased() {
		draggingPopup = false;
	}

	public static boolean mouseScrolled(double scrollY) {
		if (target == null) {
			return false;
		}
		int listHeight = PopupUi.listHeight(HEIGHT, header());
		int max = Math.max(entries.size() * ROW - listHeight, 0);
		scroll = Math.clamp(scroll - PopupUi.wheel(scrollY, 20), 0, max);
		return true;
	}
}
