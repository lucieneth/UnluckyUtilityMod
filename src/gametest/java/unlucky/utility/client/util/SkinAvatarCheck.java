package unlucky.utility.client.util;

import com.mojang.blaze3d.platform.NativeImage;

/** Same RGBA patterns and reference checksums as UnluckyLauncher's skin_sprite.rs. */
public final class SkinAvatarCheck {
	private SkinAvatarCheck() {}

	public static void run() {
		checkPattern(64, false, 0x5879e3192f39bef5L);
		checkPattern(64, true, 0x9b70c18637fce0c9L);
		checkPattern(32, false, 0x5013d9656194f0faL);
		try (var skin = new NativeImage(64, 64, true)) {
			skin.setPixel(8, 8, 0xff000000);
			skin.setPixel(40, 8, 0x80ffffff);
			try (var avatar = SkinAvatar.compose(skin)) {
				if (avatar.getPixel(6, 0) != 0x80ffffff || avatar.getPixel(7, 1) != 0xff808080) {
					throw new AssertionError("Translucent hat on transparent and opaque pixels");
				}
			}
		}
	}

	public static void demo(net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext context) {
		var folder = java.nio.file.Path.of("../../avatar-preview");
		if (!java.nio.file.Files.isDirectory(folder)) return;
		var ids = new java.util.LinkedHashMap<java.util.UUID, String>();
		ids.put(java.util.UUID.randomUUID(), "LucienETH");
		ids.put(java.util.UUID.randomUUID(), "Launcher");
		var cache = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("unlucky/sprites");
		try {
			java.nio.file.Files.createDirectories(cache);
			for (var e : ids.entrySet()) {
				try (var skin = NativeImage.read(java.nio.file.Files.readAllBytes(folder.resolve(e.getValue() + ".png")));
						var avatar = SkinAvatar.compose(skin)) {
					if (e.getValue().equals("Launcher")) check(avatar, 0xc9b57b4812700e7aL);
					avatar.writeToFile(cache.resolve(e.getKey().toString().replace("-", "") + ".png"));
					avatar.writeToFile(folder.resolve(e.getValue() + "-avatar.png"));
				}
			}
			context.runOnClient(mc -> ids.forEach(FriendManager::add));
			context.setScreen(unlucky.utility.client.gui.friends.FriendsScreen::new);
			context.waitTicks(4);
			context.takeScreenshot("friends_avatars");
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		} finally {
			context.runOnClient(mc -> {
				ids.keySet().forEach(FriendManager::remove);
				mc.gui.setScreen(null);
			});
		}
	}

	private static void checkPattern(int height, boolean thin, long expected) {
		try (var skin = new NativeImage(64, height, true)) {
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < 64; x++) {
					boolean gap = thin && (y == 20 && (x == 54 || x == 55) || y == 52 && (x == 46 || x == 47));
					int a = gap || (x + y) % 5 == 0 ? 0 : 255;
					skin.setPixel(x, y, (a << 24) | (x * 4 << 16) | (y * 4 << 8) | ((x * 7 + y * 13) & 255));
				}
			}
			try (var avatar = SkinAvatar.compose(skin)) {
				check(avatar, expected);
			}
		}
	}

	private static void check(NativeImage avatar, long expected) {
		if (avatar.getWidth() != 24 || avatar.getHeight() != 33) throw new AssertionError("Avatar dimensions");
		long hash = 0xcbf29ce484222325L;
		for (int y = 0; y < 33; y++) {
			for (int x = 0; x < 24; x++) {
				int rgba = Integer.rotateLeft(avatar.getPixel(x, y), 8);
				for (int shift = 24; shift >= 0; shift -= 8) {
					hash = (hash ^ ((rgba >>> shift) & 255)) * 0x100000001b3L;
				}
			}
		}
		if (hash != expected) throw new AssertionError("Avatar " + Long.toHexString(hash) + " expected " + Long.toHexString(expected));
	}
}
