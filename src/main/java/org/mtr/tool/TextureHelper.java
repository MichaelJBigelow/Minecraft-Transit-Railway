package org.mtr.tool;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
//? if >= 26.4 {
/*import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
*///? } else {
import net.minecraft.client.renderer.texture.DynamicTexture;
//? }

/**
 * Registers images that are generated or uploaded while the game is running as textures. Up to 26.1
 * a texture owned its image; from 26.4 the game asks a provider for the texture instead. Must only be
 * used on the render thread.
 */
public final class TextureHelper {

//? if >= 26.4 {
	/*// The game does not free a texture that was handed to it ready-made, so they are kept here until
	// they are released.
	private static final Object2ObjectOpenHashMap<ResourceLocation, TextureResources> TEXTURES = new Object2ObjectOpenHashMap<>();
*///? }

	/**
	 * Uploads an image and makes it available under an identifier. The image belongs to the texture
	 * afterwards and must not be used again.
	 */
	public static void register(ResourceLocation identifier, NativeImage nativeImage) {
//? if >= 26.4 {
		/*final TextureResources textureResources;
		try (nativeImage) {
			textureResources = TextureResources.from2dImage(() -> "MTR texture " + identifier, nativeImage);
		}
		Minecraft.getInstance().getTextureManager().registerProvider(identifier, new ExternalTextureProvider(textureResources));
		final TextureResources oldTextureResources = TEXTURES.put(identifier, textureResources);
		if (oldTextureResources != null) {
			oldTextureResources.close();
		}
*///? } else {
		Minecraft.getInstance().getTextureManager().register(identifier, new DynamicTexture(nativeImage));
//? }
	}

	public static void release(ResourceLocation identifier) {
		Minecraft.getInstance().getTextureManager().release(identifier);
//? if >= 26.4 {
		/*final TextureResources textureResources = TEXTURES.remove(identifier);
		if (textureResources != null) {
			textureResources.close();
		}
*///? }
	}

	private TextureHelper() {
	}
}
