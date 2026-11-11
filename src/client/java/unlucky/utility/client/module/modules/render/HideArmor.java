package unlucky.utility.client.module.modules.render;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import unlucky.utility.client.module.Category;
import unlucky.utility.client.module.Module;
import unlucky.utility.client.module.ServerVisibility;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.ModeSetting;
import unlucky.utility.client.settings.NumberSetting;

/**
 * Hides worn armour on players, either always or only while they are out of combat.
 *
 * <p><b>Combat</b> is "took damage recently" — read from {@code hurtTime}, which the client
 * sets from the hurt animation for every player it can see, so it works the same for you and
 * for everyone else — plus, for you only, "attacked something recently".
 *
 * <p><b>The fade</b> is a per-player visibility value eased toward its target every frame and
 * carried on the render state ({@code AvatarRendererMixin}). Fully visible is the untouched
 * vanilla draw and fully hidden skips the piece; only in between does the armour switch to a
 * translucent render type ({@code EquipmentLayerRendererMixin}). Mid-fade the enchant glint and
 * trims are left out, because their render types cannot be faded.
 *
 * <p><b>Invisible players always show their armour</b> — hiding it would make them vanish.
 */
public class HideArmor extends Module {
	/** Entries for players not rendered for this long are dropped. */
	private static final long FORGET_MS = 30_000L;

	public final ModeSetting mode = add(new ModeSetting("Mode",
			"Always hides armour; Out of combat shows it again while a player is fighting",
			"Out of combat", "Always", "Out of combat"));
	public final ModeSetting targets = add(new ModeSetting("Targets",
			"Whose armour gets hidden", "Self only", "Self only", "All players"));
	public final NumberSetting combatTimeout = add(new NumberSetting("Combat timeout",
			"Seconds armour stays visible after the last hit", 4.0, 0.5, 15.0, 0.5),
			() -> mode.is("Out of combat"));
	public final BooleanSetting onAttack = add(new BooleanSetting("Show when attacking",
			"Your own attacks count as combat too, not only damage you take", true),
			() -> mode.is("Out of combat"));
	public final BooleanSetting fade = add(new BooleanSetting("Fade",
			"Fade the armour in and out instead of switching it instantly", true));
	public final NumberSetting fadeTime = add(new NumberSetting("Fade time",
			"Seconds a full fade takes", 0.75, 0.1, 3.0, 0.05), fade::get);

	public final BooleanSetting helmet = add(new BooleanSetting("Helmet", "Hide helmets", true));
	public final BooleanSetting chestplate = add(new BooleanSetting("Chestplate",
			"Hide chestplates", true));
	public final BooleanSetting leggings = add(new BooleanSetting("Leggings", "Hide leggings", true));
	public final BooleanSetting boots = add(new BooleanSetting("Boots", "Hide boots", true));

	/** Per-player state, keyed by entity id. Render thread only. */
	private final Map<Integer, Track> tracks = new HashMap<>();
	private long lastLocalAttack = Long.MIN_VALUE / 2;

	private static final class Track {
		float visibility = 1.0f;
		long lastCombat = Long.MIN_VALUE / 2;
		long lastUpdateNanos = System.nanoTime();
		long lastSeen = System.currentTimeMillis();
	}

	public HideArmor() {
		super("HideArmor", "Hides player armour, always or outside combat", Category.RENDER,
				ServerVisibility.CLIENT_ONLY);
	}

	@Override
	protected void onDisable() {
		tracks.clear();
	}

	@Override
	public void onTick() {
		long now = System.currentTimeMillis();
		Iterator<Track> it = tracks.values().iterator();
		while (it.hasNext()) {
			if (now - it.next().lastSeen > FORGET_MS) {
				it.remove();
			}
		}
	}

	/** Called for every attack the local player sends. */
	public void onLocalAttack() {
		lastLocalAttack = System.currentTimeMillis();
	}

	/**
	 * How visible {@code player}'s armour is this frame, 1 = vanilla, 0 = hidden.
	 * Called once per render-state extraction.
	 */
	public float armorVisibility(Player player) {
		if (!isEnabled() || player.isInvisible()) {
			return 1.0f;
		}
		boolean self = player == Minecraft.getInstance().player;
		if (!self && targets.is("Self only")) {
			return 1.0f;
		}

		long now = System.currentTimeMillis();
		Track track = tracks.computeIfAbsent(player.getId(), id -> new Track());
		track.lastSeen = now;

		if (player.hurtTime > 0) {
			track.lastCombat = now;
		}
		long lastCombat = track.lastCombat;
		if (self && onAttack.get()) {
			lastCombat = Math.max(lastCombat, lastLocalAttack);
		}
		boolean show = mode.is("Out of combat")
				&& now - lastCombat < (long) (combatTimeout.get() * 1000.0);
		float target = show ? 1.0f : 0.0f;

		long nanos = System.nanoTime();
		float dt = (nanos - track.lastUpdateNanos) / 1.0e9f;
		track.lastUpdateNanos = nanos;
		if (!fade.get()) {
			track.visibility = target;
		} else {
			float step = dt / Math.max(0.01f, fadeTime.getFloat());
			track.visibility = track.visibility < target
					? Math.min(target, track.visibility + step)
					: Math.max(target, track.visibility - step);
		}
		// smoothstep so the fade eases in and out rather than moving linearly
		float v = track.visibility;
		return v * v * (3.0f - 2.0f * v);
	}

	/** Whether this slot is one the user wants hidden at all. */
	public boolean hidesSlot(EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> helmet.get();
			case CHEST -> chestplate.get();
			case LEGS -> leggings.get();
			case FEET -> boots.get();
			default -> false;
		};
	}
}
