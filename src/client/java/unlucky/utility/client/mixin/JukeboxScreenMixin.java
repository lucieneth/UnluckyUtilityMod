package unlucky.utility.client.mixin;

import java.util.OptionalInt;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.JukeboxScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.JukeboxMenu;
import net.minecraft.world.inventory.Slot;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.modules.misc.JukeboxControls;

/**
 * The screen half of {@link JukeboxControls}: Shuffle, Sort and Load buttons to the left of the
 * playlist, the next song named in the title row with its slot outlined, and alt-click to play
 * a disc next. JukeboxScreen overrides none of these methods, so they are added here as
 * overrides that call through to the inherited ones.
 */
@Mixin(JukeboxScreen.class)
public abstract class JukeboxScreenMixin extends ContainerScreen {
	private static final int UNLUCKY$BUTTON_W = 50;
	private static final int UNLUCKY$ACCENT = 0xFF43D96B;

	@Shadow
	@Final
	private JukeboxMenu jukeboxMenu;

	private JukeboxScreenMixin(ChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
	}

	private static JukeboxControls unlucky$controls() {
		return UnluckyClient.INSTANCE.modules.get(JukeboxControls.class);
	}

	@Override
	protected void init() {
		super.init();
		JukeboxControls controls = unlucky$controls();
		if (!controls.isEnabled() || !controls.buttons.get()) {
			return;
		}
		int x = this.leftPos - UNLUCKY$BUTTON_W - 4;
		this.addRenderableWidget(Button.builder(Component.literal("Shuffle"), b -> controls.shuffle(jukeboxMenu))
				.bounds(x, this.topPos, UNLUCKY$BUTTON_W, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("Sort"), b -> controls.sort(jukeboxMenu))
				.bounds(x, this.topPos + 24, UNLUCKY$BUTTON_W, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("Load"), b -> controls.load(jukeboxMenu))
				.bounds(x, this.topPos + 48, UNLUCKY$BUTTON_W, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		JukeboxControls controls = unlucky$controls();
		if (!controls.isEnabled() || !controls.upNext.get()) {
			return;
		}
		OptionalInt next = jukeboxMenu.getPlayingNextPos();
		if (next.isEmpty() || next.getAsInt() >= JukeboxControls.PLAYLIST_SLOTS) {
			return;
		}
		Slot slot = jukeboxMenu.getSlot(next.getAsInt());
		graphics.outline(this.leftPos + slot.x - 1, this.topPos + slot.y - 1, 18, 18, UNLUCKY$ACCENT);
		String song = JukeboxControls.songName(slot.getItem());
		if (song == null) {
			return;
		}
		int room = this.imageWidth - 16 - this.font.width(this.title) - 8;
		String text = this.font.plainSubstrByWidth("Next: " + song, Math.max(0, room));
		graphics.text(this.font, text, this.leftPos + this.imageWidth - 8 - this.font.width(text), this.topPos + 6,
				0xFF2E7D46, false);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.isLeftMouse() && event.hasAltDown()) {
			SlotWidget hovered = this.getHoveredSlot();
			if (hovered != null && unlucky$controls().playNext(jukeboxMenu, hovered.slot().index)) {
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
