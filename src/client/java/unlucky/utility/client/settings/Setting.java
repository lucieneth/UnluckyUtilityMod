package unlucky.utility.client.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public abstract class Setting<T> {
	/** Only active inside a user input callback. Config loads and game ticks stay out of undo. */
	private static final ScopedValue<Consumer<Setting<?>>> EDIT = ScopedValue.newInstance();

	public static boolean recording(Consumer<Setting<?>> before, BooleanSupplier input) {
		return ScopedValue.where(EDIT, before).call(input::getAsBoolean);
	}

	protected void beforeEdit() {
		if (EDIT.isBound() && editable()) EDIT.get().accept(this);
	}
	private final String name;
	private final String description;
	protected T value;
	private T baseline;
	private int restoreVersion;
	private BooleanSupplier visible;

	protected Setting(String name, String description, T defaultValue) {
		this.name = name;
		this.description = description;
		this.value = defaultValue;
		this.baseline = copy(defaultValue);
	}

	// All mutable settings hold lists or sorted sets of immutable strings. Both directions
	// need copies so editing a restored picker never edits the saved value.
	@SuppressWarnings("unchecked")
	private static <T> T copy(T value) {
		if (value instanceof List<?> list) return (T) new ArrayList<>(list);
		if (value instanceof Set<?> set) return (T) new TreeSet<>(set);
		return value;
	}

	public record Snapshot<T>(Setting<T> owner, T saved) {
		public boolean changed() { return !Objects.equals(saved, owner.value); }
		public void restore() { owner.restore(saved); }
	}

	public Snapshot<T> snapshot() { return new Snapshot<>(this, copy(value)); }

	public void captureDefault() { baseline = copy(value); }
	public T defaultValue() { return copy(baseline); }
	public boolean modified() {
		if (value instanceof Double a && baseline instanceof Double b) return Math.abs(a - b) > 1e-9;
		return !Objects.equals(value, baseline);
	}
	public void reset() {
		beforeEdit();
		restore(baseline);
	}

	private void restore(T saved) {
		value = copy(saved);
		restoreVersion++;
	}

	public int restoreVersion() { return restoreVersion; }

	public boolean editable() {
		return !(this instanceof ActionSetting || this instanceof PreviewSetting || this instanceof GroupSetting);
	}

	/**
	 * Hides the row in the ClickGUI and the HUD editor while {@code condition} is
	 * false — for settings that only mean something in one mode. Purely cosmetic:
	 * the value is still live, still saved and still read by the module, so hiding
	 * one never changes behaviour. Set through {@code Module.add(setting, condition)}.
	 */
	public void showWhen(BooleanSupplier condition) {
		this.visible = condition;
	}

	public boolean isVisible() {
		return visible == null || visible.getAsBoolean();
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public T get() {
		// Pickers can mutate the returned collection directly. Unchanged reads are
		// discarded when the input ends.
		if (value instanceof java.util.Collection<?>) beforeEdit();
		return value;
	}

	public void set(T value) {
		beforeEdit();
		this.value = value;
	}
}
