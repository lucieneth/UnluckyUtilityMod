package unlucky.utility.client.util.skinlayers;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.Identifier;

/**
 * CPU copies of downloaded 64x64 skins, for SkinLayerMeshes to voxelize.
 *
 * <p>Up to 26.3 a downloaded skin was a DynamicTexture and its pixels could be read back
 * from the texture manager. 26.4 uploads the image and closes it, so the copy is taken on the
 * way in ({@code SkinTextureDownloaderMixin}). 16 KiB a 64x64 skin, kept for the session like the
 * textures themselves. Written from the download thread, read on the render thread.
 */
public final class SkinPixels {
	private static final Map<Identifier, NativeImage> SKINS = new ConcurrentHashMap<>();

	private SkinPixels() {
	}

	/**
	 * Keeps a copy of {@code image} for {@code texture}. Any size is kept, so an HD skin
	 * reaches SkinLayerMeshes and fails there for good instead of reading as not-yet-downloaded.
	 */
	public static void capture(Identifier texture, NativeImage image) {
		NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
		copy.copyFrom(image);
		NativeImage previous = SKINS.put(texture, copy);
		if (previous != null) {
			previous.close();
		}
	}

	/** The copy for {@code texture}, or null. Owned here: never close it. */
	public static NativeImage get(Identifier texture) {
		return SKINS.get(texture);
	}
}
