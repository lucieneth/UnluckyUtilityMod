package unlucky.utility.client.module;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import unlucky.utility.client.UnluckyClient;
import unlucky.utility.client.settings.BooleanSetting;
import unlucky.utility.client.settings.KeybindSetting;
import unlucky.utility.client.settings.Setting;
import unlucky.utility.client.util.Keys;

public abstract class Module {
	private final String name;
	private final String description;
	private final Category category;
	private final ServerVisibility visibility;
	private final List<Setting<?>> settings = new ArrayList<>();
	private final BooleanSetting hidden = new BooleanSetting("Hidden",
			"Run without showing up in the ArrayList.", false);
	private boolean enabled;
	private final KeybindSetting keyBind;
	private boolean favorite;

	protected Module(String name, String description, Category category, ServerVisibility visibility) {
		this(name, description, category, visibility, Keys.NONE);
	}

	protected Module(String name, String description, Category category, ServerVisibility visibility,
			int defaultKey) {
		this.name = name;
		this.description = description;
		this.category = category;
		this.visibility = visibility;
		this.keyBind = new KeybindSetting("Bind", "Module hotkey", defaultKey);
	}

	protected static Minecraft mc() {
		return Minecraft.getInstance();
	}

	protected <T extends Setting<?>> T add(T setting) {
		settings.add(setting);
		return setting;
	}

	/**
	 * Adds a setting that only shows while {@code condition} holds — typically
	 * {@code () -> mode.is("Something")}, so a mode switch hides the rows that don't
	 * apply to it. The condition runs every frame the row would be drawn, and it can
	 * safely read other settings of this module: it isn't evaluated during field
	 * initialisation. Hiding is cosmetic only, see {@link Setting#showWhen}.
	 */
	protected <T extends Setting<?>> T add(T setting, java.util.function.BooleanSupplier condition) {
		setting.showWhen(condition);
		return add(setting);
	}

	/**
	 * The standard "Pause on AutoEat" switch, so every module that has one words it, defaults
	 * it and behaves it identically.
	 *
	 * <p>Eating is unusually invasive for something so mundane: AutoEat picks a hotbar slot
	 * and then <em>holds the use key down</em> until you are full. Anything else that chooses
	 * slots or right-clicks is therefore fighting it for the same two controls — the printer
	 * equipping a block, AutoBrew moving a bottle, BlockAirPlace reading the very key AutoEat
	 * is holding. Standing down for a second and a half is always the better trade.
	 */
	protected BooleanSetting addPauseOnEat() {
		return add(new BooleanSetting("Pause on AutoEat",
				"Stand down while AutoEat is eating. It takes over your hotbar and holds the "
						+ "use key, so anything that also picks slots or right-clicks will "
						+ "fight it for them.", true));
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public Category getCategory() {
		return category;
	}

	/** What the server can see of this module in principle — see {@link ServerVisibility}. */
	public final ServerVisibility getVisibility() {
		return visibility;
	}

	/**
	 * What the server can see of this module <em>right now</em>. Panic Minimal's actual test.
	 *
	 * <p>Only {@link ServerVisibility#CONDITIONAL} modules override this, and they all must:
	 * the default answers from the declared visibility, so a conditional module that forgets
	 * reads as permanently observable — safe, but pointless, which is why
	 * {@code ModuleSmokeTest} refuses to let one ship.
	 */
	public boolean isServerObservableNow() {
		return visibility != ServerVisibility.CLIENT_ONLY;
	}

	public List<Setting<?>> getSettings() {
		return settings;
	}

	/**
	 * Whether this module stays off the ArrayList until the user says otherwise.
	 *
	 * <p>For the modules that are effectively always on, or that have no moment-to-moment state
	 * worth reporting. The ArrayList answers "what is running right now"; a permanent fixture
	 * like Theme or a passive one like NBTTooltip only costs a line and tells you nothing, and
	 * with enough of them the list stops being scannable at a glance.
	 *
	 * <p>A default, not a lock — the Hidden checkbox is still there and still saved, so anyone
	 * who wants the line back just ticks it off.
	 */
	protected boolean hiddenByDefault() {
		return false;
	}

	/**
	 * Appended by {@link ModuleManager#register} rather than by this constructor, so it
	 * lands <i>after</i> the module's own settings instead of jumping the queue in front
	 * of them — subclass fields are only added once the subclass constructor has run.
	 *
	 * <p>Which is also why {@link #hiddenByDefault()} is applied here and not in the field
	 * initialiser: calling an overridable method from one would run it before the subclass
	 * constructor had finished, and read whatever the subclass had not set yet.
	 */
	void registerHiddenSetting() {
		hidden.set(hiddenByDefault());
		add(hidden);
	}

	/** Enabled but kept off the ArrayList. Affects display only; the module still runs. */
	public boolean isHidden() {
		return hidden.get();
	}

	public boolean isEnabled() {
		return enabled;
	}

	public int getKeyBind() {
		return keyBind.get();
	}

	public void setKeyBind(int keyBind) {
		this.keyBind.set(keyBind);
	}

	public KeybindSetting bindSetting() { return keyBind; }
	public boolean isFavorite() { return favorite; }
	public void setFavorite(boolean favorite) { this.favorite = favorite; }

	public boolean modified() {
		if (keyBind.modified()) return true;
		for (Setting<?> setting : settings) {
			if (setting.editable() && setting.modified()) return true;
		}
		return false;
	}

	/** Reset preferences without starting, stopping or triggering the module. */
	public void resetSettings() {
		keyBind.reset();
		for (Setting<?> setting : settings) {
			if (setting.editable()) setting.reset();
		}
	}

	public void toggle() {
		if (!isToggleable()) {
			return;
		}
		setEnabled(!enabled);
	}

	/** False for client infrastructure modules that must keep running. */
	public boolean isToggleable() {
		return true;
	}

	/**
	 * What the enabled row reads. Overridden by modules whose row is an action rather than a
	 * state, where "Enabled" would describe the checkbox instead of what clicking it does.
	 */
	public String rowLabel() {
		return isToggleable() ? "Enabled" : "Always enabled";
	}

	/**
	 * Whether the enabled state is worth saving.
	 *
	 * <p>False for modules whose "off" is the aftermath of an action rather than a preference —
	 * Panic spends itself when it fires, and restoring that hours later would silently start the
	 * session disarmed. Settings and binds still persist either way; only the checkbox resets.
	 */
	public boolean persistsEnabled() {
		return true;
	}

	public void setEnabled(boolean enabled) {
		if (!enabled && !isToggleable()) {
			return;
		}
		if (this.enabled == enabled) {
			return;
		}
		this.enabled = enabled;
		if (enabled) {
			onEnable();
		} else {
			onDisable();
		}
		UnluckyClient.INSTANCE.notifications.onModuleToggle(this);
	}

	/** Used by config loading so no notifications fire. */
	public void setEnabledSilently(boolean enabled) {
		if (!enabled && !isToggleable()) {
			return;
		}
		if (this.enabled == enabled) {
			return;
		}
		this.enabled = enabled;
		if (enabled) {
			onEnable();
		} else {
			onDisable();
		}
	}

	/**
	 * Turns the module off on Panic's behalf, giving it a chance to shut down differently
	 * first. Returns whether anything was actually turned off, which is what the summary counts.
	 *
	 * <p>Silent, because a panic that disables thirty modules would otherwise queue thirty
	 * toasts on top of the one Panic itself shows.
	 */
	public final boolean panic() {
		if (!enabled || !isToggleable()) {
			return false;
		}
		onPanic();
		setEnabledSilently(false);
		return true;
	}

	/**
	 * Called immediately before Panic disables this module, for the modules whose ordinary
	 * disable is the wrong thing to do in a hurry.
	 *
	 * <p>The distinction is real and not hypothetical: Blink's normal disable <em>flushes</em>
	 * the packets it has been holding, which under a panic is the worst possible outcome — a
	 * burst of everything you were hiding, sent at the exact moment you wanted to stop being
	 * interesting. Its panic path discards them instead. Modules whose {@link #onDisable()} is
	 * already the right shutdown leave this alone.
	 */
	protected void onPanic() {
	}

	/** What pressing the module's keybind does. Default: toggle. */
	public void onKeyBind() {
		toggle();
	}

	protected void onEnable() {
	}

	protected void onDisable() {
	}

	public void onTick() {
	}
}
