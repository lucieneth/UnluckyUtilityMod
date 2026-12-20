package unlucky.utility.client.module.modules.player;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Frostbite;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.module.modules.combat.ElytraMace;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ChatUtil;
import unlucky.utility.client.util.EquipmentScorer;
import unlucky.utility.client.util.FreezeUtil;
import unlucky.utility.client.util.InventoryActionCoordinator;

/**
 * Counters 26.4's cold: the Freezing effect, powder snow, and the Frostbite that causes most of it.
 *
 * <p><b>One leather piece is the whole cure.</b> Vanilla checks every armour slot for
 * {@code #freeze_immune_wearables} and stops freezing if any one matches. So this swaps in a
 * single piece, in the slot where it costs the least protection: an empty slot first, then
 * the slot whose current piece scores lowest. With "Swap back" on, the old piece goes back
 * once nothing has been freezing you for a while.
 *
 * <p>While a leather piece is held on, AutoArmor leaves that slot alone; otherwise the two
 * modules would trade it back and forth every tick.
 *
 * <p>Frostbite alerts fire once per Frostbite when it comes into its throwing range (16
 * blocks). Its melee hit gives Freezing for 3 seconds, and its ice balls hurt more the faster
 * they fly.
 */
public class FreezeGuard extends Module {
	private static final int ARMOUR_MENU_BASE = 5;
	private static final EquipmentSlot[] SLOTS = {
			EquipmentSlot.FEET, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.CHEST
	};
	private static final double FROSTBITE_RANGE = 16.0;

	public final BooleanSetting autoLeather = add(new BooleanSetting("Auto leather",
			"Put on one leather piece while something is freezing you", true));
	public final ModeSetting trigger = add(new ModeSetting("Trigger",
			"Freezing only, or also as soon as a Frostbite is near", "Freezing",
			"Freezing", "Frostbite near"), autoLeather::get);
	public final BooleanSetting swapBack = add(new BooleanSetting("Swap back",
			"Put the old piece back once you have stopped freezing", true), autoLeather::get);
	public final NumberSetting swapBackDelay = add(new NumberSetting("Swap back delay",
			"Seconds without freezing before the old piece goes back", 3, 0, 30, 1),
			() -> autoLeather.get() && swapBack.get());
	public final BooleanSetting frostbiteAlerts = add(new BooleanSetting("Frostbite alerts",
			"Warn when a Frostbite comes within throwing range", true));
	public final ModeSetting output = add(new ModeSetting("Alert with",
			"Toast, chat line, or both", "Toast", "Toast", "Chat", "Both"), frostbiteAlerts::get);

	/** The armour slot we put leather into, or null when we hold none. */
	private EquipmentSlot heldSlot;
	/** The bag slot the replaced piece went to, and what it was, for the swap back. */
	private int returnMenuSlot = -1;
	private Item returnItem;
	private int calmTicks;
	private final Set<Integer> alerted = new HashSet<>();

	public FreezeGuard() {
		super("FreezeGuard", "Auto leather against freezing, and Frostbite alerts", Category.PLAYER,
				ServerVisibility.SERVER_OBSERVABLE);
	}

	@Override
	protected void onDisable() {
		heldSlot = null;
		returnMenuSlot = -1;
		returnItem = null;
		alerted.clear();
		InventoryActionCoordinator.release(this);
	}

	@Override
	protected void onPanic() {
		onDisable();
	}

	/** AutoArmor asks this before touching a slot, so it does not undo the leather. */
	public boolean holdsSlot(EquipmentSlot slot) {
		return isEnabled() && heldSlot == slot;
	}

	@Override
	public void onTick() {
		LocalPlayer player = mc().player;
		if (player == null || mc().level == null || player.isSpectator()) {
			onDisable();
			return;
		}
		boolean frostbiteNear = scanFrostbites(player);
		if (autoLeather.get()) {
			boolean threat = FreezeUtil.freezing(player)
					|| (trigger.is("Frostbite near") && frostbiteNear);
			tickLeather(player, threat);
		}
	}

	// ── leather ───────────────────────────────────────────────────────────────

	private void tickLeather(LocalPlayer player, boolean threat) {
		if (heldSlot != null && !player.getItemBySlot(heldSlot).is(ItemTags.FREEZE_IMMUNE_WEARABLES)) {
			// Taken off by hand or by something else: it is not ours to manage any more.
			heldSlot = null;
			returnMenuSlot = -1;
		}
		if (threat) {
			calmTicks = 0;
			if (!FreezeUtil.immune(player) && canClick(player)) {
				equipLeather(player);
			}
			return;
		}
		if (heldSlot == null) {
			return;
		}
		calmTicks++;
		if (swapBack.get() && calmTicks >= swapBackDelay.getInt() * 20 && canClick(player)) {
			restore(player);
		} else if (!swapBack.get()) {
			heldSlot = null; // keep wearing it, and let AutoArmor decide from here
		}
	}

	private boolean canClick(LocalPlayer player) {
		return player.containerMenu == player.inventoryMenu;
	}

	private void equipLeather(LocalPlayer player) {
		AbstractContainerMenu menu = player.inventoryMenu;
		EquipmentSlot bestSlot = null;
		int bestMenuSlot = -1;
		float bestCost = Float.MAX_VALUE;
		int last = Math.min(44, menu.slots.size() - 1);
		for (int index = 9; index <= last; index++) {
			ItemStack stack = menu.getSlot(index).getItem();
			if (stack.isEmpty() || !stack.is(ItemTags.FREEZE_IMMUNE_WEARABLES)) {
				continue;
			}
			var equippable = stack.get(DataComponents.EQUIPPABLE);
			if (equippable == null) {
				continue; // horse armour is in the tag but not something you can wear
			}
			EquipmentSlot slot = equippable.slot();
			if (!swappable(player, slot)) {
				continue;
			}
			ItemStack worn = player.getItemBySlot(slot);
			float cost = worn.isEmpty() ? -1.0f
					: EquipmentScorer.score(worn, slot, EquipmentScorer.Preferences.DEFAULT);
			if (cost < bestCost) {
				bestCost = cost;
				bestSlot = slot;
				bestMenuSlot = index;
			}
		}
		if (bestSlot == null) {
			return;
		}
		if (!InventoryActionCoordinator.acquire(this, InventoryActionCoordinator.PRIORITY_SAFETY)) {
			return;
		}
		ItemStack replaced = player.getItemBySlot(bestSlot).copy();
		boolean done = InventoryActionCoordinator.pickupMove(this, menu, bestMenuSlot, armourMenuSlot(bestSlot));
		InventoryActionCoordinator.release(this);
		if (done) {
			heldSlot = bestSlot;
			returnMenuSlot = replaced.isEmpty() ? -1 : bestMenuSlot;
			returnItem = replaced.isEmpty() ? null : replaced.getItem();
			calmTicks = 0;
		}
	}

	private boolean swappable(LocalPlayer player, EquipmentSlot slot) {
		ItemStack worn = player.getItemBySlot(slot);
		if (!worn.isEmpty() && EquipmentScorer.bound(worn)) {
			return false;
		}
		if (slot == EquipmentSlot.CHEST) {
			// Never pull wings off mid-flight, or the chest piece ElytraMace is about to swap.
			if (worn.is(Items.ELYTRA) && (player.isFallFlying() || !player.onGround())) {
				return false;
			}
			if (UnluckyClient.INSTANCE.modules.get(ElytraMace.class).guardsChestSlot()) {
				return false;
			}
		}
		return true;
	}

	private void restore(LocalPlayer player) {
		AbstractContainerMenu menu = player.inventoryMenu;
		EquipmentSlot slot = heldSlot;
		boolean ok = returnMenuSlot >= 0 && returnItem != null
				&& menu.getSlot(returnMenuSlot).getItem().is(returnItem);
		if (!ok) {
			// The old piece moved or there was none; keep the leather on.
			heldSlot = null;
			returnMenuSlot = -1;
			return;
		}
		if (!InventoryActionCoordinator.acquire(this, InventoryActionCoordinator.PRIORITY_EQUIPMENT)) {
			return;
		}
		boolean done = InventoryActionCoordinator.pickupMove(this, menu, returnMenuSlot, armourMenuSlot(slot));
		InventoryActionCoordinator.release(this);
		if (done) {
			heldSlot = null;
			returnMenuSlot = -1;
			returnItem = null;
		}
	}

	private static int armourMenuSlot(EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> ARMOUR_MENU_BASE;
			case CHEST -> ARMOUR_MENU_BASE + 1;
			case LEGS -> ARMOUR_MENU_BASE + 2;
			default -> ARMOUR_MENU_BASE + 3;
		};
	}

	// ── frostbite alerts ──────────────────────────────────────────────────────

	/** Alerts on new Frostbites in range; returns whether any is in range now. */
	private boolean scanFrostbites(LocalPlayer player) {
		boolean any = false;
		Set<Integer> inRange = new HashSet<>();
		for (Entity entity : mc().level.entitiesForRendering()) {
			if (!(entity instanceof Frostbite frostbite) || !frostbite.isAlive()
					|| frostbite.distanceTo(player) > FROSTBITE_RANGE) {
				continue;
			}
			any = true;
			inRange.add(frostbite.getId());
			if (frostbiteAlerts.get() && alerted.add(frostbite.getId())) {
				alert("Frostbite " + Math.round(frostbite.distanceTo(player)) + " blocks away");
			}
		}
		// Forget the ones that left, so one coming back alerts again.
		alerted.retainAll(inRange);
		return any;
	}

	private void alert(String text) {
		if (!output.is("Chat")) {
			UnluckyClient.INSTANCE.notifications.add("FreezeGuard", text, new ItemStack(Items.ICE_BALL));
		}
		if (!output.is("Toast")) {
			ChatUtil.info("§bFreezeGuard: §f" + text);
		}
	}
}
