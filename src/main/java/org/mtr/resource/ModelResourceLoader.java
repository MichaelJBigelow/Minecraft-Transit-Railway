package org.mtr.resource;

import de.javagl.obj.ObjReader;
import de.javagl.obj.ObjSplitting;
import net.minecraft.resources.ResourceLocation;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.model.ObjModelLoader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loads the model formats that go through {@link ObjModelLoader}: {@code .obj}, and Metasequoia's
 * {@code .mqo} and {@code .mqoz} (a zip archive with an {@code .mqo} file inside), which are
 * converted to OBJ first.
 */
public final class ModelResourceLoader {

	public static boolean isSupportedModelResource(String modelResource) {
		return modelResource.endsWith(".obj") || isMqo(modelResource);
	}

	/**
	 * Create a loader for the model and start reading it.
	 *
	 * @param modelResource  a resource for which {@link #isSupportedModelResource} is {@code true}
	 * @param defaultTexture the texture for materials that ask for {@code default.png}
	 */
	public static ObjModelLoader loadModel(String modelResource, ResourceLocation defaultTexture, boolean flipTextureV, ResourceProvider resourceProvider) {
		final ObjModelLoader objModelLoader = new ObjModelLoader(defaultTexture);
		final Function<String, ResourceLocation> textureResolver = textureString -> StringUtils.isEmpty(textureString) ? ResourceLocation.fromNamespaceAndPath(MTR.MOD_ID, "textures/block/white.png") : StringUtils.equals(textureString, "default.png") ? defaultTexture : CustomResourceTools.getResourceFromSamePath(modelResource, textureString, "png");

		if (isMqo(modelResource)) {
			// The OBJ content is always read before the MTL content, on the same thread
			final MqoModelConverter.@Nullable ConvertedModel[] convertedModel = {null};
			objModelLoader.loadModel(
				() -> {
					convertedModel[0] = MqoModelConverter.convert(getMqoContent(modelResource, resourceProvider));
					return convertedModel[0].objContent();
				},
				mtlString -> convertedModel[0] == null ? "" : convertedModel[0].mtlContent(),
				textureResolver,
				true, flipTextureV
			);
		} else {
			objModelLoader.loadModel(
				resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelResource, "obj")),
				mtlString -> resourceProvider.get(CustomResourceTools.getResourceFromSamePath(modelResource, mtlString, "mtl")),
				textureResolver,
				true, flipTextureV
			);
		}

		return objModelLoader;
	}

	/**
	 * List the names of the parts in a model, without loading it.
	 */
	public static ObjectArrayList<String> getModelParts(String name, byte[] bytes) {
		if (name.endsWith(".mqoz")) {
			return MqoModelConverter.convert(extractMqoContentFromMqoz(name, bytes)).modelParts();
		} else if (name.endsWith(".mqo")) {
			return MqoModelConverter.convert(new String(bytes, StandardCharsets.UTF_8)).modelParts();
		} else {
			try {
				return new ObjectArrayList<>(ObjSplitting.splitByGroups(ObjReader.read(new ByteArrayInputStream(bytes))).keySet());
			} catch (IOException e) {
				throw new IllegalArgumentException("Invalid OBJ model", e);
			}
		}
	}

	/**
	 * Read the model inside an {@code .mqoz} archive. If there are several, the one with the same name
	 * as the archive is used, or else the first one alphabetically.
	 */
	public static String extractMqoContentFromMqoz(String modelResource, byte[] bytes) {
		final ObjectArrayList<MqozEntry> mqoEntries = new ObjectArrayList<>();
		try (final ZipInputStream zipInputStream = new ZipInputStream(new ByteArrayInputStream(bytes))) {
			ZipEntry zipEntry;
			while ((zipEntry = zipInputStream.getNextEntry()) != null) {
				if (!zipEntry.isDirectory() && zipEntry.getName().toLowerCase(Locale.ENGLISH).endsWith(".mqo")) {
					mqoEntries.add(new MqozEntry(zipEntry.getName(), IOUtils.toString(zipInputStream, StandardCharsets.UTF_8)));
				}
				zipInputStream.closeEntry();
			}
		} catch (Exception e) {
			throw new IllegalArgumentException("Invalid MQOZ archive", e);
		}

		if (mqoEntries.isEmpty()) {
			throw new IllegalArgumentException("MQOZ archive does not contain an MQO file");
		}

		final String modelBaseName = getFileBaseName(modelResource);
		mqoEntries.sort(Comparator.comparing(MqozEntry::name));
		for (final MqozEntry entry : mqoEntries) {
			if (getFileBaseName(entry.name).equals(modelBaseName)) {
				return entry.content;
			}
		}
		return mqoEntries.getFirst().content;
	}

	private static boolean isMqo(String modelResource) {
		return modelResource.endsWith(".mqo") || modelResource.endsWith(".mqoz");
	}

	private static String getMqoContent(String modelResource, ResourceProvider resourceProvider) {
		if (modelResource.endsWith(".mqoz")) {
			return extractMqoContentFromMqoz(modelResource, resourceProvider.getBytes(CustomResourceTools.formatIdentifierWithDefault(modelResource, "mqoz")));
		} else {
			return resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelResource, "mqo"));
		}
	}

	private static String getFileBaseName(String path) {
		final String fileName = path.substring(Math.max(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')), path.lastIndexOf(':')) + 1);
		final int extensionIndex = fileName.lastIndexOf('.');
		return extensionIndex < 0 ? fileName : fileName.substring(0, extensionIndex);
	}

	private record MqozEntry(String name, String content) {
	}
}
