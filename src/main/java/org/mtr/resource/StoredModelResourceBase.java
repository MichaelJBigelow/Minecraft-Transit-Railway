package org.mtr.resource;

import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.model.BlockbenchModelLoader;
import org.mtr.model.NewOptimizedModel;
import org.mtr.render.MainRenderer;
import org.mtr.render.StoredMatrixTransformations;

/**
 * Mixin for {@code Resource} types that hold a single decorative model — currently
 * {@link ObjectResource} and {@link RailResource}.
 *
 * <p>Provides:</p>
 * <ul>
 *   <li>{@link #load(String, String, boolean, double, ResourceProvider)} — the same
 *       OBJ / Blockbench dispatch as
 *       {@link VehicleModel#getModelLoaderBase(String, String, ResourceProvider, boolean)}.
 *       The duplication is tracked in {@code docs/MIGRATIONS.md} §6.</li>
 *   <li>{@link #render(StoredMatrixTransformations, int)} — default render hook that
 *       forwards into {@link MainRenderer#renderModel(Object2ObjectOpenHashMap,
 *       StoredMatrixTransformations, int)} using the cached optimised model.</li>
 *   <li>{@link #preload()} — currently a {@code // TODO} no-op; see
 *       {@code docs/MIGRATIONS.md} §7.</li>
 * </ul>
 */
public interface StoredModelResourceBase {

	@Nullable
	default Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> load(String modelResource, String textureResource, boolean flipTextureV, double modelYOffset, ResourceProvider resourceProvider) {
		final boolean isBlockbench = modelResource.endsWith(".bbmodel");
		final boolean isObj = ModelResourceLoader.isSupportedModelResource(modelResource);
		final ResourceLocation defaultTexture = CustomResourceTools.formatIdentifierWithDefault(textureResource, "png");
		final Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> models;

		if (isBlockbench) {
			final BlockbenchModelLoader blockbenchModelLoader = new BlockbenchModelLoader(defaultTexture);
			// Defer JSON parse to the worker — see docs/PERFORMANCE.md §1.2.
			blockbenchModelLoader.loadModel(() -> new BlockbenchModel(new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelResource, "bbmodel"))))));
			models = blockbenchModelLoader.get();
		} else if (isObj) {
			// TODO transform object if needed
			models = ModelResourceLoader.loadModel(modelResource, defaultTexture, flipTextureV, resourceProvider).get();
		} else {
			models = null;
		}

		return models;
	}

	default void render(StoredMatrixTransformations storedMatrixTransformations, int light) {
		final Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> models = getOptimizedModel();
		if (models != null) {
			MainRenderer.renderModel(models, storedMatrixTransformations, light);
		}
	}

	@Nullable
	Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<NewOptimizedModel>> getOptimizedModel();

	default void preload() {
		// TODO
	}
}
