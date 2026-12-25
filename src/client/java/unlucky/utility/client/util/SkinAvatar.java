package unlucky.utility.client.util;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Standing avatar from UnluckyLauncher/scripts/skin-avatar. The sampling grids refer to
 * individual texels on a 64-wide skin, including the raised hat and separate jacket seams.
 */
final class SkinAvatar {
	static final int WIDTH = 24;
	static final int HEIGHT = 33;
	private static final int BODY = 17;
	private static final double SIDE = 0.78;
	private final NativeImage skin;
	private final NativeImage out;
	private final boolean legacy;
	private final boolean slim;

	private SkinAvatar(NativeImage skin) {
		this.skin = skin;
		legacy = skin.getHeight() == 32;
		if (skin.getWidth() != 64 || !legacy && skin.getHeight() != 64) {
			throw new IllegalArgumentException("Expected a 64x64 or 64x32 skin");
		}
		slim = !legacy && ((skin.getPixel(54, 20) | skin.getPixel(55, 20)
				| skin.getPixel(46, 52) | skin.getPixel(47, 52)) >>> 24) == 0;
		out = new NativeImage(WIDTH, HEIGHT, true);
	}

	static NativeImage compose(NativeImage skin) {
		var avatar = new SkinAvatar(skin);
		avatar.arm(false);
		avatar.torso();
		avatar.leg(false);
		avatar.leg(true);
		avatar.arm(true);
		avatar.head(false);
		avatar.head(true);
		return avatar.out;
	}

	private void pixel(int x, int y, int u, int v, double light) {
		int argb = skin.getPixel(u, v);
		int a = argb >>> 24;
		if (a == 0) return;
		int r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, b = argb & 255;
		double gray = 0.12 * (0.299 * r + 0.587 * g + 0.114 * b);
		r = (int) Math.round((0.88 * r + gray) * light);
		g = (int) Math.round((0.88 * g + gray) * light);
		b = (int) Math.round((0.88 * b + gray) * light);
		if (a < 255) {
			// Straight-alpha source-over, including translucent accessories over empty space.
			int dst = out.getPixel(x, y);
			int back = (dst >>> 24) * (255 - a), front = a * 255, weight = front + back;
			r = (r * front + ((dst >>> 16) & 255) * back + weight / 2) / weight;
			g = (g * front + ((dst >>> 8) & 255) * back + weight / 2) / weight;
			b = (b * front + (dst & 255) * back + weight / 2) / weight;
			a = (weight + 127) / 255;
		}
		out.setPixel(x, y, (a << 24) | (r << 16) | (g << 8) | b);
	}

	private void part(int x, int y, int u, int v, int layerU, int layerV, double light) {
		pixel(x, y, u, v, light);
		if (!legacy) pixel(x, y, layerU, layerV, light);
	}

	private static final int[][] HAT_SIDE = {
			{1,2,2,4,5,7}, {1,2,2,4,5,7}, {0,1,3,5,6,7}, {1,2,3,5,5,6},
			{1,2,2,4,5,7}, {0,1,3,5,6,7}, {1,2,3,5,6,7}, {1,2,3,5,6,7}
	};
	private static final int[] FACE_SIDE = {0,2,2,5,5,7};
	private static final int[] CHEEK = {0,2,2,5,5,6};
	private static final int[] CHIN = {0,2,2,5,6,6};

	private void head(boolean hat) {
		int offset = hat ? 32 : 0, start = hat ? 0 : 1, size = hat ? 18 : 16;
		for (int y = 0; y < size; y++) {
			int row = (2 * y + 1) * 4 / size;
			int[] side = hat ? HAT_SIDE[row] : row == 7 ? CHIN : row == 6 ? CHEEK : FACE_SIDE;
			for (int x = 0; x < side.length; x++) {
				pixel(start + x, start + y, offset + side[x], 8 + row, SIDE);
			}
			for (int x = 0; x < size; x++) {
				pixel(start + 6 + x, start + y, offset + 8 + (2 * x + 1) * 4 / size, 8 + row, 1);
			}
		}
	}

	private static final int[] ARM_ROWS = {0,0,3,3,4,4,8,9,10,11};

	private void arm(boolean near) {
		boolean second = !near && !legacy;
		int x = near ? 2 : 19, depth = near ? 3 : 1;
		int columns = (slim ? 3 : 4) + (near ? 3 : 0);
		for (int j = 0; j < ARM_ROWS.length; j++) {
			for (int i = 0; i < columns; i++) {
				boolean side = i < depth;
				int u = side ? (near ? i + 1 : 3) : 4 + i - depth;
				int row = ARM_ROWS[j];
				part(x + i, BODY + j, (second ? 32 : 40) + u, (second ? 52 : 20) + row,
						(second ? 48 : 40) + u, (second ? 52 : 36) + row, side ? SIDE : 1);
			}
		}
	}

	private static final int[] LEG_ROWS = {0,1,6,6,10,11};
	private static final int[] NEAR_LEG = {0,1,2,3,4,5,5,6,7};
	private static final int[] FAR_LEG = {4,5,6,6,7};

	private void leg(boolean near) {
		boolean second = !near && !legacy;
		int[] columns = near ? NEAR_LEG : FAR_LEG;
		for (int j = 0; j < LEG_ROWS.length; j++) {
			int row = LEG_ROWS[j];
			for (int i = 0; i < columns.length; i++) {
				int u = columns[i];
				part((near ? 5 : 14) + i, 27 + j, (second ? 16 : 0) + u, (second ? 52 : 20) + row,
						u, (second ? 52 : 36) + row, u < 4 ? SIDE : near ? 1 : 0.92);
			}
		}
	}

	private static final int[] SHIRT_ROWS = {0,2,3,4,5,6,7,8,9,11};
	private static final int[] SIDE_ROWS = {0,1,2,3,4,6,7,8,9,11};
	private static final int[] JACKET_ROWS = {0,1,2,4,4,7,7,8,9,11};
	private static final int[] PLAIN = {0,1,1,3,3,4,5,6,6,7};
	private static final int[] JACKET = {0,1,2,2,3,4,4,5,5,7};
	private static final int[] NECKLINE = {0,1,2,3,3,4,4,5,6,7};
	private static final int[] HEM = {0,1,1,3,3,4,4,6,6,7};
	private static final int[][] JACKET_GRID = {
			{0,1,2,2,2,5,5,5,6,7}, NECKLINE, JACKET, JACKET, NECKLINE, HEM,
			{0,1,1,3,3,4,4,5,5,7}, JACKET, JACKET, HEM
	};
	private static final int[][] SHIRT_GRID = {
			PLAIN, JACKET, PLAIN, PLAIN, {0,1,1,3,3,4,5,5,6,7},
			{0,0,2,3,3,4,5,6,7,7}, PLAIN, PLAIN, PLAIN, PLAIN
	};

	private void torso() {
		// Wide sleeves cover the first column without moving the shirt texture.
		int hidden = slim ? 0 : 1;
		for (int row = 0; row < SHIRT_ROWS.length; row++) {
			int y = BODY + row, jacketV = 36 + JACKET_ROWS[row];
			part(8 + hidden, y, 18, 20 + SIDE_ROWS[row], 18, jacketV, SIDE);
			for (int col = hidden; col < 10; col++) {
				part(9 + col, y, 20 + SHIRT_GRID[row][col], 20 + SHIRT_ROWS[row],
						20 + JACKET_GRID[row][col], jacketV, 1);
			}
		}
	}
}
