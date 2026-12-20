package unlucky.utility.client.module.modules.misc;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;
import unlucky.utility.client.util.ChatUtil;
import unlucky.utility.client.util.FriendManager;
import unlucky.utility.client.util.PingSound;

/**
 * Alerts for the things worth looking up from the fight for: a player coming into (or leaving)
 * visual range, a totem popping, a piece of your armour or the tool in your hand
 * wearing thin, an enemy's armour about to break.
 *
 * <p>Toasts go through the client's own {@code NotificationManager}, the same achievement-style
 * popups module toggles and Friends use, so colour and sound follow the HUD settings.
 *
 * <p>Totem pops are counted by {@code SessionTracker} either way. With "Totem pops" on, this
 * module announces them and the PopCounter widget's own "Announce pops" toast stands down, so
 * one pop never shows up twice.
 *
 * <p>"Visual range" is the server's entity tracking range: a player is in it from the moment
 * the server starts sending them to us. The players already there when you join or change
 * dimension are taken as known, so a world join does not read out the whole server.
 */
public class Notifier extends Module {
	public final ModeSetting output = add(new ModeSetting("Output", "Where alerts go", "Toast",
			"Toast", "Chat", "Both"));
	public final BooleanSetting visualRange = add(new BooleanSetting("Visual range",
			"Players entering or leaving render distance", true));
	public final BooleanSetting leaving = add(new BooleanSetting("Leaving",
			"Also announce players leaving range", true), visualRange::get);
	public final BooleanSetting friends = add(new BooleanSetting("Friends",
			"Include friends in visual range alerts", true), visualRange::get);
	public final BooleanSetting pops = add(new BooleanSetting("Totem pops",
			"Announce every totem pop (the PopCounter toast stands down)", true));
	public final BooleanSetting lowArmor = add(new BooleanSetting("Low armor",
			"Warn when a worn piece drops below the threshold", true));
	public final NumberSetting armorThreshold = add(new NumberSetting("Armor threshold",
			"Durability percent that counts as low", 20, 1, 50, 1), this::watchesDurability);
	public final BooleanSetting heldItems = add(new BooleanSetting("Held items",
			"Also warn for the tool or weapon in either hand", true));
	public final BooleanSetting enemyArmor = add(new BooleanSetting("Enemy armor",
			"Announce when a nearby player's armor piece drops below the threshold", false));
	public final NumberSetting criticalThreshold = add(new NumberSetting("Critical threshold",
			"A second, louder warning for your own gear at this percent; 0 turns it off",
			5, 0, 20, 1), () -> lowArmor.get() || heldItems.get());
	public final ModeSetting criticalSound = add(new ModeSetting("Critical sound",
			"Sound played with the critical warning", "Bell", "None", "Pling", "Bell", "Orb", "Chime"),
			() -> (lowArmor.get() || heldItems.get()) && criticalThreshold.getInt() > 0);

	private static final EquipmentSlot[] ARMOR = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
	/** Percent above the threshold a piece must be mended back to before it can warn again. */
	private static final int REARM_MARGIN = 5;

	/** Players in range last tick, by UUID, with the name to announce them by once they leave. */
	private final Map<UUID, String> inRange = new HashMap<>();
	/** How close another player must be for their armor to be worth announcing. */
	private static final double ENEMY_RANGE_SQR = 16.0 * 16.0;

	private final Set<EquipmentSlot> warned = EnumSet.noneOf(EquipmentSlot.class);
	private final Set<EquipmentSlot> critical = EnumSet.noneOf(EquipmentSlot.class);
	/**
	 * Held items are remembered by item type, not by hand: scrolling the hotbar away from a worn
	 * pickaxe and back must not read as a new warning every time.
	 */
	private final Set<Item> warnedHeld = new HashSet<>();
	private final Set<Item> criticalHeld = new HashSet<>();
	/** Other players' pieces already announced, as uuid + slot. */
	private final Set<String> warnedEnemy = new HashSet<>();
	private ClientLevel lastLevel;

	public Notifier() {
		super("Notifier", "Alerts for visual range, totem pops and low durability", Category.MISC,
				ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onEnable() {
		inRange.clear();
		clearDurability();
		lastLevel = null;
	}

	private void clearDurability() {
		warned.clear();
		critical.clear();
		warnedHeld.clear();
		criticalHeld.clear();
		warnedEnemy.clear();
	}

	private boolean watchesDurability() {
		return lowArmor.get() || heldItems.get() || enemyArmor.get();
	}

	@Override
	public void onTick() {
		LocalPlayer player = mc().player;
		ClientLevel level = mc().level;
		if (player == null || level == null) {
			inRange.clear();
			lastLevel = null;
			return;
		}
		boolean fresh = level != lastLevel;
		lastLevel = level;
		if (visualRange.get()) {
			trackRange(player, level, fresh);
		} else {
			inRange.clear();
		}
		if (fresh) {
			clearDurability();
		}
		if (lowArmor.get()) {
			checkArmor(player);
		}
		if (heldItems.get()) {
			checkHeld(player.getMainHandItem());
			checkHeld(player.getOffhandItem());
		}
		if (enemyArmor.get()) {
			checkEnemies(player, level);
		} else {
			warnedEnemy.clear();
		}
	}

	private void trackRange(LocalPlayer player, ClientLevel level, boolean fresh) {
		if (fresh) {
			inRange.clear();
		}
		Map<UUID, String> now = new HashMap<>();
		for (Player other : level.players()) {
			if (other != player) {
				now.put(other.getUUID(), other.getName().getString());
			}
		}
		if (!fresh) {
			for (Map.Entry<UUID, String> entry : now.entrySet()) {
				if (!inRange.containsKey(entry.getKey()) && announces(entry.getKey())) {
					notify("Visual range", label(entry.getKey(), entry.getValue()) + " entered",
							new ItemStack(Items.ENDER_EYE));
				}
			}
			if (leaving.get()) {
				for (Map.Entry<UUID, String> entry : inRange.entrySet()) {
					if (!now.containsKey(entry.getKey()) && announces(entry.getKey())) {
						notify("Visual range", label(entry.getKey(), entry.getValue()) + " left",
								new ItemStack(Items.ENDER_PEARL));
					}
				}
			}
		}
		inRange.clear();
		inRange.putAll(now);
	}

	private boolean announces(UUID uuid) {
		return friends.get() || !FriendManager.isFriend(uuid);
	}

	private static String label(UUID uuid, String name) {
		return FriendManager.isFriend(uuid) ? name + " (friend)" : name;
	}

	private void checkArmor(LocalPlayer player) {
		for (EquipmentSlot slot : ARMOR) {
			checkOwn(player.getItemBySlot(slot), slot, warned, critical, "Low armor");
		}
	}

	private void checkHeld(ItemStack stack) {
		checkOwn(stack, stack.getItem(), warnedHeld, criticalHeld, "Low durability");
	}

	/**
	 * One of your own pieces, warned once per stage: low, then critical. A stage re-arms only
	 * once the piece has been mended a margin above it, so hovering on the line stays quiet.
	 */
	private <K> void checkOwn(ItemStack stack, K key, Set<K> warnedSet, Set<K> criticalSet,
			String header) {
		if (!stack.isDamageableItem()) {
			// an empty armor slot forgets its piece; a held item type is only forgotten by mending
			if (key instanceof EquipmentSlot) {
				warnedSet.remove(key);
				criticalSet.remove(key);
			}
			return;
		}
		int percent = percent(stack);
		int low = armorThreshold.getInt();
		int crit = Math.min(criticalThreshold.getInt(), low);
		if (crit > 0 && percent <= crit) {
			// going straight to critical counts as the low warning too
			warnedSet.add(key);
			if (criticalSet.add(key)) {
				notify("Critical durability",
						stack.getHoverName().getString() + " at " + percent + "%", stack.copyWithCount(1));
				if (!criticalSound.is("None")) {
					PingSound.play(criticalSound.get(), 0.6f);
				}
			}
		} else if (percent > crit + REARM_MARGIN) {
			criticalSet.remove(key);
		}
		if (percent <= low) {
			if (warnedSet.add(key)) {
				notify(header, stack.getHoverName().getString() + " at " + percent + "%",
						stack.copyWithCount(1));
			}
		} else if (percent > low + REARM_MARGIN) {
			warnedSet.remove(key);
		}
	}

	private void checkEnemies(LocalPlayer player, ClientLevel level) {
		int threshold = armorThreshold.getInt();
		Set<String> present = new HashSet<>();
		for (Player other : level.players()) {
			if (other == player || FriendManager.isFriend(other.getUUID())) {
				continue;
			}
			boolean near = other.distanceToSqr(player) <= ENEMY_RANGE_SQR;
			for (EquipmentSlot slot : ARMOR) {
				String key = other.getUUID() + ":" + slot.getName();
				ItemStack stack = other.getItemBySlot(slot);
				if (!stack.isDamageableItem()) {
					continue;
				}
				int percent = percent(stack);
				if (percent <= threshold) {
					if (warnedEnemy.contains(key)) {
						present.add(key);
					} else if (near) {
						present.add(key);
						notify("Enemy armor", other.getName().getString() + "'s "
								+ stack.getHoverName().getString() + " at " + percent + "%",
								stack.copyWithCount(1));
					}
				} else if (percent <= threshold + REARM_MARGIN && warnedEnemy.contains(key)) {
					present.add(key);
				}
			}
		}
		// whatever was not re-confirmed this tick is mended, swapped out or gone: forget it
		warnedEnemy.clear();
		warnedEnemy.addAll(present);
	}

	private static int percent(ItemStack stack) {
		return (stack.getMaxDamage() - stack.getDamageValue()) * 100 / stack.getMaxDamage();
	}

	/**
	 * SessionTracker, on every totem pop.
	 *
	 * @return whether the pop was announced here, so the PopCounter toast can skip it
	 */
	public boolean onPop(LivingEntity entity, int count) {
		if (!isEnabled() || !pops.get()) {
			return false;
		}
		String who = entity == mc().player ? "You" : entity.getDisplayName().getString();
		notify("Totem", who + " popped (" + count + ")", new ItemStack(Items.TOTEM_OF_UNDYING));
		return true;
	}

	private void notify(String header, String text, ItemStack icon) {
		if (!output.is("Chat")) {
			UnluckyClient.INSTANCE.notifications.add(header, text, icon);
		}
		if (!output.is("Toast")) {
			ChatUtil.info("§7" + header + ": §f" + text);
		}
	}
}
