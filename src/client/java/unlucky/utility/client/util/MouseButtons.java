package unlucky.utility.client.util;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Which mouse buttons are held, as MouseHandler#onButton last reported them.
 *
 * 26.4 removed MouseHandler's isLeft/Middle/RightPressed, and 26.3 had already
 * dropped the raw button query, so nothing in vanilla answers "is button N down"
 * any more. A release that happens while the window is unfocused may never arrive,
 * so an unfocused window reads as nothing held and forgets what it had.
 */
public final class MouseButtons {
	private static final int COUNT = 8;
	private static final boolean[] DOWN = new boolean[COUNT];

	private MouseButtons() {
	}

	public static void onButton(int button, int action) {
		if (button < 0 || button >= COUNT) {
			return;
		}
		if (action == InputConstants.PRESS) {
			DOWN[button] = true;
		} else if (action == InputConstants.RELEASE) {
			DOWN[button] = false;
		}
	}

	public static boolean isDown(int button) {
		var window = net.minecraft.client.Minecraft.getInstance().getWindow();
		if (window != null && !window.isFocused()) {
			clear();
			return false;
		}
		return button >= 0 && button < COUNT && DOWN[button];
	}

	public static void clear() {
		java.util.Arrays.fill(DOWN, false);
	}
}
