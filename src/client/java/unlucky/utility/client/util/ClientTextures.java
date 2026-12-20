package unlucky.utility.client.util;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * Textures we draw ourselves, registered under an Identifier — what DynamicTexture was.
 *
 * <p>26.4 removed AbstractTexture and DynamicTexture. A CPU image now goes up as a
 * {@link TextureResources} (GPU texture, view and sampler), registered through an
 * {@link ExternalTextureProvider} — vanilla's SkinTextureDownloader does exactly this. The
 * provider's release is a no-op, so the texture manager no longer closes what it was given:
 * whoever registers keeps the resources and closes them. This class is that owner, the same
 * way SkinTextureDownloader keeps its own map. Pixels are not kept here either — a caller that
 * redraws keeps its own NativeImage and calls {@link #upload}.
 *
 * <p>Render thread only.
 */
public final class ClientTextures {
	private static final Map<Identifier, TextureResources> OWNED = new HashMap<>();

	private ClientTextures() {
	}

	/**
	 * Uploads {@code image} and registers it under {@code id}, closing whatever this class had
	 * registered there before. The image is copied to the GPU and stays the caller's.
	 */
	public static TextureResources register(Identifier id, NativeImage image) {
		TextureResources resources = TextureResources.from2dImage(id::toString, image);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
		TextureResources previous = OWNED.put(id, resources);
		if (previous != null) {
			previous.close();
		}
		return resources;
	}

	/** Re-uploads {@code image} into a texture this class registered; same size as before. */
	public static void upload(TextureResources resources, NativeImage image) {
		image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
	}

	/** Unregisters {@code id} and frees its GPU texture. Unknown ids are ignored. */
	public static void release(Identifier id) {
		TextureResources resources = OWNED.remove(id);
		if (resources != null) {
			Minecraft.getInstance().getTextureManager().release(id);
			resources.close();
		}
	}
}
