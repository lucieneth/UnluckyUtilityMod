package unlucky.utility.client.module.modules.misc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.JukeboxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxPlayable;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.util.InventoryActionCoordinator;

/**
 * Controls for 26.4's playlist jukebox, the 27-slot menu a jukebox opens in playlist mode.
 *
 * <p>The server plays the discs in slot order, starting after the one that is playing, so
 * everything here works by rearranging slots: Shuffle and Sort reorder the discs, Load moves
 * every disc from your inventory in, and alt-clicking a disc moves it into the slot that plays
 * next. The screen side (buttons, the "up next" line and the slot highlight) is
 * {@code JukeboxScreenMixin}.
 */
public class JukeboxControls extends Module {
	/** The jukebox's own slots: the 27 before the player inventory. */
	public static final int PLAYLIST_SLOTS = 27;

	public final BooleanSetting buttons = add(new BooleanSetting("Buttons",
			"Shuffle, Sort and Load buttons beside the jukebox menu", true));
	public final BooleanSetting upNext = add(new BooleanSetting("Up next",
			"Name the next song above the playlist and outline its slot", true));
	public final BooleanSetting altClick = add(new BooleanSetting("Alt-click plays next",
			"Alt-click a disc to move it into the slot that plays next", true));

	public JukeboxControls() {
		super("JukeboxControls", "Shuffle, sort and queue songs in 26.4's jukebox playlist", Category.MISC,
				ServerVisibility.SERVER_OBSERVABLE);
	}

	/** The song a stack plays, or null when it is not a disc. */
	public static String songName(ItemStack stack) {
		JukeboxPlayable playable = stack.get(DataComponents.JUKEBOX_PLAYABLE);
		return playable == null ? null : playable.song().value().description().getString();
	}

	/** Puts the discs in random order. */
	public void shuffle(JukeboxMenu menu) {
		List<Integer> discs = discSlots(menu);
		Collections.shuffle(discs);
		arrange(menu, discs);
	}

	/** Puts the discs in song-name order, packed from the first slot. */
	public void sort(JukeboxMenu menu) {
		List<Integer> discs = discSlots(menu);
		discs.sort(Comparator.comparing(i -> songName(menu.getSlot(i).getItem()), String.CASE_INSENSITIVE_ORDER));
		arrange(menu, discs);
	}

	/** Shift-clicks every disc in your inventory into the playlist. */
	public void load(JukeboxMenu menu) {
		if (!InventoryActionCoordinator.acquire(this, InventoryActionCoordinator.PRIORITY_MANUAL)) {
			return;
		}
		for (int i = PLAYLIST_SLOTS; i < menu.slots.size(); i++) {
			Slot slot = menu.getSlot(i);
			if (slot.container instanceof Inventory && songName(slot.getItem()) != null) {
				InventoryActionCoordinator.quickMove(this, menu, i);
			}
		}
		InventoryActionCoordinator.release(this);
	}

	/** Moves the disc in {@code slot} to the slot that plays next. True when the click was ours. */
	public boolean playNext(JukeboxMenu menu, int slot) {
		if (!isEnabled() || !altClick.get() || slot < 0 || slot >= PLAYLIST_SLOTS
				|| menu.getSlot(slot).getItem().isEmpty()) {
			return false;
		}
		OptionalInt next = menu.getPlayingNextPos();
		if (next.isEmpty() || next.getAsInt() == slot) {
			return true;
		}
		if (InventoryActionCoordinator.acquire(this, InventoryActionCoordinator.PRIORITY_MANUAL)) {
			swap(menu, slot, next.getAsInt());
			InventoryActionCoordinator.release(this);
		}
		return true;
	}

	private static List<Integer> discSlots(JukeboxMenu menu) {
		List<Integer> discs = new ArrayList<>();
		for (int i = 0; i < PLAYLIST_SLOTS; i++) {
			if (songName(menu.getSlot(i).getItem()) != null) {
				discs.add(i);
			}
		}
		return discs;
	}

	/**
	 * Swaps slots until slot t holds the disc that started in {@code order.get(t)}. Where each
	 * disc is now is tracked by its starting slot rather than by stack, since the client copies
	 * stacks as it predicts clicks. At most one swap per slot.
	 */
	private void arrange(JukeboxMenu menu, List<Integer> order) {
		if (order.size() < 2 || !menu.getCarried().isEmpty()
				|| !InventoryActionCoordinator.acquire(this, InventoryActionCoordinator.PRIORITY_MANUAL)) {
			return;
		}
		int[] origin = new int[PLAYLIST_SLOTS];
		for (int i = 0; i < PLAYLIST_SLOTS; i++) {
			origin[i] = i;
		}
		for (int target = 0; target < order.size(); target++) {
			int from = -1;
			for (int i = target; i < PLAYLIST_SLOTS; i++) {
				if (origin[i] == order.get(target)) {
					from = i;
					break;
				}
			}
			if (from != target) {
				if (from < 0 || !swap(menu, from, target)) {
					break;
				}
				int moved = origin[from];
				origin[from] = origin[target];
				origin[target] = moved;
			}
		}
		InventoryActionCoordinator.release(this);
	}

	/**
	 * Swaps two playlist slots through the cursor; either may be empty. Discs do not stack, so
	 * pickupMove's three clicks (lift a, swap with b, drop b's disc into a) are a full swap.
	 */
	private boolean swap(JukeboxMenu menu, int a, int b) {
		return menu.getCarried().isEmpty() && InventoryActionCoordinator.pickupMove(this, menu, a, b);
	}
}
