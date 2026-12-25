package unlucky.utility.client.util;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import unlucky.utility.client.UnluckyClientMod;

/** Friends list sprites. Cache one launcher-style avatar per UUID for a day.
 * The old outlined 26x35 cache entries fail the size check and are regenerated. */
public final class PlayerSprite {
	public static final int WIDTH = SkinAvatar.WIDTH;
	public static final int HEIGHT = SkinAvatar.HEIGHT;

	private static final Map<UUID, Identifier> SPRITES = new HashMap<>();
	private static final Set<UUID> PENDING = new HashSet<>();
	private static HttpClient http;

	private PlayerSprite() {
	}

	/** The sprite texture for {@code id}, or null while it cooks (fall back to a face). */
	public static Identifier get(UUID id) {
		Identifier ready = SPRITES.get(id);
		if (ready != null) {
			return ready;
		}
		if (PENDING.add(id)) {
			start(id);
			return SPRITES.get(id); // A disk hit is available in this frame.
		}
		return null;
	}

	/** Center the avatar in the row's icon slot and return the reserved width. */
	public static int draw(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int h) {
		int w = widthAt(h);
		// Prefer whole device pixels per texel, as in the launcher. At GUI scale 1
		// the entire row is smaller than the source, so use nearest downsampling.
		int scale = Minecraft.getInstance().getWindow().getGuiScale();
		int multiple = Math.round((float) h * scale / HEIGHT);
		if (multiple > 0 && multiple * HEIGHT <= (h + 2) * scale) {
			var pose = g.pose();
			pose.pushMatrix();
			try {
				pose.translate(x + Math.floorDiv(w * scale - WIDTH * multiple, 2) / (float) scale,
						y + Math.floorDiv(h * scale - HEIGHT * multiple, 2) / (float) scale);
				pose.scale(multiple / (float) scale);
				g.blit(GuiPipeline.TEXTURED, sprite, 0, 0, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT, -1);
			} finally {
				pose.popMatrix();
			}
		} else {
			g.blit(GuiPipeline.TEXTURED, sprite, x, y, 0, 0, w, h, WIDTH, HEIGHT, WIDTH, HEIGHT, -1);
		}
		return w;
	}

	public static int widthAt(int height) {
		return Math.round(height * (float) WIDTH / HEIGHT);
	}

	private static Path cacheFile(UUID id) {
		return FabricLoader.getInstance().getConfigDir()
				.resolve("unlucky/sprites/" + id.toString().replace("-", "") + ".png");
	}

	private static void start(UUID id) {
		Path cache = cacheFile(id);
		try {
			if (Files.isRegularFile(cache)
					&& Files.getLastModifiedTime(cache).toMillis() > System.currentTimeMillis() - 24 * 3600_000L) {
				byte[] bytes = Files.readAllBytes(cache);
				NativeImage cached = NativeImage.read(bytes);
				if (cached.getWidth() == WIDTH && cached.getHeight() == HEIGHT) {
					register(id, cached);
					return;
				}
				cached.close(); // stale format from an older recipe — recompose
			}
		} catch (Exception ignored) {
			// fall through to a fresh fetch
		}
		MinecraftServicesApi.fetchSkinOf(id,
				(url, ignoredModel) -> download(id, url),
				message -> PENDING.remove(id)); // retry on a later get()
	}

	private static void download(UUID id, String url) {
		if (http == null) {
			http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		}
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build();
		http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
				.thenAccept(response -> {
					try (NativeImage skin = NativeImage.read(response.body())) {
						NativeImage sprite = SkinAvatar.compose(skin);
						try {
							Files.createDirectories(cacheFile(id).getParent());
							sprite.writeToFile(cacheFile(id));
						} catch (Exception e) {
							UnluckyClientMod.LOGGER.warn("Sprite cache write failed", e);
						}
						Minecraft.getInstance().execute(() -> register(id, sprite));
					} catch (Exception e) {
						UnluckyClientMod.LOGGER.warn("Sprite compose failed for {}", id, e);
						Minecraft.getInstance().execute(() -> PENDING.remove(id));
					}
				})
				.exceptionally(error -> {
					Minecraft.getInstance().execute(() -> PENDING.remove(id));
					return null;
				});
	}

	private static void register(UUID id, NativeImage sprite) {
		Identifier texture = Identifier.fromNamespaceAndPath("unlucky",
				"sprites/" + id.toString().replace("-", ""));
		try (sprite) {
			ClientTextures.register(texture, sprite);
			SPRITES.put(id, texture);
		} finally {
			PENDING.remove(id);
		}
	}
}
