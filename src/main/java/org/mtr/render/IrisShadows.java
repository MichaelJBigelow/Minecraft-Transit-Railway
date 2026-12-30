package org.mtr.render;

//? if >= 26.4 {
/*import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.config.Config;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.model.NewOptimizedModel;

import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.BooleanSupplier;

// Draws what the mod renders into the shadow map of an Iris shader pack. Iris draws the world a second
// time from the direction of the sun, but that only covers terrain, entities and block entities, so
// anything else casts a shadow only if it is drawn in the callback Iris offers for the purpose.
//
// The callback runs in the same frame as, and after, everything has been gathered for the normal view.
// That is drawn again as it is, so nothing is simulated twice and the shadows never lag behind.
//
// Iris is optional and not needed to compile the mod, which is why it is only reached by reflection.
// Render thread only.
public final class IrisShadows {

	private static boolean initialized;
	private static BooleanSupplier isRendering = () -> false;

	// The game's own dispatcher is holding the frame that is about to be drawn, so another is needed
	@Nullable
	private static RenderBuffers renderBuffers;
	@Nullable
	private static FeatureRenderDispatcher featureRenderDispatcher;
	private static final SubmitNodeStorage SUBMIT_NODE_STORAGE = new SubmitNodeStorage();

	private IrisShadows() {
	}

	// Does nothing after the first call, or without Iris.
	static void initialize() {
		if (initialized) {
			return;
		}
		initialized = true;

		final Class<?> apiClass;
		try {
			apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
		} catch (ClassNotFoundException ignored) {
			return;
		}

		try {
			final Object api = apiClass.getMethod("getInstance").invoke(null);
			final Class<?> callbackClass = Class.forName("net.irisshaders.iris.api.v0.IrisShadowRenderCallback");
			isRendering = MethodHandleProxies.asInterfaceInstance(BooleanSupplier.class, MethodHandles.publicLookup().findVirtual(apiClass, "isRenderingShadowPass", MethodType.methodType(boolean.class)).bindTo(api));
			apiClass.getMethod("registerShadowRenderCallback", callbackClass).invoke(api, Proxy.newProxyInstance(callbackClass.getClassLoader(), new Class<?>[]{callbackClass}, (proxy, method, arguments) -> switch (method.getName()) {
				case "equals" -> proxy == arguments[0];
				case "hashCode" -> System.identityHashCode(proxy);
				case "toString" -> "MTR shadows";
				default -> {
					render();
					yield null;
				}
			}));
		} catch (ReflectiveOperationException | LinkageError e) {
			MTR.LOGGER.error("This version of Iris is not supported, so vehicles will not cast shadows", e);
		}
	}

	// Whether the game is being drawn into the shadow map right now.
	static boolean isRendering() {
		return isRendering.getAsBoolean();
	}

	// At this point the model view matrix is that of the sun, and Iris sends any pass that targets the
	// main render target to its shadow map instead.
	private static void render() {
		if (Config.getClient().getDisableShadowsForShaders()) {
			return;
		}

		final Minecraft minecraftClient = Minecraft.getInstance();
		if (renderBuffers == null || featureRenderDispatcher == null) {
			renderBuffers = new RenderBuffers(0);
			featureRenderDispatcher = new FeatureRenderDispatcher(renderBuffers, minecraftClient.getModelManager(), minecraftClient.getAtlasManager(), minecraftClient.font, minecraftClient.gameRenderer.gameRenderState());
		}

		// Uploads have to be done before the pass is opened
		final ObjectArrayList<NewOptimizedModel.Draw> modelDraws = MainRenderer.gatherShadows(new PoseStack(), SUBMIT_NODE_STORAGE);
		try (final FeatureRenderDispatcher.PreparedFrame preparedFrame = featureRenderDispatcher.prepareFrame(SUBMIT_NODE_STORAGE)) {
			if (!modelDraws.isEmpty() || !preparedFrame.isEmpty()) {
				final RenderTarget renderTarget = minecraftClient.gameRenderer.mainRenderTarget();
				try (final RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "MTR shadows", RenderPassLayouts.COLOR_DEPTH, renderTarget.getColorTextureView(), Optional.empty(), renderTarget.getDepthTextureView(), OptionalDouble.empty())) {
					modelDraws.forEach(draw -> draw.draw(renderPass, null));
					FeatureRenderDispatcher.renderAllFeatures(renderPass, preparedFrame);
				}
			}
		} finally {
			renderBuffers.endFrame();
		}
	}
}
*///? }
