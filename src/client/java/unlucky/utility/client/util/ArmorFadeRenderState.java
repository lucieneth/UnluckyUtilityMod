package unlucky.utility.client.util;

/**
 * Duck-typed accessor mixed into {@code LivingEntityRenderState}: HideArmor's armour visibility,
 * carried from extractRenderState (has the player) to the armour layer (has only the state).
 * 1 is the vanilla draw, 0 hides the armour, anything between fades it.
 */
public interface ArmorFadeRenderState {
	void unlucky$setArmorVisibility(float visibility);

	float unlucky$getArmorVisibility();

	/**
	 * The visibility of the armour piece being submitted right now. Set by the armour layer
	 * around one piece and read by the equipment renderer inside it; render thread only.
	 */
	final class Current {
		private static float alpha = 1.0f;

		private Current() {
		}

		public static float get() {
			return alpha;
		}

		public static void set(float value) {
			alpha = value;
		}

		public static boolean fading() {
			return alpha < 1.0f;
		}
	}
}
